import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import { cleanText, handleReviews, moderate, MODERATION_SYSTEM, processPending, translationIsSafe } from "../src/reviews.js";

const principal = { kind: "app", id: "inst1", tier: "app" };
const TITLE = "A00000001";
const NOW = 1_800_000_000_000;
const ENV = { REVIEWS_MODE: "on", APP_TOKEN_SECRET: "test-secret" };

function fakeD1() {
  const sqlite = new DatabaseSync(":memory:");
  sqlite.exec("CREATE TABLE media (id TEXT PRIMARY KEY)");
  sqlite.exec(readFileSync(new URL("../schema/reviews.sql", import.meta.url), "utf8"));
  sqlite.prepare("INSERT INTO media VALUES (?)").run(TITLE);
  sqlite.prepare("INSERT INTO media VALUES (?)").run("M00000002");
  return {
    prepare(sql) {
      const stmt = sqlite.prepare(sql);
      const make = (args) => ({
        all: async () => ({ results: stmt.all(...args) }),
        first: async () => stmt.get(...args) ?? null,
        run: async () => {
          const r = stmt.run(...args);
          return { meta: { changes: Number(r.changes), last_row_id: Number(r.lastInsertRowid) } };
        },
      });
      return { ...make([]), bind: (...args) => make(args) };
    },
  };
}

/** Модель-заглушка: отвечает по тому, какой системный промпт пришёл. */
function fakeAi({ verdict = { verdict: "ok", reason: "none", lang: "ru", spoiler: false }, translate = (items) => items.map((i) => ({ i: i.i, x: `EN:${i.text}` })), calls = [] } = {}) {
  return async (model, request) => {
    calls.push({ model, request });
    const system = request.messages[0].content;
    if (system === MODERATION_SYSTEM) return { choices: [{ message: { content: JSON.stringify(verdict) } }] };
    const input = JSON.parse(request.messages[1].content);
    return { choices: [{ message: { content: JSON.stringify({ t: translate(input.items) }) } }] };
  };
}

async function call(method, path, { body, account = "acct-token-0123456789abcdef", user = "user-1", db, ai = fakeAi(), env = {}, who = principal, now = NOW } = {}) {
  const headers = {};
  if (account) headers["x-vetro-account"] = account;
  const res = await handleReviews(
    new Request(`https://api.test${path}`, { method, headers, body: body === undefined ? undefined : typeof body === "string" ? body : JSON.stringify(body) }),
    { ...ENV, DB: db, ...env }, null, who,
    { ai, now: () => now, verifyAccount: async (_env, token) => (token.startsWith("acct-token") ? user : null) },
  );
  return { res, body: await res.json() };
}

const post = (db, over = {}, opts = {}) => call("POST", "/v1/reviews", { db, body: { id: TITLE, rating: 80, text: "Отличная концовка, смотрел на одном дыхании", watched: 12, total: 12, ...over }, ...opts });

test("cleanText: переносы и управляющие символы в пробел, края срезаются, длина ограничена", () => {
  assert.equal(cleanText("  а\n\nб\tв  "), "а б в");
  assert.equal(cleanText(42), "");
  assert.equal([...cleanText("я".repeat(900))].length, 500);
});

test("без токена установки 401, при REVIEWS_MODE=off 503, чужой метод 405, чужой путь 404", async () => {
  const db = fakeD1();
  assert.equal((await call("GET", `/v1/reviews?id=${TITLE}`, { db, who: null })).res.status, 401);
  assert.equal((await call("GET", `/v1/reviews?id=${TITLE}`, { db, env: { REVIEWS_MODE: "off" } })).res.status, 503);
  assert.equal((await call("PUT", "/v1/reviews", { db })).res.status, 405);
  assert.equal((await call("GET", "/v1/reviews/other", { db })).res.status, 404);
});

