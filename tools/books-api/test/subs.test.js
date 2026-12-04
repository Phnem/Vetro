import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import { authorize, issueAppToken } from "../src/access.js";
import { formatCue, srtTime, toSrt, wrapText } from "../src/subs-format.js";
import { cleanCue, parseSubtitles, prepareCues } from "../src/subs-parse.js";
import { PLAN_QUOTAS, batchOrder, handleSubs } from "../src/subs.js";

globalThis.caches = { default: { match: async () => undefined, put: async () => {} } };

// --- файлы --------------------------------------------------------------------------------------------------------
const SRT = `1
00:00:01,000 --> 00:00:03,000
<i>Привет, как дела?</i>

2
00:00:03,500 --> 00:00:05,000
[музыка]

3
00:00:05,500 --> 00:00:07,000
ГРОМ: Всё хорошо.

4
00:00:07,500 --> 00:00:09,000
- Ты идёшь?
- Да, иду.

5
00:00:07,500 --> 00:00:09,000
- Ты идёшь?
- Да, иду.

6
00:00:10,000 --> 00:00:12,000
♪ Ла-ла-ла ♪
`;

test("SRT: тег курсива, пометка, подпись говорящего, диалог, дубль и ноты", () => {
  const cues = prepareCues(SRT);
  assert.deepEqual(cues.map((c) => [c.i, c.text, c.italic, c.music, c.dialogue]), [
    [1, "Привет, как дела?", true, false, false],
    [2, "Всё хорошо.", false, false, false],
    [3, "Ты идёшь? – Да, иду.", false, false, true],
    [4, "Ла-ла-ла", false, true, false],
  ]);
  assert.equal(cues[0].start, 1000);
  assert.equal(cues[0].end, 3000);
});

test("VTT без часов и ASS с override-тегами и переносом \\N", () => {
  const vtt = "WEBVTT\n\nNOTE шапка\n\n00:01.000 --> 00:02.500 align:start\nHello there\n\n1:00:00.000 --> 1:00:01.000\nLate one\n";
  assert.deepEqual(parseSubtitles(vtt).map((c) => [c.start, c.end, c.raw]), [[1000, 2500, "Hello there"], [3_600_000, 3_601_000, "Late one"]]);

  const ass = [
    "[Script Info]", "Title: x", "[Events]",
    "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text",
    "Dialogue: 0,0:00:05.50,0:00:07.00,Default,,0,0,0,,{\\an8}Hello, {\\i1}world{\\i0}\\Nsecond line",
    "Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,{\\p1}m 0 0 l 10 10",
  ].join("\n");
  const cues = prepareCues(ass);
  assert.deepEqual(cues.map((c) => [c.start, c.end, c.text]), [[5500, 7000, "Hello, world second line"]]);
});

test("реплика в скобках со знаком конца предложения остаётся, служебная пометка уходит", () => {
  assert.equal(cleanCue("(Он ушёл.) Мы остались.").text, "(Он ушёл.) Мы остались.");
  assert.equal(cleanCue("（田中）行こう").text, "行こう");
  assert.equal(cleanCue("Tom &amp; Jerry").text, "Tom & Jerry");
});

// --- оформление ---------------------------------------------------------------------------------------------------
test("перенос: одна строка, две ближе к середине, курсив, ноты и тире диалога", () => {
  assert.deepEqual(wrapText("Короткая реплика"), ["Короткая реплика"]);
  const lines = wrapText("Это довольно длинная реплика, которая обязательно не поместится в одну строку");
  assert.equal(lines.length, 2);
  assert.ok(lines.every((l) => Array.from(l).length <= 42));

  const base = { start: 0, end: 4000, italic: false, music: false, dialogue: false };
  assert.equal(formatCue({ ...base, italic: true }, "Привет").text, "<i>Привет</i>");
  assert.equal(formatCue({ ...base, music: true }, "Ла-ла").text, "♪ Ла-ла ♪");
  assert.equal(formatCue({ ...base, dialogue: true }, "Ты идёшь? – Да, иду.").text, "– Ты идёшь?\n– Да, иду.");
  assert.equal(formatCue({ ...base, end: 1000 }, "Очень много слов за одну секунду показа").fast, true);
  assert.equal(formatCue(base, "x".repeat(100)).overflow, true);
});

