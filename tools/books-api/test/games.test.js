import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import worker from "../src/worker.js";
import { routeOf } from "../src/access.js";

globalThis.caches = { default: { match: async () => undefined, put: async () => {} } };

function fakeD1(sqlite) {
  return {
    prepare(sql) {
      const stmt = sqlite.prepare(sql);
      const make = (args) => ({
        all: async () => ({ results: stmt.all(...args) }),
        first: async () => stmt.get(...args) ?? null,
      });
      return { ...make([]), bind: (...args) => make(args) };
    },
  };
}

// The same shape scripts/build_games_server.py writes.
const SCHEMA = `
CREATE TABLE games (n INTEGER PRIMARY KEY, id TEXT NOT NULL UNIQUE, ru TEXT, en TEXT, orig TEXT, alt TEXT, x TEXT, y INTEGER, st TEXT,
  dev TEXT, pl TEXT, pop REAL, img TEXT, f INTEGER NOT NULL DEFAULT 0, cv INTEGER NOT NULL DEFAULT 0, d TEXT);
CREATE VIRTUAL TABLE games_fts USING fts5(ru, en, orig, alt, x, tokenize='unicode61 remove_diacritics 2', prefix='2 3');
CREATE TABLE games_ext (k TEXT NOT NULL, n INTEGER NOT NULL, PRIMARY KEY (k, n)) WITHOUT ROWID;`;

function env() {
  const sqlite = new DatabaseSync(":memory:");
  sqlite.exec(SCHEMA);
  const rows = [
    // n, id, ru, en, orig, alt, x, y, st, dev, pl, pop, img, f, cv, d
    [1, "G00000001", "Ведьмак 3", "The Witcher 3", null, "W3WH", "vedmak", 2015, "released", "CD Projekt RED", "PC,PS4", 134,
      "https://images.example/w3.jpg", 2, 0, '{"gen":["RPG"],"desc":{"t":"Геральт","l":"ru"},"ext":{"steam":292030}}'],
    [2, "G00000002", null, "Witcher Trivia", null, null, "", 2019, null, null, null, 0, null, 0, 0, null],
  ];
  const ins = sqlite.prepare(`INSERT INTO games VALUES (${"?,".repeat(15)}?)`);
  const fts = sqlite.prepare("INSERT INTO games_fts(rowid, ru, en, orig, alt, x) VALUES (?,?,?,?,?,?)");
  for (const r of rows) {
    ins.run(...r);
    fts.run(r[0], r[2], r[3], r[4], r[5], r[6]);
  }
  sqlite.prepare("INSERT INTO games_ext VALUES (?, ?)").run("steam:292030", 1);
  return { DB: fakeD1(sqlite) };
}

const ctx = { waitUntil() {} };
const get = (path, e = env()) => worker.fetch(new Request("https://api.vetrostudio.bid" + path), e, ctx);

test("game routes are counted like the other catalogue routes", () => {
  assert.equal(routeOf("/v1/games"), "books");
  assert.equal(routeOf("/v1/games/ext"), "books");
  assert.equal(routeOf("/v1/games/G00000001"), "books");
  assert.equal(routeOf("/covers/games/small/G00000001.avif"), "covers");
});

test("find kind=game: popular title first, with card, platforms and source cover", async () => {
  const body = await (await get("/v1/find?q=witcher&kind=game")).json();
  assert.equal(body.kind, "game");
  assert.deepEqual(body.items.map((i) => i.id), ["G00000001", "G00000002"]);
  const top = body.items[0];
  assert.equal(top.kind, "game");
  assert.deepEqual(top.pl, ["PC", "PS4"]);
  assert.equal(top.img, "https://images.example/w3.jpg");
  assert.deepEqual(top.detail.gen, ["RPG"]);
  assert.deepEqual(top.ext, { steam: 292030 });
  assert.equal(top.alt, "W3WH");
});

test("find kind=game folds Russian and matches transliteration", async () => {
  for (const q of ["%D0%B2%D0%B5%D0%B4%D1%8C%D0%BC%D0%B0%D0%BA", "vedmak"]) {
    const body = await (await get(`/v1/find?q=${q}&kind=game`)).json();
    assert.equal(body.items[0]?.id, "G00000001");
  }
});

test("one game, a batch and lookup by a store id", async () => {
  assert.equal((await (await get("/v1/games/G00000001")).json()).detail.desc.t, "Геральт");
  assert.equal((await get("/v1/games/G00000009")).status, 404);
  assert.equal((await (await get("/v1/games?ids=G00000002,G00000001,nonsense")).json()).items.length, 2);
  const ext = await (await get("/v1/games/ext?ids=steam:292030,steam:1")).json();
  assert.deepEqual(ext.items.map((i) => [i.via, i.id]), [["steam:292030", "G00000001"]]);
});
