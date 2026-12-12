// Games (cloud catalogue built by scripts/build_games_server.py). Read-only.
//
//   GET /v1/find?q=&kind=game&limit=           FTS5 over titles; games are not part of kind=all, older clients never see them
//   GET /v1/games/{id}                         one game with its detail card; id = G + 8 digits
//   GET /v1/games?ids=G00000001,G00000002      up to 40 games, rows only
//   GET /v1/games/ext?ids=steam:292030         which of our games carry these Steam / IGDB / GOG ids
//   GET /covers/games/{small|large}/{id}.avif  covers copied to R2 (f bit 1)
//
// Rows (D1 table `games`): id, ru, en, orig, y, st, dev, pl (platform short names, comma separated), img (cover address at the
// source), f (bit 1 cover in R2, bit 2 restricted licence), cv, d (JSON card: desc{t,l}, descEn, gen[], pl[], dev, ser, date,
// modes[], rate{v,n}, critic, ext{}, cover{src,lic}).

export const GAME_COVER_PATH = /^\/covers\/games\/(small|large)\/(G\d{8})\.avif$/;
export const GAME_ID_PATH = /^\/v1\/games\/(G\d{8})$/;
const ID = /^G\d{8}$/;
const EXT_KEY = /^(steam|igdb|gog):\d{1,16}$/;
// bm25 is negative and smaller is better. Popularity here is 0..134 and has to outweigh the short-title advantage of the
// hundreds of lesser games sharing a word; an exact title still wins. The same number picks the candidates in SQL.
const POPULARITY_DIVISOR = 4;
const ROW = "g.id, g.ru, g.en, g.orig, g.y, g.st, g.dev, g.pl, g.img, g.f, g.cv, json_extract(g.d, '$.ext') AS ext";

export function gameItem(r) {
  const o = { kind: "game", id: r.id, ru: r.ru, en: r.en, orig: r.orig, y: r.y, st: r.st, dev: r.dev, img: r.img, f: r.f, cv: r.cv };
  if (r.pl) o.pl = String(r.pl).split(",");
  if (r.ext) {
    try { o.ext = typeof r.ext === "string" ? JSON.parse(r.ext) : r.ext; } catch { /* no ids */ }
  }
  for (const k of Object.keys(o)) if (o[k] === null || o[k] === undefined || o[k] === "") delete o[k];
  return o;
}

function parseCard(text) {
  try { return JSON.parse(text ?? "{}") ?? {}; } catch { return {}; }
}

async function ftsRows(env, match, candidates) {
  // Popularity takes part in picking the candidates, not only in ordering them: a famous game has a long title and many
  // other names, so by bm25 alone it loses to hundreds of short ones ("witcher" would miss The Witcher 3).
  // The inner query keeps the sort light: full rows (with the card) are read for the picked candidates only.
  const sql = `SELECT ${ROW}, g.pop, g.alt, g.d, c.b FROM (` +
    "SELECT games_fts.rowid AS n, bm25(games_fts, 6, 6, 4, 2, 1) AS b FROM games_fts JOIN games p ON p.n = games_fts.rowid " +
    `WHERE games_fts MATCH ?1 ORDER BY b - p.pop / ${POPULARITY_DIVISOR}.0 LIMIT ?2) c JOIN games g ON g.n = c.n`;
  const { results } = await env.DB.prepare(sql).bind(match, candidates).all();
  return results;
}

function adjusted(h, r, q) {
  const exact = [r.ru, r.en, r.orig].some((t) => t && h.norm(t) === q);
  return r.b - (r.pop ?? 0) / POPULARITY_DIVISOR - (exact ? 20 : 0);
}

