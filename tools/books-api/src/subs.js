// Облачный перевод субтитров (скилл skills/subtitle-translate, модель Workers AI). Только для установок с подпиской.
//
//   GET  /v1/subs/status      → {enabled, entitled, plan, expires_at, used, limit}     что показать в меню приложения
//   POST /v1/subs/translate   {srt, target, src?, provider_language?, from_ms?, vetro_id?, title?, titleRu?, year?, type?, season?, episode?, synopsis?}
//                             → application/x-ndjson, по строке на событие:
//                               {"t":"meta","src","target","cues","batches","skill"}
//                               {"t":"batch","cues":[{"i","a","b","x"}]}          готовая порция: время в мс, текст уже оформлен
//                               {"t":"done","src","target","skill_version","model","fallback_used","failed","quality"}
//                               {"t":"same_language"} | {"t":"error","error"}
//                             Если язык файла равен целевому, вместо потока приходит JSON {"same_language":true,"src"}.
//                             Вместо `srt` можно передать `source_ref` из /v1/subs/sources: файл тогда скачивает Worker.
//   GET  /v1/subs/sources?imdb=|tmdb=&season=&episode=&languages=en,ru   → {items:[{ref,lang,release,hi,src,n}]}   файлы Wyzie (src/subs-sources.js)
//   GET  /v1/subs/file?ref=…   → text/plain, файл Wyzie как есть (UTF-8), язык файла в заголовке x-sub-lang; квоту не тратит
//   POST /v1/subs/transcribe   {audio: base64 WAV/MP3 до ~90 с, job, language?, from_ms?}
//                              → {text, language, segments:[{a,b,x}]}   Whisper large-v3-turbo (Workers AI); время в мс от начала куска.
//                              Квота — одно место на `job` (тайтл+серия) за месяц, как у перевода: куски одной серии место не множат.
//
// Доступ: только токен установки (va_…). Права на перевод — строка в D1 `subs_entitlements` (её пишет платёжный Worker) или id установки
// в SUBS_FREE_INSTALLS (владелец, проверка). SUBS_MODE=on включает маршрут; по умолчанию off → 503.
// VETRO-TAIL[subs-entitlement]: откуда берутся права — entitlementOf() ниже. VETRO-TAIL[translate-models]: модель и запасная — manifest.json скилла.

import manifest from "../skills/subtitle-translate/manifest.json" with { type: "json" };
import { buildRequest, chooseSource, normalizeContext, normalizeLanguage, validateResponse } from "../skills/subtitle-translate/contract.mjs";
import { sha256Hex } from "./access.js";
import { formatCue } from "./subs-format.js";
import { prepareCues } from "./subs-parse.js";
import { fetchSourceText, parseSourceQuery, searchSources, sourcesConfigured } from "./subs-sources.js";

/** Переводов (серий) в месяц по тарифу. Серия считается один раз: повторный запрос того же файла квоту не тратит. */
export const PLAN_QUOTAS = { pro: 60, ultra: 200, admin: 1_000_000 };
/** Квота «admin» — условная бесконечность: приложение показывает её как «без лимита». */
export const UNLIMITED_FROM = 1_000_000;
const MAX_BODY_CHARS = 700_000;
const MAX_CUES = 4000;
/** Кусок звука: base64 символов (≈ 3 МБ → ~90 с моно 16 кГц 16 бит). Больше — 413. */
const MAX_AUDIO_B64 = 4_200_000;
const WHISPER_MODEL = "@cf/openai/whisper-large-v3-turbo";
/** Звук на одну серию за месяц (base64 символов): ≈ 4 ч WAV 16 кГц моно. Место в квоте одно на серию, так что без потолка job = бесконечный звук. */
export const MAX_AUDIO_PER_JOB = 650_000_000;
const CACHE_PREFIX = "subs/tr/";
const DAY_MS = 86_400_000;

const json = (body, status = 200, headers = {}) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", ...headers } });