test("публикация: нужен аккаунт; токен без прав и плохие поля отклоняются", async () => {
  const db = fakeD1();
  assert.equal((await post(db, {}, { account: null })).res.status, 401);
  assert.equal((await post(db, {}, { account: "plain-token-0123456789abcdef" })).res.status, 401, "токен Supabase не прошёл проверку");
  assert.equal((await post(db, { id: "zzz" })).res.status, 400);
  assert.equal((await post(db, { rating: 5 })).res.status, 400);
  assert.equal((await post(db, { rating: 101 })).res.status, 400);
  assert.equal((await post(db, { text: " x " })).res.status, 400);
  assert.equal((await post(db, { id: "A99999999" })).res.status, 404, "тайтла нет в каталоге");
  assert.equal((await call("POST", "/v1/reviews", { db, body: "не json" })).res.status, 400);
});

test("публикация: отзыв записан анонимно, список отдаёт сводку и гистограмму без автора", async () => {
  const db = fakeD1();
  assert.equal((await post(db)).res.status, 201);
  assert.equal((await post(db, { rating: 100, text: "Шедевр без вопросов" }, { user: "user-2", now: NOW + 1000 })).res.status, 201);

  const { body } = await call("GET", `/v1/reviews?id=${TITLE}&lang=ru`, { db });
  assert.deepEqual(body.summary, { count: 2, rated: 2, avg: 9, hist: [0, 0, 0, 0, 0, 0, 0, 1, 0, 1] });
  assert.equal(body.items.length, 2);
  assert.equal(body.items[0].text, "Шедевр без вопросов", "новые выше");
  assert.equal(body.items[1].watched, 12);
  assert.ok(!JSON.stringify(body).includes("user-1") && !("author" in body.items[0]), "ни id аккаунта, ни хеша автора наружу не идёт");
  const stored = (await db.prepare("SELECT author FROM reviews").all()).results;
  assert.ok(stored.length === 2 && stored.every((r) => /^[0-9a-f]{32}$/.test(r.author)));
});

test("один отзыв на тайтл: повторная отправка заменяет прежний, а не добавляет второй", async () => {
  const db = fakeD1();
  assert.equal((await post(db)).res.status, 201);
  const again = await post(db, { rating: 60, text: "Пересмотрел, уже не так хорошо" }, { now: NOW + 1000 });
  assert.equal(again.res.status, 200);
  assert.equal(again.body.updated, true);
  const { body } = await call("GET", `/v1/reviews?id=${TITLE}&lang=ru`, { db });
  assert.equal(body.summary.count, 1);
  assert.equal(body.items[0].rating, 60);
  assert.equal(body.items[0].text, "Пересмотрел, уже не так хорошо");
});

test("модератор: n-слово отсекается без обращения к модели, мат допустим, оскорбление от модели даёт 422", async () => {
  const calls = [];
  const db = fakeD1();
  const slur = await post(db, { text: "this show is for n1gger fans" }, { ai: fakeAi({ calls }) });
  assert.equal(slur.res.status, 422);
  assert.deepEqual(slur.body, { error: "rejected", reason: "slur" });
  assert.equal(calls.length, 0, "явные формы ловятся без модели");

  assert.equal((await post(db, { text: "ниггер в каждой серии" }, { ai: fakeAi({ calls }) })).res.status, 422);
  const niger = await post(db, { text: "Действие в Нигере, а главный герой из Нигерии" }, { ai: fakeAi({ calls }), user: "user-2" });
  assert.equal(niger.res.status, 201, "страна не задета");

  const rude = await post(db, { text: "Сценаристы — конченые уроды, вы все тупые" }, { ai: fakeAi({ verdict: { verdict: "reject", reason: "insult", lang: "ru", spoiler: false } }), user: "user-3" });
  assert.equal(rude.res.status, 422);
  assert.equal(rude.body.reason, "insult");
  const mat = await post(db, { text: "Чёрт возьми, какая охренительная серия, пиздец как круто" }, { ai: fakeAi(), user: "user-4" });
  assert.equal(mat.res.status, 201, "мат без адресата проходит");
  assert.equal((await call("GET", `/v1/reviews?id=${TITLE}&lang=ru`, { db })).body.summary.count, 2, "отклонённое не записано");
});

