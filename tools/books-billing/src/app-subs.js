// Подписка приложения Vetro (Pro / Ultra): облачный перевод субтитров и будущие облачные функции. Покупатель — установка приложения
// (токен va_… из tools/books-api/src/access.js), а не e-mail с договором, поэтому всё живёт отдельно от выдачи ключей API (issue.js).
//
//   POST /v1/billing/app/checkout   Authorization: Bearer va_…   { plan: "pro" | "ultra" }  →  { orderId, url }
//     Заказ app_sub_orders (pending) + checkout Polar на товар приложения; в metadata Polar: kind=app_sub, order_ref, install_id, plan.
//   Вебхук Polar (тот же /v1/billing/webhook/polar): processAppEvent() забирает события подписок приложения, остальное отдаёт issue.js.
//
// Права: строка subs_entitlements(install_id, plan, expires_at, source='polar'). Её читает tools/books-api/src/subs.js (entitlementOf).
//   order.paid (первая оплата и продления)  → expires_at = конец оплаченного периода + сутки запаса (APP_GRACE_MS)
//   subscription.canceled / revoked          → срок не трогаем, доступ кончается сам (как у ключей API)
//   order.refunded                           → период этого платежа снимается, подписка отменяется у Polar
// Цена подписки — APP_PLANS ниже (как PLAN_QUOTAS в books-api/src/subs.js): менять вместе с товарами Polar.
//
// Предоплаченные пакеты (method lava | usdt, как у ключей API): Pro $5 / $14 / $26 / $49 и Ultra $10 / $28 / $53 / $98 на 30 / 90 / 180 / 365 дней
// без автопродления. Те же POST /v1/billing/app/checkout и тот же Bearer va_…, но в теле { plan, method, days, email?, lang?, expectedAmountUsd? }.
//   Заказ app_pack_orders (schema/billing-004-app-packs.sql). Вебхуки lava.top и NOWPayments те же, что у ключей API: processAppEvent() узнаёт свой заказ
//   по id инвойса (lava) или номеру aso_… (USDT), остальное отдаёт issue.js. Срок = max(сейчас, текущий конец) + дни: покупки складываются.
//   GET /v1/billing/app/order/<aso_…>  → { status, paid, plan, days?, method }   для страницы возврата на сайте (номер заказа секретный).
// Сайт получает токен установки из адреса, который открывает приложение: https://vetrostudio.bid/…#token=va_… (после «#», в логи сервера не попадает).
//
// VETRO-TAIL[app-sub-provider]: ещё один способ оплатить подписку приложения (например, Google Play Billing) = ещё один вход, который вызывает
// те же applyPaid / applyRefund (Polar) или applyPackPaid / applyPackRefund (пакеты); права по-прежнему пишутся только в subs_entitlements.
import { ApiError, RETURN_BASE, isTest, json, limited, readBody } from "./http.js";
import { PACK_DAYS, appPackPriceMinor } from "./pricing.js";
import { appOfferFor, lava } from "./providers/lava.js";
import { polar } from "./providers/polar.js";
import { usdt } from "./providers/usdt.js";
import { EMAIL_RE } from "./validate.js";

export const APP_PLANS = { pro: { amountMinor: 500 }, ultra: { amountMinor: 1000 } };
export const APP_METHODS = ["card", "lava", "usdt"];
export const PACKS_PER_INSTALL_HOUR = 5;
export const APP_GRACE_MS = 86_400_000; // продление приходит вебхуком не в ту же секунду: доступ не гаснет на это время
export const APP_FALLBACK_PERIOD_MS = 31 * 86_400_000; // конец периода неизвестен (событие без subscription.current_period_end)
export const ORDERS_PER_INSTALL_HOUR = 5;
const HOUR = 3_600_000;
const BODY_LIMIT = 4 * 1024;

const te = new TextEncoder();
const one = (db, sql, ...args) => db.prepare(sql).bind(...args).first();
const run = (db, sql, ...args) => db.prepare(sql).bind(...args).run();
const changes = (res) => Number(res?.meta?.changes ?? 0);

