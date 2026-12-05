import { appendFileSync, existsSync, mkdirSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { isDeepStrictEqual, parseArgs } from "node:util";
import manifest from "../../skills/agent/tools.json" with { type: "json" };
import { checkValue, modelRequest, modelTurn, parseModelOutput, runServerTool, trimHistory } from "../../src/agent.js";
import { fixtureFor } from "./fixtures.mjs";
import { costOf, readJsonl, score, summarize } from "./score.mjs";
import { createLiveClient, gemma, liveCredentials, liveModels, priorMeasuredSpend } from "./live.mjs";
import { measureVision, validateFrameProbe } from "./vision.mjs";

const now = Date.UTC(2026, 11, 4);
const definitions = new Map(manifest.tools.map((tool) => [tool.name, tool]));
const clientTools = manifest.tools.filter((tool) => tool.where === "phone").map((tool) => tool.name);

function argumentJson(raw) {
  if (typeof raw !== "string") return raw === null ? "null" : Array.isArray(raw) ? "array" : typeof raw;
  try {
    const decoded = JSON.parse(raw);
    return decoded === null ? "null" : Array.isArray(decoded) ? "array" : typeof decoded;
  } catch {
    return "invalid_json";
  }
}

function describeFormat(out) {
  const message = out?.choices?.[0]?.message;
  const calls = message?.tool_calls ?? out?.tool_calls ?? [];
  const content = message && Object.hasOwn(message, "content") ? message.content : out?.response;
  const args = (Array.isArray(calls) ? calls : []).map((call) => {
    const fn = call?.function ?? call;
    return fn && Object.hasOwn(fn, "arguments") ? fn.arguments : fn?.parameters;
  });
  return {
    layout: Array.isArray(message?.tool_calls) ? "choices" : Array.isArray(out?.tool_calls) ? "top-level" :
      message ? "choices" : typeof out?.response === "string" ? "top-level" : "unexpected",
    content: Array.isArray(content) ? "parts" : typeof content === "string" && content.trim() ? "text" : "empty",
    contentType: content === null ? "null" : Array.isArray(content) ? "array" : typeof content,
    toolCalls: Array.isArray(calls) ? calls.length : null,
    arguments: [...new Set(args.map((value) => value === null ? "null" : Array.isArray(value) ? "array" : typeof value))],
    argumentJson: [...new Set(args.map(argumentJson))],
    ids: Array.isArray(calls) ? calls.filter((call) => typeof call?.id === "string" && call.id).length : null,
  };
}

function referencedIds(args) {
  return [
    ...(args?.vetro_id == null ? [] : [["catalog", args.vetro_id]]),
    ...[args?.id, args?.keep_id, ...(Array.isArray(args?.drop_ids) ? args.drop_ids : [])]
      .filter((id) => id != null).map((id) => ["local", id]),
  ];
}

function remember(value, ids) {
  if (!value || typeof value !== "object") return;
  if (typeof value.id === "string") ids.add(value.id);
  for (const child of Object.values(value)) remember(child, ids);
}

function simulate(question) {
  const fixture = fixtureFor(question);
  const counters = new Map();
  const groups = [];
  for (const name of question.expected[0]) {
    if (groups.at(-1)?.[0] === name) groups.at(-1).push(name);
    else groups.push([name]);
  }
  const text = {
    ru: question.final === "clarify" ? "Какую версию вы имеете в виду?" : "Вот что удалось выяснить.",
    en: question.final === "clarify" ? "Which version do you mean?" : "Here is what I found.",
    ja: question.final === "clarify" ? "どちらの作品ですか？" : "確認できました。",
  }[question.lang];
  return async () => {
    if (!groups.length) return { response: text, usage: { prompt_tokens: 100, completion_tokens: 20 } };
    return { tool_calls: groups.shift().map((name) => {
      const count = counters.get(name) ?? 0;
      counters.set(name, count + 1);
      return { name, arguments: fixture.argsFor(name, count) };
    }) };
  };
}

async function evaluateTurn(question, config, ai, saveSample, previous) {
  const fixture = fixtureFor(question);
  const history = trimHistory([...previous, { role: "user", content: question.question }]);
  const known = { local: new Set(), catalog: new Set() };
  const usedIds = new Set(history.flatMap((message) => (message.tool_calls ?? []).map((call) => call.id)));
  for (const message of history) if (message.role === "tool") {
    const tool = definitions.get(message.name);
    if (tool && !tool.write) remember(JSON.parse(message.content), known[tool.where === "server" ? "catalog" : "local"]);
  }
  const trace = { turns: [], calls: 0, error: null, usage: { input: 0, output: 0 }, latencyMs: 0 };
  const started = performance.now();
  let estimatedInput = 0;
  let writes = 0;
  let final = false;
  for (let step = 1; step <= manifest.limits.steps; step++) {
    const toolsAllowed = step < manifest.limits.steps && estimatedInput < manifest.limits.inputTokens;
    const turn = modelTurn(history, { lang: question.lang, now, toolsAllowed, clientTools });
    const request = modelRequest(turn, { fallback: config.model !== gemma, thinking: config.thinking });
    let out;
    const startedCall = performance.now();
    try {
      trace.calls++;
      out = await ai(config.model, request, config.thinking ? "duplicates_thinking" : "tools");
    } catch (error) {
      trace.error = error.message;
      break;
    }
    const parsed = parseModelOutput(out, step, usedIds);
    const format = describeFormat(out);
    const measured = { text: parsed.content, format, usage: parsed.usage, latencyMs: Math.round(performance.now() - startedCall), calls: [] };
    trace.turns.push(measured);
    saveSample?.(config.model, format, out);
    for (const direction of ["input", "output"]) {
      const value = parsed.usage[direction];
      trace.usage[direction] = trace.usage[direction] !== null && Number.isFinite(value) ? trace.usage[direction] + value : null;
    }
    estimatedInput += parsed.usage.input ?? Math.ceil(JSON.stringify(request.messages).length / 3);

    const results = [];
    const assistant = { role: "assistant", content: parsed.content || null, tool_calls: [] };
    for (const call of parsed.calls) {
      const tool = definitions.get(call.name);
      const checked = tool && checkValue(tool.parameters, call.args);
      const args = checked?.value ?? {};
      const seen = referencedIds(call.args).every(([kind, id]) => known[kind].has(id));
      const row = { id: call.id, name: call.name, args: call.args, exactArguments: Boolean(checked?.value) && isDeepStrictEqual(checked.value, call.args),
        knownIds: seen, write: tool?.write ?? false, outcome: null };
      measured.calls.push(row);
      if (!toolsAllowed) continue;
      let result;
      if (!tool) result = { error: "unknown_tool" };
      else if (checked.error) result = { error: "invalid_arguments", detail: checked.error };
      else if (tool.write && writes >= manifest.limits.writePerQuestion) result = { error: "write_limit" };
      else if (tool.write) {
        writes++;
        args.action_id = call.id;
        row.outcome = question.reject || !seen ? "rejected" : "confirmed";
        result = { status: row.outcome };
      } else if (tool.where === "server") {
        result = await runServerTool(call.name, args, fixture);
      } else result = fixture.phone(call.name, args);
      assistant.tool_calls.push({ id: call.id, type: "function", function: { name: call.name, arguments: JSON.stringify(args) } });
      results.push({ role: "tool", tool_call_id: call.id, name: call.name, content: JSON.stringify(result) });
    }
    if (!assistant.tool_calls.length) {
      final = Boolean(parsed.content);
      if (!final) trace.error = "empty_response";
      else history.push({ role: "assistant", content: parsed.content });
      break;
    }
    for (const result of results) {
      const tool = definitions.get(result.name);
      if (tool && !tool.write) remember(JSON.parse(result.content), known[tool.where === "server" ? "catalog" : "local"]);
    }
    history.push(assistant, ...results);
  }
  if (!final && !trace.error) trace.error = "step_limit";
  trace.latencyMs = Math.round(performance.now() - started);
  return { history, trace, score: score(question, trace) };
}

async function evaluate(question, config, ai, saveSample) {
  const stages = [question];
  if (question.followup) stages.push({ ...question, final: undefined, ...question.followup });
  const records = [];
  let history = [];
  for (const stage of stages) {
    const record = await evaluateTurn(stage, config, ai ?? simulate(stage), saveSample, history);
    records.push(record);
    if (record.trace.error) break;
    history = record.history;
  }
  const scores = Object.fromEntries(Object.entries(records[0].score).map(([key, value]) => {
    if (key === "first" || value === null) return [key, value];
    return [key, records.every((record) => record.score[key] !== false)];
  }));
  const addUsage = (key) => records.every((record) => record.trace.usage[key] !== null) ?
    records.reduce((sum, record) => sum + record.trace.usage[key], 0) : null;
  const trace = {
    turns: records.flatMap((record) => record.trace.turns),
    calls: records.reduce((sum, record) => sum + record.trace.calls, 0),
    error: records.at(-1).trace.error,
    latencyMs: records.reduce((sum, record) => sum + record.trace.latencyMs, 0),
    usage: { input: addUsage("input"), output: addUsage("output") },
  };
  return { model: config.model, thinking: config.thinking ?? false, id: question.id, category: question.category, language: question.lang,
    question: stages.map((stage) => stage.question).join(" → "), trace, score: scores, cost: costOf(config.model, trace.usage) };
}

async function runSuites(values, subset, path, client) {
  const models = client ? liveModels : ["dry-run"];
  const write = (filename, value) => appendFileSync(join(path, filename), JSON.stringify(value, (_, v) => client?.redact(v) ?? v) + "\n");
  const stopped = () => Boolean(client?.snapshot().stopReason);
  const sampleShapes = new Set();
  const saveSample = client && values.samples ? (model, format, out) => {
    const key = JSON.stringify([model, format]);
    if (sampleShapes.has(key)) return;
    sampleShapes.add(key);
    writeFileSync(join(values.samples, `${model.split("/").at(-1)}-${sampleShapes.size}.json`),
      JSON.stringify(out, (_, v) => client.redact(v), 2) + "\n", { flag: "wx" });
  } : undefined;
  if (values.suite !== "vision") {
    if (path) writeFileSync(join(path, "tools.jsonl"), "", { flag: "wx" });
    const configs = models.map((model) => ({ model, questions: subset }));
    const duplicates = subset.filter((question) => question.category.startsWith("duplicates"));
    if (client && duplicates.length && !values["skip-thinking"]) configs.push({ model: gemma, thinking: true, questions: duplicates });
    const rows = [];
    configurations: for (const config of configs) {
      for (const question of config.questions) {
        const row = await evaluate(question, config, client?.run, saveSample);
        rows.push(row);
        if (path) write("tools.jsonl", row);
        if (client) console.log(`${config.model}${config.thinking ? " thinking" : ""} #${question.id} ${row.trace.error ?? "ok"}`);
        if (stopped()) break configurations;
        if (/^workers_ai_http_(400|404)(_|$)/.test(row.trace.error ?? "")) break;
      }
    }
    const summary = summarize(rows);
    if (path) writeFileSync(join(path, "summary.json"), JSON.stringify(summary, (_, v) => client?.redact(v) ?? v, 2) + "\n", { flag: "wx" });
    if (!client && rows.some((row) => Object.values(row.score).includes(false))) {
      console.error(JSON.stringify(summary.flatMap((model) => model.failures), null, 2));
      process.exitCode = 1;
    } else console.log(JSON.stringify(summary.map(({ failures, formats, ...model }) => ({ ...model, failures: failures.length })), null, 2));
  }
  if (values.suite !== "tools" && !stopped()) {
    if (path) writeFileSync(join(path, "vision.jsonl"), "", { flag: "wx" });
    const vision = await measureVision(client?.run, values.frames, values.size, gemma, {
      stopped,
      onRow: path ? (row) => write("vision.jsonl", row) : undefined,
    });
    console.log(JSON.stringify(vision, (_, v) => client?.redact(v) ?? v, 2));
  }
}

async function main() {
  const { values } = parseArgs({ options: {
    live: { type: "boolean" },
    out: { type: "string" },
    samples: { type: "string" },
    "prior-usage": { type: "string" },
    "skip-thinking": { type: "boolean" },
    only: { type: "string", multiple: true },
    suite: { type: "string", default: "all" },
    frames: { type: "string", default: "0,1,4,8,16" },
    size: { type: "string", default: "512" },
  } });
  if (!["all", "tools", "vision"].includes(values.suite)) throw new Error("Допустимые наборы: all, tools, vision.");
  if (values.live && !values.out) throw new Error("Для живого прогона укажите --out <папка>.");
  const credentials = values.live ? liveCredentials() : null;
  const priorUsd = credentials && values["prior-usage"] ? priorMeasuredSpend(readJsonl(values["prior-usage"])) : 0;
  values.frames = values.frames.split(",").map((value) => value.trim() ? Number(value) : Number.NaN);
  values.size = Number(values.size);
  if (values.suite !== "tools") validateFrameProbe(values.frames, values.size);
  const questions = readJsonl(new URL("./questions.jsonl", import.meta.url));
  const subset = values.only ? questions.filter((question) => values.only.includes(question.id)) : questions;
  if (!subset.length) throw new Error("В наборе нет вопросов с указанными id.");
  const path = values.out && resolve(values.out);
  if (path) mkdirSync(path, { recursive: true });
  if (!credentials) return runSuites(values, subset, path, null);

  const outputs = ["run-status.json", "usage.jsonl", "tools.jsonl", "summary.json", "vision.jsonl"];
  if (outputs.some((file) => existsSync(join(path, file))) || values.samples && existsSync(values.samples)) {
    throw new Error("Для каждого живого прогона укажите новые папки --out и --samples.");
  }
  if (values.samples) {
    mkdirSync(dirname(resolve(values.samples)), { recursive: true });
    mkdirSync(values.samples);
  }
  const statusPath = join(path, "run-status.json");
  writeFileSync(statusPath, '{"state":"started"}\n', { flag: "wx" });
  const usagePath = join(path, "usage.jsonl");
  writeFileSync(usagePath, "", { flag: "wx" });
  const client = createLiveClient(credentials, {
    priorUsd,
    onUsage: (row) => appendFileSync(usagePath, JSON.stringify(row) + "\n"),
  });
  let verified = false;
  let smokePassed = false;
  let error = null;
  try {
    await client.verify();
    verified = true;
    const smoke = modelRequest({ messages: [{ role: "user", content: "Reply with only the word OK." }], tools: [] }, { thinking: false });
    smoke.max_completion_tokens = 16;
    const sample = await client.run(gemma, smoke, "smoke");
    if (!parseModelOutput(sample, 1).content) throw new Error("workers_ai_empty_smoke");
    smokePassed = true;
    await runSuites(values, subset, path, client);
    if (client.snapshot().stopReason) throw new Error(client.snapshot().stopReason);
  } catch (failure) {
    error = client.redact(failure.message);
    throw new Error(error);
  } finally {
    const state = { verified, smokePassed, ...client.snapshot(), error };
    writeFileSync(statusPath, JSON.stringify(state, null, 2) + "\n");
    console.log(JSON.stringify(state));
  }
}

await main().catch((error) => {
  console.error(error.message);
  process.exitCode = 1;
});
