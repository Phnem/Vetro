import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import { ADMIN_DAYS, handleAdmin, pinHash } from "../src/admin.js";
import { handleAgent } from "../src/agent.js";
import { issueAppToken, routeOf } from "../src/access.js";
import { PLAN_QUOTAS, UNLIMITED_FROM, entitlementOf } from "../src/subs.js";

// Тестовый PIN: настоящий лежит только в секрете Worker и в этот репозиторий не попадает.
const PIN = "1234567";
const T0 = Date.UTC(2026, 11, 5, 12);
const DAY = 86_400_000;

function fakeD1() {
  const sqlite = new DatabaseSync(":memory:");
  for (const f of ["access", "subs", "agent", "admin"]) sqlite.exec(readFileSync(new URL(`../schema/${f}.sql`, import.meta.url), "utf8"));
  return {
    sqlite,
    prepare(sql) {
      const stmt = sqlite.prepare(sql);
      const make = (args) => ({
        all: async () => ({ results: stmt.all(...args) }),
        first: async () => stmt.get(...args) ?? null,
        run: async () => ({ meta: { changes: Number(stmt.run(...args).changes) } }),
      });
      return { ...make([]), bind: (...args) => make(args) };
    },
  };
}

const app = (id) => ({ kind: "app", id, tier: "app" });
async function env(extra = {}) {
  return { DB: fakeD1(), ADMIN_PIN_HASH: await pinHash(PIN), ...extra };
}
const call = (e, path, { method = "POST", body, who = "inst1", now = T0 } = {}) =>
  handleAdmin(new Request(`https://api.test${path}`, { method, body: body === undefined ? undefined : JSON.stringify(body) }), e, app(who), { now: () => now });
const unlock = (e, pin, opts) => call(e, "/v1/admin/unlock", { body: { pin }, ...opts });

test("админ: без секрета маршрут выключен, без токена установки 401", async () => {
  const off = { DB: fakeD1() };
  assert.equal((await unlock(off, PIN)).status, 503);
  assert.deepEqual(await (await call(off, "/v1/admin/status", { method: "GET" })).json(), { enabled: false, admin: false });
  assert.equal((await handleAdmin(new Request("https://api.test/v1/admin/unlock", { method: "POST", body: "{}" }), await env(), null)).status, 401);
  assert.equal((await handleAdmin(new Request("https://api.test/v1/admin/unlock", { method: "POST", body: "{}" }), await env(), { kind: "key", id: "k" })).status, 401);
});

test("админ: верный PIN даёт тариф admin только этой установке, срок ADMIN_DAYS", async () => {
  const e = await env();
  assert.equal(await entitlementOf(e, "inst1", T0), null);
  const res = await unlock(e, PIN);
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { admin: true, expires_at: T0 + ADMIN_DAYS * DAY });
  assert.deepEqual(await entitlementOf(e, "inst1", T0 + DAY), { plan: "admin", expiresAt: T0 + ADMIN_DAYS * DAY, source: "admin" });
  assert.equal(await entitlementOf(e, "other-device", T0 + DAY), null, "другое устройство прав не получило");
  assert.equal(await entitlementOf(e, "inst1", T0 + (ADMIN_DAYS + 1) * DAY), null, "срок истёк");
  assert.deepEqual(await (await call(e, "/v1/admin/status", { method: "GET", now: T0 + DAY })).json(), { enabled: true, admin: true, expires_at: T0 + ADMIN_DAYS * DAY });
  assert.deepEqual(await (await call(e, "/v1/admin/status", { method: "GET", who: "other-device" })).json(), { enabled: true, admin: false });
});

test("админ: квота безлимитная для агента и перевода", async () => {
  assert.ok(PLAN_QUOTAS.admin >= UNLIMITED_FROM);
  const manifest = JSON.parse(readFileSync(new URL("../skills/agent/tools.json", import.meta.url), "utf8"));
  assert.ok(manifest.quotas.admin.question >= UNLIMITED_FROM);
});

test("админ: неверный PIN — 403 с остатком попыток, пятая неверная закрывает установку замком, даже верный PIN после неё не проходит", async () => {
  const e = await env();
  const left = [];
  for (let i = 0; i < 5; i++) {
    const r = await unlock(e, "7654321", { now: T0 + i });
    assert.equal(r.status, 403);
    left.push((await r.json()).attempts_left);
  }
  assert.deepEqual(left, [4, 3, 2, 1, 0]);
  const locked = await unlock(e, PIN, { now: T0 + 10 });
  assert.equal(locked.status, 429);
  const body = await locked.json();
  assert.equal(body.error, "locked");
  assert.ok(body.retry_after > 0 && body.retry_after <= 15 * 60);
  assert.equal(locked.headers.get("retry-after"), String(body.retry_after));
  assert.equal(await entitlementOf(e, "inst1", T0 + 10), null);
  // Другая установка не заперта, а у первой замок снимается через окно.
  assert.equal((await unlock(e, PIN, { who: "inst2", now: T0 + 20 })).status, 200);
  assert.equal((await unlock(e, PIN, { now: T0 + 16 * 60_000 })).status, 200);
});