// Подписка приложения возвращает на свою страницу сайта, а не на покупку ключей API (api.html).
export const APP_RETURN_BASE = "https://vetrostudio.bid/subscription.html";
export const appReturnUrl = (ref) => `${APP_RETURN_BASE}?app_order=${ref}`;

/**
 * Какими способами сейчас можно оплатить подписку приложения: боевой режим, секрет токенов установки и настроенный провайдер.
 * card = Polar (ежемесячно, товары POLAR_APP_PRODUCT_*), lava = офферы LAVA_APP_OFFERS, usdt = NOWPayments (цена из сетки, без товаров).
 */
export function appMethods(env) {
  const live = !isTest(env) && tokenCheckConfigured(env);
  return { card: live && polar.appConfigured(env), lava: live && lava.appConfigured(env), usdt: live && usdt.configured(env) };
}

/** Токен установки можно проверить: своей копией секрета (тесты) или спросив books-api через привязку API (боевой режим). */
export const tokenCheckConfigured = (env) => Boolean(env.APP_TOKEN_SECRET) || typeof env.API?.fetch === "function";

/**
 * Id установки по заголовку Authorization. Боевой Worker секрета токенов не держит: токен спрашивает у books-api
 * (`/v1/subs/whoami` через привязку API), тот проверяет подпись и срок и отвечает только владельцу токена его же id.
 */
export async function installIdOf(env, header, nowMs) {
  if (env.APP_TOKEN_SECRET) return installIdFromToken(env.APP_TOKEN_SECRET, header, nowMs);
  if (typeof env.API?.fetch !== "function" || typeof header !== "string" || !/^bearer va_/i.test(header)) return null;
  try {
    const res = await env.API.fetch(new Request("https://api.internal/v1/subs/whoami", { headers: { authorization: header } }));
    if (!res.ok) return null;
    const data = await res.json();
    return typeof data?.installId === "string" && data.installId ? data.installId : null;
  } catch {
    return null;
  }
}

/** Подписку приложения можно продавать хотя бы одним способом. */
export const appSubsAvailable = (env) => Object.values(appMethods(env)).some(Boolean);

const DAY = 86_400_000;
const CONTROL = /[\u0000-\u001f\u007f]/;

function newAppOrderRef() {
  return "aso_" + [...crypto.getRandomValues(new Uint8Array(16))].map((b) => b.toString(16).padStart(2, "0")).join("");
}

const unb64url = (s) => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0));

/** Токен установки va_<payload>.<подпись> (формат books-api/src/access.js). → id установки или null. Подпись сверяется за постоянное время. */
export async function installIdFromToken(secret, header, nowMs) {
  if (!secret || typeof header !== "string" || !/^bearer /i.test(header)) return null;
  const token = header.slice(7).trim();
  if (!token.startsWith("va_")) return null;
  const body = token.slice(3);
  const dot = body.indexOf(".");
  if (dot < 1) return null;
  const payload = body.slice(0, dot);
  try {
    const key = await crypto.subtle.importKey("raw", te.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["verify"]);
    if (!(await crypto.subtle.verify("HMAC", key, unb64url(body.slice(dot + 1)), te.encode(payload)))) return null;
    const data = JSON.parse(new TextDecoder().decode(unb64url(payload)));
    if (!data || typeof data.i !== "string" || !data.i || !(data.e * 1000 > nowMs)) return null;
    return data.i;
  } catch {
    return null;
  }
}