test("SRT собирается с миллисекундами и нумерацией", () => {
  assert.equal(srtTime(3_723_456), "01:02:03,456");
  assert.equal(toSrt([{ a: 1000, b: 2000, x: "Привет" }, { a: 2500, b: 3000, x: "Пока" }]), "1\n00:00:01,000 --> 00:00:02,000\nПривет\n\n2\n00:00:02,500 --> 00:00:03,000\nПока\n");
});

test("порядок порций: от позиции просмотра вперёд, потом начало", () => {
  const cues = Array.from({ length: 10 }, (_, n) => ({ start: n * 1000, end: n * 1000 + 900 }));
  assert.deepEqual(batchOrder(cues, 4, 0).map((b) => b.from), [0, 4, 8]);
  assert.deepEqual(batchOrder(cues, 4, 5000).map((b) => b.from), [4, 8, 0]);
  assert.deepEqual(batchOrder(cues, 4, 9999999).map((b) => b.from), [0, 4, 8]);
});

// --- доступ -------------------------------------------------------------------------------------------------------
test("/v1/subs/* закрыт токеном установки даже в режиме open; ключ стороннего клиента не годится", async () => {
  const env = { ACCESS_MODE: "open", APP_TOKEN_SECRET: "s" };
  const call = (headers = {}) => authorize(new Request("https://api.test/v1/subs/status", { headers }), env);
  assert.equal((await call()).response.status, 401);
  const key = await call({ authorization: "Bearer vk_pro_" + "a".repeat(32) });
  assert.equal(key.response.status, 403);
  const token = await issueAppToken("s", "inst1", 3600);
  const ok = await call({ authorization: `Bearer ${token}` });
  assert.deepEqual(ok.principal, { kind: "app", id: "inst1", tier: "app" });
});

