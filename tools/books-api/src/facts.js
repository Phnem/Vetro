// Facts about titles and books (D1 binding FACTS, schema/facts.sql, loaded by scripts/upload_facts.py).
//   GET /v1/facts/{id}?limit=&offset=        every fact of one work (A/M/S + 8 digits, or a 9-digit book id)
//   GET /v1/facts/search?q=&kind=&limit=     which works have facts matching the words, best first, with those facts
// Plain full-text search, no vectors: the model on the other side asks in words and checks candidates by id.
import { norm } from "./norm.js";

export const FACTS_ID_PATH = /^\/v1\/facts\/([AMS]\d{8}|\d{9})$/;

const KINDS = { anime: "A*", movie: "M*", tv: "S*", book: "[0-9]*" };
const MAX_WORDS = 12;
const SCAN = 300; // fact hits looked at before grouping by work
const PER_WORK = 5;

// words that match half the table and say nothing about which work is meant
const STOP = new Set(("a an and are as at be by for from has have he her his i in is it its of on or she that the their there they this to was were what when where which who with about " +
  "и в во на с со у к ко о об от по за из а но или что как это этот эта эти где когда кто который которая которые он она они его ее их был была были есть про не для бы же ли").split(" "));

export function factWords(q) {
  const words = [...new Set(norm(q).split(" ").filter((w) => w.length > 1 && w.length <= 40))];
  const meaningful = words.filter((w) => !STOP.has(w));
  return (meaningful.length ? meaningful : words).slice(0, MAX_WORDS);
}

/** Long words match by prefix without their ending, so «маяком» also finds «маяк» and "lighthouses" finds "lighthouse". */
export function factMatch(words, join) {
  return words.map((w) => (w.length >= 6 ? `"${w.slice(0, -2)}"*` : `"${w}"*`)).join(join);
}

const clamp = (value, fallback, max) => {
  const n = parseInt(value ?? "", 10);
  return Number.isFinite(n) && n >= 0 ? Math.min(n, max) : fallback;
};

const fact = (r) => {
  const o = { cat: r.cat, type: r.type, name: r.name, text: r.text, lang: r.lang, part: r.part, url: r.url };
  for (const k of Object.keys(o)) if (o[k] === null || o[k] === undefined || o[k] === "") delete o[k];
  return o;
};

const COLUMNS = "f.id, f.cat, f.type, f.name, f.text, f.lang, f.part, s.url";

export async function factsById(env, id, url) {
  const limit = clamp(url.searchParams.get("limit"), 100, 500) || 100;
  const offset = clamp(url.searchParams.get("offset"), 0, 100000);
  const { results } = await env.FACTS.prepare(
    `SELECT ${COLUMNS} FROM facts f LEFT JOIN sources s ON s.s = f.s WHERE f.id = ?1 ORDER BY f.n LIMIT ?2 OFFSET ?3`,
  ).bind(id, limit + 1, offset).all();
  return { id, facts: results.slice(0, limit).map(fact), next: results.length > limit ? offset + limit : undefined };
}

export async function factsSearch(env, url) {
  const words = factWords(url.searchParams.get("q") ?? "");
  if (!words.length) return { items: [] };
  const limit = clamp(url.searchParams.get("limit"), 10, 30) || 10;
  const glob = KINDS[url.searchParams.get("kind") ?? ""];
  const run = async (match) =>
    (await env.FACTS.prepare(
      `SELECT ${COLUMNS}, bm25(facts_fts) AS r FROM facts_fts JOIN facts f ON f.n = facts_fts.rowid LEFT JOIN sources s ON s.s = f.s ` +
        `WHERE facts_fts MATCH ?1${glob ? " AND f.id GLOB ?3" : ""} ORDER BY r LIMIT ?2`,
    ).bind(...(glob ? [match, SCAN, glob] : [match, SCAN])).all()).results;

  // every word in one fact first; if that names too few works, any of the words
  let rows = await run(factMatch(words, " "));
  if (words.length > 1 && new Set(rows.map((r) => r.id)).size < limit) rows = rows.concat(await run(factMatch(words, " OR ")));

  const works = new Map();
  for (const r of rows) {
    let w = works.get(r.id);
    if (!w) works.set(r.id, (w = { id: r.id, score: 0, seen: new Set(), facts: [] }));
    if (w.seen.has(r.text) || w.facts.length >= PER_WORK) continue;
    w.seen.add(r.text);
    if (w.facts.length < 3) w.score += -r.r; // bm25 is negative, lower is better; three facts are enough to rank a work
    w.facts.push(fact(r));
  }
  const items = [...works.values()].sort((a, b) => b.score - a.score).slice(0, limit).map((w) => ({ id: w.id, facts: w.facts }));
  return { items };
}