export async function handleAppCheckout(request, env, deps = {}) {
  const now = deps.now ?? Date.now();
  if (!appSubsAvailable(env)) throw new ApiError(503, "method_unavailable");
  const installId = await installIdOf(env, request.headers.get("authorization"), now);
  if (!installId) throw new ApiError(401, "unauthorized");
  let body;
  try {
    body = JSON.parse(await readBody(request, BODY_LIMIT));
  } catch (e) {
    if (e instanceof ApiError) throw e;
    throw new ApiError(400, "bad_json");
  }
  const plan = body?.plan;
  if (typeof plan !== "string" || !Object.hasOwn(APP_PLANS, plan)) throw new ApiError(400, "bad_field", { field: "plan" });
  // Без method — прежний вызов: карта, Polar, ежемесячно.
  const method = body.method ?? "card";
  if (typeof method !== "string" || !APP_METHODS.includes(method)) throw new ApiError(400, "bad_method");
  if (!appMethods(env)[method]) throw new ApiError(503, "method_unavailable");
  if (method !== "card") return checkoutPack(request, env, { now, installId, plan, method, body });
  if (await limited(env.LIMITER_CHECKOUT ?? env.LIMITER, "app", request)) throw new ApiError(429, "rate_limited");

  const db = env.DB;
  // Живая подписка: второй checkout удвоил бы списания. Отменённая (доступ до конца периода) не мешает оформить новую.
  if (await one(db, "SELECT 1 AS x FROM app_sub_orders WHERE install_id = ?1 AND status = 'active'", installId)) throw new ApiError(409, "subscription_active");
  const recent = await one(db, "SELECT COUNT(*) AS n FROM app_sub_orders WHERE install_id = ?1 AND created_at > ?2", installId, now - HOUR);
  if (Number(recent?.n ?? 0) >= ORDERS_PER_INSTALL_HOUR) throw new ApiError(429, "rate_limited");

  const ref = newAppOrderRef();
  await run(db, "INSERT INTO app_sub_orders (order_ref, install_id, plan, provider, amount_minor, currency, status, created_at) VALUES (?1, ?2, ?3, 'polar', ?4, 'USD', 'pending', ?5)", ref, installId, plan, APP_PLANS[plan].amountMinor, now);
  let url;
  try {
    ({ url } = await polar.createAppCheckout(env, { orderRef: ref, installId, plan, returnUrl: appReturnUrl(ref) }));
    if (typeof url !== "string" || !url.startsWith("https://")) throw new Error("bad_url");
  } catch (e) {
    const note = ("provider_error: " + String(e?.message ?? "")).slice(0, 600);
    await run(db, "UPDATE app_sub_orders SET status = 'failed', note = ?1 WHERE order_ref = ?2 AND status = 'pending'", note, ref);
    throw new ApiError(502, "provider_error");
  }
  return json(request, { orderId: ref, url });
}

// --- пакеты lava.top и USDT -------------------------------------------------------------------------------------------

