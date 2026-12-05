-- Разговорный агент (src/agent.js): учёт вопросов за месяц и защита от частых и параллельных запросов. Идемпотентно.
--   npx wrangler d1 execute vetro-books --remote --file schema/agent.sql
-- Права берутся из subs_entitlements (schema/subs.sql): подписка у перевода и агента общая.

-- Один вопрос пользователя = одна строка. Не вышло получить ответ от модели — строка удаляется (возврат).
-- kind: question сейчас; image и video займут свои строки, когда появится разбор фото и видео (месячные лимиты по видам — quotas в skills/agent/tools.json).
CREATE TABLE IF NOT EXISTS agent_questions (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  install_id TEXT NOT NULL,                  -- installs.id (токен установки va_…)
  month      TEXT NOT NULL,                  -- YYYY-MM, UTC
  kind       TEXT NOT NULL DEFAULT 'question',
  at         INTEGER NOT NULL,               -- мс
  qid        TEXT NOT NULL,
  steps      INTEGER NOT NULL DEFAULT 0,
  -- Сколько мест месячной квоты занял вопрос: 1 обычный, thinkingWeight с включённым рассуждением (skills/agent/tools.json, modes.full).
  -- Схема в облаке ещё не применялась; если таблица уже есть без weight: ALTER TABLE agent_questions ADD COLUMN weight INTEGER NOT NULL DEFAULT 1;
  weight     INTEGER NOT NULL DEFAULT 1
);
CREATE UNIQUE INDEX IF NOT EXISTS agent_questions_by_qid ON agent_questions (install_id, qid);
CREATE INDEX IF NOT EXISTS agent_questions_by_install ON agent_questions (install_id, month, kind);
CREATE INDEX IF NOT EXISTS agent_questions_by_time ON agent_questions (install_id, at);

-- Один запрос одновременно на установку. busy_until страхует от зависшего: через lockSeconds замок считается свободным.
CREATE TABLE IF NOT EXISTS agent_lock (
  install_id TEXT PRIMARY KEY,
  busy_until INTEGER NOT NULL                -- мс; 0 = свободно
);