/** Права установки: {plan, expiresAt, source} или null. */
export async function entitlementOf(env, installId, now) {
  const owner = (env.SUBS_FREE_INSTALLS ?? "").split(",").map((s) => s.trim()).filter(Boolean);
  if (owner.includes(installId)) return { plan: "ultra", expiresAt: null, source: "owner" };
  if (!env.DB) return null;
  // Админский доступ по PIN (src/admin.js) старше платной подписки; нет таблицы — как будто его нет.
  let admin = null;
  try {
    admin = await env.DB.prepare("SELECT expires_at FROM admin_installs WHERE install_id = ?1 AND expires_at > ?2").bind(installId, now).first();
  } catch {
    // таблицы нет (схема admin.sql не применена) — админского доступа нет
  }
  if (admin) return { plan: "admin", expiresAt: admin.expires_at, source: "admin" };
  const row = await env.DB.prepare("SELECT plan, expires_at FROM subs_entitlements WHERE install_id = ?1 AND (expires_at IS NULL OR expires_at > ?2)")
    .bind(installId, now).first();
  return row && row.plan !== "admin" && PLAN_QUOTAS[row.plan] ? { plan: row.plan, expiresAt: row.expires_at ?? null, source: "billing" } : null;
}

const monthOf = (now) => new Date(now).toISOString().slice(0, 7);

async function usedThisMonth(env, installId, now) {
  if (!env.DB) return 0;
  const row = await env.DB.prepare("SELECT COUNT(*) AS n FROM subs_jobs WHERE install_id = ?1 AND month = ?2").bind(installId, monthOf(now)).first();
  return row?.n ?? 0;
}

/** Занять место в месячной квоте; повторный запрос того же файла (тот же job) места не занимает. */
export async function claimJob(env, installId, plan, job, now) {
  const limit = PLAN_QUOTAS[plan] ?? 0;
  if (!env.DB) return { ok: true, used: 0, limit };
  const month = monthOf(now);
  const exists = () => env.DB.prepare("SELECT 1 AS x FROM subs_jobs WHERE install_id = ?1 AND month = ?2 AND job = ?3").bind(installId, month, job).first();
  if (await exists()) return { ok: true, used: await usedThisMonth(env, installId, now), limit };
  // Проверка лимита и запись — один оператор: параллельные запросы не пройдут сверх квоты.
  const res = await env.DB.prepare(
    "INSERT OR IGNORE INTO subs_jobs (install_id, month, job, created_at) SELECT ?1, ?2, ?3, ?4 " +
      "WHERE (SELECT COUNT(*) FROM subs_jobs WHERE install_id = ?1 AND month = ?2) < ?5",
  ).bind(installId, month, job, now, limit).run();
  const used = await usedThisMonth(env, installId, now);
  if ((res?.meta?.changes ?? 0) > 0 || (await exists())) return { ok: true, used, limit }; // exists(): тот же файл параллельно занял место
  return { ok: false, used, limit };
}

async function loadTitleTerms(env, vetroId, target) {
  if (!env.DB || typeof vetroId !== "string" || !/^[A-Z]\d{8}$/.test(vetroId)) return [];
  try {
    const { results } = await env.DB.prepare("SELECT src, target, match, hint, keep FROM subs_title_terms WHERE vetro_id = ?1 AND target = ?2").bind(vetroId, target).all();
    return results.map((r) => ({ src: r.src, target: r.target, match: JSON.parse(r.match), hint: r.hint, ...(r.keep ? { keep: JSON.parse(r.keep) } : {}) }));
  } catch {
    return []; // нет таблицы или битая строка: перевод идёт без терминов тайтла
  }
}

/** Словарь сленга целевого языка из KV (`glossary:<target>`); нет привязки или записи — undefined, и скилл берёт glossary.json. */
async function loadGlobalTerms(env, target) {
  try {
    const terms = await env.GLOSSARY?.get(`glossary:${target}`, "json");
    return Array.isArray(terms) ? terms : undefined;
  } catch {
    return undefined;
  }
}

const base = (code) => String(code).split("-")[0];

function resourcesFor(resources, src, target) {
  const style = resources.styles[target] ?? resources.styles[base(target)] ?? resources.styles.default;
  return { system: resources.system, style, fewshot: resources.fewshot[`${base(src)}-${base(target)}`] ?? [] };
}

