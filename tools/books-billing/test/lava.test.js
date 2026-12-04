import assert from "node:assert/strict";
import { test } from "node:test";
import { mapEvent, parseOffers } from "../src/providers/lava.js";
import { providerForMethod } from "../src/providers/index.js";
import { call, checkout, getOrderRow, makeEnv } from "./helpers.js";

const DAY = 86_400_000;
const WEBHOOK_SECRET = "lava_whsec_test_secret_value";
const OFFERS = {
  basic: { 90: "71507bdc-47f3-4072-a8c8-10862f4b91c2", 180: "c7d54d33-c4a8-484e-af4c-39035c5da299", 365: "03aee3a8-a5e2-4a47-8fd2-18536c13b664" },
  pro: { 30: "d7f89626-67a4-450d-aa61-31c3ead13ce0", 90: "f309b1b6-b182-49da-b136-6b95f9a1cc16", 180: "2aec92dd-d829-472b-a92c-0ac57e78b7ae", 365: "732073a0-38cc-4443-8822-11370eefc055" },
  ultra: { 30: "31a38384-5601-4225-adff-3fc1929b8412", 90: "e5e2a6b8-8c78-4a7f-a600-ec2ba3c20dfe", 180: "65c19050-20b9-4ac9-919f-ce02577763d4", 365: "53676959-d03d-43d3-b1ac-095525a7e93e" },
};

const lavaEnv = (extra = {}) => makeEnv({ BILLING_MODE: "live", MOCK_WEBHOOK_SECRET: undefined, LAVA_API_KEY: "lava_api_key_test", LAVA_WEBHOOK_SECRET: WEBHOOK_SECRET, LAVA_OFFERS: JSON.stringify(OFFERS), ...extra });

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
const json = (data, status = 200) => new Response(JSON.stringify(data), { status, headers: { "content-type": "application/json" } });

let seq = 0;
const invoice = () => `00000000-0000-4000-8000-${String(++seq).padStart(12, "0")}`;

/** Оформляет заказ через lava.top: lava «создаёт» инвойс с заданным id. */
async function placed(env, over = { plan: "pro", days: 90 }, id = invoice()) {
  let order;
  await withFetch(() => json({ id, status: "new", paymentUrl: `https://app.lava.top/pay/${id}` }, 201), async () => {
    const res = await checkout(env, { method: "lava", ...over });
    assert.equal(res.status, 200, JSON.stringify(res.data));
    order = getOrderRow(env, res.data.orderId);
  });
  return { order, id };
}

const hook = (env, body, key = WEBHOOK_SECRET) => call(env, "/v1/billing/webhook/lava", { method: "POST", json: body, headers: key === null ? {} : { "x-api-key": key } });
const success = (id, over = {}) => ({ eventType: "payment.success", product: { id: "p", title: "Vetro API" }, buyer: { email: "buyer@example.com" }, contractId: id, amount: 20, currency: "USD", timestamp: "2026-11-23T12:00:00Z", status: "completed", errorMessage: "", ...over });
const refund = (id) => ({ event_id: "e1", event_type: "refund.success", created_at: "2026-11-24T00:00:00Z", data: { refund_id: "r1", parent_invoice_id: id, refund_type: "full", initiator: "creator", amount: 20, currency: "USD", customer_email: "buyer@example.com" } });
const count = (env, t) => env.sqlite.prepare(`SELECT COUNT(*) AS n FROM ${t}`).get().n;

test("configured only with the key, the webhook secret and the offer map; supports() knows which tier/period is sold", () => {
  assert.ok(providerForMethod(lavaEnv(), "lava"));
  for (const k of ["LAVA_API_KEY", "LAVA_WEBHOOK_SECRET", "LAVA_OFFERS"]) assert.equal(providerForMethod(lavaEnv({ [k]: undefined }), "lava"), null, k);
  assert.equal(providerForMethod(lavaEnv({ LAVA_OFFERS: "not json" }), "lava"), null);
  assert.equal(providerForMethod(lavaEnv({ LAVA_OFFERS: "{}" }), "lava"), null);
  assert.deepEqual(parseOffers({ LAVA_OFFERS: "[" }), {});
  const p = providerForMethod(lavaEnv(), "lava");
  assert.equal(p.supports(lavaEnv(), { tier: "basic", days: 30 }), false, "basic for 30 days is below lava's minimum price");
  assert.equal(p.supports(lavaEnv(), { tier: "basic", days: 90 }), true);
  assert.equal(p.supports(lavaEnv(), { tier: "ultra", days: 365 }), true);
  assert.equal(p.supports(lavaEnv(), { tier: "app", days: 30 }), false);
  assert.equal(providerForMethod(lavaEnv(), "usdt"), null, "usdt has no adapter yet");
});

