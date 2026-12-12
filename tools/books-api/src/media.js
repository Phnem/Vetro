// Anime, films and series (cloud catalogue built by media-dictionary/cloud/build_media_server.py). Read-only.
//
//   GET /v1/media/search?q=&type=&limit=       FTS5 over titles in every language; type = anime | movie | tv (optional)
//   GET /v1/media/{id}                         one title with its detail card; id = A|M|S + 8 digits
//   GET /v1/media?ids=A00000001,M00000002      up to 40 titles, rows only
//   GET /covers/media/{small|large}/{id}.avif  covers (R2), URL carries ?v=<cv> for cache busting
//
// Rows (D1 table `media`): id, t (anime|movie|tv_series), ru, en, ro (romaji), orig, y, st (subtype), f (bit 1 cover, bit 2 restricted
// licence), cv (cover revision), d (JSON card: desc{t,l}, gen[], fr{t,i,n}, ol, seas, eps, dur, st, ext{}, cover{src,lic,w,h},
// nat, rate{v,n}, stu[], prod[], dirs[], cast[], net, attr, rel[]). /v1/find returns the card of every item as `detail`.
// The helpers (json, cached, ...) come from worker.js through `h`, so this file does not import it back.

export const MEDIA_COVER_PATH = /^\/covers\/media\/(small|large)\/([A-Z]\d{8})\.avif$/;
export const MEDIA_ID_PATH = /^\/v1\/media\/([A-Z]\d{8})$/;
const ID = /^[A-Z]\d{8}$/;
const TYPES = { anime: "anime", movie: "movie", tv: "tv_series", tv_series: "tv_series", series: "tv_series" };
// bm25 is negative and smaller is better; popularity pulls well-known titles up (tuned on the real catalogue: "naruto", "breaking bad", "dune").
const POPULARITY_WEIGHT = 1.5;
// `ext` = ids of the title in other databases (mal, anilist, tmdb, ...), cut out of the card so a client can open the title in its own source.
const ROW = "m.id, m.t, m.ru, m.en, m.ro, m.orig, m.y, m.st, m.f, m.cv, json_extract(m.d, '$.ext') AS ext";

/** Which database a result came from. `kind` is what clients group and filter by; `t` is the raw type in the media table. */
export const KIND_OF_TYPE = { anime: "anime", movie: "movie", tv_series: "tv" };

export function mediaItem(r) {
  const o = { kind: KIND_OF_TYPE[r.t], id: r.id, t: r.t, ru: r.ru, en: r.en, ro: r.ro, orig: r.orig, y: r.y, st: r.st, f: r.f, cv: r.cv };
  if (r.ext) {
    try { o.ext = typeof r.ext === "string" ? JSON.parse(r.ext) : r.ext; } catch { /* no ids */ }
  }
  for (const k of Object.keys(o)) if (o[k] === null || o[k] === undefined || o[k] === "") delete o[k];
  return o;
}

/** The stored JSON card; an empty one when it is missing or broken. */
function parseCard(text) {
  try { return JSON.parse(text ?? "{}") ?? {}; } catch { return {}; }
}

/** `alt` and `detail` of the given rows (the same fields the single-title routes return), read with one query. */
async function cardsById(env, table, ids) {
  if (!ids.length) return new Map();
  const marks = ids.map((_, i) => `?${i + 1}`).join(",");
  const { results } = await env.DB.prepare(`SELECT id, alt, d FROM ${table} WHERE id IN (${marks})`).bind(...ids).all();
  return new Map(results.map((r) => [r.id, { alt: r.alt || undefined, detail: parseCard(r.d) }]));
}

/** Search results carry everything the catalogue knows, so a client needs no second request per title. */
async function withCards(env, items) {
  const [media, books] = await Promise.all([
    cardsById(env, "media", items.filter((i) => i.kind !== "book").map((i) => i.id)),
    cardsById(env, "works", items.filter((i) => i.kind === "book").map((i) => Number(i.id))),
  ]);
  return items.map((i) => ({ ...i, ...(i.kind === "book" ? books.get(Number(i.id)) : media.get(i.id)) }));
}

/** Smaller is better: bm25, minus a boost for well-known titles, minus a big one when a title is exactly what was typed. */
function adjusted(h, r, q) {
  const exact = [r.ru, r.en, r.ro, r.orig].some((t) => t && h.norm(t) === q);
  return r.b - POPULARITY_WEIGHT * Math.log1p(r.pop ?? 0) - (exact ? 20 : 0);
}