test("админ: общий замок — тридцать неверных попыток с разных установок закрывают вход всем на час", async () => {
  const e = await env();
  for (let i = 0; i < 30; i++) assert.equal((await unlock(e, "0000000", { who: `bot${i}`, now: T0 + i })).status, 403);
  const r = await unlock(e, PIN, { who: "fresh", now: T0 + 100 });
  assert.equal(r.status, 429);
  assert.equal((await unlock(e, PIN, { who: "fresh", now: T0 + 61 * 60_000 })).status, 200);
});

test("админ: форма PIN проверяется до обращения к хешу и попыток не тратит", async () => {
  const e = await env();
  for (const pin of ["", "12", "abcdefg", "1234 567", 1234567, null, "1".repeat(13)]) {
    assert.equal((await unlock(e, pin)).status, 400, String(pin));
  }
  assert.equal((await call(e, "/v1/admin/unlock", { body: undefined })).status, 400);
  assert.equal(e.DB.sqlite.prepare("SELECT COUNT(*) AS n FROM admin_attempts").get().n, 0);
  assert.equal((await call(e, "/v1/admin/unlock", { method: "GET" })).status, 405);
  assert.equal((await call(e, "/v1/admin/nope")).status, 404);
});

test("админ: lock снимает доступ, платная подписка установки при этом не затирается", async () => {
  const e = await env();
  e.DB.sqlite.prepare("INSERT INTO subs_entitlements VALUES ('inst1', 'pro', NULL, 'billing', 0)").run();
  assert.equal((await entitlementOf(e, "inst1", T0)).plan, "pro");
  await unlock(e, PIN);
  assert.equal((await entitlementOf(e, "inst1", T0)).plan, "admin", "админ старше подписки");
  assert.deepEqual(await (await call(e, "/v1/admin/lock")).json(), { admin: false });
  assert.deepEqual(await entitlementOf(e, "inst1", T0), { plan: "pro", expiresAt: null, source: "billing" });
  // Строка с планом admin в платной таблице админом не считается.
  e.DB.sqlite.prepare("UPDATE subs_entitlements SET plan = 'admin'").run();
  assert.equal(await entitlementOf(e, "inst1", T0), null);
});

test("админ: агент без лимита частоты — двенадцать вопросов подряд проходят, квота показывает безлимит", async () => {
  const e = await env({ AGENT_MODE: "on" });
  await unlock(e, PIN);
  const ai = async () => ({ choices: [{ message: { content: "Ок." } }], usage: { prompt_tokens: 10, completion_tokens: 2 } });
  const ask = async (env) => {
    const res = await handleAgent(
      new Request("https://api.test/v1/agent/chat", { method: "POST", body: JSON.stringify({ messages: [{ role: "user", content: "привет" }], mode: "full" }) }),
      env, { waitUntil() {} }, app("inst1"), { ai, now: () => T0 + DAY },
    );
    const text = await res.text();
    return { status: res.status, events: res.headers.get("content-type").includes("ndjson") ? text.trim().split("\n").map((l) => JSON.parse(l)) : [] };
  };
  for (let i = 0; i < 12; i++) {
    const r = await ask(e);
    assert.equal(r.status, 200, `вопрос ${i + 1}`);
    assert.equal(r.events.at(-1).t, "done");
  }
  const meta = (await ask(e)).events[0];
  assert.ok(meta.limit >= UNLIMITED_FROM);
  // Обычная подписка на тех же двенадцати вопросах упирается в частоту.
  const plain = await env({ AGENT_MODE: "on" });
  plain.DB.sqlite.prepare("INSERT INTO subs_entitlements VALUES ('inst1', 'pro', NULL, 'billing', 0)").run();
  let limited = 0;
  for (let i = 0; i < 12; i++) if ((await ask(plain)).status === 429) limited++;
  assert.ok(limited > 0, "у обычной подписки частота ограничена");
});

test("админ: маршрут подключён в точке входа Worker, закрыт токеном установки и недоступен ключам клиентов", async () => {
  assert.equal(routeOf("/v1/admin/unlock"), "admin");
  const worker = (await import("../src/worker.js")).default;
  globalThis.caches ??= { default: { match: async () => undefined, put: async () => {} } };
  const e = { ...(await env()), ACCESS_MODE: "open", APP_TOKEN_SECRET: "s" };
  const anonymous = await worker.fetch(new Request("https://api.test/v1/admin/status"), e, { waitUntil() {} });
  assert.equal(anonymous.status, 401);
  const foreign = await worker.fetch(new Request("https://api.test/v1/admin/unlock", { method: "POST", headers: { authorization: "Bearer vk_pro_" + "a".repeat(32) }, body: "{}" }), e, { waitUntil() {} });
  assert.equal(foreign.status, 403, "ключ стороннего клиента админу не годится");
  const token = await issueAppToken("s", "inst1", 3600);
  const ok = await worker.fetch(new Request("https://api.test/v1/admin/unlock", { method: "POST", headers: { authorization: `Bearer ${token}` }, body: JSON.stringify({ pin: PIN }) }), e, { waitUntil() {} });
  assert.equal(ok.status, 200);
  assert.equal((await ok.json()).admin, true);
});
