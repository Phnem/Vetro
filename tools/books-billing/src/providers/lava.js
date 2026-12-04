// Переходник lava.top (method lava): разовые предоплаченные пакеты на 30 / 90 / 180 / 365 дней без автопродления.
// API v3 (https://gate.lava.top/docs): инвойс создаётся POST /api/v3/invoice с заголовком X-Api-Key, ответ 201 содержит id контракта и paymentUrl.
// Вебхук lava.top авторизуется заголовком X-Api-Key (значение задаётся в настройках вебхука на стороне lava.top).
//
// Настройка:
//   LAVA_API_KEY          ключ API lava.top                                      (секрет)
//   LAVA_WEBHOOK_SECRET   значение, которое lava.top присылает в X-Api-Key        (секрет)
//   LAVA_OFFERS           JSON {"basic":{"90":"<offerId>",...},"pro":{...},"ultra":{...}}  (не секрет, [vars])
// Вебхук в lava.top: https://billing.vetrostudio.bid/v1/billing/webhook/lava, событие «Успешная оплата» (лучше и неуспешная, и возвраты).
//
// Особенности lava.top, из-за которых адаптер устроен так:
//  • В payment.success нет offerId и нашего номера заказа, только contractId (= id инвойса) и сумма. Поэтому id инвойса запоминается при создании
//    (web_orders.session_ref) и заказ находится по нему; номер заказа дополнительно кладётся в clientUtm.utm_content.
//  • Тариф в вебхуке не указан (tierUnknown): его определяет заказ, а правильность цены подтверждает сверка суммы и валюты.
//  • Минимальная цена в lava.top выше $3, поэтому Basic на 30 дней там не продаётся: supports() = false → 400 bad_method (сайт скрывает кнопку).
//  • Возвраты: refund.success и chargeback.initiated несут parent_invoice_id = id исходного инвойса → событие refunded по нему же.
//  • Ответ вебхука 4xx/5xx lava.top повторяет до 19 раз, поэтому неверная подпись даёт 401, а неизвестные события подтверждаются 200.
import { timingSafeEqualStr } from "../signing.js";

const API = "https://gate.lava.top/api/v3/invoice";

/** Карта офферов из переменной LAVA_OFFERS: { tier: { days: offerId } }. Битый JSON = пустая карта (провайдер не настроен). */
export function parseOffers(env) {
  try {
    const m = JSON.parse(env.LAVA_OFFERS ?? "{}");
    return m && typeof m === "object" ? m : {};
  } catch {
    return {};
  }
}

const offerFor = (env, tier, days) => {
  const row = parseOffers(env)[tier];
  const id = row && typeof row === "object" ? row[String(days)] : undefined;
  return typeof id === "string" && id ? id : null;
};

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const num = (v) => (typeof v === "number" && Number.isFinite(v) ? v : Number(v));

/** Событие lava.top → событие движка. Всё лишнее (подписки, неизвестные типы) = { type: "ignore" }. */
export function mapEvent(body) {
  const type = body?.eventType ?? body?.event_type;
  switch (type) {
    case "payment.success": {
      if (body.status !== "completed" || typeof body.contractId !== "string") return { type: "ignore" };
      const utm = body.clientUtm?.utm_content;
      return {
        type: "paid",
        sessionRef: body.contractId,
        checkoutRef: typeof utm === "string" && /^ord_[0-9a-f]{32}$/.test(utm) ? utm : undefined,
        providerRef: body.contractId,
        amountMinor: Math.round(num(body.amount) * 100),
        currency: String(body.currency ?? "").toUpperCase(),
        tierUnknown: true,
      };
    }
    case "payment.failed":
      return typeof body.contractId === "string" ? { type: "failed", sessionRef: body.contractId } : { type: "ignore" };
    case "refund.success":
    case "chargeback.initiated": {
      const parent = body.data?.parent_invoice_id;
      return typeof parent === "string" && UUID.test(parent) ? { type: "refunded", sessionRef: parent } : { type: "ignore" };
    }
    default:
      return { type: "ignore" };
  }
}

export function makeLava(fetchImpl = (...args) => globalThis.fetch(...args)) {
  return {
    name: "lava",

    configured(env) {
      return Boolean(env.LAVA_API_KEY && env.LAVA_WEBHOOK_SECRET && Object.keys(parseOffers(env)).length > 0);
    },

    /** Продаётся ли этот тариф на этот срок через lava.top. */
    supports(env, { tier, days }) {
      return offerFor(env, tier, days) !== null;
    },

    async createCheckout(env, { order, customer, returnUrl }) {
      const offerId = offerFor(env, order.tier, order.days);
      if (!offerId) throw new Error("lava_no_offer");
      const res = await fetchImpl(API, {
        method: "POST",
        headers: { "X-Api-Key": env.LAVA_API_KEY, "content-type": "application/json", accept: "application/json" },
        body: JSON.stringify({
          email: customer.email,
          offerId,
          currency: "USD",
          periodicity: "ONE_TIME",
          buyerLanguage: customer.language === "ru" ? "RU" : "EN",
          clientUtm: { utm_source: "vetro", utm_content: order.checkout_ref },
          successful_return_url: returnUrl,
          failure_return_url: returnUrl,
          cancel_return_url: returnUrl,
        }),
      });
      if (!res.ok) throw new Error(`lava_http_${res.status}: ${(await res.text().catch(() => "")).slice(0, 160)}`);
      const data = await res.json();
      if (typeof data?.paymentUrl !== "string" || typeof data?.id !== "string") throw new Error("lava_no_url");
      return { url: data.paymentUrl, sessionRef: data.id };
    },

    /** Подлинность: X-Api-Key совпадает с LAVA_WEBHOOK_SECRET (сравнение за постоянное время). null = не наш запрос. */
    async parseWebhook(request, rawBody, env) {
      if (!env.LAVA_WEBHOOK_SECRET || !timingSafeEqualStr(request.headers.get("x-api-key"), env.LAVA_WEBHOOK_SECRET)) return null;
      return mapEvent(JSON.parse(rawBody));
    },
  };
}

export const lava = makeLava();