async function resourcesOf(deps) {
  if (deps.resources) return deps.resources;
  return (await import("./subs-resources.js")).RESOURCES; // импорт .md и .jsonl работает только в сборке Worker (правило Text в wrangler.toml)
}

async function cacheKeyOf(payload) {
  return CACHE_PREFIX + (await sha256Hex(JSON.stringify({
    s: payload.src, t: payload.target, c: payload.context,
    q: payload.cues.map((c) => c.text), b: payload.before.map((c) => c.text), a: payload.after.map((c) => c.text),
    g: payload.glossary, v: manifest.version, m: manifest.model,
  })));
}

async function readCache(env, key, now) {
  try {
    const obj = await env.BOOKS?.get(key);
    const value = obj ? JSON.parse(await obj.text()) : null;
    return value && now - value.at < manifest.cache.ttlDays * DAY_MS && Array.isArray(value.x) ? value : null;
  } catch {
    return null;
  }
}

async function ask(deps, job) {
  try {
    const out = await deps.ai(job.model, job.request);
    return validateResponse(out?.choices?.[0]?.message?.content ?? out?.response, job.payload);
  } catch {
    return { src: job.payload.src, accepted: [], failed: job.payload.cues.map(({ i }) => ({ i, reason: "ai_error" })) };
  }
}

/**
 * Одна порция: кэш → основная модель → повтор с температурой 0 для не прошедших → запасная модель → оригинал.
 * Результат {accepted: Map(i → текст), failed: [i], fallback: [i], src, same, cached}.
 */
async function translateBatch(task, deps, now) {
  const { slice, before, after, target, context, titleTerms, globalTerms, resources, env } = task;
  let current = task.src;
  const accepted = new Map();
  const fallback = [];
  const make = (cues, phase) => buildRequest(
    { src: current, target, context, cues: cues.map(({ i, text }) => ({ i, text })), before, after, titleTerms, globalTerms },
    resourcesFor(resources, current, target), { phase },
  );

  const first = make(slice, "primary");
  const key = await cacheKeyOf(first.payload);
  const hit = await readCache(env, key, now);
  if (hit && hit.x.length === slice.length) {
    slice.forEach((c, n) => accepted.set(c.i, hit.x[n]));
    return { accepted, failed: [], fallback, src: hit.src ?? current, cached: true };
  }

  let pending = slice;
  for (const phase of ["primary", "retry", "fallback"]) {
    if (!pending.length) break;
    const verdict = await ask(deps, phase === "primary" ? first : make(pending, phase));
    if (verdict.src && verdict.src !== "und" && verdict.src !== "auto") current = verdict.src;
    if (current === target) return { accepted, failed: [], fallback, src: current, same: true };
    for (const a of verdict.accepted) {
      accepted.set(a.i, a.x);
      if (phase === "fallback") fallback.push(a.i);
    }
    pending = pending.filter((c) => !accepted.has(c.i));
  }
  const failed = pending.map((c) => c.i);
  if (!failed.length && !fallback.length && env.BOOKS) {
    // Только полностью проверенный перевод основной моделью: пропущенные и восстановленные из оригинала реплики в кэш не идут.
    await env.BOOKS.put(key, JSON.stringify({ x: slice.map((c) => accepted.get(c.i)), src: current, at: now }), { httpMetadata: { contentType: "application/json" } }).catch(() => {});
  }
  return { accepted, failed, fallback, src: current };
}

async function pool(items, limit, work, stopped) {
  let next = 0;
  const runner = async () => {
    while (!stopped() && next < items.length) await work(items[next++]);
  };
  await Promise.all(Array.from({ length: Math.min(limit, items.length) }, runner));
}

/** Порядок порций: сначала та, где позиция просмотра, дальше вперёд, потом начало серии. */
export function batchOrder(cues, size, fromMs) {
  const starts = [];
  for (let s = 0; s < cues.length; s += size) starts.push(s);
  const at = fromMs > 0 ? starts.findIndex((s) => cues[Math.min(cues.length, s + size) - 1].end >= fromMs) : 0;
  const k = at < 0 ? 0 : at;
  return [...starts.slice(k), ...starts.slice(0, k)].map((from) => ({ from, to: Math.min(cues.length, from + size) }));
}

