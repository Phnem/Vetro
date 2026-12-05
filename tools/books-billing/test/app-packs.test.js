// Подписка приложения пакетами lava.top и USDT (src/app-subs.js, schema/billing-004-app-packs.sql). Polar-ветка проверяется в app-subs.test.js.
import assert from "node:assert/strict";
import { test } from "node:test";
import { appPackPriceMinor } from "../src/pricing.js";
import { sortObject } from "../src/providers/usdt.js";
import { hmacSha512Hex } from "../src/signing.js";
import { call, makeEnv, T0 } from "./helpers.js";

const DAY = 86_400_000;
const te = new TextEncoder();
const TOKEN_SECRET = "app-token-secret";
const LAVA_SECRET = "lava-webhook-secret";
const IPN_SECRET = "ipn-secret";
const INSTALL = "inst_pack_1";
const INVOICE = "11111111-1111-4111-8111-111111111111";
const INVOICE_2 = "22222222-2222-4222-8222-222222222222";
const INVOICE_3 = "33333333-3333-4333-8333-333333333333";

// Идентификаторы из заказа владельца (lava.top, офферы приложения).
const APP_OFFERS = {
  pro: { 30: "c8313346-a1d1-4d7d-b66f-ab9baf9e0852", 90: "b275ca55-c38e-4ede-8ec1-0e37aac916cd", 180: "27fa24e6-daec-44c7-9651-0f7770943842", 365: "1089f376-2bb3-431e-8b2a-e68728a642a8" },
  ultra: { 30: "fa98f294-589c-4e0e-a336-ecc1090bb3bd", 90: "ac022aaf-edb0-44b6-8c2a-ddda479ed0b6", 180: "a021dbef-030d-45a7-9681-3167596f0116", 365: "bfd56aee-ede1-4bd8-a21a-4f049318e1ad" },
};