const brokenAi = async () => ({ choices: [{ message: { content: "не json" } }] });

test("модератор недоступен: отзыв принят (202), но скрыт — ни в списке, ни в сводке", async () => {
  const db = fakeD1();
  const broken = await post(db, {}, { ai: brokenAi });
  assert.equal(broken.res.status, 202);
  assert.equal(broken.body.pending, true);
  assert.equal((await post(db, { text: "Второй отзыв при упавшей модели" }, { ai: async () => { throw new Error("capacity"); }, user: "user-2" })).res.status, 202);
  assert.equal((await post(db, { text: "Третий отзыв сверх суточного потолка" }, { env: { REVIEWS_MOD_DAILY: "1" }, user: "user-3" })).res.status, 202, "потолок на день исчерпан");
  const { body } = await call("GET", `/v1/reviews?id=${TITLE}`, { db });
  assert.equal(body.summary.count, 0);
  assert.deepEqual(body.items, []);
  assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM reviews WHERE status = 'pending'").first()).n, 3, "тексты лежат в очереди");
});

test("очередь: когда модель вернулась, processPending публикует чистые и удаляет оскорбительные; при сбое останавливается", async () => {
  const db = fakeD1();
  await post(db, { text: "Хороший отзыв из очереди" }, { ai: brokenAi, now: NOW });
  await post(db, { text: "Сценаристы — конченые уроды, вы все тупые" }, { ai: brokenAi, user: "user-2", now: NOW + 1 });
  await post(db, { text: "Ещё один нормальный отзыв" }, { ai: brokenAi, user: "user-3", now: NOW + 2 });

  const still = await processPending({ ...ENV, DB: db }, { ai: brokenAi }, NOW + 1000);
  assert.deepEqual(still, { approved: 0, rejected: 0, left: 3, dropped: 0 }, "пока модель лежит, ничего не меняется");
  assert.equal((await db.prepare("SELECT SUM(attempts) AS n FROM reviews").first()).n, 0, "простой модели попыток не засчитывает");
  assert.equal((await call("GET", `/v1/reviews?id=${TITLE}`, { db })).body.summary.count, 0);

  const ai = async (_model, request) => {
    const { text } = JSON.parse(request.messages[1].content);
    const reject = text.includes("уроды");
    return { choices: [{ message: { content: JSON.stringify({ verdict: reject ? "reject" : "ok", reason: reject ? "insult" : "none", lang: "ru", spoiler: false }) } }] };
  };
  const done = await processPending({ ...ENV, DB: db }, { ai }, NOW + 2000);
  assert.deepEqual(done, { approved: 2, rejected: 1, left: 0, dropped: 0 });
  const { body } = await call("GET", `/v1/reviews?id=${TITLE}&lang=ru`, { db });
  assert.equal(body.summary.count, 2);
  assert.deepEqual(body.items.map((i) => i.text).sort(), ["Ещё один нормальный отзыв", "Хороший отзыв из очереди"]);
  assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM reviews").first()).n, 2, "отклонённый удалён");
});

test("очередь: повторная отправка висящего текста снова проверяется; правка текста во время проверки не публикует старое", async () => {
  const db = fakeD1();
  assert.equal((await post(db, {}, { ai: brokenAi })).res.status, 202);
  const again = await post(db, {}, { now: NOW + 1000 });
  assert.equal(again.res.status, 200, "тот же текст, модель ответила: отзыв сразу виден");
  assert.equal((await call("GET", `/v1/reviews?id=${TITLE}`, { db })).body.summary.count, 1);

  await post(db, { text: "Новая версия отзыва, пока модель лежит" }, { ai: brokenAi, now: NOW + 2000 });
  assert.equal((await call("GET", `/v1/reviews?id=${TITLE}`, { db })).body.summary.count, 0, "правка при сбое прячет отзыв до проверки");
  // Автор успел поменять текст между выборкой очереди и записью вердикта: старый вердикт к новому тексту не применяется.
  const row = await db.prepare("SELECT id, text_hash FROM reviews").first();
  const racing = async () => {
    await db.prepare("UPDATE reviews SET text_hash = 'other' WHERE id = ?1").bind(row.id).run();
    return { choices: [{ message: { content: JSON.stringify({ verdict: "ok", reason: "none", lang: "ru", spoiler: false }) } }] };
  };
  assert.deepEqual(await processPending({ ...ENV, DB: db }, { ai: racing }, NOW + 3000), { approved: 0, rejected: 0, left: 0, dropped: 0 });
  assert.equal((await db.prepare("SELECT status FROM reviews").first()).status, "pending");
});