/** Whisper отдаёт сегменты в секундах; наружу — миллисекунды от начала куска, пустые и дубли отсеиваются. */
export function whisperSegments(out) {
  const raw = Array.isArray(out?.segments) ? out.segments : [];
  const rows = raw
    .map((s) => ({ a: Math.max(0, Math.round(Number(s?.start) * 1000)), b: Math.round(Number(s?.end) * 1000), x: String(s?.text ?? "").trim() }))
    .filter((s) => s.x && Number.isFinite(s.a) && Number.isFinite(s.b) && s.b > s.a);
  if (!rows.length && typeof out?.text === "string" && out.text.trim()) return [{ a: 0, b: Math.max(1000, Math.round((Number(out?.transcription_info?.duration) || 1) * 1000)), x: out.text.trim() }];
  return rows;
}

/** Занять объём звука в потолке серии; один оператор: параллельные куски не пройдут сверх потолка. */
export async function claimAudio(env, installId, job, chars, now) {
  if (!env.DB) return true;
  const res = await env.DB.prepare(
    "INSERT INTO subs_transcribe_usage (install_id, month, job, chars) VALUES (?1, ?2, ?3, ?4) " +
      "ON CONFLICT (install_id, month, job) DO UPDATE SET chars = chars + ?4 WHERE chars + ?4 <= ?5",
  ).bind(installId, monthOf(now), job, chars, MAX_AUDIO_PER_JOB).run();
  return (res?.meta?.changes ?? 0) > 0;
}

async function transcribe(request, env, principal, now, enabled, deps) {
  if (request.method !== "POST") return json({ error: "method_not_allowed" }, 405);
  if (!enabled) return json({ error: "subs_disabled" }, 503);
  const ent = await entitlementOf(env, principal.id, now);
  if (!ent) return json({ error: "subscription_required" }, 402);
  // Куски идут подряд (по одному на ~минуту звука), поэтому лимит частоты шире, чем у перевода: отдельный ключ.
  if (env.LIMITER && !(await env.LIMITER.limit({ key: `subs-tr:${principal.id}` })).success) return json({ error: "rate_limited" }, 429, { "retry-after": "20" });
  const text = await request.text();
  if (text.length > MAX_AUDIO_B64 + 2000) return json({ error: "too_large" }, 413);
  let body;
  try {
    body = JSON.parse(text);
  } catch {
    return json({ error: "bad_request", reason: "not_json" }, 400);
  }
  if (typeof body?.audio !== "string" || body.audio.length < 100 || body.audio.length > MAX_AUDIO_B64 || typeof body?.job !== "string" || !body.job || body.job.length > 200) {
    return json({ error: "bad_request", reason: "audio_or_job" }, 400);
  }
  const language = body.language === undefined || body.language === null ? null : normalizeLanguage(body.language);
  if (body.language && (!language || language === "und")) return json({ error: "bad_request", reason: "language" }, 400);
  const job = await sha256Hex(JSON.stringify(["transcribe", body.job]));
  const quota = await claimJob(env, principal.id, ent.plan, job, now);
  if (!quota.ok) return json({ error: "quota_exceeded", used: quota.used, limit: quota.limit }, 429);
  if (!(await claimAudio(env, principal.id, job, body.audio.length, now))) return json({ error: "audio_cap_exceeded" }, 429);

  const input = { audio: body.audio, task: "transcribe", vad_filter: true, ...(language ? { language: base(language) } : {}) };
  let out;
  try {
    out = await (deps.ai ?? ((model, req) => env.AI.run(model, req)))(WHISPER_MODEL, input);
  } catch {
    return json({ error: "transcribe_failed" }, 502);
  }
  const segments = whisperSegments(out);
  const detected = out?.transcription_info?.language ?? language ?? null;
  return json({ text: segments.map((s) => s.x).join(" "), language: detected ? base(detected) : null, segments });
}

