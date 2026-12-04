// Источники файлов субтитров для облачного перевода: Wyzie Subs (https://docs.wyzie.io) через ОДИН Pro-ключ на сервере.
//
// Условия Wyzie (письменное разрешение, тикет #16): ключ только в секрете Worker (`wrangler secret put WYZIE_KEY`), никогда в приложении,
// коде и ответах; кэш только для нашего плеера; Worker не открытый эндпоинт — доступ по токену установки с подпиской, лимит частоты.
//
//   GET /v1/subs/sources?imdb=tt…|tmdb=…&season=&episode=&languages=en,ru   → {items:[{ref,lang,release,hi,src,n}]}
//   ref — непрозрачная ссылка на файл; в /v1/subs/translate её передают как `source_ref` вместо `srt`, файл скачивает Worker.
//
// VETRO-TAIL[subtitle-sources]: Jimaku (ja), SubSource — ещё одна функция `search…`/`fetch…` рядом и ветка в `searchSources`.

const WYZIE = "https://sub.wyzie.io";
const DOWNLOAD_PREFIX = `${WYZIE}/c/`;
const DEFAULT_SOURCES = "charlie,oscar,foxtrot,juliet,romeo,zulu";
const PER_LANGUAGE = 3;
const MAX_FILE_BYTES = 1_500_000;
const SOURCE_CACHE_PREFIX = "subs/src/";
const SINGLE_BYTE = { ru: "windows-1251", uk: "windows-1251", be: "windows-1251", bg: "windows-1251", mk: "windows-1251" };

const REF_TTL_MS = 12 * 3_600_000;

/** Секрет шифрования ссылок: отдельный SUBS_REF_SECRET, иначе тот же секрет, которым подписываются токены установки. */
const refSecret = (env) => env.SUBS_REF_SECRET || env.APP_TOKEN_SECRET || null;

export const sourcesConfigured = (env) => Boolean(env.WYZIE_KEY && refSecret(env));

const toB64url = (bytes) => btoa(String.fromCharCode(...bytes)).replaceAll("+", "-").replaceAll("/", "_").replaceAll("=", "");
const fromB64url = (text) => Uint8Array.from(atob(text.replaceAll("-", "+").replaceAll("_", "/")), (c) => c.charCodeAt(0));

async function refKey(env) {
  const raw = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(`vetro-subs-ref:${refSecret(env)}`));
  return crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["encrypt", "decrypt"]);
}

/**
 * Ссылка на файл для приложения: адрес скачивания Wyzie (с их токеном) и язык лежат внутри, зашифрованные секретом Worker (AES-GCM).
 * Приложение не видит ни адреса, ни токена, не может подменить язык и не может отдать ссылку другой установке; живёт 12 часов.
 */
export async function makeRef(env, installId, url, lang, now) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const body = new TextEncoder().encode(JSON.stringify({ u: url, l: lang, i: installId, e: now + REF_TTL_MS }));
  const sealed = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, await refKey(env), body));
  return toB64url(Uint8Array.from([...iv, ...sealed]));
}

export async function readRef(env, installId, ref, now) {
  try {
    const bytes = fromB64url(ref);
    const plain = await crypto.subtle.decrypt({ name: "AES-GCM", iv: bytes.slice(0, 12) }, await refKey(env), bytes.slice(12));
    const { u, l, i, e } = JSON.parse(new TextDecoder().decode(plain));
    if (i !== installId || !(e > now)) return null;
    // Только ссылки скачивания Wyzie: сервер не ходит по чужим адресам.
    if (typeof u !== "string" || !u.startsWith(DOWNLOAD_PREFIX) || /[\r\n]/.test(u)) return null;
    return { url: u, lang: typeof l === "string" ? l : null };
  } catch {
    return null;
  }
}

const baseLanguage = (tag) => String(tag ?? "").toLowerCase().split(/[-_]/)[0];
const TEXT_FORMATS = new Set(["srt", "vtt", "ass", "ssa"]);

/** До трёх файлов на язык: сначала без пометок для слабослышащих, по оценке качества Wyzie, по числу скачиваний. Машинные и ИИ-строки отсеиваются. */
export function rankOffers(rows, languages) {
  const order = languages.map(baseLanguage);
  const usable = rows.filter((r) => r && typeof r.url === "string" && r.url.startsWith(DOWNLOAD_PREFIX) && !r.ai && !r.machine && TEXT_FORMATS.has(String(r.format ?? "srt").toLowerCase()));
  const seen = new Set();
  const out = [];
  for (const lang of order) {
    const list = usable
      .filter((r) => baseLanguage(r.language) === lang && !seen.has(r.url))
      .sort((a, b) => Number(Boolean(a.isHearingImpaired)) - Number(Boolean(b.isHearingImpaired))
        || (b.rank?.score ?? 0) - (a.rank?.score ?? 0)
        || (b.downloadCount ?? 0) - (a.downloadCount ?? 0))
      .slice(0, PER_LANGUAGE);
    for (const r of list) {
      seen.add(r.url);
      out.push({ url: r.url, lang, release: r.release ?? null, hi: Boolean(r.isHearingImpaired), src: r.source ?? null, n: r.downloadCount ?? null });
    }
  }
  return out;
}

