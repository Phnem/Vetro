import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import worker from "../src/worker.js";
import { APP_JS } from "../src/page.js";
import { sha256Hex } from "../../books-api/src/access.js";

const TEAM = "vetro.cloudflareaccess.com";
const AUD = "aud-123";
const OWNER = "owner@example.com";
const NOW = 1_794_600_000_000;

function fakeD1(sqlite) {
  return {
    prepare(sql) {
      const stmt = sqlite.prepare(sql);
      const make = (args) => ({
        all: async () => ({ results: stmt.all(...args) }),
        first: async () => stmt.get(...args) ?? null,
        run: async () => { stmt.run(...args); return { success: true }; },
      });
      return { ...make([]), bind: (...args) => make(args) };
    },
  };
}

function freshEnv() {
  const sqlite = new DatabaseSync(":memory:");
  for (const f of ["../../books-api/schema/access.sql", "../../books-api/schema/bot.sql", "../../books-billing/schema/billing-001-tier-price.sql", "../../books-billing/schema/billing.sql", "../schema/admin.sql"]) {
    sqlite.exec(readFileSync(new URL(f, import.meta.url), "utf8"));
  }
  sqlite.exec("INSERT INTO customers (id, telegram_id, username, first_name, created_at) VALUES (1, 111, 'buyer', 'B', 1)");
  sqlite.exec("INSERT INTO applications (id, customer_id, app_name, description, kind, tier, status, created_at, updated_at) VALUES (1, 1, 'My <b>App</b>', 'd', 'website', 'pro', 'issued', 1, 1)");
  sqlite.exec("INSERT INTO api_keys (id, key_hash, key_prefix, tier, status, customer_id, application_id, created_at) VALUES ('k_aaaaaaaaaaaa', 'h1', 'vk_pro_abcd…', 'pro', 'active', 1, 1, 1)");
  sqlite.exec("INSERT INTO installs (id, package, signature, security_level, first_seen, last_seen) VALUES ('" + "a".repeat(32) + "', 'com.phnem.vetro', 'sig', 'tee', 1, 1)");
  return { env: { DB: fakeD1(sqlite), ACCESS_TEAM_DOMAIN: TEAM, ACCESS_AUD: AUD, OWNER_EMAIL: OWNER }, sqlite };
}