export async function handleSubs(request, env, ctx, principal, deps = {}) {
  const url = new URL(request.url);
  const now = (deps.now ?? Date.now)();
  if (!principal || principal.kind !== "app") return json({ error: "missing_key" }, 401);
  const enabled = (env.SUBS_MODE ?? "off") === "on";

  if (url.pathname === "/v1/subs/status") {
    if (request.method !== "GET") return json({ error: "method_not_allowed" }, 405);
    if (!enabled) return json({ enabled: false });
    const ent = await entitlementOf(env, principal.id, now);
    if (!ent) return json({ enabled: true, entitled: false });
    return json({
      enabled: true, entitled: true, plan: ent.plan, expires_at: ent.expiresAt, used: await usedThisMonth(env, principal.id, now),
      limit: PLAN_QUOTAS[ent.plan], sources: sourcesConfigured(env),
    });
  }
  if (url.pathname === "/v1/subs/sources") {
    if (request.method !== "GET") return json({ error: "method_not_allowed" }, 405);
    if (!enabled) return json({ error: "subs_disabled" }, 503);
    if (!(await entitlementOf(env, principal.id, now))) return json({ error: "subscription_required" }, 402);
    if (env.LIMITER && !(await env.LIMITER.limit({ key: `subs:${principal.id}` })).success) return json({ error: "rate_limited" }, 429, { "retry-after": "60" });
    const query = parseSourceQuery(url.searchParams);
    if (!query) return json({ error: "bad_request", reason: "id_or_episode" }, 400);
    const found = await searchSources(env, query, { id: principal.id, now }, deps);
    return found.ok ? json({ items: found.items }) : json({ error: found.error }, found.status);
  }
  if (url.pathname === "/v1/subs/file") {
    if (request.method !== "GET") return json({ error: "method_not_allowed" }, 405);
    if (!enabled) return json({ error: "subs_disabled" }, 503);
    if (!(await entitlementOf(env, principal.id, now))) return json({ error: "subscription_required" }, 402);
    if (env.LIMITER && !(await env.LIMITER.limit({ key: `subs:${principal.id}` })).success) return json({ error: "rate_limited" }, 429, { "retry-after": "60" });
    const ref = url.searchParams.get("ref");
    if (!ref) return json({ error: "bad_request", reason: "ref" }, 400);
    const file = await fetchSourceText(env, ref, { id: principal.id, now }, deps);
    if (!file.ok) return json({ error: file.error }, file.status);
    return new Response(file.text, {
      status: 200,
      headers: { "content-type": "text/plain; charset=utf-8", "cache-control": "no-store", "x-sub-lang": file.lang ?? "" },
    });
  }
  if (url.pathname === "/v1/subs/transcribe") return transcribe(request, env, principal, now, enabled, deps);
  if (url.pathname !== "/v1/subs/translate") return json({ error: "not_found" }, 404);
  if (request.method !== "POST") return json({ error: "method_not_allowed" }, 405);
  if (!enabled) return json({ error: "subs_disabled" }, 503);
  if (env.LIMITER && !(await env.LIMITER.limit({ key: `subs:${principal.id}` })).success) return json({ error: "rate_limited" }, 429, { "retry-after": "60" });

  const text = await request.text();
  if (text.length > MAX_BODY_CHARS) return json({ error: "too_large" }, 413);
  let body;
  try {
    body = JSON.parse(text);
  } catch {
    return json({ error: "bad_request", reason: "not_json" }, 400);
  }
  const target = normalizeLanguage(body?.target);
  const byRef = typeof body?.srt !== "string" && typeof body?.source_ref === "string";
  if ((typeof body?.srt !== "string" && !byRef) || !target || target === "und") return json({ error: "bad_request", reason: "srt_or_target" }, 400);

  let ent = null;
  let srt = body.srt;
  let providerLanguage = body.provider_language;
  if (byRef) {
    // Файл скачивается за счёт нашего ключа Wyzie: сначала права, потом загрузка.
    ent = await entitlementOf(env, principal.id, now);
    if (!ent) return json({ error: "subscription_required" }, 402);
    const file = await fetchSourceText(env, body.source_ref, { id: principal.id, now }, deps);
    if (!file.ok) return json({ error: file.error }, file.status);
    srt = file.text;
    providerLanguage ??= file.lang;
  }

  const cues = prepareCues(srt);
  if (!cues.length) return json({ error: "no_cues" }, 422);
  if (cues.length > MAX_CUES) return json({ error: "too_large" }, 413);
  const src = chooseSource({ src: body.src, providerLanguage, cues });
  if (src === target) return json({ same_language: true, src });

  ent ??= await entitlementOf(env, principal.id, now);
  if (!ent) return json({ error: "subscription_required" }, 402);
  const context = { title: body.title, titleRu: body.titleRu, year: body.year, type: body.type, season: body.season, episode: body.episode, synopsis: body.synopsis };
  // Серия = тексты реплик + язык + контекст тайтла: тот же файл с другим описанием даёт другие промпты (промахи кэша), поэтому занимает новое место в квоте.
  const job = await sha256Hex(JSON.stringify([cues.map((c) => c.text), target, normalizeContext(context), body.vetro_id ?? null, manifest.version]));
  const quota = await claimJob(env, principal.id, ent.plan, job, now);
  if (!quota.ok) return json({ error: "quota_exceeded", used: quota.used, limit: quota.limit }, 429);

  const resources = await resourcesOf(deps);
  const titleTerms = await loadTitleTerms(env, body.vetro_id, target);
  const globalTerms = await loadGlobalTerms(env, target);
  const order = batchOrder(cues, manifest.batch.cues, Number.isFinite(body.from_ms) ? body.from_ms : 0);
  const aiDeps = { ai: deps.ai ?? ((model, req) => env.AI.run(model, req)) };

  const { readable, writable } = new TransformStream();
  const writer = writable.getWriter();
  const encoder = new TextEncoder();
  let open = true;
  const emit = async (event) => {
    if (!open) return;
    try {
      await writer.write(encoder.encode(JSON.stringify(event) + "\n"));
    } catch {
      open = false; // приложение закрыло соединение: новые порции не берём
    }
  };

  const run = async () => {
    const results = new Map();
    const failed = [];
    const fallbackUsed = [];
    const fast = [];
    const overflow = [];
    let detected = src;
    let same = false;
    await emit({ t: "meta", src, target, cues: cues.length, batches: order.length, skill: manifest.version });

    await pool(order, manifest.batch.parallel, async ({ from, to }) => {
      const slice = cues.slice(from, to);
      const before = cues.slice(Math.max(0, from - manifest.batch.before), from)
        .map((c) => ({ i: c.i, text: c.text, ...(results.has(c.i) ? { x: results.get(c.i) } : {}) }));
      const after = cues.slice(to, to + manifest.batch.after).map(({ i, text }) => ({ i, text }));
      const out = await translateBatch({ slice, before, after, src: detected, target, context, titleTerms, globalTerms, resources, env }, aiDeps, now);
      if (out.same) {
        same = true;
        return;
      }
      if (out.src && out.src !== "und") detected = out.src;
      for (const [i, x] of out.accepted) results.set(i, x);
      failed.push(...out.failed);
      fallbackUsed.push(...out.fallback);
      const rows = slice.map((c) => {
        const f = formatCue(c, out.accepted.get(c.i) ?? c.text, manifest.wrap);
        if (f.fast) fast.push(c.i);
        if (f.overflow) overflow.push(c.i);
        return { i: c.i, a: c.start, b: c.end, x: f.text };
      });
      await emit({ t: "batch", cues: rows });
    }, () => !open || same);

    if (same) {
      await emit({ t: "same_language" });
      return;
    }
    const sort = (list) => list.toSorted((a, b) => a - b);
    await emit({
      t: "done", src: detected, target, skill_version: manifest.version, model: manifest.model,
      fallback_used: sort(fallbackUsed), failed: sort(failed),
      quality: { checked: cues.length, failed: failed.length, fast_cues: sort(fast), overflow: sort(overflow) },
    });
  };

  const finished = run().catch(() => emit({ t: "error", error: "internal" })).finally(() => writer.close().catch(() => {}));
  ctx?.waitUntil?.(finished);
  return new Response(readable, {
    status: 200,
    headers: { "content-type": "application/x-ndjson; charset=utf-8", "cache-control": "no-store", "x-accel-buffering": "no" },
  });
}