// --- перевод ------------------------------------------------------------------------------------------------------
function fakeD1() {
  const sqlite = new DatabaseSync(":memory:");
  sqlite.exec(readFileSync(new URL("../schema/subs.sql", import.meta.url), "utf8"));
  return {
    sqlite,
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

function fakeR2() {
  const files = new Map();
  return {
    files,
    get: async (key) => (files.has(key) ? { text: async () => files.get(key) } : null),
    put: async (key, body) => void files.set(key, body),
  };
}

const RESOURCES = { system: "SYSTEM", styles: { default: "DEFAULT", en: "EN", ru: "RU" }, fewshot: {} };
const principal = { kind: "app", id: "inst1", tier: "app" };
const NOW = () => Date.UTC(2026, 11, 5);

/** Поддельный ИИ: отвечает по уставу скилла; `script(n, model, payload)` подменяет ответ на конкретном вызове ("throw" — сбой API). */
function fakeAi(script = () => undefined) {
  const calls = [];
  const ai = async (model, request) => {
    const payload = JSON.parse(request.messages[1].content);
    calls.push({ model, payload, request });
    const custom = script(calls.length, model, payload);
    if (custom === "throw") throw new Error("capacity");
    const answer = custom ?? { t: payload.cues.map((c) => ({ i: c.i, x: `${c.text} (перевод)` })), ...(payload.src === "auto" ? { meta: { src: "ru" } } : {}) };
    return { choices: [{ message: { content: JSON.stringify(answer) }, finish_reason: "stop" }] };
  };
  return { ai, calls };
}

async function translate(body, { env = {}, ai, plan = "pro" } = {}) {
  const db = fakeD1();
  if (plan) db.sqlite.prepare("INSERT INTO subs_entitlements VALUES ('inst1', ?, NULL, 'billing', 0)").run(plan);
  const e = { SUBS_MODE: "on", DB: db, BOOKS: fakeR2(), ...env };
  const pending = [];
  const res = await handleSubs(
    new Request("https://api.test/v1/subs/translate", { method: "POST", body: JSON.stringify({ srt: SRT, target: "en", src: "ru", ...body }) }),
    e, { waitUntil: (p) => pending.push(p) }, principal, { ai: ai.ai, resources: RESOURCES, now: NOW },
  );
  const text = await res.text();
  await Promise.all(pending);
  const stream = res.headers.get("content-type")?.includes("ndjson");
  return { res, env: e, events: stream ? text.trim().split("\n").map((l) => JSON.parse(l)) : JSON.parse(text) };
}

test("перевод: мета, порция с таймингом и оформлением, итог с качеством", async () => {
  const ai = fakeAi();
  const { events } = await translate({}, { ai });
  assert.deepEqual(events.map((e) => e.t), ["meta", "batch", "done"]);
  assert.deepEqual(events[0], { t: "meta", src: "ru", target: "en", cues: 4, batches: 1, skill: 1 });
  assert.deepEqual(events[1].cues[0], { i: 1, a: 1000, b: 3000, x: "<i>Привет, как дела? (перевод)</i>" });
  assert.equal(events[1].cues[2].x, "– Ты идёшь?\n– Да, иду. (перевод)");
  assert.equal(events[1].cues[3].x, "♪ Ла-ла-ла (перевод) ♪");
  assert.deepEqual(events[2].failed, []);
  assert.equal(events[2].quality.checked, 4);
  assert.equal(ai.calls.length, 1);
  assert.equal(ai.calls[0].payload.cues.length, 4);
  assert.equal(ai.calls[0].payload.cues[0].start, undefined, "тайминги в модель не уходят");
});

test("подписка: без прав 402, выключено 503, свой язык файла — без потока", async () => {
  assert.equal((await translate({}, { ai: fakeAi(), plan: null })).res.status, 402);
  assert.equal((await translate({}, { ai: fakeAi(), env: { SUBS_MODE: "off" } })).res.status, 503);
  const same = await translate({ target: "ru" }, { ai: fakeAi() });
  assert.deepEqual(same.events, { same_language: true, src: "ru" });
  const owner = await translate({}, { ai: fakeAi(), plan: null, env: { SUBS_FREE_INSTALLS: "inst1" } });
  assert.equal(owner.res.status, 200);
});

test("квота: серия считается один раз, сверх лимита 429", async () => {
  const ai = fakeAi();
  const saved = PLAN_QUOTAS.pro;
  PLAN_QUOTAS.pro = 1;
  try {
    const db = fakeD1();
    db.sqlite.prepare("INSERT INTO subs_entitlements VALUES ('inst1', 'pro', NULL, 'billing', 0)").run();
    const env = { SUBS_MODE: "on", DB: db, BOOKS: fakeR2() };
    const call = async (srt) => {
      const res = await handleSubs(
        new Request("https://api.test/v1/subs/translate", { method: "POST", body: JSON.stringify({ srt, target: "en", src: "ru" }) }),
        env, null, principal, { ai: ai.ai, resources: RESOURCES, now: NOW },
      );
      await res.text();
      return res.status;
    };
    assert.equal(await call(SRT), 200);
    assert.equal(await call(SRT), 200, "тот же файл квоту не тратит");
    assert.equal(await call(SRT.replace("Привет", "Здравствуй")), 429);
    // тот же файл с другим описанием — другие промпты, значит новое место в квоте (бесплатно подменять контекст нельзя)
    const withContext = await handleSubs(
      new Request("https://api.test/v1/subs/translate", { method: "POST", body: JSON.stringify({ srt: SRT, target: "en", src: "ru", synopsis: "Другое описание" }) }),
      env, null, principal, { ai: ai.ai, resources: RESOURCES, now: NOW },
    );
    assert.equal(withContext.status, 429);
    // параллельные запросы разных серий не проходят сверх квоты
    const parallel = await Promise.all([1, 2, 3].map((n) => call(SRT.replace("Привет", `Привет${n}`))));
    assert.deepEqual(parallel, [429, 429, 429]);
    const status = await handleSubs(new Request("https://api.test/v1/subs/status"), env, null, principal, { now: NOW });
    assert.deepEqual(await status.json(), { enabled: true, entitled: true, plan: "pro", expires_at: null, used: 1, limit: 1, sources: false });
  } finally {
    PLAN_QUOTAS.pro = saved;
  }
});

test("сбой порции: повтор, затем запасная модель, затем оригинал", async () => {
  // 1-й ответ без последней реплики → ID-проверка не проходит → повтор всей порции
  const retry = fakeAi((n, _model, p) => (n === 1 ? { t: p.cues.slice(0, -1).map((c) => ({ i: c.i, x: `${c.text} (перевод)` })) } : undefined));
  const a = await translate({}, { ai: retry });
  assert.equal(retry.calls.length, 2);
  assert.deepEqual(a.events.at(-1).failed, []);

  // Gemma падает дважды → отвечает запасная Llama, в кэш такой перевод не идёт
  const fallback = fakeAi((n, model) => (model.includes("gemma") ? "throw" : undefined));
  const b = await translate({}, { ai: fallback });
  assert.deepEqual(fallback.calls.map((c) => c.model.split("/")[2].split("-")[0]), ["gemma", "gemma", "llama"]);
  assert.deepEqual(b.events.at(-1).fallback_used, [1, 2, 3, 4]);
  assert.equal(b.env.BOOKS.files.size, 0);

  // никто не справился → оригинал и id в failed
  const c = await translate({}, { ai: fakeAi(() => "throw") });
  assert.deepEqual(c.events.at(-1).failed, [1, 2, 3, 4]);
  assert.equal(c.events[1].cues[1].x, "Всё хорошо.");
});

test("кэш: проверенный перевод порции повторно модель не зовёт", async () => {
  const ai = fakeAi();
  const first = await translate({}, { ai });
  assert.equal(ai.calls.length, 1);
  assert.equal(first.env.BOOKS.files.size, 1);
  const again = fakeAi();
  const second = await translate({}, { ai: again, env: { BOOKS: first.env.BOOKS } });
  assert.equal(again.calls.length, 0);
  assert.deepEqual(second.events[1].cues, first.events[1].cues);
});

test("язык файла не указан: модель определяет; совпал с целевым — same_language", async () => {
  const { events } = await translate({ src: undefined, target: "en" }, { ai: fakeAi() });
  assert.equal(events[0].src, "auto");
  assert.equal(events.at(-1).src, "ru");

  const same = await translate({ src: undefined, target: "ru" }, { ai: fakeAi() });
  assert.deepEqual(same.events.map((e) => e.t), ["meta", "same_language"]);
});

test("порции: 130 реплик → 3 порции, соседи передаются как контекст", async () => {
  const srt = Array.from({ length: 130 }, (_, n) => {
    const sec = String(Math.floor(n / 2)).padStart(2, "0");
    const from = (n % 2) * 500 + 100;
    return `${n + 1}\n00:00:${sec},${from} --> 00:00:${sec},${from + 300}\nРеплика номер ${n + 1}\n`;
  }).join("\n");
  const ai = fakeAi();
  const { events } = await translate({ srt, from_ms: 0 }, { ai });
  assert.equal(events[0].batches, 3);
  assert.deepEqual(ai.calls.map((c) => c.payload.cues.length).toSorted((x, y) => x - y), [10, 60, 60]);
  const second = ai.calls.find((c) => c.payload.cues[0].i === 61);
  assert.equal(second.payload.before.length, 6);
  assert.equal(second.payload.after.length, 3);
  assert.equal(events.filter((e) => e.t === "batch").flatMap((e) => e.cues).length, 130);
});