/** Пакет на 30 / 90 / 180 / 365 дней: цена из сетки сервера, e-mail нужен только lava.top (счёт оформляется на него, у нас он не хранится). */
async function checkoutPack(request, env, { now, installId, plan, method, body }) {
  const days = body.days;
  if (!PACK_DAYS.includes(days)) throw new ApiError(400, "bad_field", { field: "days" });
  const priceMinor = appPackPriceMinor(plan, days);
  if (!(priceMinor > 0)) throw new ApiError(400, "bad_field", { field: "plan" });
  // Сумма с сайта только для сверки с ценой, которую считает сервер.
  const expected = body.expectedAmountUsd;
  if (expected !== undefined) {
    if (typeof expected !== "number" || !Number.isFinite(expected) || expected < 0) throw new ApiError(400, "bad_field", { field: "expectedAmountUsd" });
    if (Math.round(expected * 100) !== priceMinor) throw new ApiError(400, "price_mismatch");
  }
  const lang = body.lang === "ru" ? "ru" : "en";
  let email = null;
  if (method === "lava") {
    email = typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
    if (email.length > 254 || !EMAIL_RE.test(email) || CONTROL.test(email)) throw new ApiError(400, "bad_field", { field: "email" });
    // Оффер на этот тариф и срок есть не у каждого оформления: это неверное сочетание, а не «метод недоступен».
    if (!lava.supportsApp(env, { plan, days })) throw new ApiError(400, "bad_method");
  }
  if (await limited(env.LIMITER_CHECKOUT ?? env.LIMITER, "app", request)) throw new ApiError(429, "rate_limited");

  const db = env.DB;
  // Живая подписка Polar списывает сама: пакет поверх неё удвоил бы оплату.
  if (await one(db, "SELECT 1 AS x FROM app_sub_orders WHERE install_id = ?1 AND status = 'active'", installId)) throw new ApiError(409, "subscription_active");
  // Пакеты складываются по сроку, поэтому другой тариф поверх действующего (дешёвый Ultra к годовому Pro) не продаётся: сначала доживает текущий.
  const held = await one(db, "SELECT plan FROM subs_entitlements WHERE install_id = ?1 AND (expires_at IS NULL OR expires_at > ?2)", installId, now);
  if (held && held.plan !== plan) throw new ApiError(409, "plan_conflict", { current: held.plan });
  const recent = await one(db, "SELECT COUNT(*) AS n FROM app_pack_orders WHERE install_id = ?1 AND created_at > ?2", installId, now - HOUR);
  if (Number(recent?.n ?? 0) >= PACKS_PER_INSTALL_HOUR) throw new ApiError(429, "rate_limited");

  const ref = newAppOrderRef();
  await run(
    db,
    "INSERT INTO app_pack_orders (order_ref, install_id, plan, days, provider, amount_minor, currency, status, created_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, 'USD', 'pending', ?7)",
    ref,
    installId,
    plan,
    days,
    method,
    priceMinor,
    now,
  );
  let url;
  try {
    // Форма заказа та же, что у ключей API: провайдеры берут из неё номер, сумму и описание.
    const order = { checkout_ref: ref, tier: plan, days, amount_minor: priceMinor, currency: "USD", description: `Vetro app ${plan}, ${days} days` };
    const out =
      method === "lava"
        ? await lava.createCheckout(env, { order, customer: { email, language: lang }, returnUrl: appReturnUrl(ref), offerId: appOfferFor(env, plan, days) })
        : await usdt.createCheckout(env, { order, returnUrl: appReturnUrl(ref) });
    url = out.url;
    if (typeof url !== "string" || !url.startsWith("https://")) throw new Error("bad_url");
    // id инвойса провайдера: по нему lava.top находит заказ, потому что в payment.success нашего номера нет.
    if (typeof out.sessionRef === "string" && out.sessionRef) await run(db, "UPDATE app_pack_orders SET session_ref = ?1 WHERE order_ref = ?2", out.sessionRef, ref);
  } catch (e) {
    const note = ("provider_error: " + String(e?.message ?? "")).slice(0, 600);
    await run(db, "UPDATE app_pack_orders SET status = 'failed', note = ?1 WHERE order_ref = ?2 AND status = 'pending'", note, ref);
    throw new ApiError(502, "provider_error");
  }
  return json(request, { orderId: ref, url });
}

const ORDER_REF = /^aso_[0-9a-f]{32}$/;

/** GET /v1/billing/app/order/<aso_…>: состояние заказа для страницы возврата на сайте. Номер секретный (128 бит), в ответе нет ни установки, ни e-mail. */
export async function handleAppOrder(request, env, ref) {
  if (!ORDER_REF.test(ref)) throw new ApiError(404, "not_found");
  if (await limited(env.LIMITER, "aso", request)) throw new ApiError(429, "rate_limited");
  const pack = await ifTable(() => one(env.DB, "SELECT status, plan, days, provider FROM app_pack_orders WHERE order_ref = ?1", ref));
  if (pack) return json(request, { status: pack.status, paid: pack.status === "paid", plan: pack.plan, days: pack.days, method: pack.provider });
  const sub = await one(env.DB, "SELECT status, plan FROM app_sub_orders WHERE order_ref = ?1", ref);
  if (!sub) throw new ApiError(404, "not_found");
  return json(request, { status: sub.status, paid: sub.status === "active" || sub.status === "canceled", plan: sub.plan, method: "card" });
}

/** Таблицы пакетов появляются после billing-004-app-packs.sql: до этого запрос к ним = «заказа нет», а не 500. */
async function ifTable(query) {
  try {
    return await query();
  } catch (e) {
    if (/no such table/i.test(String(e?.message))) return null;
    throw e;
  }
}

