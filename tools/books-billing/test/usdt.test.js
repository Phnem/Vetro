import assert from "node:assert/strict";
import { test } from "node:test";
import { mapEvent, sortObject } from "../src/providers/usdt.js";
import { providerForMethod } from "../src/providers/index.js";
import { hmacSha512Hex } from "../src/signing.js";
import { call, checkout, getOrderRow, makeEnv } from "./helpers.js";

const DAY = 86_400_000;
const IPN_SECRET = "ipn_secret_for_tests_0123456789";

const usdtEnv = (extra = {}) => makeEnv({ BILLING_MODE: "live", MOCK_WEBHOOK_SECRET: undefined, NOWPAYMENTS_API_KEY: "np_api_key_test", NOWPAYMENTS_IPN_SECRET: IPN_SECRET, ...extra });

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

async function placed(env, over = { plan: "pro", days: 90 }) {
  let order;
  await withFetch(() => json({ id: "6304562401", order_id: "x", invoice_url: "https://nowpayments.io/payment/?iid=6304562401" }), async () => {
    const res = await checkout(env, { method: "usdt", ...over });
    assert.equal(res.status, 200, JSON.stringify(res.data));
    order = getOrderRow(env, res.data.orderId);
  });
  return order;
}

/** IPN как у NOWPayments: ключи в произвольном порядке, вложенный объект fee; подпись считается от отсортированного JSON. */
const ipn = (order, over = {}) => ({
  payment_id: 5077125051,
  payment_status: "finished",
  pay_address: "SoLaNaAdDrEsS",
  price_amount: order.amount_minor / 100,
  price_currency: "usd",
  pay_amount: 20.19,
  actually_paid: 20.19,
  pay_currency: "usdtsol",
  order_id: order.checkout_ref,
  order_description: "Vetro API",
  purchase_id: "123456789",
  outcome_amount: 20,
  outcome_currency: "usdtsol",
  fee: { currency: "usdtsol", depositFee: 0.19, withdrawalFee: 0, serviceFee: 0 },
  ...over,
});
async function hook(env, body, { secret = IPN_SECRET, sig } = {}) {
  const raw = JSON.stringify(body);
  const signature = sig !== undefined ? sig : await hmacSha512Hex(secret, JSON.stringify(sortObject(body)));
  return call(env, "/v1/billing/webhook/usdt", { method: "POST", raw, headers: signature === null ? {} : { "x-nowpayments-sig": signature } });
}
const count = (env, t) => env.sqlite.prepare(`SELECT COUNT(*) AS n FROM ${t}`).get().n;

test("configured only with the API key and the IPN secret", () => {
  assert.ok(providerForMethod(usdtEnv(), "usdt"));
  for (const k of ["NOWPAYMENTS_API_KEY", "NOWPAYMENTS_IPN_SECRET"]) assert.equal(providerForMethod(usdtEnv({ [k]: undefined }), "usdt"), null, k);
});

test("checkout creates a fixed-rate invoice without a preset coin (the buyer picks), fee paid by the buyer, and returns its https url", async () => {
  const env = usdtEnv();
  await withFetch(() => json({ id: "6304562401", invoice_url: "https://nowpayments.io/payment/?iid=6304562401" }), async (calls) => {
    const res = await checkout(env, { method: "usdt", plan: "pro", days: 90 });
    assert.equal(res.status, 200);
    assert.equal(res.data.url, "https://nowpayments.io/payment/?iid=6304562401");
    assert.deepEqual(Object.keys(res.data).sort(), ["orderId", "url"]);
    assert.equal(calls.length, 1);
    assert.equal(calls[0].url, "https://api.nowpayments.io/v1/invoice");
    assert.equal(calls[0].init.headers["x-api-key"], "np_api_key_test");
    const b = calls[0].body;
    assert.equal(b.price_amount, 20);
    assert.equal(b.price_currency, "usd");
    assert.ok(!("pay_currency" in b), "USDT on Solana is not sold by NOWPayments: no coin is forced unless the variable is set");
    assert.equal(b.order_id, res.data.orderId);
    assert.equal(b.is_fixed_rate, true);
    assert.equal(b.is_fee_paid_by_user, true);
    assert.equal(b.ipn_callback_url, "https://billing.vetrostudio.bid/v1/billing/webhook/usdt");
    const ret = `https://vetrostudio.bid/api.html?order=${res.data.orderId}`;
    assert.deepEqual([b.success_url, b.cancel_url, b.partially_paid_url], [ret, ret, ret]);
    assert.ok(!("customer_email" in b), "the buyer's e-mail is not sent to the gateway");
    const order = getOrderRow(env, res.data.orderId);
    assert.equal(order.provider, "usdt");
    assert.equal(order.billing, "one_time");
    assert.equal(order.amount_minor, 2000);
    assert.equal(order.session_ref, "6304562401");
  });
});

