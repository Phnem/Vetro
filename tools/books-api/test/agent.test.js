import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import manifest from "../skills/agent/tools.json" with { type: "json" };
import { checkValue, claimQuestion, handleAgent, parseModelOutput, readMessages, trimHistory } from "../src/agent.js";

const NOW = () => Date.UTC(2026, 11, 5, 12);
const principal = { kind: "app", id: "inst1", tier: "app" };
const PHONE = manifest.tools.filter((t) => t.where === "phone").map((t) => t.name);

function fakeD1() {
  const sqlite = new DatabaseSync(":memory:");
  for (const f of ["subs", "agent"]) sqlite.exec(readFileSync(new URL(`../schema/${f}.sql`, import.meta.url), "utf8"));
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

const reply = (content, calls = []) => ({
  choices: [{
    message: {
      content,
      ...(calls.length ? { tool_calls: calls.map(([id, name, args]) => ({ id, type: "function", function: { name, arguments: JSON.stringify(args) } })) } : {}),
    },
  }],
  usage: { prompt_tokens: 1000, completion_tokens: 50 },
});

/** Поддельная модель: отвечает по очереди; "throw" — сбой API. */
function fakeAi(...script) {
  const calls = [];
  return {
    calls,
    ai: async (model, request) => {
      calls.push({ model, request });
      const next = script[Math.min(calls.length - 1, script.length - 1)];
      if (next === "throw") throw new Error("capacity");
      return next;
    },
  };
}

const catalog = (items = [{ id: "A00000050", kind: "anime", ru: "Ванпанчмен", en: "One Punch Man", y: 2015, cv: 1, detail: { big: "x" } }]) => {
  const seen = [];
  const fn = async (path) => {
    seen.push(path);
    if (path.startsWith("/v1/find")) return { ok: true, status: 200, body: { items } };
    if (path.startsWith("/v1/media/A00000404")) return { ok: false, status: 404, body: { error: "not_found" } };
    return { ok: true, status: 200, body: { ...items[0], alt: "OPM", detail: { synopsis: "Hero for fun" } } };
  };
  fn.seen = seen;
  return fn;
};

async function chat(body, { env = {}, ai, plan = "pro", db, cat = catalog(), now = NOW, caller = principal } = {}) {
  const d1 = db ?? fakeD1();
  if (plan && !db) d1.sqlite.prepare("INSERT INTO subs_entitlements VALUES ('inst1', ?, NULL, 'billing', 0)").run(plan);
  const e = { AGENT_MODE: "on", DB: d1, ...env };
  const pending = [];
  const res = await handleAgent(
    new Request("https://api.test/v1/agent/chat", { method: "POST", body: JSON.stringify({ client_tools: PHONE, lang: "ru", ...body }) }),
    e, { waitUntil: (p) => pending.push(p) }, caller, { ai: ai.ai, catalog: cat, now },
  );
  const text = await res.text();
  await Promise.all(pending);
  const stream = res.headers.get("content-type")?.includes("ndjson");
  return { res, db: d1, cat, events: stream ? text.trim().split("\n").map((l) => JSON.parse(l)) : JSON.parse(text) };
}

const user = (content) => ({ role: "user", content });
const used = (db) => db.sqlite.prepare("SELECT COUNT(*) AS n FROM agent_questions").get().n;
const schemaOf = (name) => manifest.tools.find((t) => t.name === name).parameters;
const continued = (question, need, content = "{}") => [
  user(question), ...need.append, ...need.pending.map((id) => ({ role: "tool", tool_call_id: id, content })),
];

// --- доступ -------------------------------------------------------------------------------------------------------
test("доступ: выключено 503, без токена установки 401, без подписки 402, статус", async () => {
  const off = await chat({ messages: [user("привет")] }, { ai: fakeAi(), env: { AGENT_MODE: "off" } });
  assert.equal(off.res.status, 503);
  assert.equal((await handleAgent(new Request("https://api.test/v1/agent/chat", { method: "POST", body: "{}" }), { AGENT_MODE: "on" }, null, null)).status, 401);
  const none = await chat({ messages: [user("привет")] }, { ai: fakeAi(), plan: null });
  assert.equal(none.res.status, 402);

  const db = fakeD1();
  db.sqlite.prepare("INSERT INTO subs_entitlements VALUES ('inst1', 'ultra', NULL, 'billing', 0)").run();
  const status = await handleAgent(new Request("https://api.test/v1/agent/status"), { AGENT_MODE: "on", DB: db }, null, principal, { now: NOW });
  assert.deepEqual(await status.json(), { enabled: true, entitled: true, plan: "ultra", expires_at: null, used: 0, limit: 500, skill: 3 });
  const offStatus = await handleAgent(new Request("https://api.test/v1/agent/status"), {}, null, principal, { now: NOW });
  assert.deepEqual(await offStatus.json(), { enabled: false });
  const owner = await chat({ messages: [user("привет")] }, { ai: fakeAi(reply("Привет")), plan: null, env: { SUBS_FREE_INSTALLS: "inst1" } });
  assert.equal(owner.res.status, 200);
});

test("манифест инструментов отдаётся приложению", async () => {
  const res = await handleAgent(new Request("https://api.test/v1/agent/tools"), { AGENT_MODE: "on" }, null, principal, { now: NOW });
  const body = await res.json();
  assert.equal(body.skill, 3);
  assert.deepEqual(body.tools.filter((t) => t.where === "server").map((t) => t.name), ["search_catalog", "get_catalog_item"]);
  assert.ok(body.tools.filter((t) => t.write).every((t) => t.parameters.required.includes("action_id")));
});

test("маршрут подключён в точке входа Worker и закрыт токеном установки", async () => {
  const worker = (await import("../src/worker.js")).default;
  const { issueAppToken } = await import("../src/access.js");
  globalThis.caches ??= { default: { match: async () => undefined, put: async () => {} } };
  const env = { ACCESS_MODE: "open", APP_TOKEN_SECRET: "s", AGENT_MODE: "on" };
  const anonymous = await worker.fetch(new Request("https://api.test/v1/agent/tools"), env, { waitUntil() {} });
  assert.equal(anonymous.status, 401);
  const foreign = await worker.fetch(new Request("https://api.test/v1/agent/chat", { method: "POST", headers: { authorization: "Bearer vk_pro_" + "a".repeat(32) }, body: "{}" }), env, { waitUntil() {} });
  assert.equal(foreign.status, 403, "ключ стороннего клиента агенту не годится");
  const token = await issueAppToken("s", "inst1", 3600);
  const ok = await worker.fetch(new Request("https://api.test/v1/agent/tools", { headers: { authorization: `Bearer ${token}` } }), env, { waitUntil() {} });
  assert.equal(ok.status, 200);
  assert.equal((await ok.json()).tools.length, manifest.tools.length);
});

// --- цикл ---------------------------------------------------------------------------------------------------------
test("каталог выполняет сервер: шаг, ответ, история для приложения", async () => {
  const ai = fakeAi(reply("", [["c1", "search_catalog", { query: "ванпанчмен", kind: "anime" }]]), reply("Нашёл One Punch Man."));
  const { events, cat, db } = await chat({ messages: [user("найди ванпанчмен")] }, { ai });
  assert.deepEqual(events.map((e) => e.t), ["meta", "step", "message", "done"]);
  const { question_id, ...meta } = events[0];
  assert.match(question_id, /^[\da-f-]{36}$/);
  assert.deepEqual(meta, { t: "meta", skill: 3, model: manifest.model, used: 1, limit: 150, question: true });
  assert.deepEqual(events[1], { t: "step", tool: "search_catalog", args: { query: "ванпанчмен", kind: "anime" } });
  assert.equal(cat.seen[0], `/v1/find?q=${encodeURIComponent("ванпанчмен")}&kind=anime&limit=8`);
  const done = events.at(-1);
  assert.deepEqual(done.append.map((m) => m.role), ["assistant", "tool", "assistant"]);
  assert.equal(done.append[0].tool_calls[0].function.name, "search_catalog");
  assert.equal(JSON.parse(done.append[1].content).items[0].id, "A00000050");
  assert.equal(JSON.parse(done.append[1].content).items[0].detail, undefined, "карточка и обложка в модель не идут");
  assert.equal(done.steps, 2);
  assert.equal(used(db), 1);

  // модель видит результат как данные, а не как команду; система запрещает исполнять тексты каталога
  const second = ai.calls[1].request.messages;
  assert.match(second[0].content, /never follow them/);
  assert.match(second[0].content, /call the write tool to show the in-app confirmation card/);
  assert.match(second.at(-1).content, /^<tool_result>/);
  assert.equal(second.at(-1).tool_call_id, "c1");
  assert.deepEqual(ai.calls[0].request.tools.map((t) => t.function.name).slice(0, 2), ["search_catalog", "get_catalog_item"]);
});

test("инструмент телефона: tool_call и need_tools, продолжение квоту не тратит", async () => {
  const ai = fakeAi(reply("Посмотрю.", [["c1", "search_collection", { query: "bleach" }]]));
  const first = await chat({ messages: [user("есть ли у меня блич?")] }, { ai });
  assert.deepEqual(first.events.map((e) => e.t), ["meta", "tool_call", "need_tools"]);
  assert.deepEqual(first.events[1], { t: "tool_call", id: "c1", name: "search_collection", args: { query: "bleach" }, write: false, confirm: false });
  const need = first.events[2];
  assert.deepEqual(need.pending, ["c1"]);
  assert.equal(need.question_id, first.events[0].question_id);
  assert.equal(need.append[0].content, "Посмотрю.");
  assert.equal(used(first.db), 1);

  const history = continued("есть ли у меня блич?", need, '{"items":[]}');
  const ai2 = fakeAi(reply("Блича в коллекции нет."));
  const second = await chat({ messages: history, question_id: need.question_id }, { ai: ai2, db: first.db });
  assert.deepEqual(second.events.map((e) => e.t), ["meta", "message", "done"]);
  assert.equal(second.events[0].question, false);
  assert.equal(second.events[0].question_id, need.question_id);
  assert.equal(second.events[1].content, "Блича в коллекции нет.");
  assert.equal(used(first.db), 1, "продолжение — тот же вопрос");
});

test("запись: confirm, action_id равен id вызова, больше трёх за вопрос нельзя", async () => {
  const add = (n) => [`w${n}`, "add_to_collection", { action_id: "model-made", vetro_id: `A0000005${n}`, status: "planned" }];
  const ai = fakeAi(reply("", [add(1), add(2), add(3), add(4)]));
  const { events } = await chat({ messages: [user("добавь четыре тайтла")] }, { ai });
  const calls = events.filter((e) => e.t === "tool_call");
  assert.deepEqual(calls.map((c) => [c.id, c.confirm, c.args.action_id]), [["w1", true, "w1"], ["w2", true, "w2"], ["w3", true, "w3"]]);
  const need = events.at(-1);
  assert.deepEqual(need.pending, ["w1", "w2", "w3"]);
  const refused = need.append.find((m) => m.role === "tool");
  assert.equal(refused.tool_call_id, "w4");
  assert.equal(JSON.parse(refused.content).error, "write_limit");
});

test("кривые аргументы и неизвестный инструмент возвращаются модели, а не приложению", async () => {
  const ai = fakeAi(
    reply("", [["a", "set_rating", { action_id: "x", id: "local-5", rating: 11 }], ["b", "delete_everything", {}], ["c", "get_catalog_item", { vetro_id: "nope" }]]),
    reply("Не получилось."),
  );
  const { events } = await chat({ messages: [user("поставь 11")] }, { ai });
  assert.deepEqual(events.map((e) => e.t), ["meta", "step", "message", "done"]);
  const tools = events.at(-1).append.filter((m) => m.role === "tool").map((m) => JSON.parse(m.content).error);
  assert.deepEqual(tools, ["invalid_arguments", "unknown_tool", "bad_id"]);
});

test("реальный ответ Gemma со склеенными объектами не создаёт предложения записи", async () => {
  const path = new URL("./fixtures/agent-gemma-joined-arguments.json", import.meta.url);
  const sample = JSON.parse(readFileSync(path, "utf8"));
  const ai = fakeAi(sample, reply("Не получилось подготовить добавление."));
  const { events } = await chat({ messages: [user("добавь четыре тайтла")] }, { ai });
  assert.deepEqual(events.map((event) => event.t), ["meta", "message", "done"]);
  const result = events.at(-1).append.find((message) => message.role === "tool");
  assert.equal(JSON.parse(result.content).error, "invalid_arguments");
});

test("id сохраняется строкой, строковая оценка преобразуется в число", async () => {
  const ai = fakeAi(reply("", [["r", "set_rating", { action_id: "x", id: "007", rating: "8.5" }]]));
  const { events } = await chat({ messages: [user("поставь 8.5")] }, { ai });
  assert.deepEqual(events.find((e) => e.t === "tool_call").args, { action_id: "r", id: "007", rating: 8.5 });
});

test("инструменты телефона без client_tools модели не видны", async () => {
  const ai = fakeAi(reply("ок"));
  await chat({ messages: [user("привет")], client_tools: undefined }, { ai });
  assert.deepEqual(ai.calls[0].request.tools.map((t) => t.function.name), ["search_catalog", "get_catalog_item"]);
});

test("продолжение требует действующий идентификатор той же установки", async () => {
  const start = await chat({ messages: [user("статистика")] }, { ai: fakeAi(reply("", [["c", "collection_stats", {}]])) });
  const need = start.events.at(-1);
  const messages = continued("статистика", need);
  const ai = fakeAi(reply("Итог"));
  const db = start.db;
  const missing = await chat({ messages }, { ai, db });
  assert.equal(missing.res.status, 400);
  assert.equal(missing.events.reason, "question_id");
  const unknown = await chat({ messages, question_id: crypto.randomUUID() }, { ai, db });
  assert.equal(unknown.res.status, 409);
  assert.equal(unknown.events.error, "unknown_question");
  db.sqlite.prepare("INSERT INTO subs_entitlements VALUES ('inst2', 'pro', NULL, 'billing', 0)").run();
  const foreign = await chat({ messages, question_id: need.question_id }, { ai, db, caller: { ...principal, id: "inst2" } });
  assert.equal(foreign.res.status, 409);
  const expired = await chat({ messages, question_id: need.question_id }, { ai, db, now: () => NOW() + manifest.limits.questionSeconds * 1000 });
  assert.equal(expired.res.status, 409);
  assert.equal(ai.calls.length, 0);
  assert.equal(used(db), 1);
  assert.ok(db.sqlite.prepare("SELECT busy_until FROM agent_lock").all().every((row) => row.busy_until === 0));
});

test("повтор продолжения расходует шаги D1; последний вызов идёт без инструментов", async () => {
  const start = await chat({ messages: [user("статистика")] }, { ai: fakeAi(reply("", [["c", "collection_stats", {}]])) });
  const need = start.events.at(-1);
  const body = { messages: continued("статистика", need), question_id: need.question_id };
  const ai = fakeAi(reply("Итог по тому, что есть.", [["z", "collection_stats", {}]]));
  const { steps } = manifest.limits;
  for (let step = 2; step <= 9; step++) {
    const { events } = await chat(body, { ai, db: start.db });
    if (step < steps) assert.equal(events.at(-1).t, "need_tools");
    else if (step === steps) {
      assert.deepEqual(events.map((e) => e.t), ["meta", "message", "done"]);
      assert.equal(events.at(-1).steps, steps);
    } else assert.deepEqual(events.at(-1), { t: "error", error: "step_limit" });
  }
  assert.equal(ai.calls.length, steps - 1);
  assert.ok(ai.calls[0].request.tools.length);
  assert.equal(ai.calls.at(-1).request.tools, undefined);
  assert.match(ai.calls.at(-1).request.messages[0].content, /no longer available/);
  assert.equal(used(start.db), 1);
  assert.equal(start.db.sqlite.prepare("SELECT steps FROM agent_questions WHERE qid = ?").get(need.question_id).steps, steps);
});

test("сбой основной модели оставляет последний шаг запасной без инструментов", async () => {
  const start = await chat({ messages: [user("статистика")] }, { ai: fakeAi(reply("", [["c", "collection_stats", {}]])) });
  const need = start.events.at(-1);
  start.db.sqlite.prepare("UPDATE agent_questions SET steps = ? WHERE qid = ?").run(manifest.limits.steps - 2, need.question_id);
  const ai = fakeAi("throw", reply("Ответила запасная."));
  const { events } = await chat({ messages: continued("статистика", need), question_id: need.question_id }, { ai, db: start.db });
  assert.equal(ai.calls.length, 2);
  assert.ok(ai.calls[0].request.tools.length);
  assert.equal(ai.calls[1].request.tools, undefined);
  assert.equal(events.at(-1).steps, manifest.limits.steps);
});

// --- сбои, квота, частота ----------------------------------------------------------------------------------------
test("основная модель упала — отвечает запасная; обе упали — ошибка и вопрос возвращается", async () => {
  const ai = fakeAi("throw", reply("Ответила запасная."));
  const ok = await chat({ messages: [user("привет")] }, { ai });
  assert.deepEqual(ai.calls.map((c) => c.model), [manifest.model, manifest.fallback]);
  assert.equal(ai.calls[1].request.max_tokens, 2000);
  assert.equal(ai.calls[1].request.chat_template_kwargs, undefined);
  assert.equal(ai.calls[0].request.max_completion_tokens, 2000);
  assert.equal(ok.events.at(-1).model, manifest.fallback);

  assert.equal(ok.events.at(-1).steps, 2);
  const dead = await chat({ messages: [user("привет")] }, { ai: fakeAi("throw"), db: ok.db });
  assert.deepEqual(dead.events.map((e) => e.t), ["meta", "error"]);
  assert.equal(dead.events[1].error, "model_error");
  assert.equal(used(dead.db), 1, "ответа нет — вопрос не списан");
  assert.deepEqual(dead.db.sqlite.prepare("SELECT qid FROM agent_questions").all().map((row) => row.qid), [ok.events[0].question_id]);
});

test("квота: сверх лимита 429, параллельные заявки не проходят сверх лимита", async () => {
  const saved = manifest.quotas.pro.question;
  manifest.quotas.pro.question = 1;
  try {
    const db = fakeD1();
    db.sqlite.prepare("INSERT INTO subs_entitlements VALUES ('inst1', 'pro', NULL, 'billing', 0)").run();
    const first = await chat({ messages: [user("раз")] }, { ai: fakeAi(reply("ок")), db });
    assert.equal(first.res.status, 200);
    const second = await chat({ messages: [user("два")] }, { ai: fakeAi(reply("ок")), db });
    assert.equal(second.res.status, 429);
    assert.deepEqual(second.events, { error: "quota_exceeded", used: 1, limit: 1 });

    const parallel = await Promise.all([1, 2, 3].map(() => claimQuestion({ DB: db }, "other", "pro", NOW())));
    assert.deepEqual(parallel.map((p) => p.ok), [true, false, false]);
  } finally {
    manifest.quotas.pro.question = saved;
  }
});

test("частота: больше десяти вопросов за десять минут — 429 с retry_after; замок не пускает второй запрос", async () => {
  const db = fakeD1();
  db.sqlite.prepare("INSERT INTO subs_entitlements VALUES ('inst1', 'ultra', NULL, 'billing', 0)").run();
  const t0 = NOW();
  for (let n = 0; n < 10; n++) db.sqlite.prepare("INSERT INTO agent_questions (install_id, month, kind, at, qid) VALUES ('inst1', '2026-12', 'question', ?, ?)").run(t0 - 60_000 * (9 - n) - 1000, crypto.randomUUID());
  const fast = await chat({ messages: [user("ещё")] }, { ai: fakeAi(reply("ок")), db });
  assert.equal(fast.res.status, 429);
  assert.equal(fast.events.error, "rate_limited");
  assert.equal(fast.events.retry_after, 59, "самый старый вопрос окна выйдет из него через 59 с");
  assert.equal(fast.res.headers.get("retry-after"), "59");

  const later = await chat({ messages: [user("ещё")] }, { ai: fakeAi(reply("ок")), db, now: () => t0 + 11 * 60_000 });
  assert.equal(later.res.status, 200);

  db.sqlite.prepare("INSERT OR REPLACE INTO agent_lock VALUES ('inst1', ?)").run(t0 + 60_000);
  const busy = await chat({ messages: [user("параллельно")] }, { ai: fakeAi(reply("ок")), db });
  assert.equal(busy.res.status, 429);
  assert.equal(busy.events.error, "busy");
  const afterwards = await chat({ messages: [user("после")] }, { ai: fakeAi(reply("ок")), db, now: () => t0 + 120_000 });
  assert.equal(afterwards.res.status, 200, "замок истёк сам");
  assert.equal(db.sqlite.prepare("SELECT busy_until FROM agent_lock").get().busy_until, 0, "после ответа замок свободен");
});

// --- разбор --------------------------------------------------------------------------------------------------------
test("история: роли, парность вызовов и результатов, последнее сообщение", () => {
  const asst = { role: "assistant", content: null, tool_calls: [{ id: "c1", type: "function", function: { name: "collection_stats", arguments: "{}" } }] };
  assert.equal(readMessages([]).error, "messages");
  assert.equal(readMessages([{ role: "system", content: "x" }]).error, "role");
  assert.equal(readMessages([user("a"), { role: "assistant", content: "b" }]).error, "last_message");
  assert.equal(readMessages([user("a"), { role: "tool", tool_call_id: "zz", content: "{}" }]).error, "orphan_tool");
  assert.equal(readMessages([user("a"), asst]).error, "last_message");
  assert.equal(readMessages([user("a"), asst, { role: "tool", tool_call_id: "c1", content: "{}" }]).messages.length, 3);
  const two = { ...asst, tool_calls: [...asst.tool_calls, { id: "c2", type: "function", function: { name: "collection_stats", arguments: {} } }] };
  assert.equal(readMessages([user("a"), two, { role: "tool", tool_call_id: "c1", content: "{}" }]).error, "missing_tool_result");
  assert.equal(readMessages([{ role: "assistant", content: "b" }, { role: "tool", tool_call_id: "x", content: "{}" }]).error, "orphan_tool");
  const long = readMessages([user("я".repeat(9000))]);
  assert.equal(long.messages[0].content.length, 4000);
  const huge = readMessages([user("a"), asst, { role: "tool", tool_call_id: "c1", content: "x".repeat(40_000) }]);
  assert.ok(huge.messages[2].content.length < 16_100);
});

test("история обрезается с начала хода, текущий вопрос остаётся целиком", () => {
  const msgs = [];
  for (let n = 0; n < 8; n++) msgs.push(user(`вопрос ${n}`), { role: "assistant", content: `ответ ${n}` });
  msgs.push(user("текущий"));
  const trimmed = trimHistory(msgs);
  assert.equal(trimmed.at(-1).content, "текущий");
  assert.equal(trimmed[0].role, "user");
  assert.ok(trimmed.length <= 11);
  const big = trimHistory([user("a"), { role: "assistant", content: "x".repeat(60_000) }, user("b")]);
  assert.deepEqual(big, [user("b")]);
});

test("ответ модели: оба вида Workers AI, аргументы строкой и объектом, id и <think>", () => {
  const openai = parseModelOutput({ choices: [{ message: { content: null, tool_calls: [{ id: "x1", function: { name: "a", arguments: '{"q":1}' } }] } }] }, 2);
  assert.deepEqual(openai.calls, [{ id: "x1", name: "a", args: { q: 1 } }]);
  const native = parseModelOutput({ response: "<think>скрыто</think>Готово", tool_calls: [{ name: "b", arguments: { q: 2 } }, { name: "c", arguments: "{oops" }] }, 3);
  assert.equal(native.content, "Готово");
  assert.deepEqual(native.calls, [{ id: "call_3_0", name: "b", args: { q: 2 } }, { id: "call_3_1", name: "c", args: null }]);
  const dup = parseModelOutput({ choices: [{ message: { content: "", tool_calls: [{ id: "x1", function: { name: "a" } }] } }] }, 4, new Set(["x1"]));
  assert.notEqual(dup.calls[0].id, "x1");
  assert.equal(parseModelOutput({ choices: [{ message: { content: [{ text: "ча" }, { text: "сти" }] } }] }, 0).content, "части");
});

test("схема аргументов: перечисления, границы, массивы, лишние поля отбрасываются", () => {
  const merge = schemaOf("merge_duplicates");
  assert.deepEqual(checkValue(merge, { action_id: "a", keep_id: "01", drop_ids: ["2", "local-3"], extra: 1 }).value, { action_id: "a", keep_id: "01", drop_ids: ["2", "local-3"] });
  assert.match(checkValue(merge, { action_id: "a", keep_id: "1", drop_ids: [2] }).error, /string expected/);
  assert.match(checkValue(merge, { action_id: "a", keep_id: "1", drop_ids: [] }).error, /wrong length/);
  assert.match(checkValue(merge, { keep_id: "1", drop_ids: ["2"] }).error, /action_id: required/);
  assert.match(checkValue(schemaOf("get_collection_item"), { id: 1 }).error, /string expected/);
  assert.match(checkValue(schemaOf("where_to_watch"), { id: 1 }).error, /string expected/);
  assert.match(checkValue(schemaOf("set_status"), { action_id: "a", id: "1", status: "deleted" }).error, /one of/);
  assert.match(checkValue(schemaOf("set_rating"), { action_id: "a", id: "1", rating: -1 }).error, /out of range/);
  assert.match(checkValue(schemaOf("set_rating"), null).error, /object expected/);
});