test("очередь: текст, который модель не разбирает, не блокирует остальных и после трёх проходов удаляется", async () => {
  const db = fakeD1();
  const POISON = "Текст, на котором модель выдаёт мусор";
  await post(db, { text: POISON }, { ai: brokenAi, now: NOW });
  // Модель жива для всего, кроме отравленного текста.
  const ai = async (_model, request) => {
    const { text } = JSON.parse(request.messages[1].content);
    if (text === POISON) return { choices: [{ message: { content: "не json" } }] };
    return { choices: [{ message: { content: JSON.stringify({ verdict: "ok", reason: "none", lang: "ru", spoiler: false }) } }] };
  };
  const env = { ...ENV, DB: db };
  const results = [];
  for (let i = 0; i < 3; i += 1) {
    await post(db, { text: `Нормальный отзыв номер ${i + 1}` }, { ai: brokenAi, user: `u${i}`, now: NOW + 10 + i });
    results.push(await processPending(env, { ai }, NOW + 1000 + i));
  }
  assert.deepEqual(results.map((r) => r.approved), [1, 1, 1], "каждый чистый отзыв прошёл, хотя отравленный стоял в очереди первым");
  assert.deepEqual(results.map((r) => r.dropped), [0, 0, 1]);
  assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM reviews WHERE status = 'pending'").first()).n, 0, "отравленный удалён после трёх неудач");
  assert.equal((await call("GET", `/v1/reviews?id=${TITLE}&lang=ru`, { db })).body.summary.count, 3);
});

test("очередь: модель упала посреди прохода — штрафа получает только строка, после которой контрольный текст прошёл", async () => {
  const db = fakeD1();
  await post(db, { text: "Первая отравленная строка" }, { ai: brokenAi, now: NOW });
  await post(db, { text: "Вторая отравленная строка" }, { ai: brokenAi, user: "u2", now: NOW + 1 });
  let canaryCalls = 0;
  const ai = async (_model, request) => {
    const { text } = JSON.parse(request.messages[1].content);
    if (text.startsWith("Great pacing") && (canaryCalls += 1) === 1) {
      return { choices: [{ message: { content: JSON.stringify({ verdict: "ok", reason: "none", lang: "en", spoiler: false }) } }] };
    }
    return { choices: [{ message: { content: "не json" } }] };
  };
  const res = await processPending({ ...ENV, DB: db }, { ai }, NOW + 1000);
  assert.deepEqual(res, { approved: 0, rejected: 0, left: 2, dropped: 0 });
  const attempts = (await db.prepare("SELECT attempts FROM reviews ORDER BY id").all()).results.map((r) => r.attempts);
  assert.deepEqual(attempts, [1, 0], "вторая строка штрафа не получила: к её неудаче модель уже лежала");
});

test("очередь: суточный потолок исчерпан — проход останавливается без штрафов и без обращения к модели", async () => {
  const db = fakeD1();
  await post(db, { text: "Отзыв ждёт, пока вернётся потолок" }, { ai: brokenAi, now: NOW });
  await post(db, { text: "Второй отзыв ждёт вместе с первым" }, { ai: brokenAi, user: "u2", now: NOW + 1 });
  const day = new Date(NOW + 1000).toISOString().slice(0, 10);
  await db.prepare("INSERT OR REPLACE INTO reviews_budget (key, n) VALUES (?1, 5)").bind(`${day}:mod`).run();
  let calls = 0;
  const ai = async () => { calls += 1; return { choices: [{ message: { content: JSON.stringify({ verdict: "ok", reason: "none", lang: "ru", spoiler: false }) } }] }; };
  const res = await processPending({ ...ENV, REVIEWS_MOD_DAILY: "5", DB: db }, { ai }, NOW + 1000);
  assert.deepEqual(res, { approved: 0, rejected: 0, left: 2, dropped: 0 });
  assert.equal(calls, 0);
  assert.equal((await db.prepare("SELECT SUM(attempts) AS n FROM reviews").first()).n, 0);
});