test("the coin can be changed by a variable; every period is priced from the grid", async () => {
  const env = usdtEnv({ NOWPAYMENTS_PAY_CURRENCY: "usdttrc20" });
  await withFetch(() => json({ id: "1", invoice_url: "https://nowpayments.io/payment/?iid=1" }), async (calls) => {
    let n = 0;
    const prices = [];
    for (const [plan, days] of [["basic", 30], ["basic", 365], ["pro", 180], ["ultra", 90]]) {
      assert.equal((await checkout(env, { method: "usdt", plan, days, email: `u${n++}@example.com` })).status, 200);
      prices.push(calls.at(-1).body.price_amount);
      assert.equal(calls.at(-1).body.pay_currency, "usdttrc20");
    }
    assert.deepEqual(prices, [3, 29, 40, 35]);
  });
});

test("a gateway error or a reply without invoice_url is 502 and the order is closed", async () => {
  for (const reply of [() => json({ message: "bad" }, 400), () => json({ id: "1" }), () => json({ invoice_url: "http://insecure.example" })]) {
    const env = usdtEnv();
    await withFetch(reply, async () => {
      assert.equal((await checkout(env, { method: "usdt", plan: "pro", days: 90 })).status, 502);
    });
    const row = env.sqlite.prepare("SELECT status, note FROM web_orders").get();
    assert.equal(row.status, "failed");
    assert.match(row.note, /^provider_error: /);
  }
});

test("IPN signature: HMAC-SHA512 over the key-sorted JSON; anything else is 401; the key order in the body does not matter", async () => {
  const env = usdtEnv();
  const order = await placed(env);
  const body = ipn(order, { payment_status: "waiting" });
  assert.equal((await hook(env, body)).status, 200);
  const reordered = Object.fromEntries(Object.entries(body).reverse());
  assert.equal((await hook(env, reordered, { sig: await hmacSha512Hex(IPN_SECRET, JSON.stringify(sortObject(body))) })).status, 200, "same content, other key order");
  assert.equal((await hook(env, body, { secret: "other-secret" })).status, 401);
  assert.equal((await hook(env, body, { sig: null })).status, 401);
  assert.equal((await hook(env, body, { sig: "00" })).status, 401);
  assert.equal((await hook(env, body, { sig: (await hmacSha512Hex(IPN_SECRET, JSON.stringify(body))).replace(/^./, "0") })).status, 401);
  const tampered = { ...body, price_amount: 1 };
  assert.equal((await hook(env, tampered, { sig: await hmacSha512Hex(IPN_SECRET, JSON.stringify(sortObject(body))) })).status, 401, "a changed amount breaks the signature");
  assert.equal((await hook(usdtEnv({ NOWPAYMENTS_IPN_SECRET: undefined }), body)).status, 404);
  assert.equal((await call(env, "/v1/billing/webhook/usdt", { method: "POST", raw: "null", headers: { "x-nowpayments-sig": "aa" } })).status, 401);
  assert.equal((await hook(env, body, { sig: (await hmacSha512Hex(IPN_SECRET, JSON.stringify(sortObject(body)))).toUpperCase() })).status, 200, "hex case does not matter");
});

test("sortObject sorts keys recursively and keeps arrays and values", () => {
  assert.equal(JSON.stringify(sortObject({ b: 1, a: { d: [3, { z: 1, y: 2 }], c: null }, e: "x" })), '{"a":{"c":null,"d":[3,{"y":2,"z":1}]},"b":1,"e":"x"}');
});

test("only 'finished' issues the key, for the paid period; the key belongs to the buyer; a redelivery changes nothing", async () => {
  const env = usdtEnv();
  const order = await placed(env, { plan: "pro", days: 90 });
  for (const status of ["waiting", "confirming", "confirmed", "sending"]) {
    const res = await hook(env, ipn(order, { payment_status: status }));
    assert.equal(res.data.result, "ignored", status);
  }
  assert.equal(getOrderRow(env, order.checkout_ref).status, "pending");
  assert.equal(count(env, "api_keys"), 0);
  const res = await hook(env, ipn(order));
  assert.equal(res.data.result, "issued");
  const row = getOrderRow(env, order.checkout_ref);
  assert.equal(row.status, "paid");
  assert.equal(row.provider_ref, "5077125051");
  const key = env.sqlite.prepare("SELECT * FROM api_keys").get();
  assert.equal(key.tier, "pro");
  assert.equal(key.owner, `web:${order.customer_id}`);
  assert.equal(key.expires_at, row.paid_at + 90 * DAY);
  assert.equal((await hook(env, ipn(order))).data.result, "duplicate");
  assert.equal((await hook(env, ipn(order, { payment_status: "finished", payment_id: 1 }))).data.result, "duplicate", "another payment id on a paid order issues nothing");
  assert.equal(count(env, "api_keys"), 1);
});

