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
// VETRO-TAIL[app-sub-provider]: второй провайдер подписки приложения (например, Google Play Billing) = ещё один вход, который вызывает
// те же applyPaid / applyRefund; права по-прежнему пишутся только в subs_entitlements.
import { ApiError, RETURN_BASE, isTest, json, limited, readBody } from "./http.js";
import { polar } from "./providers/polar.js";

export const APP_PLANS = { pro: { amountMinor: 500 }, ultra: { amountMinor: 1000 } };
export const APP_GRACE_MS = 86_400_000; // продление приходит вебхуком не в ту же секунду: доступ не гаснет на это время
export const APP_FALLBACK_PERIOD_MS = 31 * 86_400_000; // конец периода неизвестен (событие без subscription.current_period_end)
export const ORDERS_PER_INSTALL_HOUR = 5;
const HOUR = 3_600_000;
const BODY_LIMIT = 4 * 1024;

const te = new TextEncoder();
const one = (db, sql, ...args) => db.prepare(sql).bind(...args).first();
const run = (db, sql, ...args) => db.prepare(sql).bind(...args).run();
const changes = (res) => Number(res?.meta?.changes ?? 0);

export const appReturnUrl = (ref) => `${RETURN_BASE}?app_order=${ref}`;

/** Подписку приложения можно продавать: боевой режим, Polar настроен, заданы товары приложения и секрет токенов установки. */
export const appSubsAvailable = (env) => !isTest(env) && Boolean(env.APP_TOKEN_SECRET) && polar.appConfigured(env);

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
  const installId = await installIdFromToken(env.APP_TOKEN_SECRET, request.headers.get("authorization"), now);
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

// --- вебхуки ----------------------------------------------------------------------------------------------------------

/**
 * Событие провайдера для подписки приложения. null = это не подписка приложения, событие остаётся за issue.js (ключи API).
 * Иначе { result }: activated | renewed | duplicate | rejected | unknown_order | refunded | ignored.
 */
export async function processAppEvent(env, providerName, event, deps = {}) {
  if (providerName !== "polar" || !event) return null;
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

/** cron: заказы pending старше суток → expired. */
export async function expireAppOrders(env, now = Date.now()) {
  const res = await run(env.DB, "UPDATE app_sub_orders SET status = 'expired' WHERE status = 'pending' AND created_at < ?1", now - 24 * HOUR);
  return changes(res);
}