test("очередь: модель не отвечает даже на контрольный текст — проход останавливается на первой строке, попыток нет", async () => {
  const db = fakeD1();
  for (let i = 0; i < 6; i += 1) await post(db, { text: `Отзыв в очереди ${i + 1}` }, { ai: brokenAi, user: `u${i}`, now: NOW + i });
  let calls = 0;
  const ai = async () => { calls += 1; return { choices: [{ message: { content: "не json" } }] }; };
  const res = await processPending({ ...ENV, DB: db }, { ai }, NOW + 5000);
  assert.deepEqual(res, { approved: 0, rejected: 0, left: 6, dropped: 0 });
  assert.equal(calls, 4, "строка и контрольный текст × основная и запасная модели, остальные пять строк не трогали");
  assert.equal((await db.prepare("SELECT SUM(attempts) AS n FROM reviews").first()).n, 0);
});

test("модератор: запасная модель отвечает, если основная вернула мусор", async () => {
  let n = 0;
  const ai = async () => {
    n += 1;
    return n === 1 ? { choices: [{ message: { content: "???" } }] } : { choices: [{ message: { content: JSON.stringify({ verdict: "ok", reason: "none", lang: "en", spoiler: false }) } }] };
  };
  assert.deepEqual(await moderate({}, "Great pacing", { ai }, NOW), { ok: true, lang: "en", spoiler: false });
});

test("спойлер: помечает автор или модель", async () => {
  const db = fakeD1();
  const byModel = await post(db, {}, { ai: fakeAi({ verdict: { verdict: "ok", reason: "none", lang: "ru", spoiler: true } }) });
  assert.equal(byModel.body.spoiler, true);
  const byAuthor = await post(db, { spoiler: true }, { user: "user-2" });
  assert.equal(byAuthor.body.spoiler, true);
  const plain = await post(db, { text: "Обычный отзыв без раскрытия сюжета" }, { user: "user-3" });
  assert.equal(plain.body.spoiler, false);
  const items = (await call("GET", `/v1/reviews?id=${TITLE}&lang=ru`, { db })).body.items;
  assert.deepEqual(items.map((i) => i.spoiler), [false, true, true]);
});

test("перевод: первый запрос на новом языке зовёт модель, второй берёт из D1; оригинал рядом", async () => {
  const db = fakeD1();
  await post(db, { text: "Отличная концовка" });
  const calls = [];
  const ai = fakeAi({ calls });
  const translateCalls = () => calls.filter((c) => c.request.messages[0].content !== MODERATION_SYSTEM).length;
  const first = await call("GET", `/v1/reviews?id=${TITLE}&lang=en`, { db, ai });
  assert.equal(first.body.items[0].translated, true);
  assert.equal(first.body.items[0].text, "EN:Отличная концовка");
  assert.equal(first.body.items[0].original, "Отличная концовка");
  assert.equal(translateCalls(), 1);

  const second = await call("GET", `/v1/reviews?id=${TITLE}&lang=en`, { db, ai });
  assert.equal(second.body.items[0].text, "EN:Отличная концовка");
  assert.equal(translateCalls(), 1, "кэш: модель второй раз не зовётся");

  const same = await call("GET", `/v1/reviews?id=${TITLE}&lang=ru`, { db, ai });
  assert.equal(same.body.items[0].translated, false, "язык совпал с оригиналом: перевода нет");
  assert.equal(translateCalls(), 1);
});