test("the amount and the currency of a finished payment must match the order", async () => {
  for (const [over, note] of [[{ price_amount: 19 }, "mismatch_amount"], [{ price_amount: 2000 }, "mismatch_amount"], [{ price_currency: "eur" }, "mismatch_currency"], [{ price_currency: "rub" }, "mismatch_currency"]]) {
    const env = usdtEnv();
    const order = await placed(env);
    assert.equal((await hook(env, ipn(order, over))).data.result, "rejected");
    assert.equal(getOrderRow(env, order.checkout_ref).note, note);
    assert.equal(count(env, "api_keys"), 0);
  }
});

test("partially paid: no key, the order stays open with a note for the owner; a later 'finished' still issues", async () => {
  const env = usdtEnv();
  const order = await placed(env);
  const res = await hook(env, ipn(order, { payment_status: "partially_paid", actually_paid: 5 }));
  assert.equal(res.data.result, "ignored");
  const row = getOrderRow(env, order.checkout_ref);
  assert.equal(row.status, "pending");
  assert.equal(row.note, "partially_paid");
  assert.equal(count(env, "api_keys"), 0);
  assert.equal((await hook(env, ipn(order))).data.result, "issued");
});

test("failed and expired close a pending order and never touch a paid one", async () => {
  for (const status of ["failed", "expired"]) {
    const env = usdtEnv();
    const order = await placed(env);
    await hook(env, ipn(order, { payment_status: status }));
    const row = getOrderRow(env, order.checkout_ref);
    assert.equal(row.status, "failed");
    assert.equal(row.note, "provider_failed");
  }
  const env = usdtEnv();
  const order = await placed(env);
  await hook(env, ipn(order));
  await hook(env, ipn(order, { payment_status: "expired", payment_id: 2 }));
  assert.equal(getOrderRow(env, order.checkout_ref).status, "paid");
  assert.equal(env.sqlite.prepare("SELECT status FROM api_keys").get().status, "active");
});

test("a manual refund reported by the gateway revokes the key", async () => {
  const env = usdtEnv();
  const order = await placed(env);
  await hook(env, ipn(order));
  const res = await hook(env, ipn(order, { payment_status: "refunded", payment_id: 77 }));
  assert.equal(res.data.result, "refunded");
  assert.equal(env.sqlite.prepare("SELECT status FROM api_keys").get().status, "revoked");
  assert.equal(getOrderRow(env, order.checkout_ref).status, "refunded");
});

test("a payment for another pack of the same project extends the same key", async () => {
  const env = usdtEnv();
  const first = await placed(env, { plan: "pro", days: 90 });
  await hook(env, ipn(first));
  const keyId = getOrderRow(env, first.checkout_ref).key_id;
  const before = env.sqlite.prepare("SELECT expires_at FROM api_keys WHERE id = ?").get(keyId).expires_at;
  const second = await placed(env, { plan: "pro", days: 30 });
  assert.equal(second.kind, "renew");
  assert.equal((await hook(env, ipn(second, { payment_id: 999 }))).data.result, "renewed");
  assert.equal(env.sqlite.prepare("SELECT expires_at FROM api_keys WHERE id = ?").get(keyId).expires_at, before + 30 * DAY);
  assert.equal(count(env, "api_keys"), 1);
});

test("unknown orders and foreign order ids are ignored without a key", async () => {
  const env = usdtEnv();
  const order = await placed(env);
  assert.equal((await hook(env, ipn(order, { order_id: "ord_" + "0".repeat(32) }))).data.result, "unknown_order");
  for (const order_id of ["RGDBP-21314", null, 5, "../etc"]) assert.equal((await hook(env, ipn(order, { order_id }))).data.result, "ignored");
  assert.equal(count(env, "api_keys"), 0);
});

test("mapEvent is a pure mapping", () => {
  const ref = "ord_" + "a".repeat(32);
  const paid = mapEvent({ order_id: ref, payment_status: "finished", payment_id: 5, price_amount: 3, price_currency: "usd" });
  assert.deepEqual(paid, { type: "paid", checkoutRef: ref, providerRef: "5", amountMinor: 300, currency: "USD", tierUnknown: true });
  assert.equal(mapEvent({ order_id: ref, payment_status: "finished", price_amount: 0.1 + 0.2, price_currency: "usd" }).amountMinor, 30);
  assert.deepEqual(mapEvent({ order_id: ref, payment_status: "partially_paid" }), { type: "underpaid", checkoutRef: ref });
  assert.equal(mapEvent({ order_id: ref, payment_status: "sending" }).type, "ignore");
  assert.equal(mapEvent({ payment_status: "finished" }).type, "ignore");
  assert.equal(mapEvent(null).type, "ignore");
});

test("in test mode a usdt order still goes to the mock page", async () => {
  const res = await checkout(usdtEnv({ BILLING_MODE: "test" }), { method: "usdt", plan: "basic", days: 30 });
  assert.equal(res.status, 200);
  assert.ok(res.data.url.startsWith("https://billing.vetrostudio.bid/v1/billing/test/pay"));
});
