import { readFile } from "node:fs/promises";
import manifest from "./manifest.json" with { type: "json" };
import fixtures from "./fixtures/probe.json" with { type: "json" };
import { buildRequest, validateResponse } from "./contract.mjs";

const read = path => readFile(new URL(path, import.meta.url), "utf8");
const local = process.argv.includes("--local");
const gemmaFormat = process.argv.includes("--json-object") ? "json_object" : manifest.params.response_format;
const fallback = process.argv.includes("--fallback");
const thinking = process.argv.includes("--thinking");
const account = process.env.CLOUDFLARE_ACCOUNT_ID;
const token = process.env.CLOUDFLARE_API_TOKEN;
if (!local && (!/^[a-f0-9]{32}$/iu.test(account ?? "") || !token)) {
  console.error("Set CLOUDFLARE_ACCOUNT_ID and CLOUDFLARE_API_TOKEN, or start the local AI binding and use --local.");
  process.exit(2);
}

const system = await read(manifest.prompt.system);
const rows = [];
const requests = [];
let failed = 0;
for (const batch of fixtures) {
  const pair = `${batch.src}-${batch.target}`;
  const style = await read(manifest.prompt.style.replace("{target}", batch.target));
  const examples = await read(`fewshot/${pair}.jsonl`).catch(error => {
    if (error.code !== "ENOENT") throw error;
    return "";
  });
  const fewshot = examples.trim().split("\n").filter(Boolean).map(line => JSON.parse(line));
  const job = buildRequest(batch, { system, style, fewshot }, {
    gemmaFormat, phase: fallback ? "fallback" : "primary",
  });
  if (thinking && !fallback) job.request.chat_template_kwargs = { enable_thinking: true };
  const url = local
    ? "http://127.0.0.1:18791/"
    : `https://api.cloudflare.com/client/v4/accounts/${account}/ai/run/${job.model}`;
  const started = performance.now();
  const reply = await fetch(url, {
    method: "POST",
    headers: { "content-type": "application/json", ...(!local ? { authorization: `Bearer ${token}` } : {}) },
    body: JSON.stringify(local ? { model: job.model, request: job.request } : job.request),
    signal: AbortSignal.timeout(60_000),
  });
  const raw = await reply.json();
  if (!reply.ok || raw.success === false) {
    console.error(JSON.stringify({ pair, status: reply.status, errors: raw.errors ?? raw.error ?? "Workers AI request failed" }));
    process.exit(1);
  }
  const result = raw.result ?? raw;
  const choice = result.choices?.[0];
  const message = choice?.message;
  const verdict = validateResponse(message?.content ?? result.response, job.payload);
  const expectedSource = batch.detected ?? batch.src;
  if (verdict.src !== expectedSource || (choice?.finish_reason && choice.finish_reason !== "stop")) failed += 1;
  requests.push({
    pair, src: verdict.src, expectedSource, model: job.model, elapsedMs: Math.round(performance.now() - started),
    finish: choice?.finish_reason, reasoningVisible: Boolean(message?.reasoning_content ?? message?.reasoning),
    usage: result.usage,
  });
  for (const cue of batch.cues) {
    const x = verdict.accepted.find(candidate => candidate.i === cue.i)?.x;
    const reason = verdict.failed.find(candidate => candidate.i === cue.i)?.reason
      ?? (x && cue.expect && !new RegExp(cue.expect, "iu").test(x) ? "expected_term" : undefined);
    if (reason) failed += 1;
    rows.push({ i: cue.i, input: cue.text, output: x, reference: cue.reference, issue: reason });
  }
}
console.log(JSON.stringify({ format: fallback ? "json_schema" : gemmaFormat, thinking, requests, cues: rows, failed }, null, 2));
if (failed) process.exitCode = 1;