/** `GET /v1/find?kind=game`: the same answer shape as the other databases, every item with `detail`. */
export async function findGames(h, env, ctx, request, url) {
  const q = h.norm(url.searchParams.get("q") ?? "");
  const kind = "game";
  if (q.length < 2) return h.json({ q, kind, items: [] }, 200, h.SEARCH_TTL);
  const limit = Math.min(Math.max(parseInt(url.searchParams.get("limit") ?? "20", 10) || 20, 1), h.MAX_LIMIT);
  const tokens = q.split(" ").filter((t) => t.length <= 40).slice(0, h.MAX_TOKENS);
  if (!tokens.length) return h.json({ q, kind, items: [] }, 200, h.SEARCH_TTL);

  const key = new Request(`https://cache.invalid/v1/find?v=3&q=${encodeURIComponent(tokens.join(" "))}&kind=game&limit=${limit}`);
  return h.cached(ctx, key, async () => {
    if (await h.throttled(env, request)) return h.json({ error: "rate_limited" }, 429, 0);
    // Half a million games: popularity has to see more candidates than for the smaller databases.
    const candidates = Math.min(limit * 8, 300);
    const rows = await ftsRows(env, h.matchExpr(tokens), candidates);
    if (rows.length < Math.min(limit, 5) && tokens.length > 1) {
      const seen = new Set(rows.map((r) => r.id));
      for (const r of await ftsRows(env, h.matchExpr(tokens, " OR "), candidates)) if (!seen.has(r.id)) rows.push(r);
    }
    rows.sort((a, b) => adjusted(h, a, q) - adjusted(h, b, q));
    const items = rows.slice(0, limit).map((r) => ({ ...gameItem(r), alt: r.alt || undefined, detail: parseCard(r.d) }));
    return h.json({ q, kind, counts: items.length ? { game: items.length } : {}, items }, 200, h.SEARCH_TTL);
  });
}

export async function gameById(h, env, ctx, request, id) {
  const key = new Request(`https://cache.invalid/v1/games/${id}`);
  return h.cached(ctx, key, async () => {
    if (await h.throttled(env, request)) return h.json({ error: "rate_limited" }, 429, 0);
    const row = await env.DB.prepare(`SELECT ${ROW}, g.alt, g.d FROM games g WHERE g.id = ?1`).bind(id).first();
    if (!row) return h.json({ error: "not_found" }, 404, 300);
    return h.json({ ...gameItem(row), alt: row.alt || undefined, detail: parseCard(row.d) }, 200, h.BOOK_TTL);
  });
}

export async function gameBatch(h, env, request, url) {
  const ids = [...new Set((url.searchParams.get("ids") ?? "").split(",").map((s) => s.trim()).filter((s) => ID.test(s)))].slice(0, h.MAX_IDS);
  if (!ids.length) return h.json({ items: [] }, 200, 60);
  if (await h.throttled(env, request)) return h.json({ error: "rate_limited" }, 429, 0);
  const marks = ids.map((_, i) => `?${i + 1}`).join(",");
  const { results } = await env.DB.prepare(`SELECT ${ROW} FROM games g WHERE g.id IN (${marks})`).bind(...ids).all();
  return h.json({ items: results.map(gameItem) }, 200, h.BOOK_TTL);
}

export async function gameByExt(h, env, request, url) {
  const ids = [...new Set((url.searchParams.get("ids") ?? "").split(",").map((s) => s.trim()).filter((s) => EXT_KEY.test(s)))].slice(0, h.MAX_IDS);
  if (!ids.length) return h.json({ items: [] }, 200, 60);
  if (await h.throttled(env, request)) return h.json({ error: "rate_limited" }, 429, 0);
  const marks = ids.map((_, i) => `?${i + 1}`).join(",");
  const { results } = await env.DB.prepare(`SELECT e.k AS via, ${ROW} FROM games_ext e JOIN games g ON g.n = e.n WHERE e.k IN (${marks}) LIMIT 200`)
    .bind(...ids).all();
  return h.json({ items: results.map((r) => ({ via: r.via, ...gameItem(r) })) }, 200, h.BOOK_TTL);
}
