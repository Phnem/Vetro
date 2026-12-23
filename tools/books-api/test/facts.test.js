import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import worker from "../src/worker.js";
import { issueAppToken } from "../src/access.js";
import { factMatch, factWords } from "../src/facts.js";

globalThis.caches = { default: { match: async () => undefined, put: async () => {} } };

const schema = (name) => readFileSync(new URL(`../schema/${name}`, import.meta.url), "utf8");
const SECRET = "test-secret";
const ctx = { waitUntil() {} };

function env() {
  const sqlite = new DatabaseSync(":memory:");
  sqlite.exec(schema("facts.sql"));
  sqlite.exec(schema("facts_triggers.sql"));
  sqlite.prepare("INSERT INTO sources VALUES (1, 'https://example.org/a', 'wiki')").run();
  const add = sqlite.prepare("INSERT INTO facts (n, id, cat, type, name, text, lang, part, s, conf) VALUES (?,?,?,?,?,?,?,?,?,?)");
  add.run(1, "A00000001", "plot", "canonical", "Маяк", "Смотритель живёт на старом маяке и ждёт корабль.", "ru", null, 1, 1);
  add.run(2, "A00000001", "characters", "canonical", "Аки", "Aki keeps the lighthouse alone.", "en", null, null, 0.9);
  add.run(3, "000000771", "plot", "canonical", "Писатель", "Писатель моет посуду в парижском отеле.", "ru", null, 1, 1);
  add.run(4, "M00000002", "plot", "canonical", "Harbour", "A ship never arrives at the harbour.", "en", null, 1, 1);
  const raw = {
    prepare(sql) {
      const stmt = sqlite.prepare(sql);
      return { bind: (...args) => ({ all: async () => ({ results: stmt.all(...args) }) }) };
    },
  };
  return { FACTS: raw, APP_TOKEN_SECRET: SECRET, sqlite };
}

async function get(e, path, auth = true) {
  const headers = auth ? { authorization: `Bearer ${await issueAppToken(SECRET, "install-1", 60)}` } : {};
  const res = await worker.fetch(new Request("https://api.vetrostudio.bid" + path, { headers }), e, ctx);
  return { status: res.status, headers: res.headers, body: await res.json() };
}

test("facts are never anonymous, even in open mode", async () => {
  assert.equal((await get(env(), "/v1/facts/A00000001", false)).status, 401);
  assert.equal((await get(env(), "/v1/facts/search?q=маяк", false)).status, 401);
});

test("one work: its facts in order, with the source link, paged", async () => {
  const e = env();
  const all = await get(e, "/v1/facts/A00000001");
  assert.equal(all.status, 200);
  assert.match(all.headers.get("cache-control"), /^private,/); // a shared cache must not serve this to a caller without a key
  assert.equal(all.headers.get("vary"), "authorization, x-api-key");
  assert.deepEqual(all.body.facts.map((f) => f.name), ["Маяк", "Аки"]);
  assert.equal(all.body.facts[0].url, "https://example.org/a");
  assert.equal("url" in all.body.facts[1], false);
  const page = await get(e, "/v1/facts/A00000001?limit=1");
  assert.equal(page.body.facts.length, 1);
  assert.equal(page.body.next, 1);
});

test("search finds other word forms, ё as е, and falls back to any of the words", async () => {
  const e = env();
  const ru = await get(e, "/v1/facts/search?q=" + encodeURIComponent("где смотритель живет у маяка"));
  assert.equal(ru.body.items[0].id, "A00000001");
  const any = await get(e, "/v1/facts/search?q=" + encodeURIComponent("lighthouse ship"));
  assert.deepEqual(any.body.items.map((i) => i.id).sort(), ["A00000001", "M00000002"]);
  const books = await get(e, "/v1/facts/search?kind=book&q=" + encodeURIComponent("посуда в отеле"));
  assert.deepEqual(books.body.items.map((i) => i.id), ["000000771"]);
  assert.deepEqual((await get(e, "/v1/facts/search?q=%22%20OR%20*")).body.items, []);
});

test("deleting a fact removes it from the index", async () => {
  const e = env();
  e.sqlite.exec("DELETE FROM facts WHERE n = 1");
  const res = await get(e, "/v1/facts/search?q=" + encodeURIComponent("смотритель"));
  assert.deepEqual(res.body.items, []);
});

test("words: stop words drop out unless nothing else is left", () => {
  assert.deepEqual(factWords("аниме где парень живёт на маяке"), ["аниме", "парень", "живет", "маяке"]);
  assert.deepEqual(factWords("she and he"), ["she", "and", "he"]);
  assert.equal(factMatch(["маяком", "ship"], " OR "), '"маяк"* OR "ship"*');
});