const b64url = (bytes) => Buffer.from(bytes).toString("base64").replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
async function appToken(installId = INSTALL) {
  const payload = b64url(te.encode(JSON.stringify({ i: installId, e: Math.floor((T0 + 3600_000) / 1000) })));
  const key = await crypto.subtle.importKey("raw", te.encode(TOKEN_SECRET), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return `va_${payload}.${b64url(new Uint8Array(await crypto.subtle.sign("HMAC", key, te.encode(payload))))}`;
}

const packEnv = (extra = {}) =>
  makeEnv({
    BILLING_MODE: "live",
    MOCK_WEBHOOK_SECRET: undefined,
    APP_TOKEN_SECRET: TOKEN_SECRET,
    LAVA_API_KEY: "lava_api_key_test",
    LAVA_WEBHOOK_SECRET: LAVA_SECRET,
    LAVA_APP_OFFERS: JSON.stringify(APP_OFFERS),
    NOWPAYMENTS_API_KEY: "np_api_key_test",
    NOWPAYMENTS_IPN_SECRET: IPN_SECRET,
    ...extra,
  });

async function withFetch(handler, fn) {
  const calls = [];
  const original = globalThis.fetch;
  globalThis.fetch = async (url, init) => {
    calls.push({ url: String(url), init, body: init?.body ? JSON.parse(init.body) : null });
    return handler(String(url), init);
  };
  try {
    return await fn(calls);
  } finally {
    globalThis.fetch = original;
  }
}
const reply = (data, status = 200) => new Response(JSON.stringify(data), { status, headers: { "content-type": "application/json" } });
const lavaOk = (id = INVOICE) => () => reply({ id, paymentUrl: "https://pay.lava.top/x" }, 201);
let usdtSeq = 5000;
const usdtOk = () => reply({ id: ++usdtSeq, invoice_url: "https://nowpayments.io/payment/?iid=1" });

async function start(env, json, { token, installId, fetchHandler } = {}) {
  let res;
  let calls;
  await withFetch(fetchHandler ?? (json.method === "usdt" ? usdtOk : lavaOk()), async (c) => {
    res = await call(env, "/v1/billing/app/checkout", { method: "POST", json, headers: { authorization: `Bearer ${token ?? (await appToken(installId))}` } });
    calls = c;
  });
  return { res, calls };
}
const lavaBuy = (env, plan = "pro", days = 90, over = {}, opts) => start(env, { plan, method: "lava", days, email: "Buyer@Example.com ", lang: "ru", ...over }, opts);
const usdtBuy = (env, plan = "pro", days = 90, over = {}, opts) => start(env, { plan, method: "usdt", days, ...over }, opts);

const lavaHook = (env, body, key = LAVA_SECRET, now = T0) => call(env, "/v1/billing/webhook/lava", { method: "POST", json: body, headers: key === null ? {} : { "x-api-key": key }, now });
const lavaPaid = (ref, over = {}) => ({ eventType: "payment.success", status: "completed", contractId: INVOICE, amount: 14, currency: "USD", clientUtm: { utm_content: ref }, ...over });
const lavaRefund = (parent = INVOICE) => ({ eventType: "refund.success", data: { parent_invoice_id: parent } });
async function usdtHook(env, body, now = T0) {
  const raw = JSON.stringify(body);
  const sig = await hmacSha512Hex(IPN_SECRET, JSON.stringify(sortObject(body)));
  return call(env, "/v1/billing/webhook/usdt", { method: "POST", raw, headers: { "x-nowpayments-sig": sig }, now });
}
const usdtFinished = (ref, over = {}) => ({ order_id: ref, payment_id: 777, payment_status: "finished", price_amount: 14, price_currency: "usd", ...over });

const entitlement = (env, id = INSTALL) => env.sqlite.prepare("SELECT * FROM subs_entitlements WHERE install_id = ?").get(id);
const packRow = (env, ref) => env.sqlite.prepare("SELECT * FROM app_pack_orders WHERE order_ref = ?").get(ref);

async function paidLava(env, plan = "pro", days = 90, invoice = INVOICE, now = T0) {
  const { res } = await lavaBuy(env, plan, days, {}, { fetchHandler: lavaOk(invoice) });
  assert.equal(res.status, 200, JSON.stringify(res.data));
  const amount = appPackPriceMinor(plan, days) / 100;
  const out = await lavaHook(env, lavaPaid(res.data.orderId, { contractId: invoice, amount }), LAVA_SECRET, now);
  assert.equal(out.data.result, "activated", JSON.stringify(out.data));
  return res.data.orderId;
}

test("the app pack grid matches the lava.top offers: Pro $5/$14/$26/$49, Ultra $10/$28/$53/$98", () => {
  assert.deepEqual([30, 90, 180, 365].map((d) => appPackPriceMinor("pro", d)), [500, 1400, 2600, 4900]);
  assert.deepEqual([30, 90, 180, 365].map((d) => appPackPriceMinor("ultra", d)), [1000, 2800, 5300, 9800]);
  for (const bad of [["basic", 30], ["pro", 7], ["__proto__", 30], ["pro", "constructor"]]) assert.equal(appPackPriceMinor(...bad), null, String(bad));
});

test("health lists which app payment methods work", async () => {
  const body = (await call(packEnv(), "/v1/billing/health")).data;
  assert.equal(body.appSubs, true);
  assert.deepEqual(body.appMethods, { card: false, lava: true, usdt: true });
  assert.deepEqual((await call(packEnv({ LAVA_APP_OFFERS: undefined }), "/v1/billing/health")).data.appMethods, { card: false, lava: false, usdt: true });
  assert.deepEqual((await call(packEnv({ NOWPAYMENTS_API_KEY: undefined }), "/v1/billing/health")).data.appMethods, { card: false, lava: true, usdt: false });
  assert.deepEqual((await call(packEnv({ APP_TOKEN_SECRET: undefined }), "/v1/billing/health")).data.appMethods, { card: false, lava: false, usdt: false });
  assert.deepEqual((await call(packEnv({ BILLING_MODE: "test" }), "/v1/billing/health")).data.appMethods, { card: false, lava: false, usdt: false });
});

test("a method that is unknown, switched off or sold in test mode is refused", async () => {
  assert.equal((await start(packEnv(), { plan: "pro", method: "paypal", days: 30 })).res.status, 400);
  assert.equal((await start(packEnv(), { plan: "pro", method: 5, days: 30 })).res.status, 400);
  assert.equal((await lavaBuy(packEnv({ LAVA_APP_OFFERS: undefined }))).res.status, 503);
  assert.equal((await usdtBuy(packEnv({ NOWPAYMENTS_IPN_SECRET: undefined }))).res.status, 503);
  assert.equal((await lavaBuy(packEnv({ BILLING_MODE: "test" }))).res.status, 503);
  // карта без товаров Polar приложения недоступна, даже когда пакеты работают
  assert.equal((await start(packEnv(), { plan: "pro", method: "card" })).res.status, 503);
  assert.equal((await start(packEnv(), { plan: "pro" })).res.status, 503);
});

test("a pack checkout needs a valid install token, plan, term and (for lava.top) an e-mail", async () => {
  const env = packEnv();
  assert.equal((await lavaBuy(env, "pro", 90, {}, { token: "va_bad.sig" })).res.status, 401);
  for (const plan of ["basic", "free", "__proto__", 5]) assert.equal((await lavaBuy(env, plan)).res.status, 400, String(plan));
  for (const days of [0, 7, 31, "90", null]) assert.equal((await lavaBuy(env, "pro", days)).res.status, 400, String(days));
  for (const email of [undefined, "", "nobody", "a@b", 12, "a b@c.de"]) {
    const { res } = await lavaBuy(env, "pro", 90, { email });
    assert.equal(res.status, 400, String(email));
    assert.deepEqual(res.data, { error: "bad_field", field: "email" });
  }
  assert.equal((await usdtBuy(env, "pro", 90, { email: undefined })).res.status, 200, "NOWPayments needs no e-mail");
  assert.equal(env.sqlite.prepare("SELECT COUNT(*) AS n FROM app_pack_orders").get().n, 1, "refused requests leave no order");
});

test("the price comes from the server grid; a wrong expectedAmountUsd is a mismatch", async () => {
  const env = packEnv();
  assert.deepEqual((await lavaBuy(env, "pro", 90, { expectedAmountUsd: 13 })).res.data, { error: "price_mismatch" });
  assert.equal((await lavaBuy(env, "pro", 90, { expectedAmountUsd: "14" })).res.status, 400);
  const ok = await lavaBuy(env, "ultra", 365, { expectedAmountUsd: 98 });
  assert.equal(ok.res.status, 200);
  assert.equal(packRow(env, ok.res.data.orderId).amount_minor, 9800);
});

test("a lava.top checkout uses the app offer for that plan and term and remembers the invoice", async () => {
  const env = packEnv();
  for (const [plan, days] of [["pro", 30], ["pro", 365], ["ultra", 90], ["ultra", 180]]) {
    const { res, calls } = await lavaBuy(env, plan, days);
    assert.equal(res.status, 200, JSON.stringify(res.data));
    assert.match(res.data.orderId, /^aso_[0-9a-f]{32}$/);
    assert.equal(res.data.url, "https://pay.lava.top/x");
    assert.equal(calls.length, 1);
    assert.equal(calls[0].url, "https://gate.lava.top/api/v3/invoice");
    assert.equal(calls[0].init.headers["X-Api-Key"], "lava_api_key_test");
    const b = calls[0].body;
    assert.equal(b.offerId, APP_OFFERS[plan][days]);
    assert.equal(b.email, "buyer@example.com");
    assert.equal(b.periodicity, "ONE_TIME");
    assert.equal(b.buyerLanguage, "RU");
    assert.equal(b.clientUtm.utm_content, res.data.orderId);
    assert.equal(b.successful_return_url, `https://vetrostudio.bid/subscription.html?app_order=${res.data.orderId}`);
    const row = packRow(env, res.data.orderId);
    assert.deepEqual([row.install_id, row.plan, row.days, row.provider, row.amount_minor, row.status, row.session_ref], [INSTALL, plan, days, "lava", appPackPriceMinor(plan, days), "pending", INVOICE]);
    env.sqlite.prepare("UPDATE app_pack_orders SET session_ref = NULL").run(); // фейк lava.top отдаёт один и тот же id инвойса: освобождаем его для следующего заказа
  }
});

test("a lava.top term without an app offer is a bad combination, not an unavailable method", async () => {
  const offers = { pro: { 90: APP_OFFERS.pro[90] } };
  const { res } = await lavaBuy(packEnv({ LAVA_APP_OFFERS: JSON.stringify(offers) }), "pro", 30);
  assert.deepEqual(res.data, { error: "bad_method" });
});

test("a NOWPayments checkout carries the server price and our order number", async () => {
  const env = packEnv();
  const { res, calls } = await usdtBuy(env, "ultra", 180);
  assert.equal(res.status, 200, JSON.stringify(res.data));
  assert.equal(res.data.url, "https://nowpayments.io/payment/?iid=1");
  assert.equal(calls[0].url, "https://api.nowpayments.io/v1/invoice");
  const b = calls[0].body;
  assert.equal(b.price_amount, 53);
  assert.equal(b.price_currency, "usd");
  assert.equal(b.order_id, res.data.orderId);
  assert.equal(b.order_description, "Vetro app ultra, 180 days");
  assert.match(b.ipn_callback_url, /\/v1\/billing\/webhook\/usdt$/);
  const row = packRow(env, res.data.orderId);
  assert.equal(row.provider, "usdt");
  assert.match(row.session_ref, /^\d+$/);
});

test("a provider failure closes the order and answers 502", async () => {
  for (const handler of [() => reply({ e: 1 }, 500), () => reply({ id: "x" }, 201), () => reply({ id: "x", paymentUrl: "http://insecure.example/x" }, 201)]) {
    const env = packEnv();
    const { res } = await lavaBuy(env, "pro", 90, {}, { fetchHandler: handler });
    assert.equal(res.status, 502);
    const row = env.sqlite.prepare("SELECT status, note FROM app_pack_orders").get();
    assert.equal(row.status, "failed");
    assert.match(row.note, /^provider_error/);
  }
});

test("an install is limited to a few new pack orders per hour", async () => {
  const env = packEnv();
  for (let i = 0; i < 5; i++) assert.equal((await usdtBuy(env)).res.status, 200);
  assert.equal((await usdtBuy(env)).res.status, 429);
});

test("a lava.top payment turns on the plan for the paid days and issues no API key", async () => {
  const env = packEnv();
  const ref = await paidLava(env, "pro", 90);
  const e = entitlement(env);
  assert.deepEqual([e.plan, e.source, e.expires_at], ["pro", "lava", T0 + 90 * DAY]);
  const row = packRow(env, ref);
  assert.equal(row.status, "paid");
  assert.equal(row.provider_ref, INVOICE);
  assert.equal(row.applied_at, T0);
  assert.equal(env.sqlite.prepare("SELECT COUNT(*) AS n FROM api_keys").get().n, 0);
  assert.equal(env.sqlite.prepare("SELECT COUNT(*) AS n FROM web_orders").get().n, 0);
});

test("a NOWPayments payment turns on the plan, and only a finished one does", async () => {
  const env = packEnv();
  const { res } = await usdtBuy(env, "pro", 90);
  const ref = res.data.orderId;
  assert.equal((await usdtHook(env, usdtFinished(ref, { payment_status: "confirming" }))).data.result, "ignored");
  assert.equal(entitlement(env), undefined);
  const out = await usdtHook(env, usdtFinished(ref));
  assert.equal(out.data.result, "activated", JSON.stringify(out.data));
  assert.deepEqual([entitlement(env).plan, entitlement(env).source, entitlement(env).expires_at], ["pro", "usdt", T0 + 90 * DAY]);
});

test("a repeated delivery of the same payment changes nothing", async () => {
  const env = packEnv();
  const ref = await paidLava(env);
  const before = entitlement(env);
  const again = await lavaHook(env, lavaPaid(ref), LAVA_SECRET, T0 + DAY);
  assert.equal(again.data.result, "duplicate");
  assert.deepEqual(entitlement(env), before);
});

test("a wrong amount or currency rejects the order and grants nothing", async () => {
  for (const [note, over] of [["mismatch_amount", { amount: 5 }], ["mismatch_amount", { amount: 14.01 }], ["mismatch_currency", { currency: "RUB" }]]) {
    const env = packEnv();
    const { res } = await lavaBuy(env, "pro", 90);
    const out = await lavaHook(env, lavaPaid(res.data.orderId, over));
    assert.equal(out.data.result, "rejected", note);
    assert.equal(entitlement(env), undefined, note);
    assert.equal(packRow(env, res.data.orderId).note, note);
    assert.equal(packRow(env, res.data.orderId).status, "failed");
  }
});

test("a payment id that already belongs to another order is rejected and grants nothing", async () => {
  const env = packEnv();
  await paidLava(env, "pro", 90, INVOICE);
  const before = entitlement(env);
  const { res } = await usdtBuy(env, "pro", 90);
  // тот же id платежа, что уже учтён у заказа lava.top: UNIQUE(provider_ref) не даёт выдать срок второй раз
  const out = await usdtHook(env, usdtFinished(res.data.orderId, { payment_id: INVOICE }));
  assert.equal(out.data.result, "rejected", JSON.stringify(out.data));
  assert.equal(packRow(env, res.data.orderId).note, "duplicate_payment_ref");
  assert.equal(packRow(env, res.data.orderId).status, "failed");
  assert.deepEqual(entitlement(env), before);
});

test("an event with a foreign order reference or a wrong key grants nothing", async () => {
  const env = packEnv();
  const { res } = await lavaBuy(env);
  assert.equal((await lavaHook(env, lavaPaid(res.data.orderId), "wrong")).status, 401);
  assert.equal((await lavaHook(env, lavaPaid(res.data.orderId), null)).status, 401);
  const unknown = await lavaHook(env, lavaPaid("aso_" + "0".repeat(32), { contractId: INVOICE_2 }));
  assert.equal(unknown.data.result, "unknown_order");
  // номер заказа верный, но инвойс другой: это чужое событие
  const swapped = await lavaHook(env, lavaPaid(res.data.orderId, { contractId: INVOICE_2 }));
  assert.equal(swapped.data.result, "unknown_order");
  assert.equal(entitlement(env), undefined);
});

test("a USDT payment for another provider's order reference is not applied", async () => {
  const env = packEnv();
  const { res } = await lavaBuy(env);
  const out = await usdtHook(env, usdtFinished(res.data.orderId));
  assert.equal(out.data.result, "unknown_order");
  assert.equal(entitlement(env), undefined);
});

test("packs add up: the next one counts from the end of the current term", async () => {
  const env = packEnv();
  await paidLava(env, "pro", 90, INVOICE, T0);
  await paidLava(env, "pro", 30, INVOICE_2, T0 + 10 * DAY);
  assert.equal(entitlement(env).expires_at, T0 + 120 * DAY);
});

test("a pack bought after the term has run out counts from now", async () => {
  const env = packEnv();
  await paidLava(env, "pro", 30, INVOICE, T0);
  await paidLava(env, "pro", 30, INVOICE_2, T0 + 100 * DAY);
  assert.equal(entitlement(env).expires_at, T0 + 130 * DAY);
});

test("another plan cannot be stacked on a running term, but can be bought once it ends", async () => {
  const env = packEnv();
  await paidLava(env, "pro", 365, INVOICE);
  const refused = await lavaBuy(env, "ultra", 30, {}, { fetchHandler: lavaOk(INVOICE_2) });
  assert.equal(refused.res.status, 409);
  assert.deepEqual(refused.res.data, { error: "plan_conflict", current: "pro" });
  assert.equal((await lavaBuy(env, "pro", 30, {}, { fetchHandler: lavaOk(INVOICE_2) })).res.status, 200, "the same plan extends");
  env.sqlite.prepare("UPDATE subs_entitlements SET expires_at = ? WHERE install_id = ?").run(T0 - 1, INSTALL);
  assert.equal((await lavaBuy(env, "ultra", 30, {}, { fetchHandler: lavaOk(INVOICE_3) })).res.status, 200, "an ended term does not block");
});

test("a pack is refused while a Polar subscription is billing", async () => {
  const env = packEnv();
  env.sqlite.prepare("INSERT INTO app_sub_orders (order_ref, install_id, plan, provider, amount_minor, status, created_at) VALUES ('aso_" + "a".repeat(32) + "', ?, 'pro', 'polar', 500, 'active', ?)").run(INSTALL, T0);
  const { res } = await usdtBuy(env);
  assert.equal(res.status, 409);
  assert.equal(res.data.error, "subscription_active");
});

test("a refund takes back that pack's days and a second delivery does nothing", async () => {
  const env = packEnv();
  const first = await paidLava(env, "pro", 30, INVOICE, T0);
  await paidLava(env, "pro", 90, INVOICE_2, T0);
  assert.equal(entitlement(env).expires_at, T0 + 120 * DAY);
  const out = await lavaHook(env, lavaRefund(INVOICE_2));
  assert.equal(out.data.result, "refunded");
  assert.equal(entitlement(env).expires_at, T0 + 30 * DAY);
  assert.equal(packRow(env, first).status, "paid");
  assert.equal(env.sqlite.prepare("SELECT status FROM app_pack_orders WHERE session_ref = ?").get(INVOICE_2).status, "refunded");
  const again = await lavaHook(env, lavaRefund(INVOICE_2));
  assert.equal(again.data.result, "duplicate");
  assert.equal(entitlement(env).expires_at, T0 + 30 * DAY, "the days are taken back once");
});

test("a refund of the only pack ends access now", async () => {
  const env = packEnv();
  await paidLava(env, "pro", 30, INVOICE, T0);
  const out = await lavaHook(env, lavaRefund(), LAVA_SECRET, T0 + 5 * DAY);
  assert.equal(out.data.result, "refunded");
  assert.equal(entitlement(env).expires_at, T0 + 5 * DAY, "never later than the moment of the refund");
});

test("a USDT refund finds the order by its reference and a refund of an unpaid order is ignored", async () => {
  const env = packEnv();
  const { res } = await usdtBuy(env, "pro", 90);
  const early = await usdtHook(env, usdtFinished(res.data.orderId, { payment_status: "refunded" }));
  assert.equal(early.data.result, "ignored");
  await usdtHook(env, usdtFinished(res.data.orderId));
  const out = await usdtHook(env, usdtFinished(res.data.orderId, { payment_status: "refunded" }), T0 + 2 * DAY);
  assert.equal(out.data.result, "refunded");
  assert.equal(entitlement(env).expires_at, T0 + 2 * DAY);
});

test("an owner-granted entitlement without an end date is not changed by a payment or a refund", async () => {
  const env = packEnv();
  env.sqlite.prepare("INSERT INTO subs_entitlements (install_id, plan, expires_at, source, created_at) VALUES (?, 'ultra', NULL, 'owner', ?)").run(INSTALL, T0);
  assert.equal((await lavaBuy(env, "pro", 30)).res.status, 409, "a different plan is refused outright");
  const ref = await paidLava(env, "ultra", 30);
  assert.deepEqual([entitlement(env).plan, entitlement(env).expires_at, entitlement(env).source], ["ultra", null, "owner"]);
  assert.equal((await lavaHook(env, lavaRefund())).data.result, "refunded");
  assert.deepEqual([entitlement(env).expires_at, entitlement(env).source], [null, "owner"]);
  assert.equal(packRow(env, ref).status, "refunded");
});

test("failed and underpaid events only mark the order", async () => {
  const env = packEnv();
  const a = await lavaBuy(env);
  const out = await lavaHook(env, { eventType: "payment.failed", contractId: INVOICE }, LAVA_SECRET);
  assert.equal(out.data.result, "ignored");
  assert.equal(packRow(env, a.res.data.orderId).status, "failed");
  const b = await usdtBuy(env);
  await usdtHook(env, usdtFinished(b.res.data.orderId, { payment_status: "partially_paid" }));
  const row = packRow(env, b.res.data.orderId);
  assert.deepEqual([row.status, row.note], ["pending", "partially_paid"]);
  assert.equal(entitlement(env), undefined);
});

test("a late payment on an expired order still counts: the money arrived", async () => {
  const env = packEnv();
  const { res } = await lavaBuy(env);
  env.sqlite.prepare("UPDATE app_pack_orders SET status = 'expired'").run();
  const out = await lavaHook(env, lavaPaid(res.data.orderId));
  assert.equal(out.data.result, "activated");
  assert.equal(entitlement(env).expires_at, T0 + 90 * DAY);
});

test("the cron closes pack orders that stayed pending for a day", async () => {
  const { expireAppOrders } = await import("../src/app-subs.js");
  const env = packEnv();
  const { res } = await usdtBuy(env);
  assert.equal(await expireAppOrders(env, T0 + 2 * DAY), 1);
  assert.equal(packRow(env, res.data.orderId).status, "expired");
});

test("the order page reports the state of a pack order without exposing the install", async () => {
  const env = packEnv();
  const { res } = await lavaBuy(env, "ultra", 180);
  const ref = res.data.orderId;
  const pending = await call(env, `/v1/billing/app/order/${ref}`);
  assert.deepEqual(pending.data, { status: "pending", paid: false, plan: "ultra", days: 180, method: "lava" });
  await lavaHook(env, lavaPaid(ref, { amount: 53 }));
  const paid = await call(env, `/v1/billing/app/order/${ref}`);
  assert.deepEqual(paid.data, { status: "paid", paid: true, plan: "ultra", days: 180, method: "lava" });
  assert.ok(!paid.text.includes(INSTALL));
  assert.equal((await call(env, "/v1/billing/app/order/aso_" + "f".repeat(32))).status, 404);
  assert.equal((await call(env, "/v1/billing/app/order/not-a-ref")).status, 404);
  assert.equal((await call(env, `/v1/billing/app/order/${ref}`, { method: "POST" })).status, 405);
});

test("the order page also answers for a Polar order", async () => {
  const env = packEnv();
  env.sqlite.prepare("INSERT INTO app_sub_orders (order_ref, install_id, plan, provider, amount_minor, status, created_at) VALUES ('aso_" + "b".repeat(32) + "', ?, 'pro', 'polar', 500, 'active', ?)").run(INSTALL, T0);
  const out = await call(env, "/v1/billing/app/order/aso_" + "b".repeat(32));
  assert.deepEqual(out.data, { status: "active", paid: true, plan: "pro", method: "card" });
});

test("before the migration the pack table is missing: API-key flows and the order page keep working", async () => {
  const env = packEnv();
  env.sqlite.exec("DROP TABLE app_pack_orders");
  // событие lava.top для ключей API идёт в issue.js, а не падает на отсутствующей таблице
  const out = await lavaHook(env, lavaPaid("ord_" + "c".repeat(32)));
  assert.equal(out.status, 200);
  assert.equal(out.data.result, "unknown_order");
  assert.equal((await call(env, "/v1/billing/app/order/aso_" + "d".repeat(32))).status, 404);
});

test("two orders of different plans made before the first payment cannot stack: the second payment is held for a refund", async () => {
  const env = packEnv();
  const pro = await lavaBuy(env, "pro", 30, {}, { fetchHandler: lavaOk(INVOICE) });
  const ultra = await lavaBuy(env, "ultra", 30, {}, { fetchHandler: lavaOk(INVOICE_2) });
  assert.equal(pro.res.status, 200);
  assert.equal(ultra.res.status, 200, "no term exists yet, so checkout lets both through");
  assert.equal((await lavaHook(env, lavaPaid(pro.res.data.orderId, { amount: 5 }))).data.result, "activated");
  const second = await lavaHook(env, lavaPaid(ultra.res.data.orderId, { contractId: INVOICE_2, amount: 10 }));
  assert.equal(second.data.result, "rejected");
  assert.deepEqual([entitlement(env).plan, entitlement(env).expires_at], ["pro", T0 + 30 * DAY], "the running Pro term is untouched");
  const held = packRow(env, ultra.res.data.orderId);
  assert.deepEqual([held.status, held.note, held.applied_at], ["paid", "plan_conflict", null]);
  // повтор доставки и возврат такого заказа ничего не меняют в правах
  assert.equal((await lavaHook(env, lavaPaid(ultra.res.data.orderId, { contractId: INVOICE_2, amount: 10 }))).data.result, "duplicate");
  assert.equal((await lavaHook(env, lavaRefund(INVOICE_2))).data.result, "ignored");
  assert.equal(entitlement(env).expires_at, T0 + 30 * DAY);
});

test("a second payment of another plan is applied once the first term has ended", async () => {
  const env = packEnv();
  const pro = await lavaBuy(env, "pro", 30, {}, { fetchHandler: lavaOk(INVOICE) });
  const ultra = await lavaBuy(env, "ultra", 30, {}, { fetchHandler: lavaOk(INVOICE_2) });
  await lavaHook(env, lavaPaid(pro.res.data.orderId, { amount: 5 }));
  const later = await lavaHook(env, lavaPaid(ultra.res.data.orderId, { contractId: INVOICE_2, amount: 10 }), LAVA_SECRET, T0 + 31 * DAY);
  assert.equal(later.data.result, "activated");
  assert.deepEqual([entitlement(env).plan, entitlement(env).expires_at], ["ultra", T0 + 61 * DAY]);
});

test("events of API-key orders are not taken over by the pack handler", async () => {
  const env = packEnv();
  const out = await lavaHook(env, lavaPaid("ord_" + "e".repeat(32), { contractId: INVOICE_2 }));
  assert.equal(out.data.result, "unknown_order");
  assert.equal(env.sqlite.prepare("SELECT COUNT(*) AS n FROM subs_entitlements").get().n, 0);
});