const packOrderBy = (db, column, value) => ifTable(() => one(db, `SELECT * FROM app_pack_orders WHERE ${column} = ?1`, value));

/** Заказ пакета по событию провайдера: сначала по id инвойса (lava.top), затем по номеру заказа (USDT; у lava.top он ещё и в utm), затем по платежу. */
async function packOrderOf(db, event) {
  if (typeof event.sessionRef === "string") {
    const bySession = await packOrderBy(db, "session_ref", event.sessionRef);
    if (bySession) return bySession;
  }
  if (typeof event.checkoutRef === "string" && ORDER_REF.test(event.checkoutRef)) {
    const byRef = await packOrderBy(db, "order_ref", event.checkoutRef);
    // Номер совпал, но у заказа уже другой инвойс: это чужое событие.
    if (byRef && byRef.session_ref && typeof event.sessionRef === "string" && byRef.session_ref !== event.sessionRef) return null;
    if (byRef) return byRef;
  }
  return typeof event.providerRef === "string" && event.providerRef ? packOrderBy(db, "provider_ref", event.providerRef) : null;
}

/** Событие lava.top или NOWPayments для заказа пакета. null = это не пакет приложения, событие остаётся за issue.js. */
async function processPackEvent(env, providerName, event, deps) {
  const now = deps.now ?? Date.now();
  const order = await packOrderOf(env.DB, event);
  if (!order || order.provider !== providerName) return null;
  const db = env.DB;
  switch (event.type) {
    case "paid":
      return applyPackPaid(env, order, event, now);
    case "refunded":
      return applyPackRefund(env, order, now);
    case "failed":
      await run(db, "UPDATE app_pack_orders SET status = 'failed', note = 'provider_failed' WHERE id = ?1 AND status = 'pending'", order.id);
      return { result: "ignored" };
    case "underpaid":
      // Крипта: недоплата срок не открывает, владелец видит пометку и решает вручную.
      await run(db, "UPDATE app_pack_orders SET note = 'partially_paid' WHERE id = ?1 AND status IN ('pending', 'expired')", order.id);
      return { result: "ignored" };
    default:
      return { result: "ignored" };
  }
}

/**
 * Оплата пакета. Одна транзакция: заказ → paid (ровно один раз по provider_ref), срок прибавляется к концу текущего прав (или к сейчас),
 * applied_at закрывает повтор. Строка прав без срока (выдана владельцем) не трогается. Тариф берётся у последнего пакета.
 */