test("checkout creates a lava.top invoice for the offer, remembers its id and returns the payment url", async () => {
  const env = lavaEnv();
  const id = invoice();
  await withFetch(() => json({ id, status: "new", paymentUrl: "https://app.lava.top/pay/abc" }, 201), async (calls) => {
    const res = await checkout(env, { method: "lava", plan: "pro", days: 90, lang: "ru", email: "Buyer@Example.com" });
    assert.equal(res.status, 200);
    assert.equal(res.data.url, "https://app.lava.top/pay/abc");
    assert.deepEqual(Object.keys(res.data).sort(), ["orderId", "url"]);
    assert.equal(calls.length, 1);
    assert.equal(calls[0].url, "https://gate.lava.top/api/v3/invoice");
    assert.equal(calls[0].init.method, "POST");
    assert.equal(calls[0].init.headers["X-Api-Key"], "lava_api_key_test");
    const b = calls[0].body;
    assert.equal(b.offerId, OFFERS.pro[90]);
    assert.equal(b.email, "buyer@example.com");
    assert.equal(b.currency, "USD");
    assert.equal(b.periodicity, "ONE_TIME");
    assert.equal(b.buyerLanguage, "RU");
    assert.deepEqual(b.clientUtm, { utm_source: "vetro", utm_content: res.data.orderId });
    const ret = `https://vetrostudio.bid/api.html?order=${res.data.orderId}`;
    assert.deepEqual([b.successful_return_url, b.failure_return_url, b.cancel_return_url], [ret, ret, ret]);
    const order = getOrderRow(env, res.data.orderId);
    assert.equal(order.provider, "lava");
    assert.equal(order.billing, "one_time");
    assert.equal(order.days, 90);
    assert.equal(order.amount_minor, 2000);
    assert.equal(order.session_ref, id);
    assert.equal(order.status, "pending");
  });
});

test("every tier and period uses its own offer; amounts follow the price grid", async () => {
  const env = lavaEnv();
  let n = 0;
  await withFetch(() => json({ id: invoice(), paymentUrl: "https://app.lava.top/pay/x" }, 201), async (calls) => {
    for (const [plan, row] of Object.entries(OFFERS)) {
      for (const days of Object.keys(row)) {
        const res = await checkout(env, { method: "lava", plan, days: Number(days), email: `u${n++}@example.com` });
        assert.equal(res.status, 200, `${plan} ${days}`);
        assert.equal(calls.at(-1).body.offerId, OFFERS[plan][days]);
      }
    }
    assert.equal(calls.length, 11);
  });
});

test("Basic for 30 days is not sold through lava.top: 400 bad_method and nothing is written", async () => {
  const env = lavaEnv();
  await withFetch(() => json({}), async (calls) => {
    const res = await checkout(env, { method: "lava", plan: "basic", days: 30 });
    assert.equal(res.status, 400);
    assert.deepEqual(res.data, { error: "bad_method" });
    assert.equal(calls.length, 0, "lava.top is not even called");
  });
  assert.equal(count(env, "web_orders"), 0);
  assert.equal(count(env, "web_customers"), 0);
});

test("a lava.top error or a reply without paymentUrl is 502 and the order is closed", async () => {
  for (const reply of [() => json({ error: "x" }, 500), () => json({ id: "a" }, 201), () => json({ id: "a", paymentUrl: "http://insecure.example" }, 201)]) {
    const env = lavaEnv();
    await withFetch(reply, async () => {
      const res = await checkout(env, { method: "lava", plan: "pro", days: 90 });
      assert.equal(res.status, 502);
    });
    const row = env.sqlite.prepare("SELECT status, note FROM web_orders").get();
    assert.equal(row.status, "failed");
    assert.match(row.note, /^provider_error: /);
  }
});

test("webhook authorization: only the right X-Api-Key passes; a provider without secrets does not exist", async () => {
  const env = lavaEnv();
  const ping = { eventType: "something.else" };
  assert.equal((await hook(env, ping)).status, 200);
  for (const key of ["wrong", "", null, WEBHOOK_SECRET + "x", WEBHOOK_SECRET.toUpperCase()]) assert.equal((await hook(env, ping, key)).status, 401, String(key));
  assert.equal((await hook(lavaEnv({ LAVA_WEBHOOK_SECRET: undefined }), ping)).status, 404);
});

