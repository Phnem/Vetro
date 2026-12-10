import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import { handleSubs } from "../src/subs.js";
import { decodeSubtitleBytes, makeRef, parseSourceQuery, rankOffers, readRef } from "../src/subs-sources.js";

globalThis.caches = { default: { match: async () => undefined, put: async () => {} } };

const WYZIE_URL = "https://sub.wyzie.io/c/abc/id/1?tok=SECRETTOKEN";
const row = (over = {}) => ({ url: WYZIE_URL, language: "en", format: "srt", release: "WEB", source: "charlie", isHearingImpaired: false, downloadCount: 10, rank: { score: 50 }, ...over });

test("запрос: IMDb или TMDB, сезон вместе с серией, языки по списку", () => {
  assert.deepEqual(parseSourceQuery(new URLSearchParams("imdb=tt0903747&season=1&episode=2&languages=en,RU")), { id: "tt0903747", season: 1, episode: 2, languages: ["en", "ru"] });
  assert.deepEqual(parseSourceQuery(new URLSearchParams("tmdb=209867")), { id: "209867", season: null, episode: null, languages: ["en"] });
  assert.equal(parseSourceQuery(new URLSearchParams("imdb=drop;table")), null);
  assert.equal(parseSourceQuery(new URLSearchParams("tmdb=1&season=1")), null, "сезон без серии");
  assert.equal(parseSourceQuery(new URLSearchParams("tmdb=1&languages=e!,1")), null);
});

const SECRET_ENV = { APP_TOKEN_SECRET: "test-secret" };
const sealRef = (url, lang, id = "inst1") => makeRef(SECRET_ENV, id, url, lang, NOW());

test("ссылка зашифрована: адрес и токен Wyzie не видны, читается только своей установкой и в срок", async () => {
  const ref = await sealRef(WYZIE_URL, "en");
  assert.ok(!ref.includes("SECRETTOKEN") && !Buffer.from(ref, "base64url").toString("latin1").includes("wyzie"));
  assert.deepEqual(await readRef(SECRET_ENV, "inst1", ref, NOW()), { url: WYZIE_URL, lang: "en" });
  assert.equal(await readRef(SECRET_ENV, "inst2", ref, NOW()), null, "чужая установка");
  assert.equal(await readRef(SECRET_ENV, "inst1", ref, NOW() + 13 * 3_600_000), null, "просрочена");
  assert.equal(await readRef({ APP_TOKEN_SECRET: "other" }, "inst1", ref, NOW()), null, "другой секрет");
  const tampered = ref.slice(0, -2) + (ref.endsWith("AA") ? "BB" : "AA");
  assert.equal(await readRef(SECRET_ENV, "inst1", tampered, NOW()), null, "подмена языка или адреса ломает подпись");
  assert.equal(await readRef(SECRET_ENV, "inst1", "не base64!", NOW()), null);
});

test("ссылка: даже зашифрованный чужой адрес отклоняется", async () => {
  assert.equal(await readRef(SECRET_ENV, "inst1", await sealRef("https://evil.example/c/x", "en"), NOW()), null);
  assert.equal(await readRef(SECRET_ENV, "inst1", await sealRef("https://sub.wyzie.io.evil.example/c/x", "en"), NOW()), null);
});

test("выдача: до трёх на язык, без ИИ и машинных, обычные раньше SDH, лучшая оценка выше", () => {
  const rows = [
    row({ url: "https://sub.wyzie.io/c/1", rank: { score: 10 } }),
    row({ url: "https://sub.wyzie.io/c/2", rank: { score: 90 } }),
    row({ url: "https://sub.wyzie.io/c/3", isHearingImpaired: true, rank: { score: 99 } }),
    row({ url: "https://sub.wyzie.io/c/4", ai: true }),
    row({ url: "https://sub.wyzie.io/c/5", machine: true }),
    row({ url: "https://sub.wyzie.io/c/6", format: "sub" }),
    row({ url: "https://sub.wyzie.io/c/7", language: "ru" }),
    row({ url: "https://sub.wyzie.io/c/8", language: "pt-BR" }),
    row({ url: "https://evil.example/c/9" }),
  ];
  const items = rankOffers(rows, ["en", "ru"]);
  assert.deepEqual(items.map((i) => i.url.slice(-1)), ["2", "1", "3", "7"]);
  assert.equal(items[0].lang, "en");
  assert.equal(items[3].lang, "ru");
  assert.equal(rankOffers(rows, ["pt"]).length, 1, "pt-BR входит в pt");
});

test("кодировка: UTF-8 как есть, иначе windows-1251 для русского и 1252 для остальных", () => {
  assert.equal(decodeSubtitleBytes(new TextEncoder().encode("Привет"), "ru"), "Привет");
  assert.equal(decodeSubtitleBytes(Uint8Array.from([0xef, 0xbb, 0xbf, 0x48, 0x69]), "en"), "Hi");
  assert.equal(decodeSubtitleBytes(Uint8Array.from([0xcf, 0xf0, 0xe8, 0xe2, 0xe5, 0xf2]), "ru"), "Привет");
  assert.equal(decodeSubtitleBytes(Uint8Array.from([0x63, 0x61, 0x66, 0xe9]), "fr"), "café");
});

// --- маршруты -----------------------------------------------------------------------------------------------------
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

const principal = { kind: "app", id: "inst1", tier: "app" };
const NOW = () => Date.UTC(2026, 11, 5);

async function call(path, { method = "GET", body, env = {}, fetch: doFetch, plan = "pro" } = {}) {
  const res = await handleSubs(
    new Request(`https://api.test${path}`, { method, body: body ? JSON.stringify(body) : undefined }),
    { SUBS_MODE: "on", WYZIE_KEY: "KEY-123", ...SECRET_ENV, DB: fakeD1(plan), ...env }, { waitUntil() {} }, principal, { fetch: doFetch, now: NOW },
  );
  return { res, body: await res.json() };
}

