// Админский доступ для тестирования: безлимитный тариф «admin» для установки, на которой ввели верный PIN.
//
//   POST /v1/admin/unlock   {pin}   → {admin:true, expires_at}    неверный PIN 403 {error:"wrong_pin", attempts_left}; замок 429 {error:"locked", retry_after}
//   POST /v1/admin/lock             → {admin:false}               снять доступ с этой установки
//   GET  /v1/admin/status           → {enabled, admin, expires_at}
//
// Только токен установки (va_…). PIN хранится как секрет ADMIN_PIN_HASH (sha256 hex от "vetro-admin-v1:<pin>"); нет секрета — маршрут выключен (503).
// Перебор семи цифр закрыт замками: на установку (5 за 15 минут) и на весь Worker (60 за час, кроме установок с уже бывшим админским доступом);
// попытка занимается атомарно до сверки PIN (admin_attempts). Доступ привязан к install_id устройства
// и действует ADMIN_DAYS суток; права читает entitlementOf() в src/subs.js.

import { sha256Hex } from "./access.js";

export const ADMIN_DAYS = 90;
export const PIN_PEPPER = "vetro-admin-v1:";
const PIN_SHAPE = /^\d{4,12}$/;
const PER_INSTALL = { max: 5, windowMs: 15 * 60_000 };
const GLOBAL = { max: 60, windowMs: 60 * 60_000 };
const DAY_MS = 86_400_000;

const json = (body, status = 200, headers = {}) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", ...headers } });

/** Хеш, который кладётся в секрет ADMIN_PIN_HASH. */
export const pinHash = (pin) => sha256Hex(PIN_PEPPER + pin);

function sameHex(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

/** Через сколько секунд освободится место в окне, где уже max попыток. */
async function retryAfter(env, sql, args, limit, now) {
  const row = await env.DB.prepare(sql).bind(...args, now - limit.windowMs).first();
  if ((row?.n ?? 0) < limit.max) return 0;
  return Math.max(1, Math.ceil(((row.first ?? now) + limit.windowMs - now) / 1000));
}

export async function handleAdmin(request, env, principal, deps = {}) {
  const url = new URL(request.url);
  const now = (deps.now ?? Date.now)();
  if (!principal || principal.kind !== "app") return json({ error: "missing_key" }, 401);
  const enabled = Boolean(env.ADMIN_PIN_HASH) && Boolean(env.DB);

  if (url.pathname === "/v1/admin/status") {
    if (request.method !== "GET") return json({ error: "method_not_allowed" }, 405);
    if (!enabled) return json({ enabled: false, admin: false });
    const row = await env.DB.prepare("SELECT expires_at FROM admin_installs WHERE install_id = ?1 AND expires_at > ?2").bind(principal.id, now).first();
    return json({ enabled: true, admin: Boolean(row), ...(row ? { expires_at: row.expires_at } : {}) });
  }

  if (url.pathname === "/v1/admin/lock") {
    if (request.method !== "POST") return json({ error: "method_not_allowed" }, 405);
    if (!enabled) return json({ error: "admin_disabled" }, 503);
    await env.DB.prepare("DELETE FROM admin_installs WHERE install_id = ?1").bind(principal.id).run();
    return json({ admin: false });
  }

  if (url.pathname !== "/v1/admin/unlock") return json({ error: "not_found" }, 404);
  if (request.method !== "POST") return json({ error: "method_not_allowed" }, 405);
  if (!enabled) return json({ error: "admin_disabled" }, 503);

  let body;
  try {
    body = JSON.parse(await request.text());
  } catch {
    return json({ error: "bad_request" }, 400);
  }
  const pin = body?.pin;
  if (typeof pin !== "string" || !PIN_SHAPE.test(pin)) return json({ error: "bad_request", reason: "pin" }, 400);

  // Попытка занимается ДО сверки PIN одним оператором: проверка лимита и запись неделимы, параллельные запросы не пройдут сверх лимита.
  // Установка, у которой админский доступ уже был (в том числе истёкший), общим замком не закрывается: иначе чужие установки
  // могли бы заблокировать владельца. Её собственный замок действует всегда.
  const known = Boolean(await env.DB.prepare("SELECT 1 AS x FROM admin_installs WHERE install_id = ?1").bind(principal.id).first());
  const reserved = await env.DB.prepare(
    "INSERT INTO admin_attempts (install_id, at) SELECT ?1, ?2 " +
      "WHERE (SELECT COUNT(*) FROM admin_attempts WHERE install_id = ?1 AND at > ?3) < ?4 " +
      "AND (?5 = 1 OR (SELECT COUNT(*) FROM admin_attempts WHERE at > ?6) < ?7)",
  ).bind(principal.id, now, now - PER_INSTALL.windowMs, PER_INSTALL.max, known ? 1 : 0, now - GLOBAL.windowMs, GLOBAL.max).run();
  if ((reserved?.meta?.changes ?? 0) === 0) {
    const wait =
      (await retryAfter(env, "SELECT COUNT(*) AS n, MIN(at) AS first FROM admin_attempts WHERE install_id = ?1 AND at > ?2", [principal.id], PER_INSTALL, now)) ||
      (known ? 0 : await retryAfter(env, "SELECT COUNT(*) AS n, MIN(at) AS first FROM admin_attempts WHERE at > ?1", [], GLOBAL, now)) ||
      1;
    return json({ error: "locked", retry_after: wait }, 429, { "retry-after": String(wait) });
  }

  if (!sameHex(await pinHash(pin), String(env.ADMIN_PIN_HASH).trim().toLowerCase())) {
    const used = (await env.DB.prepare("SELECT COUNT(*) AS n FROM admin_attempts WHERE install_id = ?1 AND at > ?2").bind(principal.id, now - PER_INSTALL.windowMs).first())?.n ?? 0;
    return json({ error: "wrong_pin", attempts_left: Math.max(0, PER_INSTALL.max - used) }, 403);
  }

  const expiresAt = now + ADMIN_DAYS * DAY_MS;
  await env.DB.prepare(
    "INSERT INTO admin_installs (install_id, expires_at, created_at) VALUES (?1, ?2, ?3) ON CONFLICT(install_id) DO UPDATE SET expires_at = ?2",
  ).bind(principal.id, expiresAt, now).run();
  // Занятая попытка и старые промахи этой установки больше не нужны.
  await env.DB.prepare("DELETE FROM admin_attempts WHERE install_id = ?1").bind(principal.id).run().catch(() => {});
  return json({ admin: true, expires_at: expiresAt });
}