test("перевод: правка текста стирает старые переводы; сбой модели отдаёт оригинал и ничего не кэширует", async () => {
  const db = fakeD1();
  await post(db, { text: "Отличная концовка" });
  await call("GET", `/v1/reviews?id=${TITLE}&lang=en`, { db });
  await post(db, { text: "Совсем другой текст теперь" }, { now: NOW + 1000 });
  const stale = await call("GET", `/v1/reviews?id=${TITLE}&lang=en`, { db, ai: fakeAi({ translate: () => [] }) });
  assert.equal(stale.body.items[0].translated, false, "старый перевод не показывается под новым текстом");
  assert.equal(stale.body.items[0].text, "Совсем другой текст теперь");
  assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM review_translations").first()).n, 0);
  const ok = await call("GET", `/v1/reviews?id=${TITLE}&lang=en`, { db });
  assert.equal(ok.body.items[0].text, "EN:Совсем другой текст теперь");
});

test("перевод: ответ модели с чужим id или слишком длинным текстом отбрасывается", async () => {
  const db = fakeD1();
  await post(db, { text: "Круто" });
  const long = await call("GET", `/v1/reviews?id=${TITLE}&lang=en`, { db, ai: fakeAi({ translate: (items) => items.map((i) => ({ i: i.i, x: "x".repeat(500) })) }) });
  assert.equal(long.body.items[0].translated, false);
  const foreign = await call("GET", `/v1/reviews?id=${TITLE}&lang=en`, { db, ai: fakeAi({ translate: () => [{ i: 999, x: "Hi" }] }) });
  assert.equal(foreign.body.items[0].translated, false);
});

test("постраничная выдача: курсор не повторяет и не теряет отзывы", async () => {
  const db = fakeD1();
  for (let i = 0; i < 5; i += 1) assert.equal((await post(db, { text: `Отзыв номер ${i + 1}` }, { user: `user-${i}`, now: NOW + i * 1000 })).res.status, 201);
  const page1 = await call("GET", `/v1/reviews?id=${TITLE}&lang=ru&limit=2`, { db });
  assert.deepEqual(page1.body.items.map((i) => i.text), ["Отзыв номер 5", "Отзыв номер 4"]);
  const page2 = await call("GET", `/v1/reviews?id=${TITLE}&lang=ru&limit=2&cursor=${page1.body.next}`, { db });
  assert.deepEqual(page2.body.items.map((i) => i.text), ["Отзыв номер 3", "Отзыв номер 2"]);
  const page3 = await call("GET", `/v1/reviews?id=${TITLE}&lang=ru&limit=2&cursor=${page2.body.next}`, { db });
  assert.deepEqual(page3.body.items.map((i) => i.text), ["Отзыв номер 1"]);
  assert.equal(page3.body.next, null);
});

test("пустой тайтл: сводка нулевая; отзыв без оценки не входит в среднее", async () => {
  const db = fakeD1();
  assert.deepEqual((await call("GET", `/v1/reviews?id=${TITLE}`, { db })).body, { summary: { count: 0, rated: 0, avg: null, hist: Array(10).fill(0) }, items: [], next: null });
  await post(db, { rating: null, text: "Без оценки, просто мысль" });
  await post(db, { rating: 70, text: "Хорошо, но затянуто" }, { user: "user-2" });
  const { summary } = (await call("GET", `/v1/reviews?id=${TITLE}`, { db })).body;
  assert.equal(summary.count, 2);
  assert.equal(summary.rated, 1);
  assert.equal(summary.avg, 7);
});

test("удаление: свой отзыв по тайтлу, все свои отзывы разом; чужие остаются", async () => {
  const db = fakeD1();
  await post(db);
  await post(db, { id: "M00000002", text: "Фильм тоже понравился" });
  await post(db, { text: "Чужой отзыв остаётся" }, { user: "user-2" });
  assert.equal((await call("DELETE", `/v1/reviews?id=${TITLE}`, { db })).body.deleted, 1);
  assert.equal((await call("GET", `/v1/reviews?id=${TITLE}`, { db })).body.summary.count, 1);
  assert.equal((await call("DELETE", "/v1/reviews/mine", { db })).body.deleted, 1);
  assert.equal((await call("GET", `/v1/reviews?id=${TITLE}`, { db })).body.summary.count, 1, "отзыв user-2 цел");
  assert.equal((await call("DELETE", "/v1/reviews/mine", { db, account: null })).res.status, 401);
});

