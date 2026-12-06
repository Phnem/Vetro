import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import { MAX_AUDIO_PER_JOB, PLAN_QUOTAS, claimAudio, handleSubs, whisperSegments } from "../src/subs.js";
import { makeRef } from "../src/subs-sources.js";

globalThis.caches = { default: { match: async () => undefined, put: async () => {} } };

const principal = { kind: "app", id: "inst1", tier: "app" };
const NOW = () => Date.UTC(2026, 11, 6);
const SECRET_ENV = { APP_TOKEN_SECRET: "test-secret" };
const AUDIO = Buffer.alloc(300, 1).toString("base64");

function fakeD1(plan = "pro") {
  const sqlite = new DatabaseSync(":memory:");
  sqlite.exec(readFileSync(new URL("../schema/subs.sql", import.meta.url), "utf8"));
  if (plan) sqlite.prepare("INSERT INTO subs_entitlements VALUES ('inst1', ?, NULL, 'billing', 0)").run(plan);
  return {
    prepare(sql) {
      const stmt = sqlite.prepare(sql);
      const make = (args) => ({
        all: async () => ({ results: stmt.all(...args) }),
        first: async () => stmt.get(...args) ?? null,
        run: async () => ({ meta: { changes: Number(stmt.run(...args).changes) } }),
      });
      return { ...make([]), bind: (...args) => make(args) };
    },
  };
}

const WHISPER_OUT = {
  text: " Привет. Как дела?",
  transcription_info: { language: "ru", duration: 6 },
  segments: [{ start: 0.5, end: 2.25, text: " Привет." }, { start: 2.25, end: 2.25, text: "пусто" }, { start: 3, end: 5.5, text: " Как дела? " }, { start: 6, end: 7, text: "  " }],
};

async function transcribe(body, { plan = "pro", env = {}, ai = async () => WHISPER_OUT, db = fakeD1(plan) } = {}) {
  const res = await handleSubs(
    new Request("https://api.test/v1/subs/transcribe", { method: "POST", body: typeof body === "string" ? body : JSON.stringify(body) }),
    { SUBS_MODE: "on", DB: db, ...env }, null, principal, { ai, now: NOW },
  );
  return { res, body: await res.json(), db };
}

test("сегменты Whisper: секунды → мс, пустые и нулевые по длине отсеиваются; без сегментов — одна реплика из текста", () => {
  assert.deepEqual(whisperSegments(WHISPER_OUT), [{ a: 500, b: 2250, x: "Привет." }, { a: 3000, b: 5500, x: "Как дела?" }]);
  assert.deepEqual(whisperSegments({ text: "Hello", transcription_info: { duration: 3 } }), [{ a: 0, b: 3000, x: "Hello" }]);
  assert.deepEqual(whisperSegments({}), []);
});

test("transcribe: ответ с сегментами и определённым языком; модель получает звук, vad и язык", async () => {
  let seen;
  const r = await transcribe({ audio: AUDIO, job: "tt1:s1e1", language: "ru" }, { ai: async (model, input) => ((seen = { model, input }), WHISPER_OUT) });
  assert.equal(r.res.status, 200);
  assert.deepEqual(r.body, { text: "Привет. Как дела?", language: "ru", segments: [{ a: 500, b: 2250, x: "Привет." }, { a: 3000, b: 5500, x: "Как дела?" }] });
  assert.equal(seen.model, "@cf/openai/whisper-large-v3-turbo");
  assert.deepEqual(seen.input, { audio: AUDIO, task: "transcribe", vad_filter: true, language: "ru" });
});

test("transcribe: без подписки 402, выключено 503, плохой запрос 400, слишком большой кусок 413, сбой модели 502", async () => {
  assert.equal((await transcribe({ audio: AUDIO, job: "j" }, { plan: null })).res.status, 402);
  assert.equal((await transcribe({ audio: AUDIO, job: "j" }, { env: { SUBS_MODE: "off" } })).res.status, 503);
  assert.equal((await transcribe("не json")).res.status, 400);
  assert.equal((await transcribe({ audio: AUDIO })).res.status, 400, "без job");
  assert.equal((await transcribe({ audio: "AAAA", job: "j" })).res.status, 400, "звук слишком короткий");
  assert.equal((await transcribe({ audio: AUDIO, job: "j", language: "!!" })).res.status, 400);
  assert.equal((await transcribe({ audio: "A".repeat(4_300_000), job: "j" })).res.status, 413);
  assert.equal((await transcribe({ audio: AUDIO, job: "j" }, { ai: async () => { throw new Error("capacity"); } })).res.status, 502);
});

test("transcribe: язык не указан — модель определяет сама и язык приходит в ответе", async () => {
  let input;
  const r = await transcribe({ audio: AUDIO, job: "j" }, { ai: async (_m, i) => ((input = i), WHISPER_OUT) });
  assert.equal("language" in input, false);
  assert.equal(r.body.language, "ru");
});