async function applyPackPaid(env, order, event, now) {
  const db = env.DB;
  if (typeof event.providerRef !== "string" || !event.providerRef) return { result: "ignored" };
  if (order.status === "paid" || order.status === "refunded") return { result: "duplicate" };
  if (order.status !== "pending" && order.status !== "expired") return { result: "ignored" };
  // Сумма и валюта посчитаны сервером при создании заказа и от клиента не приходят; тариф провайдер не сообщает (tierUnknown), его знает заказ.
  if (event.amountMinor !== order.amount_minor) return rejectPack(db, order, event, "mismatch_amount");
  if (event.currency !== order.currency) return rejectPack(db, order, event, "mismatch_currency");

  const period = order.days * DAY;
  let res;
  try {
    res = await db.batch([
      db
        .prepare("UPDATE app_pack_orders SET status = 'paid', provider_ref = ?1, paid_at = ?2 WHERE order_ref = ?3 AND status IN ('pending', 'expired') AND provider_ref IS NULL")
        .bind(event.providerRef, now, order.order_ref),
      db
        .prepare(
          "INSERT INTO subs_entitlements (install_id, plan, expires_at, source, created_at) SELECT ?1, ?2, ?3, ?4, ?5 " +
            "WHERE EXISTS (SELECT 1 FROM app_pack_orders WHERE order_ref = ?6 AND status = 'paid' AND provider_ref = ?7 AND applied_at IS NULL) " +
            // Тариф проверяется ещё раз здесь: два заказа разных тарифов могли быть созданы до первой оплаты (проверка в checkoutPack их не видит).
            // Другой тариф поверх ещё идущего срока не складывается: срок не меняется, заказ уходит на ручной разбор (возврат).
            "ON CONFLICT(install_id) DO UPDATE SET plan = excluded.plan, expires_at = MAX(?5, subs_entitlements.expires_at) + ?8, source = excluded.source " +
            "WHERE subs_entitlements.expires_at IS NOT NULL AND (subs_entitlements.plan = excluded.plan OR subs_entitlements.expires_at <= ?5)",
        )
        .bind(order.install_id, order.plan, now + period, order.provider, now, order.order_ref, event.providerRef, period),
      // applied_at ставится, только если права теперь этого тарифа (записаны сейчас или это строка владельца того же тарифа без срока).
      db
        .prepare(
          "UPDATE app_pack_orders SET applied_at = ?1 WHERE order_ref = ?2 AND status = 'paid' AND provider_ref = ?3 AND applied_at IS NULL " +
            "AND EXISTS (SELECT 1 FROM subs_entitlements WHERE install_id = ?4 AND plan = ?5)",
        )
        .bind(now, order.order_ref, event.providerRef, order.install_id, order.plan),
      db
        .prepare("UPDATE app_pack_orders SET note = 'plan_conflict' WHERE order_ref = ?1 AND status = 'paid' AND provider_ref = ?2 AND applied_at IS NULL")
        .bind(order.order_ref, event.providerRef),
    ]);
  } catch (e) {
    // UNIQUE(provider_ref): тот же платёж провайдера уже привязан к другому заказу. Права не выдаём, владелец разбирается руками.
    if (/UNIQUE|constraint/i.test(String(e?.message))) return rejectPack(db, order, event, "duplicate_payment_ref");
    throw e;
  }
  if (Number(res[0]?.meta?.changes ?? 0) !== 1) return { result: "duplicate" };
  // Деньги получены, а срок не записан (другой тариф поверх идущего срока): заказ остаётся paid с пометкой, владелец возвращает платёж у провайдера.
  return Number(res[2]?.meta?.changes ?? 0) === 1 ? { result: "activated" } : { result: "rejected", note: "plan_conflict" };
}

async function rejectPack(db, order, event, note) {
  // provider_ref сохраняем, чтобы владелец нашёл платёж у провайдера и вернул деньги; если он занят, пишем без него.
  try {
    await run(db, "UPDATE app_pack_orders SET status = 'failed', note = ?1, provider_ref = COALESCE(provider_ref, ?2) WHERE id = ?3 AND status IN ('pending', 'expired')", note, event.providerRef ?? null, order.id);
  } catch {
    await run(db, "UPDATE app_pack_orders SET status = 'failed', note = ?1 WHERE id = ?2 AND status IN ('pending', 'expired')", note, order.id);
  }
  return { result: "rejected", note };
}

/** Возврат пакета: заказ → refunded и ровно один раз снимается его срок; не осталось срока = доступ закрыт сейчас. Строку владельца не трогаем. */
async function applyPackRefund(env, order, now) {
  const db = env.DB;
  if (order.status === "refunded") return { result: "duplicate" };
  if (order.status !== "paid" || !order.applied_at) return { result: "ignored" };
  await db.batch([
    db.prepare("UPDATE app_pack_orders SET status = 'refunded', note = 'refunded' WHERE id = ?1 AND status = 'paid'").bind(order.id),
    db
      .prepare(
        "UPDATE subs_entitlements SET expires_at = MAX(expires_at - ?1, ?2) WHERE install_id = ?3 AND expires_at IS NOT NULL AND source != 'owner' " +
          "AND EXISTS (SELECT 1 FROM app_pack_orders WHERE id = ?4 AND status = 'refunded' AND refunded_at IS NULL)",
      )
      .bind(order.days * DAY, now, order.install_id, order.id),
    db.prepare("UPDATE app_pack_orders SET refunded_at = ?1 WHERE id = ?2 AND status = 'refunded' AND refunded_at IS NULL").bind(now, order.id),
  ]);
  return { result: "refunded" };
}