/** Разбор запроса приложения. Возвращает {id, season, episode, languages} или null. */
export function parseSourceQuery(params) {
  const imdb = params.get("imdb");
  const tmdb = params.get("tmdb");
  const id = imdb && /^tt\d{5,10}$/.test(imdb) ? imdb : tmdb && /^\d{1,9}$/.test(tmdb) ? tmdb : null;
  if (!id) return null;
  const num = (name) => {
    const raw = params.get(name);
    return raw !== null && /^\d{1,4}$/.test(raw) ? Number(raw) : null;
  };
  const season = num("season");
  const episode = num("episode");
  if ((season === null) !== (episode === null)) return null;
  const languages = (params.get("languages") ?? "en").split(",").map((s) => s.trim().toLowerCase()).filter((s) => /^[a-z]{2,3}$/.test(s)).slice(0, 4);
  if (!languages.length) return null;
  return { id, season, episode, languages };
}

/** Поиск по Wyzie. {ok:true, items} или {ok:false, status, error}. Сбой Wyzie (баланс, лимит) наружу не уходит: приложению это «источник недоступен». */
export async function searchSources(env, query, who, deps = {}) {
  if (!sourcesConfigured(env)) return { ok: false, status: 503, error: "sources_disabled" };
  const doFetch = deps.fetch ?? fetch;
  const url = new URL(`${WYZIE}/search`);
  url.searchParams.set("id", query.id);
  if (query.season !== null) {
    url.searchParams.set("season", String(query.season));
    url.searchParams.set("episode", String(query.episode));
  }
  url.searchParams.set("language", query.languages.join(","));
  url.searchParams.set("format", "srt,vtt,ass");
  url.searchParams.set("source", env.WYZIE_SOURCES || DEFAULT_SOURCES);
  url.searchParams.set("machine", "exclude");
  url.searchParams.set("key", env.WYZIE_KEY);
  let res;
  try {
    res = await doFetch(url, { signal: AbortSignal.timeout(20_000) });
  } catch {
    return { ok: false, status: 502, error: "source_unreachable" };
  }
  if (res.status === 404) return { ok: true, items: [] };
  if (!res.ok) return { ok: false, status: 503, error: "source_unavailable" };
  let rows;
  try {
    rows = await res.json();
  } catch {
    return { ok: false, status: 502, error: "source_unreachable" };
  }
  const offers = rankOffers(Array.isArray(rows) ? rows : [], query.languages);
  // Наружу — только зашифрованная ссылка, без адреса Wyzie и его токена.
  const items = await Promise.all(offers.map(async ({ url: u, ...rest }) => ({ ref: await makeRef(env, who.id, u, rest.lang, who.now), ...rest })));
  return { ok: true, items };
}

const stripBom = (text) => (text.charCodeAt(0) === 0xfeff ? text.slice(1) : text);

/** Строго UTF-8, иначе однобайтная кодировка по языку файла. */
export function decodeSubtitleBytes(bytes, lang) {
  try {
    return stripBom(new TextDecoder("utf-8", { fatal: true }).decode(bytes));
  } catch {
    return stripBom(new TextDecoder(SINGLE_BYTE[baseLanguage(lang)] ?? "windows-1252").decode(bytes));
  }
}

async function sha256(text) {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

/** Скачать файл по ref (с кэшем в R2 для нашего плеера). {ok:true, text, lang} или {ok:false, status, error}. */
export async function fetchSourceText(env, ref, who, deps = {}) {
  if (!sourcesConfigured(env)) return { ok: false, status: 503, error: "sources_disabled" };
  const parsed = await readRef(env, who.id, ref, who.now);
  if (!parsed) return { ok: false, status: 400, error: "bad_ref" };
  const cacheKey = `${SOURCE_CACHE_PREFIX}${await sha256(parsed.url)}`;
  const cached = env.BOOKS ? await env.BOOKS.get(cacheKey) : null;
  if (cached) return { ok: true, text: await cached.text(), lang: parsed.lang };

  const doFetch = deps.fetch ?? fetch;
  let res;
  try {
    res = await doFetch(parsed.url, { signal: AbortSignal.timeout(20_000) });
  } catch {
    return { ok: false, status: 502, error: "source_unreachable" };
  }
  if (!res.ok) return { ok: false, status: 503, error: "source_unavailable" };
  const bytes = new Uint8Array(await res.arrayBuffer());
  if (!bytes.length) return { ok: false, status: 502, error: "source_unreachable" };
  if (bytes.length > MAX_FILE_BYTES) return { ok: false, status: 413, error: "too_large" };
  const text = decodeSubtitleBytes(bytes, parsed.lang);
  if (env.BOOKS) await env.BOOKS.put(cacheKey, text);
  return { ok: true, text, lang: parsed.lang };
}