test("transcribe: куски одной серии занимают одно место в квоте, новая серия сверх лимита — 429", async () => {
  const saved = PLAN_QUOTAS.pro;
  PLAN_QUOTAS.pro = 1;
  try {
    const db = fakeD1();
    const status = async (job) => (await transcribe({ audio: AUDIO, job }, { db })).res.status;
    assert.equal(await status("ep1"), 200);
    assert.equal(await status("ep1"), 200, "второй кусок той же серии");
    assert.equal(await status("ep1"), 200);
    assert.equal(await status("ep2"), 429);
  } finally {
    PLAN_QUOTAS.pro = saved;
  }
});

test("transcribe: звука на серию — не больше потолка, под одним job бесконечно гнать нельзя; другая серия и новый месяц считаются отдельно", async () => {
  const env = { DB: fakeD1() };
  const half = Math.floor(MAX_AUDIO_PER_JOB / 2);
  assert.equal(await claimAudio(env, "inst1", "job-a", half, NOW()), true);
  assert.equal(await claimAudio(env, "inst1", "job-a", half, NOW()), true);
  assert.equal(await claimAudio(env, "inst1", "job-a", 1000, NOW()), false, "потолок исчерпан");
  assert.equal(await claimAudio(env, "inst1", "job-b", 1000, NOW()), true, "другая серия");
  assert.equal(await claimAudio(env, "inst1", "job-a", 1000, Date.UTC(2027, 0, 1)), true, "новый месяц");
});

test("transcribe: сверх потолка по серии — 429 audio_cap_exceeded", async () => {
  const db = fakeD1();
  // Подкладываем почти полный счётчик за этот месяц и тот же job, что считает сервер.
  const { sha256Hex } = await import("../src/access.js");
  const job = await sha256Hex(JSON.stringify(["transcribe", "ep9"]));
  db.prepare("INSERT INTO subs_transcribe_usage VALUES ('inst1', '2026-12', ?1, ?2)").bind(job, MAX_AUDIO_PER_JOB - 10).run();
  const r = await transcribe({ audio: AUDIO, job: "ep9" }, { db });
  assert.equal(r.res.status, 429);
  assert.equal(r.body.error, "audio_cap_exceeded");
});

// --- /v1/subs/file ------------------------------------------------------------------------------------------------
const WYZIE_URL = "https://sub.wyzie.io/c/abc/id/1?tok=SECRETTOKEN";
const FILE = "1\n00:00:01,000 --> 00:00:02,000\nHello\n\n";

async function file(ref, { plan = "pro", env = {}, fetch: doFetch = async () => new Response(FILE) } = {}) {
  const res = await handleSubs(
    new Request(`https://api.test/v1/subs/file${ref === undefined ? "" : `?ref=${encodeURIComponent(ref)}`}`),
    { SUBS_MODE: "on", WYZIE_KEY: "KEY", ...SECRET_ENV, DB: fakeD1(plan), ...env }, null, principal, { fetch: doFetch, now: NOW },
  );
  return { res, text: await res.text() };
}

test("file: файл Wyzie отдаётся как есть с языком в заголовке; без прав 402, без ссылки 400, чужая ссылка 400", async () => {
  const ref = await makeRef(SECRET_ENV, "inst1", WYZIE_URL, "en", NOW());
  const ok = await file(ref);
  assert.equal(ok.res.status, 200);
  assert.equal(ok.text, FILE);
  assert.equal(ok.res.headers.get("x-sub-lang"), "en");
  assert.ok(ok.res.headers.get("content-type").startsWith("text/plain"));
  assert.equal((await file(ref, { plan: null })).res.status, 402);
  assert.equal((await file(undefined)).res.status, 400);
  assert.equal((await file(await makeRef(SECRET_ENV, "inst2", WYZIE_URL, "en", NOW()))).res.status, 400);
  assert.equal((await file(ref, { env: { WYZIE_KEY: undefined } })).res.status, 503);
  assert.equal((await file(ref, { env: { SUBS_MODE: "off" } })).res.status, 503);
});

test("file: квоту не тратит", async () => {
  const db = fakeD1();
  const ref = await makeRef(SECRET_ENV, "inst1", WYZIE_URL, "en", NOW());
  const res = await handleSubs(new Request(`https://api.test/v1/subs/file?ref=${encodeURIComponent(ref)}`), { SUBS_MODE: "on", WYZIE_KEY: "K", ...SECRET_ENV, DB: db }, null, principal, { fetch: async () => new Response(FILE), now: NOW });
  assert.equal(res.status, 200);
  const status = await (await handleSubs(new Request("https://api.test/v1/subs/status"), { SUBS_MODE: "on", DB: db }, null, principal, { now: NOW })).json();
  assert.equal(status.used, 0);
});