async function ftsRows(env, match, type, candidates) {
  const where = type ? "AND m.t = ?3" : "";
  const sql = `SELECT ${ROW}, m.pop, bm25(media_fts, 6, 6, 5, 4, 2, 1) AS b FROM media_fts JOIN media m ON m.n = media_fts.rowid ` +
    `WHERE media_fts MATCH ?1 ${where} ORDER BY b LIMIT ?2`;
  const stmt = env.DB.prepare(sql);
  const { results } = await (type ? stmt.bind(match, candidates, type) : stmt.bind(match, candidates)).all();
  return results;
}

export async function mediaSearch(h, env, ctx, request, url) {
  const q = h.norm(url.searchParams.get("q") ?? "");
  if (q.length < 2) return h.json({ q, items: [] }, 200, h.SEARCH_TTL);
  const rawType = url.searchParams.get("type");
  const type = rawType ? TYPES[rawType.toLowerCase()] : null;
  if (rawType && !type) return h.json({ error: "bad_type", allowed: ["anime", "movie", "tv"] }, 400, 60);
  const limit = Math.min(Math.max(parseInt(url.searchParams.get("limit") ?? "20", 10) || 20, 1), h.MAX_LIMIT);
  const tokens = q.split(" ").filter((t) => t.length <= 40).slice(0, h.MAX_TOKENS);
  if (!tokens.length) return h.json({ q, items: [] }, 200, h.SEARCH_TTL);

  const key = new Request(`https://cache.invalid/v1/media/search?q=${encodeURIComponent(tokens.join(" "))}&type=${type ?? ""}&limit=${limit}`);
  return h.cached(ctx, key, async () => {
    if (await h.throttled(env, request)) return h.json({ error: "rate_limited" }, 429, 0);
    const candidates = Math.min(limit * 4, 200); // more than asked for: popularity re-orders them below
    let rows = await ftsRows(env, h.matchExpr(tokens), type, candidates);
    if (rows.length < Math.min(limit, 5) && tokens.length > 1) {
      const seen = new Set(rows.map((r) => r.id));
      for (const r of await ftsRows(env, h.matchExpr(tokens, " OR "), type, candidates)) if (!seen.has(r.id)) rows.push(r);
    }
    rows.sort((a, b) => adjusted(h, a, q) - adjusted(h, b, q));
    return h.json({ q, items: rows.slice(0, limit).map(mediaItem) }, 200, h.SEARCH_TTL);
  });
}

const KINDS = ["all", "anime", "movie", "tv", "book"];
const ALL_ORDER = ["anime", "tv", "movie", "book"];

/**
 * One search across the three databases, or across one of them. Every item carries `kind` (anime | movie | tv | book).
 *   kind=all (default) ranks inside each database and interleaves them, so the best of each shows up first; `counts` tells how many came from each
 *   kind=anime|movie|tv|book searches only that database (the app's search directions use this)
 */
export async function find(h, env, ctx, request, url) {
  const q = h.norm(url.searchParams.get("q") ?? "");
  const kind = (url.searchParams.get("kind") ?? "all").toLowerCase();
  // kind=game отвечает src/games.js (worker.js выбирает его до этой функции).
  if (!KINDS.includes(kind)) return h.json({ error: "bad_kind", allowed: [...KINDS, "game"] }, 400, 60);
  if (q.length < 2) return h.json({ q, kind, items: [] }, 200, h.SEARCH_TTL);
  const limit = Math.min(Math.max(parseInt(url.searchParams.get("limit") ?? "20", 10) || 20, 1), h.MAX_LIMIT);
  const tokens = q.split(" ").filter((t) => t.length <= 40).slice(0, h.MAX_TOKENS);
  if (!tokens.length) return h.json({ q, kind, items: [] }, 200, h.SEARCH_TTL);

  // v is the shape of the answer: bump it when items change, so the edge cache does not serve the old shape.
  const key = new Request(`https://cache.invalid/v1/find?v=2&q=${encodeURIComponent(tokens.join(" "))}&kind=${kind}&limit=${limit}`);
  return h.cached(ctx, key, async () => {
    if (await h.throttled(env, request)) return h.json({ error: "rate_limited" }, 429, 0);
    const wantBooks = kind === "all" || kind === "book";
    const wantMedia = kind !== "book";
    const type = ["anime", "movie", "tv"].includes(kind) ? TYPES[kind] : null;
    const expand = async (run) => {
      const rows = await run(h.matchExpr(tokens));
      if (rows.length < Math.min(limit, 5) && tokens.length > 1) {
        const seen = new Set(rows.map((r) => r.id));
        for (const r of await run(h.matchExpr(tokens, " OR "))) if (!seen.has(r.id)) rows.push(r);
      }
      return rows;
    };
    const [books, media] = await Promise.all([
      wantBooks ? expand((m) => h.bookRows(env, m, limit)) : [],
      wantMedia ? expand((m) => ftsRows(env, m, type, Math.min(limit * (kind === "all" ? 6 : 4), 200))) : [],
    ]);
    const groups = { anime: [], movie: [], tv: [], book: books.slice(0, limit).map((r) => h.bookItem(r)) };
    media.sort((a, b) => adjusted(h, a, q) - adjusted(h, b, q));
    for (const r of media) groups[KIND_OF_TYPE[r.t]].push(mediaItem(r));
    let items;
    if (kind === "all") {
      items = [];
      for (let i = 0; items.length < limit && ALL_ORDER.some((k) => groups[k][i]); i++) {
        for (const k of ALL_ORDER) if (groups[k][i] && items.length < limit) items.push(groups[k][i]);
      }
    } else {
      items = groups[kind].slice(0, limit);
    }
    const counts = {};
    for (const it of items) counts[it.kind] = (counts[it.kind] ?? 0) + 1;
    return h.json({ q, kind, counts, items: await withCards(env, items) }, 200, h.SEARCH_TTL);
  });
}

