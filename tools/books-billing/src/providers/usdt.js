// Переходник usdt (method usdt): разовые пакеты в крипте (стейблкоины), шлюз NOWPayments.
// USDT в сети Solana в NOWPayments не продаётся (в аккаунте есть USDC Solana и USDT в TRC20 / BSC / TON / Arbitrum / Polygon / OP / Celo),
// поэтому монета по умолчанию не фиксируется: покупатель сам выбирает любую включённую монету на странице оплаты.
//
// Настройка:
//   NOWPAYMENTS_API_KEY       ключ API (заголовок x-api-key)                         (секрет)
//   NOWPAYMENTS_IPN_SECRET    IPN-секрет (подпись уведомлений)                       (секрет)
//   NOWPAYMENTS_PAY_CURRENCY  необязательно: код монеты (например "usdcsol"), тогда выбора у покупателя нет ([vars], не секрет)
// Адрес IPN передаётся в каждом инвойсе (https://billing.vetrostudio.bid/v1/billing/webhook/usdt), в кабинете его настраивать не нужно.
//
// Как это устроено (документация NOWPayments):
//  • Инвойс: POST https://api.nowpayments.io/v1/invoice → { id, invoice_url }. Цена в USD, оплата в pay_currency; фиксированный курс на 10 минут,
//    комиссии сети и шлюза платит покупатель (is_fee_paid_by_user), поэтому нам приходит ровно цена пакета.
//  • IPN: подпись HMAC-SHA512 от JSON с рекурсивно отсортированными по ключам полями, ключ = IPN-секрет, hex в заголовке x-nowpayments-sig.
//  • Наш номер заказа уходит в order_id и возвращается в каждом уведомлении, по нему заказ и находится (id инвойса не используется).
//  • Ключ выдаётся только по payment_status = finished (средства дошли до кошелька). waiting / confirming / confirmed / sending ждут.
//    partially_paid (недоплата) ключ не открывает: заказ получает пометку partially_paid, владелец решает вручную.
//    failed / expired закрывают заказ. USDT не возвращается автоматически (политика): событие refunded пришло бы только после ручного возврата.
//  • Сумма сверяется по price_amount и price_currency из уведомления с суммой заказа (цена пакета считается сервером).
import { BILLING_BASE } from "../http.js";
import { hmacSha512Hex, timingSafeEqualStr } from "../signing.js";

const API = "https://api.nowpayments.io/v1/invoice";

/** Рекурсивная сортировка ключей, как в примере NOWPayments (sortObject), для подписи IPN. */
export function sortObject(obj) {
  if (Array.isArray(obj)) return obj.map((v) => (v && typeof v === "object" ? sortObject(v) : v));
  return Object.keys(obj)
    .sort()
    .reduce((acc, k) => {
      acc[k] = obj[k] && typeof obj[k] === "object" ? sortObject(obj[k]) : obj[k];
      return acc;
    }, {});
}

// ord_ — заказы ключей API (web_orders), aso_ — пакеты подписки приложения (app_pack_orders, src/app-subs.js).
const ORDER_REF = /^(ord|aso)_[0-9a-f]{32}$/;

/** Уведомление NOWPayments → событие движка. Всё остальное (ожидание, подтверждение, отправка) = { type: "ignore" }. */
export function mapEvent(body) {
  const checkoutRef = typeof body?.order_id === "string" && ORDER_REF.test(body.order_id) ? body.order_id : undefined;
  if (!checkoutRef) return { type: "ignore" };
  const providerRef = body.payment_id != null ? String(body.payment_id) : undefined;
  switch (body.payment_status) {
    case "finished":
      return {
        type: "paid",
        checkoutRef,
        providerRef,
        amountMinor: Math.round(Number(body.price_amount) * 100),
        currency: String(body.price_currency ?? "").toUpperCase(),
        tierUnknown: true,
      };
    case "partially_paid":
      return { type: "underpaid", checkoutRef };
    case "failed":
    case "expired":
      return { type: "failed", checkoutRef };
    case "refunded":
      return { type: "refunded", checkoutRef, providerRef };
    default:
      return { type: "ignore" };
  }
}

export function makeUsdt(fetchImpl = (...args) => globalThis.fetch(...args)) {
  return {
    name: "usdt",

    configured(env) {
      return Boolean(env.NOWPAYMENTS_API_KEY && env.NOWPAYMENTS_IPN_SECRET);
    },

    async createCheckout(env, { order, returnUrl }) {
      const res = await fetchImpl(API, {
        method: "POST",
        headers: { "x-api-key": env.NOWPAYMENTS_API_KEY, "content-type": "application/json" },
        body: JSON.stringify({
          price_amount: order.amount_minor / 100,
          price_currency: "usd",
          ...(env.NOWPAYMENTS_PAY_CURRENCY ? { pay_currency: env.NOWPAYMENTS_PAY_CURRENCY } : {}),
          order_id: order.checkout_ref,
          order_description: order.description ?? `Vetro API ${order.tier}, ${order.days} days`,
          ipn_callback_url: `${BILLING_BASE}/v1/billing/webhook/usdt`,
          success_url: returnUrl,
          cancel_url: returnUrl,
          partially_paid_url: returnUrl,
          is_fixed_rate: true,
          is_fee_paid_by_user: true,
        }),
      });
      if (!res.ok) throw new Error(`nowpayments_http_${res.status}: ${(await res.text().catch(() => "")).slice(0, 500)}`);
      const data = await res.json();
      if (typeof data?.invoice_url !== "string") throw new Error("nowpayments_no_url");
      return { url: data.invoice_url, sessionRef: data.id != null ? String(data.id) : undefined };
    },

    /** Подпись проверяется по JSON с отсортированными ключами. null = подпись неверна или не задан секрет. */
    async parseWebhook(request, rawBody, env) {
      if (!env.NOWPAYMENTS_IPN_SECRET) return null;
      const body = JSON.parse(rawBody);
      if (body === null || typeof body !== "object") return null;
      const expected = await hmacSha512Hex(env.NOWPAYMENTS_IPN_SECRET, JSON.stringify(sortObject(body)));
      const given = (request.headers.get("x-nowpayments-sig") ?? "").toLowerCase();
      if (!timingSafeEqualStr(given, expected)) return null;
      return mapEvent(body);
    },
  };
}

export const usdt = makeUsdt();
