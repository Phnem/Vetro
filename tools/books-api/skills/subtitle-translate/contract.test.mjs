import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import manifest from "./manifest.json" with { type: "json" };
import fixtures from "./fixtures/probe.json" with { type: "json" };
import { buildRequest, chooseSource, normalizeContext, responseSchema, validateResponse } from "./contract.mjs";

const read = name => readFile(new URL(name, import.meta.url), "utf8");
const system = await read(manifest.prompt.system);
const resources = { system, style: await read("style/en.md") };

test("round-trips all 20 reference cues, with title and neighbors kept as data", () => {
  let count = 0;
  for (const batch of fixtures) {
    const cues = batch.cues.map(cue => ({ ...cue, start: 1000, end: 1500 }));
    const job = buildRequest({ ...batch, cues, from_ms: 1000 }, resources);
    const payload = JSON.parse(job.request.messages[1].content);
    assert.deepEqual(payload.cues, cues.map(({ i, text }) => ({ i, text })));
    assert.equal(payload.context.synopsis, batch.context.synopsis);
    assert.equal(job.request.messages[0].content.includes(batch.context.synopsis), false);
    assert.equal(payload.from_ms, undefined);
    const answer = {
      t: batch.cues.map(({ i, reference }) => ({ i, x: reference })),
      ...(batch.detected ? { meta: { src: batch.detected } } : {}),
    };
    const verdict = validateResponse(JSON.stringify(answer), payload);
    assert.deepEqual(verdict.failed, []);
    assert.deepEqual(verdict.accepted, answer.t);
    assert.equal(verdict.src, batch.detected ?? batch.src);
    count += verdict.accepted.length;
  }
  assert.equal(count, 20);
});

test("trims synopsis by Unicode code point and selects matching glossary entries", () => {
  const synopsis = "🎞".repeat(301);
  assert.equal(normalizeContext({ synopsis, rating: 1 }).synopsis, synopsis.slice(0, 600));
  assert.deepEqual(Object.keys(normalizeContext({ synopsis, rating: 1 })), ["synopsis"]);
  const { payload } = buildRequest(fixtures[0], resources);
  assert.equal(payload.glossary[0].scope, "title");
  assert.deepEqual(payload.glossary[0].match, ["Гром"]);
  assert.ok(payload.glossary.some(term => term.match.includes("шмот")));
  assert.ok(!payload.glossary.some(term => term.match.includes("в реале")));
});

test("prefers explicit and provider language, and keeps shared scripts ambiguous", () => {
  const options = { cues: [{ text: "Оце так подарунок!" }, { text: "Бачиш, як гарно?" }] };
  assert.equal(chooseSource({ ...options, src: "ru", providerLanguage: "uk" }), "ru");
  assert.equal(chooseSource({ ...options, providerLanguage: "uk" }), "uk");
  assert.equal(chooseSource(options), "auto");
  assert.equal(chooseSource(fixtures[3]), "ja");
  assert.throws(() => buildRequest({ ...fixtures[0], target: "ru" }, resources), /different source/);
});

test("rejects missing or reordered IDs, duplicate IDs, wrappers, and wrong metadata", () => {
  const { payload } = buildRequest(fixtures[0], resources);
  const valid = { t: fixtures[0].cues.map(({ i, reference }) => ({ i, x: reference })) };
  assert.equal(validateResponse({ t: valid.t.slice(1) }, payload).failed[0].reason, "cue_ids");
  assert.equal(validateResponse({ t: valid.t.toReversed() }, payload).failed[0].reason, "cue_ids");
  assert.equal(validateResponse({ t: [valid.t[1], ...valid.t.slice(1)] }, payload).failed[0].reason, "cue_ids");
  assert.equal(validateResponse(String.fromCharCode(96).repeat(3) + JSON.stringify(valid), payload).failed[0].reason, "json");
  assert.equal(validateResponse({ ...valid, meta: { src: "ru" } }, payload).failed[0].reason, "schema");
});

test("isolates cue-level failures and allows glossary names in source script", () => {
  const { payload } = buildRequest(fixtures[3], resources);
  const t = [{ i: 41, x: "Вот перевод: подожди!" }, { i: 42, x: "電車がもう来てるよ。" }, { i: 43, x: "Успеем?" }];
  const verdict = validateResponse({ t, meta: { src: "ja" } }, payload);
  assert.deepEqual(verdict, {
    src: "ja", accepted: [t[2]], failed: [{ i: 41, reason: "dialogue" }, { i: 42, reason: "source_script" }],
  });
  const name = "田中";
  const allowed = { ...payload, glossary: [{ keep: [name] }] };
  t[0].x = `Подожди, ${name}!`;
  assert.deepEqual(validateResponse({ t, meta: { src: "ja" } }, allowed).accepted, [t[0], t[2]]);
  assert.equal(validateResponse({ t, meta: { src: "not-a-language" } }, allowed).failed[0].reason, "source_language");
});

test("uses documented parameters and distinct retry, fallback and strict probe shapes", () => {
  const primary = buildRequest(fixtures[0], resources, { inputTokens: 600 });
  assert.equal(primary.request.max_completion_tokens, 900);
  assert.equal(primary.request.temperature, 0.2);
  assert.equal(primary.request.seed, 7);
  assert.deepEqual(primary.request.chat_template_kwargs, { enable_thinking: false });
  assert.equal(primary.request.response_format.type, "json_schema");
  assert.equal(primary.request.response_format.json_schema.strict, true);
  assert.deepEqual(primary.request.response_format.json_schema.schema, responseSchema("ru"));
  const retry = buildRequest(fixtures[0], resources, { phase: "retry" });
  assert.equal(retry.request.temperature, 0);
  assert.match(retry.request.messages[0].content, /Check each requested ID/);
  const fallback = buildRequest(fixtures[3], resources, { phase: "fallback" });
  assert.equal(fallback.model, manifest.fallback);
  assert.equal(fallback.request.chat_template_kwargs, undefined);
  assert.deepEqual(fallback.request.response_format.json_schema.required, ["t", "meta"]);
  const probe = buildRequest(fixtures[0], resources, { gemmaFormat: "json_object" });
  assert.deepEqual(probe.request.response_format, { type: "json_object" });
});