// --- вебхуки ----------------------------------------------------------------------------------------------------------

/**
 * Событие провайдера для подписки приложения. null = это не подписка приложения, событие остаётся за issue.js (ключи API).
 * Иначе { result }: activated | renewed | duplicate | rejected | unknown_order | refunded | ignored.
 */
export async function processAppEvent(env, providerName, event, deps = {}) {
  if (!event) return null;
  if (providerName === "lava" || providerName === "usdt") return processPackEvent(env, providerName, event, deps);
  if (providerName !== "polar") return null;
  const now = deps.now ?? Date.now();
  switch (event.type) {
    case "paid":
      return event.app ? applyPaid(env, event, now) : null;
    case "renewed": {
      const order = await orderBySub(env.DB, event.subRef);
      return order ? applyPaid(env, event, now, order) : null;
    }
    case "canceled":
    case "revoked":
    case "uncanceled": {
      const order = await orderBySub(env.DB, event.subRef);
      if (!order) return null;
      await setSubStatus(env.DB, order, event.type, now);
      return { result: "ignored" };
    }
    case "refunded": {
      const pay = event.providerRef ? await one(env.DB, "SELECT * FROM app_sub_payments WHERE provider_ref = ?1", event.providerRef) : null;
      return pay ? applyRefund(env, pay, now) : null;
    }
    default:
      return null;
  }
}

const orderBySub = (db, subRef) => (typeof subRef === "string" && subRef ? one(db, "SELECT * FROM app_sub_orders WHERE sub_ref = ?1", subRef) : null);

function setSubStatus(db, order, type, now) {
  if (type === "uncanceled") return run(db, "UPDATE app_sub_orders SET status = 'active', canceled_at = NULL WHERE id = ?1 AND status = 'canceled'", order.id);
  const status = type === "revoked" ? "revoked" : "canceled";
  // revoked окончателен; canceled не затирает уже закрытую подписку.
  return run(db, "UPDATE app_sub_orders SET status = ?1, canceled_at = COALESCE(canceled_at, ?2) WHERE id = ?3 AND status NOT IN ('revoked', 'failed')", status, now, order.id);
}

/** Первая оплата (event.app, заказ по order_ref) или продление (заказ уже найден по подписке). */
async function applyPaid(env, event, now, known = null) {
  const db = env.DB;
  if (typeof event.providerRef !== "string" || !event.providerRef) return { result: "ignored" };
  const order = known ?? (typeof event.app?.orderRef === "string" ? await one(db, "SELECT * FROM app_sub_orders WHERE order_ref = ?1", event.app.orderRef) : null);
  if (!order || order.provider !== "polar") return { result: "unknown_order" };
  if (known && order.status === "pending") return { result: "unknown_order" }; // продление без первой оплаты
  // Метаданные пришли от нас же (подписанный вебхук), но установка и тариф сверяются с заказом: чужой товар или подмена не выдают права.
  if (!known && event.app.installId !== order.install_id) return reject(db, order, "mismatch_install");
  if (!known && event.app.productPlan !== order.plan) return reject(db, order, "mismatch_plan");
  if (event.amountMinor !== order.amount_minor) return reject(db, order, "mismatch_amount");
  if (event.currency !== order.currency) return reject(db, order, "mismatch_currency");
  if (order.status === "revoked" || order.status === "failed") return { result: "ignored" };

  const accessUntil = (Number.isFinite(event.periodEnd) ? event.periodEnd : now + APP_FALLBACK_PERIOD_MS) + APP_GRACE_MS;
  const first = order.status === "pending" || order.status === "expired";
  try {
    await db.batch([
      db.prepare("INSERT INTO app_sub_payments (order_id, provider_ref, amount_minor, status, paid_at, access_until) VALUES (?1, ?2, ?3, 'paid', ?4, ?5)").bind(order.id, event.providerRef, order.amount_minor, now, accessUntil),
      db
        .prepare("UPDATE app_sub_orders SET status = CASE WHEN status IN ('pending', 'expired') THEN 'active' ELSE status END, sub_ref = COALESCE(sub_ref, ?1) WHERE id = ?2")
        .bind(typeof event.subscriptionId === "string" && event.subscriptionId ? event.subscriptionId : null, order.id),
      // Строка с expires_at NULL (бессрочная, выдана владельцем) не трогается; срок только растёт; тариф берётся последнего платежа.
      db
        .prepare(
          "INSERT INTO subs_entitlements (install_id, plan, expires_at, source, created_at) VALUES (?1, ?2, ?3, 'polar', ?4) " +
            "ON CONFLICT(install_id) DO UPDATE SET plan = excluded.plan, expires_at = MAX(expires_at, excluded.expires_at), source = 'polar' " +
            "WHERE subs_entitlements.expires_at IS NOT NULL",
        )
        .bind(order.install_id, order.plan, accessUntil, now),
    ]);
  } catch (e) {
    // UNIQUE(provider_ref): эта оплата уже учтена.
    if (/UNIQUE|constraint/i.test(String(e?.message))) return { result: "duplicate" };
    throw e;
  }
  return { result: first ? "activated" : "renewed" };
}

