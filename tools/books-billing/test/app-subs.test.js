import assert from "node:assert/strict";
import { test } from "node:test";
import { APP_GRACE_MS, APP_PLANS, installIdFromToken, installIdOf, tokenCheckConfigured } from "../src/app-subs.js";
import { hmacSha256Base64 } from "../src/signing.js";
import { call, makeEnv, T0 } from "./helpers.js";

const DAY = 86_400_000;
const te = new TextEncoder();
const WH_BYTES = "polar-app-sub-secret-bytes-0123456789";
const WH_SECRET = "whsec_" + Buffer.from(WH_BYTES).toString("base64");
const TOKEN_SECRET = "app-token-secret";
const INSTALL = "inst_test_1";

const b64url = (bytes) => Buffer.from(bytes).toString("base64").replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");

/** Токен установки в формате tools/books-api/src/access.js: va_<payload>.<HMAC payload>. */
async function appToken(installId = INSTALL, { secret = TOKEN_SECRET, expiresAtMs = T0 + 3600_000 } = {}) {
  const payload = b64url(te.encode(JSON.stringify({ i: installId, e: Math.floor(expiresAtMs / 1000) })));
  const key = await crypto.subtle.importKey("raw", te.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return `va_${payload}.${b64url(new Uint8Array(await crypto.subtle.sign("HMAC", key, te.encode(payload))))}`;
}

const appEnv = (extra = {}) =>
  makeEnv({
    BILLING_MODE: "live",
    MOCK_WEBHOOK_SECRET: undefined,
    APP_TOKEN_SECRET: TOKEN_SECRET,
    POLAR_ACCESS_TOKEN: "polar_oat_test",
    POLAR_WEBHOOK_SECRET: WH_SECRET,
    POLAR_PRODUCT_BASIC: "prod_basic",
    POLAR_PRODUCT_PRO: "prod_pro",
    POLAR_PRODUCT_ULTRA: "prod_ultra",
    POLAR_APP_PRODUCT_PRO: "app_pro",
    POLAR_APP_PRODUCT_ULTRA: "app_ultra",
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
const polarOk = () => reply({ id: "co_1", url: "https://polar.sh/checkout/co_1" });

async function startCheckout(env, plan = "pro", { token, fetchHandler = polarOk } = {}) {
  let res;
  let calls;
  await withFetch(fetchHandler, async (c) => {
    res = await call(env, "/v1/billing/app/checkout", { method: "POST", json: { plan }, headers: { authorization: `Bearer ${token ?? (await appToken())}` } });
    calls = c;
  });
  return { res, calls };
}

async function signed(body, { id = "msg_1", ts = Math.floor(Date.now() / 1000) } = {}) {
  const raw = JSON.stringify(body);
  const key = Uint8Array.from(Buffer.from(WH_SECRET.replace(/^whsec_/, ""), "base64"));
  const sig = await hmacSha256Base64(key, `${id}.${ts}.${raw}`);
  return { raw, headers: { "webhook-id": id, "webhook-timestamp": String(ts), "webhook-signature": `v1,${sig}` } };
}
const hook = async (env, body, opts) => {
  const { raw, headers } = await signed(body, opts);
  return call(env, "/v1/billing/webhook/polar", { method: "POST", raw, headers });
};

const iso = (ms) => new Date(ms).toISOString();
const meta = (order, plan = "pro", installId = INSTALL) => ({ kind: "app_sub", order_ref: order, install_id: installId, plan });
const orderPaid = (order, over = {}, reason = "subscription_create") => ({
  type: "order.paid",
  data: {
    id: "po_1",
    billing_reason: reason,
    subscription_id: "sub_app_1",
    product_id: "app_pro",
    net_amount: 500,
    subtotal_amount: 500,
    currency: "usd",
    metadata: meta(order),
    subscription: { id: "sub_app_1", current_period_end: iso(T0 + 30 * DAY), metadata: meta(order) },
    ...over,
  },
});
const renewalPaid = (order, id, periodEnd) => orderPaid(order, { id, subscription: { id: "sub_app_1", current_period_end: iso(periodEnd), metadata: meta(order) } }, "subscription_cycle");

const entitlement = (env, id = INSTALL) => env.sqlite.prepare("SELECT * FROM subs_entitlements WHERE install_id = ?").get(id);
const orderRow = (env, ref) => env.sqlite.prepare("SELECT * FROM app_sub_orders WHERE order_ref = ?").get(ref);

/** Оформленная и оплаченная подписка: возвращает номер заказа. */
async function subscribed(env, plan = "pro") {
  const { res } = await startCheckout(env, plan);
  assert.equal(res.status, 200, JSON.stringify(res.data));
  const out = await hook(env, orderPaid(res.data.orderId));
  assert.equal(out.data.result, "activated", JSON.stringify(out.data));
  return res.data.orderId;
}

test("the install token is verified against the books-api format and expiry", async () => {
  assert.equal(await installIdFromToken(TOKEN_SECRET, `Bearer ${await appToken()}`, T0), INSTALL);
  assert.equal(await installIdFromToken("other", `Bearer ${await appToken()}`, T0), null);
  assert.equal(await installIdFromToken(TOKEN_SECRET, `Bearer ${await appToken(INSTALL, { expiresAtMs: T0 - 1000 })}`, T0), null);
  assert.equal(await installIdFromToken(TOKEN_SECRET, "Bearer vk_pro_abc", T0), null);
  assert.equal(await installIdFromToken(TOKEN_SECRET, "Bearer va_garbage", T0), null);
  assert.equal(await installIdFromToken(TOKEN_SECRET, null, T0), null);
  assert.equal(await installIdFromToken(undefined, `Bearer ${await appToken()}`, T0), null);
});

test("health reports whether app subscriptions can be sold", async () => {
  assert.equal((await call(appEnv(), "/v1/billing/health")).data.appSubs, true);
  assert.equal((await call(appEnv({ POLAR_APP_PRODUCT_ULTRA: undefined }), "/v1/billing/health")).data.appSubs, false);
  assert.equal((await call(appEnv({ APP_TOKEN_SECRET: undefined }), "/v1/billing/health")).data.appSubs, false);
  assert.equal((await call(appEnv({ BILLING_MODE: "test" }), "/v1/billing/health")).data.appSubs, false);
});

test("checkout needs a configured provider, a valid install token and a known plan", async () => {
  assert.equal((await startCheckout(appEnv({ POLAR_APP_PRODUCT_PRO: undefined }))).res.status, 503);
  assert.equal((await startCheckout(appEnv({ BILLING_MODE: "test" }))).res.status, 503);
  assert.equal((await startCheckout(appEnv(), "pro", { token: "va_bad.sig" })).res.status, 401);
  assert.equal((await startCheckout(appEnv(), "pro", { token: await appToken(INSTALL, { secret: "x" }) })).res.status, 401);
  for (const plan of ["basic", "free", "__proto__", 5]) assert.equal((await startCheckout(appEnv(), plan)).res.status, 400, String(plan));
  const get = await call(appEnv(), "/v1/billing/app/checkout");
  assert.equal(get.status, 405);
});

test("checkout opens a Polar session on the app product and carries only the install id", async () => {
  const env = appEnv();
  const { res, calls } = await startCheckout(env, "ultra");
  assert.equal(res.status, 200);
  assert.match(res.data.orderId, /^aso_[0-9a-f]{32}$/);
  assert.equal(res.data.url, "https://polar.sh/checkout/co_1");
  assert.equal(calls.length, 1);
  assert.equal(calls[0].url, "https://api.polar.sh/v1/checkouts/");
  assert.equal(calls[0].init.headers.authorization, "Bearer polar_oat_test");
  const b = calls[0].body;
  assert.deepEqual(b.products, ["app_ultra"]);
  assert.equal(b.allow_discount_codes, false);
  assert.equal(b.success_url, `https://vetrostudio.bid/subscription.html?app_order=${res.data.orderId}`);
  assert.equal("customer_email" in b, false);
  assert.deepEqual(b.metadata, { kind: "app_sub", order_ref: res.data.orderId, install_id: INSTALL, plan: "ultra" });
  const row = orderRow(env, res.data.orderId);
  assert.equal(row.status, "pending");
  assert.equal(row.amount_minor, APP_PLANS.ultra.amountMinor);
  assert.equal(row.install_id, INSTALL);
});

test("a Polar failure closes the order and answers 502", async () => {
  for (const handler of [() => reply({ e: 1 }, 500), () => reply({ id: "x" }), () => reply({ url: "http://insecure.example/x" })]) {
    const env = appEnv();
    const { res } = await startCheckout(env, "pro", { fetchHandler: handler });
    assert.equal(res.status, 502);
    const row = env.sqlite.prepare("SELECT status, note FROM app_sub_orders").get();
    assert.equal(row.status, "failed");
    assert.match(row.note, /^provider_error/);
  }
});

test("an install is limited to a few new orders per hour", async () => {
  const env = appEnv();
  for (let i = 0; i < 5; i++) assert.equal((await startCheckout(env)).res.status, 200);
  assert.equal((await startCheckout(env)).res.status, 429);
});

test("the first payment activates the subscription and writes the entitlement until the period end plus the grace", async () => {
  const env = appEnv();
  const ref = await subscribed(env, "pro");
  const e = entitlement(env);
  assert.equal(e.plan, "pro");
  assert.equal(e.source, "polar");
  assert.equal(e.expires_at, T0 + 30 * DAY + APP_GRACE_MS);
  const row = orderRow(env, ref);
  assert.equal(row.status, "active");
  assert.equal(row.sub_ref, "sub_app_1");
  assert.equal(env.sqlite.prepare("SELECT COUNT(*) AS n FROM api_keys").get().n, 0, "no API key is issued for an app subscription");
  assert.equal(env.sqlite.prepare("SELECT COUNT(*) AS n FROM web_orders").get().n, 0);
});

test("a second checkout is refused while the subscription is active, a canceled one does not block", async () => {
  const env = appEnv();
  await subscribed(env);
  assert.equal((await startCheckout(env)).res.status, 409);
  const out = await hook(env, { type: "subscription.canceled", data: { id: "sub_app_1" } }, { id: "msg_c" });
  assert.equal(out.status, 200);
  assert.equal((await startCheckout(env)).res.status, 200);
});

test("a repeated delivery of the same payment changes nothing", async () => {
  const env = appEnv();
  const ref = await subscribed(env);
  const before = entitlement(env);
  const again = await hook(env, orderPaid(ref), { id: "msg_2" });
  assert.equal(again.data.result, "duplicate");
  assert.deepEqual(entitlement(env), before);
  assert.equal(env.sqlite.prepare("SELECT COUNT(*) AS n FROM app_sub_payments").get().n, 1);
});

test("a wrong amount, product or install rejects the order and grants nothing", async () => {
  const cases = [
    ["mismatch_amount", (o) => orderPaid(o, { net_amount: 100 })],
    ["mismatch_plan", (o) => orderPaid(o, { product_id: "app_ultra" })],
    ["mismatch_plan", (o) => orderPaid(o, { product_id: "somebody_elses_product" })],
    ["mismatch_install", (o) => orderPaid(o, { metadata: meta(o, "pro", "inst_other") })],
    ["mismatch_currency", (o) => orderPaid(o, { currency: "eur" })],
  ];
  for (const [note, make] of cases) {
    const env = appEnv();
    const { res } = await startCheckout(env);
    const out = await hook(env, make(res.data.orderId));
    assert.equal(out.data.result, "rejected", note);
    assert.equal(entitlement(env), undefined, note);
    assert.equal(orderRow(env, res.data.orderId).note, note);
  }
});

test("an unknown order reference grants nothing", async () => {
  const env = appEnv();
  const out = await hook(env, orderPaid("aso_" + "0".repeat(32)));
  assert.equal(out.data.result, "unknown_order");
  assert.equal(entitlement(env), undefined);
});

test("a renewal extends the entitlement and a repeat of it does not", async () => {
  const env = appEnv();
  const ref = await subscribed(env);
  const next = T0 + 60 * DAY;
  const first = await hook(env, renewalPaid(ref, "po_2", next), { id: "msg_r1" });
  assert.equal(first.data.result, "renewed");
  assert.equal(entitlement(env).expires_at, next + APP_GRACE_MS);
  const dup = await hook(env, renewalPaid(ref, "po_2", next + 30 * DAY), { id: "msg_r2" });
  assert.equal(dup.data.result, "duplicate");
  assert.equal(entitlement(env).expires_at, next + APP_GRACE_MS);
});

test("a renewal of a subscription we do not know is left to the API-key flow", async () => {
  const env = appEnv();
  const out = await hook(env, renewalPaid("aso_" + "1".repeat(32), "po_9", T0 + DAY));
  assert.equal(out.data.result, "unknown_order");
  assert.equal(entitlement(env), undefined);
});

test("cancel and revoke keep the paid access until it runs out", async () => {
  const env = appEnv();
  const ref = await subscribed(env);
  const until = entitlement(env).expires_at;
  await hook(env, { type: "subscription.canceled", data: { id: "sub_app_1" } }, { id: "m1" });
  assert.equal(orderRow(env, ref).status, "canceled");
  await hook(env, { type: "subscription.uncanceled", data: { id: "sub_app_1" } }, { id: "m2" });
  assert.equal(orderRow(env, ref).status, "active");
  await hook(env, { type: "subscription.revoked", data: { id: "sub_app_1" } }, { id: "m3" });
  assert.equal(orderRow(env, ref).status, "revoked");
  assert.equal(entitlement(env).expires_at, until);
  // закрытая подписка не оживает, и продление по ней ничего не даёт
  await hook(env, { type: "subscription.uncanceled", data: { id: "sub_app_1" } }, { id: "m4" });
  assert.equal(orderRow(env, ref).status, "revoked");
  const late = await hook(env, renewalPaid(ref, "po_3", T0 + 90 * DAY), { id: "m5" });
  assert.equal(late.data.result, "ignored");
  assert.equal(entitlement(env).expires_at, until);
});

test("a refund of the only payment ends access now and cancels the subscription at Polar", async () => {
  const env = appEnv();
  const ref = await subscribed(env);
  await withFetch(() => new Response(null, { status: 200 }), async (calls) => {
    const out = await hook(env, { type: "order.refunded", data: { id: "po_1" } }, { id: "m_ref" });
    assert.equal(out.data.result, "refunded");
    assert.equal(calls.length, 1);
    assert.equal(calls[0].init.method, "DELETE");
    assert.equal(calls[0].url, "https://api.polar.sh/v1/subscriptions/sub_app_1");
  });
  assert.equal(entitlement(env).expires_at, T0, "the clock of the call is T0: access ends at once");
  assert.equal(orderRow(env, ref).status, "canceled");
  assert.equal(orderRow(env, ref).note, "refunded");
  const again = await hook(env, { type: "order.refunded", data: { id: "po_1" } }, { id: "m_ref2" });
  assert.equal(again.data.result, "duplicate");
});

test("a refund of a renewal takes back only that period", async () => {
  const env = appEnv();
  const ref = await subscribed(env);
  const firstEnd = entitlement(env).expires_at;
  await hook(env, renewalPaid(ref, "po_2", T0 + 60 * DAY), { id: "m_r" });
  await withFetch(() => new Response(null, { status: 200 }), async () => {
    const out = await hook(env, { type: "order.refunded", data: { id: "po_2" } }, { id: "m_rr" });
    assert.equal(out.data.result, "refunded");
  });
  assert.equal(entitlement(env).expires_at, firstEnd);
});

test("a refund of an Ultra payment falls back to the Pro period that is still paid, not Ultra rights", async () => {
  const env = appEnv();
  const pro = await subscribed(env, "pro");
  const proEnd = entitlement(env).expires_at;
  await hook(env, { type: "subscription.canceled", data: { id: "sub_app_1" } }, { id: "m_c" });
  const { res } = await startCheckout(env, "ultra");
  assert.equal(res.status, 200);
  const ultra = res.data.orderId;
  const sub2 = { id: "sub_app_2", current_period_end: iso(T0 + 90 * DAY), metadata: meta(ultra, "ultra") };
  const paid = await hook(env, orderPaid(ultra, { id: "po_u", subscription_id: "sub_app_2", product_id: "app_ultra", net_amount: 1000, metadata: meta(ultra, "ultra"), subscription: sub2 }), { id: "m_u" });
  assert.equal(paid.data.result, "activated", JSON.stringify(paid.data));
  assert.equal(entitlement(env).plan, "ultra");
  await withFetch(() => new Response(null, { status: 200 }), async () => {
    const out = await hook(env, { type: "order.refunded", data: { id: "po_u" } }, { id: "m_ur" });
    assert.equal(out.data.result, "refunded");
  });
  assert.equal(entitlement(env).plan, "pro");
  assert.equal(entitlement(env).expires_at, proEnd);
  assert.ok(pro);
});

test("a failed cancel at Polar after a refund is flagged for the owner", async () => {
  const env = appEnv();
  const ref = await subscribed(env);
  await withFetch(() => new Response("conflict", { status: 409 }), async () => {
    await hook(env, { type: "order.refunded", data: { id: "po_1" } }, { id: "m_rf" });
  });
  assert.equal(orderRow(env, ref).note, "refunded_cancel_failed");
});

test("an owner-granted entitlement without an end date is not shortened by a payment or a refund", async () => {
  const env = appEnv();
  env.sqlite.prepare("INSERT INTO subs_entitlements (install_id, plan, expires_at, source, created_at) VALUES (?, 'ultra', NULL, 'owner', ?)").run(INSTALL, T0);
  await subscribed(env, "pro");
  assert.equal(entitlement(env).expires_at, null);
  assert.equal(entitlement(env).plan, "ultra");
  await withFetch(() => new Response(null, { status: 200 }), async () => {
    await hook(env, { type: "order.refunded", data: { id: "po_1" } }, { id: "m_o" });
  });
  assert.equal(entitlement(env).expires_at, null);
});

test("events of the API-key flow are not taken over by the app subscription handler", async () => {
  const env = appEnv();
  // оплата без метки kind=app_sub идёт в выдачу ключей: заказа нет, значит unknown_order, и права приложения не появляются
  const out = await hook(env, { type: "order.paid", data: { id: "po_k", billing_reason: "subscription_create", subscription_id: "sub_k", product_id: "prod_pro", net_amount: 700, currency: "usd", metadata: { order_ref: "ord_" + "a".repeat(32), tier: "pro" } } });
  assert.equal(out.data.result, "unknown_order");
  assert.equal(env.sqlite.prepare("SELECT COUNT(*) AS n FROM subs_entitlements").get().n, 0);
});

test("without its own secret the install token is checked by books-api through the API binding", async () => {
  const asked = [];
  const API = { fetch: async (req) => { asked.push(req.headers.get("authorization")); return new Response(JSON.stringify({ installId: "inst-remote" }), { status: 200 }); } };
  assert.equal(tokenCheckConfigured({ API }), true);
  assert.equal(tokenCheckConfigured({}), false);
  assert.equal(await installIdOf({ API }, "Bearer va_abc.def", T0), "inst-remote");
  assert.deepEqual(asked, ["Bearer va_abc.def"]);
  assert.equal(await installIdOf({ API }, "Bearer vk_pro_x", T0), null, "чужой ключ даже не уходит в books-api");
  assert.equal(asked.length, 1);
  assert.equal(await installIdOf({ API: { fetch: async () => new Response("{}", { status: 401 }) } }, "Bearer va_abc.def", T0), null);
  assert.equal(await installIdOf({ API: { fetch: async () => { throw new Error("down"); } } }, "Bearer va_abc.def", T0), null);
  assert.equal((await call(appEnv({ APP_TOKEN_SECRET: undefined, API }), "/v1/billing/health")).data.appSubs, true);
});