const jsonResponse = (data, status = 200) => new Response(JSON.stringify(data), { status });

test("sources: ключ уходит только в запрос к Wyzie и не попадает в ответ; прав и тарифа не нужно, без ключа 503", async () => {
  const seen = [];
  const doFetch = async (url) => (seen.push(String(url)), jsonResponse([row(), row({ url: "https://sub.wyzie.io/c/2", language: "ru" })]));
  const ok = await call("/v1/subs/sources?imdb=tt0903747&season=1&episode=1&languages=en,ru", { fetch: doFetch });
  assert.equal(ok.res.status, 200);
  assert.equal(ok.body.items.length, 2);
  assert.ok(!JSON.stringify(ok.body).includes("KEY-123"));
  assert.ok(!JSON.stringify(ok.body).includes("SECRETTOKEN") && !JSON.stringify(ok.body).includes("wyzie.io"), "адрес и токен Wyzie клиенту не отдаются");
  assert.deepEqual(Object.keys(ok.body.items[0]).sort(), ["hi", "lang", "n", "ref", "release", "src"]);
  const asked = new URL(seen[0]);
  assert.equal(asked.pathname, "/search");
  assert.equal(asked.searchParams.get("key"), "KEY-123");
  assert.equal(asked.searchParams.get("id"), "tt0903747");
  assert.equal(asked.searchParams.get("machine"), "exclude");

  assert.equal((await call("/v1/subs/sources?tmdb=1", { fetch: doFetch, plan: null })).res.status, 200, "подписка не нужна: файлы отдаются всем установкам");
  assert.equal((await call("/v1/subs/sources?tmdb=1", { fetch: doFetch, env: { WYZIE_KEY: undefined } })).res.status, 503);
  assert.equal((await call("/v1/subs/sources?tmdb=1", { fetch: doFetch, env: { SUBS_MODE: "off" } })).res.status, 503);
  assert.equal((await call("/v1/subs/sources", { fetch: doFetch })).res.status, 400);
});

test("sources: ошибки Wyzie (баланс, лимит) наружу не выходят, пусто — пустой список", async () => {
  const broke = await call("/v1/subs/sources?tmdb=1", { fetch: async () => jsonResponse({ code: "PAYMENT_REQUIRED", topup: "https://sub.wyzie.io/topup" }, 402) });
  assert.deepEqual([broke.res.status, broke.body], [503, { error: "source_unavailable" }]);
  const none = await call("/v1/subs/sources?tmdb=1", { fetch: async () => jsonResponse({ code: "NOT_FOUND" }, 404) });
  assert.deepEqual(none.body, { items: [] });
  const down = await call("/v1/subs/sources?tmdb=1", { fetch: async () => { throw new Error("net"); } });
  assert.equal(down.res.status, 502);
});

test("status сообщает, подключены ли источники, и не говорит о тарифах", async () => {
  assert.deepEqual((await call("/v1/subs/status")).body, { enabled: true, sources: true });
  assert.deepEqual((await call("/v1/subs/status", { plan: null })).body, { enabled: true, sources: true });
  assert.equal((await call("/v1/subs/status", { env: { WYZIE_KEY: undefined } })).body.sources, false);
  assert.deepEqual((await call("/v1/subs/status", { env: { SUBS_MODE: "off" } })).body, { enabled: false });
});

test("translate по source_ref: без прав файл не скачивается, чужая ссылка 400, нет ключа 503", async () => {
  let downloads = 0;
  const doFetch = async () => (downloads++, new Response("1\n00:00:01,000 --> 00:00:02,000\nHello\n\n"));
  const ref = await sealRef(WYZIE_URL, "en");
  const noRights = await call("/v1/subs/translate", { method: "POST", body: { source_ref: ref, target: "en" }, fetch: doFetch, plan: null });
  assert.equal(noRights.res.status, 402);
  assert.equal(downloads, 0, "платная загрузка не начата без прав");

  const bad = await call("/v1/subs/translate", { method: "POST", body: { source_ref: await sealRef("https://evil.example/c/x", "en"), target: "ru" }, fetch: doFetch });
  assert.equal(bad.res.status, 400);
  assert.equal(downloads, 0);

  const noKey = await call("/v1/subs/translate", { method: "POST", body: { source_ref: ref, target: "ru" }, fetch: doFetch, env: { WYZIE_KEY: undefined } });
  assert.equal(noKey.res.status, 503);

  // Язык файла (из ссылки) совпал с целевым: перевод не нужен, квота не тронута.
  const same = await call("/v1/subs/translate", { method: "POST", body: { source_ref: ref, target: "en" }, fetch: doFetch });
  assert.deepEqual(same.body, { same_language: true, src: "en" });
  assert.equal(downloads, 1);
});

test("translate по source_ref: скачанный файл кэшируется в R2 и повторно не качается", async () => {
  const files = new Map();
  const BOOKS = { get: async (k) => (files.has(k) ? { text: async () => files.get(k) } : null), put: async (k, v) => void files.set(k, v) };
  let downloads = 0;
  const doFetch = async () => (downloads++, new Response("1\n00:00:01,000 --> 00:00:02,000\nHello\n\n"));
  const ref = await sealRef(WYZIE_URL, "en");
  for (let n = 0; n < 2; n++) {
    const r = await call("/v1/subs/translate", { method: "POST", body: { source_ref: ref, target: "en" }, fetch: doFetch, env: { BOOKS } });
    assert.equal(r.res.status, 200);
  }
  assert.equal(downloads, 1);
  assert.equal([...files.keys()][0].startsWith("subs/src/"), true);
});