test("per-event webhook keys: each key authorizes only its own event type; the success key cannot forge failed/refund and vice versa", async () => {
  const FAILED = "lava_whsec_failed_key";
  const REFUND = "lava_whsec_refund_key";
  const env = lavaEnv({ LAVA_WEBHOOK_SECRET_FAILED: FAILED, LAVA_WEBHOOK_SECRET_REFUND: REFUND });
  const id = invoice();
  const failed = { eventType: "payment.failed", contractId: id, status: "failed" };
  // own keys pass
  assert.equal((await hook(env, failed, FAILED)).status, 200);
  assert.equal((await hook(env, refund(id), REFUND)).status, 200);
  assert.equal((await hook(env, { eventType: "chargeback.initiated", data: { parent_invoice_id: id } }, REFUND)).status, 200);
  assert.equal((await hook(env, success(id), WEBHOOK_SECRET)).status, 200);
  // foreign keys do not
  assert.equal((await hook(env, failed, WEBHOOK_SECRET)).status, 401, "success key must not authorize payment.failed");
  assert.equal((await hook(env, failed, REFUND)).status, 401);
  assert.equal((await hook(env, refund(id), WEBHOOK_SECRET)).status, 401, "success key must not authorize refunds");
  assert.equal((await hook(env, refund(id), FAILED)).status, 401);
  assert.equal((await hook(env, success(id), FAILED)).status, 401, "failed key must not forge payment.success");
  assert.equal((await hook(env, success(id), REFUND)).status, 401, "refund key must not forge payment.success");
  assert.equal((await hook(env, { eventType: "something.else" }, FAILED)).status, 401, "unknown events are confirmed only with the main key");
  assert.equal((await hook(env, failed, "wrong")).status, 401);
  assert.equal((await hook(env, failed, null)).status, 401);
});

test("without per-event keys everything is authorized by the main key (backward compatible)", async () => {
  const env = lavaEnv();
  const id = invoice();
  assert.equal((await hook(env, { eventType: "payment.failed", contractId: id })).status, 200);
  assert.equal((await hook(env, refund(id))).status, 200);
});

test("payment.success issues the key for the paid period; the order is found by the invoice id, the tier comes from the order", async () => {
  const env = lavaEnv();
  const { order, id } = await placed(env, { plan: "pro", days: 90 });
  const res = await hook(env, success(id));
  assert.equal(res.status, 200);
  assert.equal(res.data.result, "issued");
  const row = getOrderRow(env, order.checkout_ref);
  assert.equal(row.status, "paid");
  assert.equal(row.provider_ref, id);
  const key = env.sqlite.prepare("SELECT * FROM api_keys").get();
  assert.equal(key.tier, "pro");
  assert.equal(key.owner, `web:${order.customer_id}`);
  assert.equal(key.expires_at, row.paid_at + 90 * DAY);
  assert.equal((await hook(env, success(id))).data.result, "duplicate", "lava retries deliveries: no second key");
  assert.equal(count(env, "api_keys"), 1);
});

test("the amount and currency are checked; other statuses and events are ignored", async () => {
  for (const [over, note] of [[{ amount: 19 }, "mismatch_amount"], [{ amount: 1990 }, "mismatch_amount"], [{ currency: "RUB" }, "mismatch_currency"], [{ currency: "EUR" }, "mismatch_currency"]]) {
    const env = lavaEnv();
    const { order, id } = await placed(env);
    const res = await hook(env, success(id, over));
    assert.equal(res.data.result, "rejected");
    assert.equal(getOrderRow(env, order.checkout_ref).note, note);
    assert.equal(count(env, "api_keys"), 0);
  }
  const env = lavaEnv();
  const { order, id } = await placed(env);
  for (const body of [success(id, { status: "in-progress" }), success(id, { status: "failed" }), { eventType: "subscription.recurring.payment.success", contractId: id }, { eventType: "subscription.cancelled" }, { eventType: "payment.success" }, {}]) {
    const res = await hook(env, body);
    assert.equal(res.status, 200);
    assert.equal(res.data.result, "ignored");
  }
  assert.equal(getOrderRow(env, order.checkout_ref).status, "pending");
  assert.equal((await hook(env, success(invoice()))).data.result, "unknown_order", "an invoice we never created");
});