// --- подставной Cloudflare Access: настоящая пара RSA и подписанные токены ----------------------------------------------
const rsa = () => crypto.subtle.generateKey({ name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" }, true, ["sign", "verify"]);
const pair = await rsa();
const jwk = { ...(await crypto.subtle.exportKey("jwk", pair.publicKey)), kid: "kid1" };
const b64 = (o) => Buffer.from(JSON.stringify(o)).toString("base64url");

async function token(over = {}, key = pair.privateKey) {
  const head = b64({ alg: "RS256", kid: "kid1", typ: "JWT" });
  const body = b64({ iss: `https://${TEAM}`, aud: [AUD], email: OWNER, exp: NOW / 1000 + 600, ...over });
  const sig = Buffer.from(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(head + "." + body))).toString("base64url");
  return `${head}.${body}.${sig}`;
}

const deps = { fetchJwks: async () => ({ keys: [jwk] }), now: NOW };

async function call(env, path, { method = "GET", body, jwt, headers = {} } = {}) {
  const h = { "cf-access-jwt-assertion": jwt ?? (await token()), ...headers };
  if (method !== "GET") h["x-dash"] = "1";
  if (body !== undefined) h["content-type"] = "application/json";
  const res = await worker.fetch(new Request("https://dash.vetrostudio.bid" + path, { method, headers: h, body: body === undefined ? undefined : JSON.stringify(body) }), env, {}, deps);
  const text = await res.text();
  let data = null;
  try { data = JSON.parse(text); } catch { /* страница или скрипт */ }
  return { status: res.status, data, res, text };
}

test("без настроенного Access панель закрыта целиком", async () => {
  const { env } = freshEnv();
  env.ACCESS_AUD = "";
  assert.equal((await call(env, "/api/overview")).status, 503);
  assert.equal((await call(env, "/")).status, 503);
});

test("токен Access: нет, чужой aud, просрочен, чужая подпись, чужой владелец", async () => {
  const { env } = freshEnv();
  const raw = (jwt) => worker.fetch(new Request("https://dash.vetrostudio.bid/api/overview", { headers: jwt ? { "cf-access-jwt-assertion": jwt } : {} }), env, {}, deps);
  assert.equal((await raw(null)).status, 401);
  assert.equal((await raw(await token({ aud: ["other"] }))).status, 401);
  assert.equal((await raw(await token({ exp: NOW / 1000 - 10 }))).status, 401);
  assert.equal((await raw(await token({ iss: "https://evil.example" }))).status, 401);
  assert.equal((await raw(await token({ email: "someone@else.com" }))).status, 401);
  assert.equal((await raw(await token({}, (await rsa()).privateKey))).status, 401);
  assert.equal((await raw(await token())).status, 200);
});

test("страница и скрипты отдаются с CSP, в скрипте нет innerHTML", async () => {
  const { env } = freshEnv();
  const r = await call(env, "/");
  assert.equal(r.status, 200);
  assert.match(r.res.headers.get("content-security-policy"), /script-src 'self'/);
  assert.equal(APP_JS.includes("innerHTML"), false);
  assert.equal((await call(env, "/app.js")).status, 200);
});

test("изменения без заголовка панели или с чужим Origin отклоняются", async () => {
  const { env } = freshEnv();
  const bare = await worker.fetch(new Request("https://dash.vetrostudio.bid/api/keys/k_aaaaaaaaaaaa/revoke", { method: "POST", headers: { "cf-access-jwt-assertion": await token() } }), env, {}, deps);
  assert.equal(bare.status, 403);
  const evil = await call(env, "/api/keys/k_aaaaaaaaaaaa/revoke", { method: "POST", body: {}, headers: { origin: "https://evil.example" } });
  assert.equal(evil.status, 403);
});

test("новый ключ: открытый ключ показывается один раз, в базе хэш, в журнале ключа нет", async () => {
  const { env, sqlite } = freshEnv();
  const r = await call(env, "/api/keys", { method: "POST", body: { tier: "ultra", label: "site", origins: ["VetroStudio.bid", "*.example.com"] } });
  assert.equal(r.status, 200);
  assert.match(r.data.key, /^vk_ultra_[a-z2-7]{32}$/);
  const row = sqlite.prepare("SELECT key_hash, allowed_origins, expires_at, owner FROM api_keys WHERE id = ?").get(r.data.id);
  assert.equal(row.key_hash, await sha256Hex(r.data.key));
  assert.equal(row.expires_at, null);
  assert.equal(row.owner, "partner:site");
  assert.deepEqual(JSON.parse(row.allowed_origins), ["vetrostudio.bid", "*.example.com"]);
  const logged = JSON.stringify(sqlite.prepare("SELECT * FROM admin_log").all());
  assert.equal(logged.includes(r.data.key), false);
  assert.match(logged, /key\.create/);
  const list = (await call(env, "/api/keys")).text;
  assert.equal(list.includes(r.data.key), false);
  assert.equal(list.includes("key_hash"), false);
});

test("ключ: срок, неверные поля, отзыв и возврат", async () => {
  const { env, sqlite } = freshEnv();
  assert.equal((await call(env, "/api/keys", { method: "POST", body: { tier: "nope", label: "x" } })).status, 400);
  assert.equal((await call(env, "/api/keys", { method: "POST", body: { tier: "basic", label: "x", origins: ["bad host!"] } })).status, 400);
  assert.equal((await call(env, "/api/keys", { method: "POST", body: { tier: "basic", label: "x", days: -3 } })).status, 400);
  const ok = await call(env, "/api/keys", { method: "POST", body: { tier: "basic", label: "x", days: 30 } });
  assert.equal(sqlite.prepare("SELECT expires_at FROM api_keys WHERE id = ?").get(ok.data.id).expires_at > 0, true);
  assert.equal((await call(env, "/api/keys/k_aaaaaaaaaaaa/revoke", { method: "POST", body: {} })).status, 200);
  assert.equal(sqlite.prepare("SELECT status FROM api_keys WHERE id = 'k_aaaaaaaaaaaa'").get().status, "revoked");
  assert.equal((await call(env, "/api/keys/k_aaaaaaaaaaaa/restore", { method: "POST", body: {} })).status, 200);
  assert.equal(sqlite.prepare("SELECT status, revoked_at FROM api_keys WHERE id = 'k_aaaaaaaaaaaa'").get().revoked_at, null);
  assert.equal((await call(env, "/api/keys/k_bbbbbbbbbbbb/revoke", { method: "POST", body: {} })).status, 404);
  assert.equal((await call(env, "/api/keys/zzz/revoke", { method: "POST", body: {} })).status, 400);
});

test("отклонение заявки отзывает ключи и ставит в очередь экранированное уведомление", async () => {
  const { env, sqlite } = freshEnv();
  const r = await call(env, "/api/applications/1/reject", { method: "POST", body: { reason: "<script>x</script>" } });
  assert.equal(r.status, 200);
  assert.equal(sqlite.prepare("SELECT status FROM applications WHERE id = 1").get().status, "rejected");
  assert.equal(sqlite.prepare("SELECT status FROM api_keys WHERE id = 'k_aaaaaaaaaaaa'").get().status, "revoked");
  const out = sqlite.prepare("SELECT chat_id, text, sent_at FROM bot_outbox").get();
  assert.equal(out.chat_id, 111);
  assert.equal(out.sent_at, null);
  assert.equal(out.text.includes("<script>"), false);
  assert.match(out.text, /My &lt;b&gt;App&lt;\/b&gt;/);
  assert.equal((await call(env, "/api/applications/99/reject", { method: "POST", body: { reason: "x" } })).status, 404);
  assert.equal((await call(env, "/api/applications/1/reject", { method: "POST", body: {} })).status, 400);
});

test("бан покупателя отзывает его ключи, сообщение уходит в очередь", async () => {
  const { env, sqlite } = freshEnv();
  assert.equal((await call(env, "/api/customers/1/ban", { method: "POST", body: {} })).status, 200);
  assert.equal(sqlite.prepare("SELECT banned FROM customers WHERE id = 1").get().banned, 1);
  assert.equal(sqlite.prepare("SELECT status FROM api_keys WHERE id = 'k_aaaaaaaaaaaa'").get().status, "revoked");
  assert.equal((await call(env, "/api/message", { method: "POST", body: { customer_id: 1, text: "привет <i>" } })).status, 200);
  assert.equal(sqlite.prepare("SELECT text FROM bot_outbox").get().text, "привет &lt;i&gt;");
});

test("установки и подписи APK", async () => {
  const { env, sqlite } = freshEnv();
  const id = "a".repeat(32);
  assert.equal((await call(env, `/api/installs/${id}/revoke`, { method: "POST", body: {} })).status, 200);
  assert.equal(sqlite.prepare("SELECT status FROM installs WHERE id = ?").get(id).status, "revoked");
  assert.equal((await call(env, "/api/installs/short/revoke", { method: "POST", body: {} })).status, 400);
  const sha = "AB:" + "cd".repeat(30) + ":EF";
  assert.equal((await call(env, "/api/signatures", { method: "POST", body: { package: "com.phnem.vetro", sha256: "xyz" } })).status, 400);
  assert.equal((await call(env, "/api/signatures", { method: "POST", body: { package: "com.phnem.vetro", sha256: sha, label: "fdroid" } })).status, 200);
  const stored = sqlite.prepare("SELECT sha256, enabled FROM app_signatures").get();
  assert.match(stored.sha256, /^ab(cd){30}ef$/);
  assert.equal((await call(env, "/api/signatures/toggle", { method: "POST", body: { package: "com.phnem.vetro", sha256: stored.sha256, enabled: false } })).status, 200);
  assert.equal(sqlite.prepare("SELECT enabled FROM app_signatures").get().enabled, 0);
});

test("тарифы: валидация и запись, журнал", async () => {
  const { env, sqlite } = freshEnv();
  assert.equal((await call(env, "/api/tiers/pro", { method: "PATCH", body: { per_minute: -1 } })).status, 400);
  assert.equal((await call(env, "/api/tiers/pro", { method: "PATCH", body: { per_day: 1.5 } })).status, 400);
  assert.equal((await call(env, "/api/tiers/nope", { method: "PATCH", body: { per_day: 5 } })).status, 400);
  assert.equal((await call(env, "/api/tiers/pro", { method: "PATCH", body: { per_day: 12345, allow_covers: false, price_stars: 450 } })).status, 200);
  const t = sqlite.prepare("SELECT per_day, allow_covers, price_stars FROM tiers WHERE name = 'pro'").get();
  assert.deepEqual({ ...t }, { per_day: 12345, allow_covers: 0, price_stars: 450 });
  const log = (await call(env, "/api/log")).data.log;
  assert.equal(log[0].action, "tier.update");
  assert.equal(log[0].actor, OWNER);
});

test("обзор считает ключи, установки и очередь", async () => {
  const { env } = freshEnv();
  const o = (await call(env, "/api/overview")).data;
  assert.equal(o.keys.find((k) => k.tier === "pro").n, 1);
  assert.equal(o.installs[0].n, 1);
  assert.equal(o.outbox_pending, 0);
});

// --- заказы с сайта (tools/books-billing) ---------------------------------------------------------------------------

const SVG = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 9 9"><path d="M0 0L9 9"/></svg>';

function seedWeb(sqlite) {
  sqlite.exec("INSERT INTO web_customers (id, email, language, banned, created_at) VALUES (1, 'buyer@example.com', 'en', 0, 1)");
  sqlite.exec("INSERT INTO api_keys (id, key_hash, key_prefix, tier, status, owner, created_at, expires_at) VALUES ('k_111111111111', 'h-web1', 'vk_pro_zzzz…', 'pro', 'active', 'web:1', 1, 99999999999999)");
  sqlite.exec("INSERT INTO api_keys (id, key_hash, key_prefix, tier, status, owner, created_at, expires_at) VALUES ('k_222222222222', 'h-web2', 'vk_pro_yyyy…', 'pro', 'active', 'web:test', 1, 99999999999999)");
  const order = sqlite.prepare("INSERT INTO web_orders (checkout_ref, customer_id, tier, provider, method, billing, days, amount_minor, status, key_id, project_name, project_type, project_description, origins, email_failed, note, created_at, paid_at, policies_accepted_at) " +
    "VALUES (?, 1, 'pro', ?, 'card', 'subscription', 30, 700, 'paid', ?, ?, 'site', 'A <b>site</b> description', '[\"example.com\"]', ?, ?, ?, ?, 5)");
  order.run("ord_" + "a".repeat(32), "paddle", "k_111111111111", "My <img src=x onerror=alert(1)>", 1, null, NOW - 1000, NOW - 500);
  order.run("ord_" + "b".repeat(32), "mock", "k_222222222222", "Test project", 0, null, NOW - 900, NOW - 400);
  sqlite.exec(`INSERT INTO contract_signatures (order_id, signer, terms_hash, refund_hash, privacy_hash, signature_svg, client_signed_at, accepted_at, lang) VALUES (1, 'Ivan Petrov', 'f3bee9bb6eb9', 'a1b2c3d4e5f6', '0123456789ab', '${SVG}', '2026-11-23T11:59:00.000Z', 5, 'en')`);
}

test("тарифы: цена в центах правится в панели, отрицательная отклоняется", async () => {
  const { env, sqlite } = freshEnv();
  const t = (await call(env, "/api/tiers")).data.tiers.find((x) => x.name === "pro");
  assert.equal(t.price_usd_minor, 700);
  assert.equal((await call(env, "/api/tiers/pro", { method: "PATCH", body: { price_usd_minor: -1 } })).status, 400);
  assert.equal((await call(env, "/api/tiers/pro", { method: "PATCH", body: { price_usd_minor: 900 } })).status, 200);
  assert.equal(sqlite.prepare("SELECT price_usd_minor FROM tiers WHERE name = 'pro'").get().price_usd_minor, 900);
  assert.match(APP_JS, /price_usd_minor/);
});

test("заказы сайта: список без подписи, с e-mail, проектом, версией условий и меткой письма", async () => {
  const { env, sqlite } = freshEnv();
  seedWeb(sqlite);
  const r = await call(env, "/api/web-orders");
  assert.equal(r.status, 200);
  assert.equal(r.data.orders.length, 2);
  const o = r.data.orders.find((x) => x.provider === "paddle");
  assert.equal(o.email, "buyer@example.com");
  assert.equal(o.project_name, "My <img src=x onerror=alert(1)>");
  assert.equal(o.signer, "Ivan Petrov");
  assert.equal(o.terms_hash, "f3bee9bb6eb9");
  assert.equal(o.accepted_at, 5);
  assert.equal(o.email_failed, 1);
  assert.equal(o.has_signature, 1);
  assert.equal(o.key_prefix, "vk_pro_zzzz…");
  assert.equal(r.text.includes("<svg"), false, "сам SVG в список не попадает");
  assert.equal(r.text.includes("key_hash"), false);
});

test("подпись отдаётся только как data:-адрес картинки, неизвестный заказ — 404", async () => {
  const { env, sqlite } = freshEnv();
  seedWeb(sqlite);
  const r = await call(env, "/api/web-orders/1/signature");
  assert.equal(r.status, 200);
  assert.match(r.data.src, /^data:image\/svg\+xml;base64,[A-Za-z0-9+/=]+$/);
  assert.equal(Buffer.from(r.data.src.split(",")[1], "base64").toString("utf8"), SVG);
  assert.equal((await call(env, "/api/web-orders/2/signature")).status, 404, "у заказа нет подписи");
  assert.equal((await call(env, "/api/web-orders/99/signature")).status, 404);
  assert.match(APP_JS, /"img", \{ class: "sig", src: s\.src/);
});

test("обзор: доход сайта за 30 дней в центах, тестовые заказы не считаются", async () => {
  const { env, sqlite } = freshEnv();
  seedWeb(sqlite);
  const o = (await call(env, "/api/overview")).data;
  assert.deepEqual(o.paid_web_30d, { orders: 1, usd_minor: 700 });
  sqlite.exec(`UPDATE web_orders SET paid_at = ${NOW - 31 * 86_400_000} WHERE provider = 'paddle'`);
  assert.deepEqual((await call(env, "/api/overview")).data.paid_web_30d, { orders: 0, usd_minor: 0 });
});

test("бан покупателя сайта отзывает его активные ключи (owner web:<id> и выданные его заказами), разбан не возвращает их", async () => {
  const { env, sqlite } = freshEnv();
  seedWeb(sqlite);
  assert.equal((await call(env, "/api/web-customers/99/ban", { method: "POST", body: {} })).status, 404);
  assert.equal((await call(env, "/api/web-customers/1/ban", { method: "POST", body: {} })).status, 200);
  assert.equal(sqlite.prepare("SELECT banned FROM web_customers WHERE id = 1").get().banned, 1);
  const st = (id) => sqlite.prepare("SELECT status, revoked_at FROM api_keys WHERE id = ?").get(id);
  assert.equal(st("k_111111111111").status, "revoked");
  assert.equal(st("k_222222222222").status, "revoked");
  assert.equal(st("k_aaaaaaaaaaaa").status, "active", "ключ Telegram-покупателя не тронут");
  assert.match(JSON.stringify(sqlite.prepare("SELECT * FROM admin_log").all()), /web_customer\.ban/);
  assert.equal((await call(env, "/api/web-customers/1/unban", { method: "POST", body: {} })).status, 200);
  assert.equal(sqlite.prepare("SELECT banned FROM web_customers WHERE id = 1").get().banned, 0);
  assert.equal(st("k_111111111111").status, "revoked");
});

test("панель, выложенная раньше схемы сайта, не падает: заказов нет, доход нулевой", async () => {
  const { env, sqlite } = freshEnv();
  sqlite.exec("DROP TABLE contract_signatures; DROP TABLE web_orders; DROP TABLE web_customers;");
  assert.deepEqual((await call(env, "/api/web-orders")).data, { orders: [] });
  assert.deepEqual((await call(env, "/api/overview")).data.paid_web_30d, { orders: 0, usd_minor: 0 });
  assert.equal((await call(env, "/api/web-orders/1/signature")).status, 404);
  assert.equal((await call(env, "/api/web-customers/1/ban", { method: "POST", body: {} })).status, 404);
});

test("заказ сайта: хэши трёх документов и число запросов по ключу (без _denied)", async () => {
  const { env, sqlite } = freshEnv();
  seedWeb(sqlite);
  sqlite.exec("INSERT INTO usage_daily (key_id, day, route, requests) VALUES ('k_111111111111', '2026-11-20', 'search', 7), ('k_111111111111', '2026-11-21', 'books', 3), ('k_111111111111', '2026-11-21', '_denied', 50)");
  const o = (await call(env, "/api/web-orders")).data.orders.find((x) => x.provider === "paddle");
  assert.equal(o.requests_total, 10);
  assert.equal(o.refund_hash, "a1b2c3d4e5f6");
  assert.equal(o.privacy_hash, "0123456789ab");
  assert.equal(o.policies_accepted_at, 5);
  assert.equal(o.kind, "new");
});

test("ручной возврат: заказ refunded, ключ отозван, продление ключ не трогает, повтор отклонён", async () => {
  const { env, sqlite } = freshEnv();
  seedWeb(sqlite);
  assert.equal((await call(env, "/api/web-orders/99/refund", { method: "POST", body: {} })).status, 404);
  assert.equal((await call(env, "/api/web-orders/1/refund", { method: "POST", body: {} })).status, 200);
  assert.equal(sqlite.prepare("SELECT note FROM web_orders WHERE id = 1").get().note, "refunded_manual");
  assert.equal(sqlite.prepare("SELECT status FROM api_keys WHERE id = 'k_111111111111'").get().status, "revoked");
  assert.equal((await call(env, "/api/web-orders/1/refund", { method: "POST", body: {} })).status, 400, "уже не paid");
  sqlite.exec("UPDATE web_orders SET kind = 'renew' WHERE id = 2");
  assert.equal((await call(env, "/api/web-orders/2/refund", { method: "POST", body: {} })).status, 200);
  assert.equal(sqlite.prepare("SELECT status FROM api_keys WHERE id = 'k_222222222222'").get().status, "active", "ключ продления не отзывается");
  assert.match(JSON.stringify(sqlite.prepare("SELECT * FROM admin_log").all()), /web_order\.refund/);
});

test("обзор: доход сайта включает продления подписки (кроме тестовых), у заказа виден статус подписки", async () => {
  const { env, sqlite } = freshEnv();
  seedWeb(sqlite);
  sqlite.exec("INSERT INTO web_subscriptions (id, sub_ref, provider, order_id, status, created_at) VALUES (1, 'sub_1', 'paddle', 1, 'active', 1)");
  sqlite.exec(`INSERT INTO web_renewals (subscription_id, provider_ref, amount_minor, status, paid_at) VALUES (1, 'i1', 700, 'paid', ${NOW - 100}), (1, 'i2', 700, 'refunded', ${NOW - 100})`);
  assert.deepEqual((await call(env, "/api/overview")).data.paid_web_30d, { orders: 2, usd_minor: 1400 });
  const o = (await call(env, "/api/web-orders")).data.orders.find((x) => x.provider === "paddle");
  assert.equal(o.sub_status, "active");
  assert.equal(o.billing, "subscription");
  assert.equal(o.days, 30);
  await call(env, "/api/web-orders/1/refund", { method: "POST", body: {} });
  assert.equal(sqlite.prepare("SELECT status FROM web_subscriptions").get().status, "canceled", "ручной возврат гасит подписку в учёте");
});

// --- dashboard «Продажи» ---------------------------------------------------------------------------------------------

test("продажи: доход за 30 дней по дням, способам и тарифам; mock и возвраты не считаются", async () => {
  const { env, sqlite } = freshEnv();
  seedWeb(sqlite);
  sqlite.exec(`INSERT INTO web_orders (checkout_ref, customer_id, tier, provider, method, billing, days, amount_minor, status, project_name, project_type, project_description, created_at, paid_at, policies_accepted_at)
    VALUES ('ord_c', 1, 'basic', 'lava', 'lava', 'one_time', 90, 900, 'paid', 'P', 'other', 'description 10 chars', ${NOW - 3 * 86_400_000}, ${NOW - 3 * 86_400_000}, 5),
           ('ord_d', 1, 'ultra', 'usdt', 'usdt', 'one_time', 30, 1200, 'refunded', 'P', 'other', 'description 10 chars', ${NOW - 2 * 86_400_000}, ${NOW - 2 * 86_400_000}, 5),
           ('ord_e', 1, 'pro', 'lava', 'lava', 'one_time', 30, 700, 'paid', 'P', 'other', 'description 10 chars', ${NOW - 40 * 86_400_000}, ${NOW - 40 * 86_400_000}, 5)`);
  sqlite.exec("INSERT INTO web_subscriptions (id, sub_ref, provider, order_id, status, created_at) VALUES (1, 'sub_1', 'paddle', 1, 'active', 1)");
  sqlite.exec(`INSERT INTO web_renewals (subscription_id, provider_ref, amount_minor, status, paid_at) VALUES (1, 'i1', 700, 'paid', ${NOW - 86_400_000}), (1, 'i2', 700, 'refunded', ${NOW - 86_400_000})`);
  const r = await call(env, "/api/sales");
  assert.equal(r.status, 200);
  const s = r.data;
  assert.equal(s.totals.usd_minor, 700 + 900 + 700, "заказ paddle + пакет lava + продление; mock, refunded и старше 30 дней не входят");
  assert.equal(s.totals.payments, 3);
  assert.equal(s.days.length, 30);
  assert.equal(s.days.reduce((a, d) => a + d.usd_minor, 0), s.totals.usd_minor);
  assert.equal(s.days.at(-1).day, new Date(NOW).toISOString().slice(0, 10));
  assert.deepEqual(s.by_provider.map((x) => [x.provider, x.usd_minor, x.n]), [["paddle", 1400, 2], ["lava", 900, 1]], "по убыванию дохода");
  assert.deepEqual(s.by_tier.map((x) => x.tier).sort(), ["basic", "pro"]);
  assert.equal(s.totals.orders_created, 3, "paddle, lava и usdt за 30 дней: mock не в счёт, заказ 40-дневной давности не входит");
  assert.equal(s.totals.orders_paid, 3, "оплаченные и возвращённые: все три были оплачены");
  assert.deepEqual(s.subscriptions, [{ status: "active", n: 1 }]);
});

test("продажи: проблемные заказы, ключи сайта и истекающие; тестовые ключи не считаются", async () => {
  const { env, sqlite } = freshEnv();
  seedWeb(sqlite);
  sqlite.exec(`INSERT INTO web_orders (checkout_ref, customer_id, tier, provider, method, billing, days, amount_minor, status, note, project_name, project_type, project_description, created_at, policies_accepted_at)
    VALUES ('ord_f', 1, 'pro', 'usdt', 'usdt', 'one_time', 90, 2000, 'pending', 'partially_paid', 'P', 'other', 'description 10 chars', ${NOW - 1000}, 5),
           ('ord_g', 1, 'pro', 'lava', 'lava', 'one_time', 90, 2000, 'failed', 'provider_failed', 'P', 'other', 'description 10 chars', ${NOW - 1000}, 5),
           ('ord_h', 1, 'pro', 'lava', 'lava', 'one_time', 90, 2000, 'refunded', 'refunded', 'P', 'other', 'description 10 chars', ${NOW - 1000}, 5)`);
  sqlite.exec(`UPDATE api_keys SET expires_at = ${NOW + 2 * 86_400_000} WHERE id = 'k_111111111111'`);
  sqlite.exec(`UPDATE api_keys SET expires_at = ${NOW + 2 * 86_400_000} WHERE id = 'k_222222222222'`);
  const s = (await call(env, "/api/sales")).data;
  const notes = s.attention.map((o) => o.note ?? "email");
  assert.ok(notes.includes("partially_paid"), "недоплата видна");
  assert.ok(!notes.includes("provider_failed") && !notes.includes("refunded"), "обычный провал оплаты и возврат шумом не считаются");
  assert.ok(s.attention.some((o) => o.email_failed === 1), "письмо не ушло");
  assert.deepEqual(s.active_keys, [{ tier: "pro", n: 1 }], "web:test не считается");
  assert.equal(s.expiring.length, 1);
  assert.equal(s.expiring[0].id, "k_111111111111");
  assert.equal(s.expiring[0].billing, "subscription");
});

test("продажи: пустая база и база без таблиц сайта дают нули, а не ошибку; вкладка есть в странице", async () => {
  const { env, sqlite } = freshEnv();
  const s = (await call(env, "/api/sales")).data;
  assert.deepEqual(s.totals, { usd_minor: 0, payments: 0, orders_created: 0, orders_paid: 0 });
  assert.equal(s.days.length, 30);
  sqlite.exec("DROP TABLE web_renewals; DROP TABLE web_subscriptions; DROP TABLE contract_signatures; DROP TABLE web_orders; DROP TABLE web_customers;");
  const empty = await call(env, "/api/sales");
  assert.equal(empty.status, 200);
  assert.equal(empty.data.totals.usd_minor, 0);
  assert.match(APP_JS, /"Продажи"/);
  assert.match(APP_JS, /\/api\/sales/);
  assert.equal(APP_JS.includes("innerHTML"), false);
  assert.equal(APP_JS.includes("setAttribute(\"style\""), false, "inline-стили запрещены CSP");
});