export async function mediaById(h, env, ctx, request, id) {
  const key = new Request(`https://cache.invalid/v1/media/${id}`);
  return h.cached(ctx, key, async () => {
    if (await h.throttled(env, request)) return h.json({ error: "rate_limited" }, 429, 0);
    const row = await env.DB.prepare("SELECT id, t, ru, en, ro, orig, alt, y, st, f, cv, d FROM media WHERE id = ?1").bind(id).first();
    if (!row) return h.json({ error: "not_found" }, 404, 300);
    let detail = {};
    try { detail = JSON.parse(row.d ?? "{}"); } catch { /* keep an empty card */ }
    return h.json({ ...mediaItem(row), alt: row.alt || undefined, detail }, 200, h.BOOK_TTL);
  });
}

// Ids of a title in other databases: `anilist:16498`, `mal:5114`, `shikimori:5114`, `tmdb:13916`, `imdb:tt0877057`.
const EXT_KEY = /^(anilist|mal|shikimori|tmdb|imdb):[A-Za-z0-9]{1,16}$/;

/**
 * Which of our titles carry these ids in other databases: GET /v1/media/ext?ids=anilist:16498,tmdb:13916&kind=anime|movie|tv
 * Every returned row has `via` (the id it was found by). One id can match a film and a series (TMDB numbers films and series
 * separately), so a client that knows the kind passes it. Rows only, no cards; up to MAX_IDS ids.
 */
export async function mediaByExt(h, env, request, url) {
  const ids = [...new Set((url.searchParams.get("ids") ?? "").split(",").map((s) => s.trim()).filter((s) => EXT_KEY.test(s)))].slice(0, h.MAX_IDS);
  if (!ids.length) return h.json({ items: [] }, 200, 60);
  const rawKind = url.searchParams.get("kind");
  const type = rawKind ? TYPES[rawKind.toLowerCase()] : null;
  if (rawKind && !type) return h.json({ error: "bad_kind", allowed: ["anime", "movie", "tv"] }, 400, 60);
  if (await h.throttled(env, request)) return h.json({ error: "rate_limited" }, 429, 0);
  const marks = ids.map((_, i) => `?${i + 1}`).join(",");
  const where = type ? ` AND m.t = ?${ids.length + 1}` : "";
  const stmt = env.DB.prepare(`SELECT e.k AS via, ${ROW} FROM media_ext e JOIN media m ON m.n = e.n WHERE e.k IN (${marks})${where} LIMIT 200`);
  const { results } = await (type ? stmt.bind(...ids, type) : stmt.bind(...ids)).all();
  return h.json({ items: results.map((r) => ({ via: r.via, ...mediaItem(r) })) }, 200, h.BOOK_TTL);
}

export async function mediaBatch(h, env, request, url) {
  const ids = [...new Set((url.searchParams.get("ids") ?? "").split(",").map((s) => s.trim()).filter((s) => ID.test(s)))].slice(0, h.MAX_IDS);
  if (!ids.length) return h.json({ items: [] }, 200, 60);
  if (await h.throttled(env, request)) return h.json({ error: "rate_limited" }, 429, 0);
  const marks = ids.map((_, i) => `?${i + 1}`).join(",");
  const { results } = await env.DB.prepare(`SELECT ${ROW} FROM media m WHERE m.id IN (${marks})`).bind(...ids).all();
  return h.json({ items: results.map(mediaItem) }, 200, h.BOOK_TTL);
}