async function reject(db, order, note) {
  await run(db, "UPDATE app_sub_orders SET status = 'failed', note = ?1 WHERE id = ?2 AND status IN ('pending', 'expired')", note, order.id);
  return { result: "rejected", note };
}

/** Возврат платежа: период снимается, срок прав пересчитывается по оставшимся оплаченным платежам, подписка отменяется у Polar. */
async function applyRefund(env, pay, now) {
  const db = env.DB;
  if (pay.status === "refunded") return { result: "duplicate" };
  const order = await one(db, "SELECT * FROM app_sub_orders WHERE id = ?1", pay.order_id);
  await run(db, "UPDATE app_sub_payments SET status = 'refunded' WHERE id = ?1", pay.id);
  // Права пересобираются по ещё оплаченному платежу с самым поздним концом периода: и срок, и тариф берутся оттуда (иначе после возврата
  // Ultra остался бы Ultra на оплаченный период Pro). Платежей не осталось — доступ закрывается сейчас. Строки не из Polar не трогаем.
  const left = await one(
    db,
    "SELECT p.access_until AS until, o.plan AS plan FROM app_sub_payments p JOIN app_sub_orders o ON o.id = p.order_id " +
      "WHERE o.install_id = ?1 AND p.status = 'paid' ORDER BY p.access_until DESC LIMIT 1",
    order.install_id,
  );
  const until = Number(left?.until ?? 0);
  if (left && until > now) {
    await run(db, "UPDATE subs_entitlements SET plan = ?1, expires_at = ?2 WHERE install_id = ?3 AND source = 'polar' AND expires_at IS NOT NULL", left.plan, until, order.install_id);
  } else {
    await run(db, "UPDATE subs_entitlements SET expires_at = ?1 WHERE install_id = ?2 AND source = 'polar' AND expires_at IS NOT NULL", now, order.install_id);
  }
  await run(db, "UPDATE app_sub_orders SET status = CASE WHEN status IN ('revoked', 'failed') THEN status ELSE 'canceled' END, canceled_at = COALESCE(canceled_at, ?1), note = 'refunded' WHERE id = ?2", now, order.id);
  try {
    if (order.sub_ref) await polar.cancelSubscription(env, order.sub_ref);
  } catch {
    await run(db, "UPDATE app_sub_orders SET note = 'refunded_cancel_failed' WHERE id = ?1", order.id);
  }
  return { result: "refunded" };
}

/** cron: заказы pending старше суток → expired (подписка Polar и пакеты). */
export async function expireAppOrders(env, now = Date.now()) {
  const res = await run(env.DB, "UPDATE app_sub_orders SET status = 'expired' WHERE status = 'pending' AND created_at < ?1", now - 24 * HOUR);
  const packs = await ifTable(() => run(env.DB, "UPDATE app_pack_orders SET status = 'expired' WHERE status = 'pending' AND created_at < ?1", now - 24 * HOUR));
  return changes(res) + changes(packs);
}