test("частота: больше 30 записей за сутки с одной установки — 429, на следующие сутки можно снова", async () => {
  const db = fakeD1();
  for (let i = 0; i < 30; i += 1) assert.equal((await post(db, { text: `Отзыв ${i} достаточно длинный` }, { user: `user-${i}`, now: NOW + i })).res.status, 201);
  assert.equal((await post(db, { text: "Тридцать первый отзыв за сутки" }, { user: "user-x", now: NOW + 100 })).res.status, 429);
  assert.equal((await post(db, { text: "Тридцать первый, но на следующий день" }, { user: "user-x", now: NOW + 86_400_000 + 1000 })).res.status, 201);
});

test("перевод: слово, которого не было в отзыве (оскорбление, ссылка, почта), не публикуется и не кэшируется", async () => {
  assert.equal(translationIsSafe("Отличная концовка", "Great ending"), true);
  assert.equal(translationIsSafe("Отличная концовка", "Great ending, nigger"), false);
  assert.equal(translationIsSafe("Отличная концовка", "Great ending, see https://spam.example"), false);
  assert.equal(translationIsSafe("Отличная концовка", "Great ending, mail me bad@spam.com"), false);
  assert.equal(translationIsSafe("Смотрите на spam.com", "Watch it on spam.com"), true, "ссылка была в оригинале");

  const db = fakeD1();
  await post(db, { text: "Отличная концовка" });
  const bad = await call("GET", `/v1/reviews?id=${TITLE}&lang=en`, { db, ai: fakeAi({ translate: (items) => items.map((i) => ({ i: i.i, x: "Great ending, nigger" })) }) });
  assert.equal(bad.body.items[0].translated, false);
  assert.equal(bad.body.items[0].text, "Отличная концовка");
  assert.equal((await db.prepare("SELECT COUNT(*) AS n FROM review_translations").first()).n, 0);
});

test("попытки модерации: отклонённые тексты тоже считаются на установку и на аккаунт (429), старые дни чистятся", async () => {
  const db = fakeD1();
  const rude = { verdict: "reject", reason: "insult", lang: "ru", spoiler: false };
  for (let i = 0; i < 40; i += 1) assert.equal((await post(db, { text: `Оскорбление номер ${i} для проверки` }, { ai: fakeAi({ verdict: rude }), user: `u${i % 30}` })).res.status, 422, `попытка ${i}`);
  const blocked = await post(db, { text: "Сорок первая попытка с этой установки" }, { ai: fakeAi({ verdict: rude }), user: "fresh" });
  assert.equal(blocked.res.status, 429);
  assert.equal(blocked.body.scope, "attempts");
  // Один аккаунт с другой установки упирается в свой счётчик.
  const other = { kind: "app", id: "inst2", tier: "app" };
  for (let i = 0; i < 40; i += 1) assert.equal((await post(db, { text: `Попытка аккаунта ${i} с новой установки` }, { ai: fakeAi({ verdict: rude }), user: "same", who: other })).res.status, 422);
  assert.equal((await post(db, { text: "Попытка аккаунта сверх лимита" }, { ai: fakeAi({ verdict: rude }), user: "same", who: { ...other, id: "inst3" } })).res.status, 429);
  // Следующий день: счётчики прошлого дня удалены.
  await post(db, { text: "Нормальный отзыв на следующий день" }, { user: "morning", now: NOW + 86_400_000 + 5000 });
  const days = (await db.prepare("SELECT DISTINCT substr(key, 1, 10) AS d FROM reviews_budget").all()).results.map((r) => r.d);
  assert.equal(days.length, 1);
});