test("without a stored invoice id the order is found by the number we put into utm_content, but never by a foreign one", async () => {
  const env = lavaEnv();
  const { order, id } = await placed(env);
  env.sqlite.exec("UPDATE web_orders SET session_ref = NULL");
  assert.equal((await hook(env, success(id, { clientUtm: { utm_content: order.checkout_ref } }))).data.result, "issued");
  const env2 = lavaEnv();
  const a = await placed(env2, { plan: "pro", days: 90 });
  const b = await placed(env2, { plan: "ultra", days: 90 });
  const res = await hook(env2, success(a.id, { clientUtm: { utm_content: b.order.checkout_ref } }));
  assert.equal(res.data.result, "issued");
  assert.equal(getOrderRow(env2, a.order.checkout_ref).status, "paid", "the invoice id wins over utm_content");
  assert.equal(getOrderRow(env2, b.order.checkout_ref).status, "pending");
});

test("payment.failed closes a pending order", async () => {
  const env = lavaEnv();
  const { order, id } = await placed(env);
  await hook(env, { eventType: "payment.failed", contractId: id, status: "failed", errorMessage: "declined" });
  const row = getOrderRow(env, order.checkout_ref);
  assert.equal(row.status, "failed");
  assert.equal(row.note, "provider_failed");
});

test("refund.success and chargeback.initiated revoke the key through the parent invoice id", async () => {
  for (const make of [refund, (id) => ({ ...refund(id), event_type: "chargeback.initiated" })]) {
    const env = lavaEnv();
    const { order, id } = await placed(env);
    await hook(env, success(id));
    const res = await hook(env, make(id));
    assert.equal(res.data.result, "refunded");
    assert.equal(env.sqlite.prepare("SELECT status FROM api_keys").get().status, "revoked");
    assert.equal(getOrderRow(env, order.checkout_ref).status, "refunded");
    assert.equal((await hook(env, make(id))).data.result, "duplicate");
  }
  const env = lavaEnv();
  assert.equal((await hook(env, refund(invoice()))).data.result, "unknown_order");
  assert.equal((await hook(env, { event_type: "refund.success", data: { parent_invoice_id: "not-a-uuid" } })).data.result, "ignored");
});

test("buying another pack for the same project adds its days to the same key; a refund of the extension takes only its days back", async () => {
  const env = lavaEnv();
  const first = await placed(env, { plan: "pro", days: 90 });
  await hook(env, success(first.id));
  const keyId = getOrderRow(env, first.order.checkout_ref).key_id;
  const before = env.sqlite.prepare("SELECT expires_at FROM api_keys WHERE id = ?").get(keyId).expires_at;
  const second = await placed(env, { plan: "pro", days: 30 });
  assert.equal(second.order.kind, "renew");
  const res = await hook(env, success(second.id, { amount: 7 }));
  assert.equal(res.data.result, "renewed");
  const after = env.sqlite.prepare("SELECT expires_at FROM api_keys WHERE id = ?").get(keyId).expires_at;
  assert.equal(after, before + 30 * DAY);
  assert.equal(count(env, "api_keys"), 1);
  assert.equal((await hook(env, refund(second.id))).data.result, "refunded");
  const k = env.sqlite.prepare("SELECT status, expires_at FROM api_keys WHERE id = ?").get(keyId);
  assert.equal(k.status, "active");
  assert.equal(k.expires_at, before);
});

test("mapEvent is a pure mapping; both webhook formats (camelCase and snake_case) are understood", () => {
  const id = "11111111-1111-4111-8111-111111111111";
  const paid = mapEvent(success(id, { amount: 9, clientUtm: { utm_content: "ord_" + "a".repeat(32) } }));
  assert.equal(paid.type, "paid");
  assert.equal(paid.amountMinor, 900);
  assert.equal(paid.sessionRef, id);
  assert.equal(paid.providerRef, id);
  assert.equal(paid.checkoutRef, "ord_" + "a".repeat(32));
  assert.equal(paid.tierUnknown, true);
  assert.equal(mapEvent(success(id, { amount: 0.1 + 0.2 })).amountMinor, 30, "rounded to cents");
  assert.equal(mapEvent(success(id, { clientUtm: { utm_content: "../../evil" } })).checkoutRef, undefined);
  assert.deepEqual(mapEvent(refund(id)), { type: "refunded", sessionRef: id });
  assert.equal(mapEvent(null).type, "ignore");
});

test("in test mode a lava order still goes to the mock page", async () => {
  const res = await checkout(lavaEnv({ BILLING_MODE: "test" }), { method: "lava", plan: "basic", days: 30 });
  assert.equal(res.status, 200, "mock sells everything in test mode");
  assert.ok(res.data.url.startsWith("https://billing.vetrostudio.bid/v1/billing/test/pay"));
});
