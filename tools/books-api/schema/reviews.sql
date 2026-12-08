-- Публичные отзывы под тайтлами каталога (src/reviews.js). Идемпотентно.
--   npx wrangler d1 execute vetro-books --remote --file schema/reviews.sql
-- Автор анонимен: в таблице только HMAC от id аккаунта Supabase (author), по нему отзыв ищется, правится и удаляется, но имя и почта
-- сюда не попадают. install_id нужен только для ограничения частоты и разбора злоупотреблений.

CREATE TABLE IF NOT EXISTS reviews (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  vetro_id   TEXT NOT NULL,                  -- A…/M…/S… из media
  author     TEXT NOT NULL,                  -- HMAC(APP_TOKEN_SECRET, 'review-author:' || id аккаунта), 32 hex
  install_id TEXT NOT NULL,
  rating     INTEGER,                        -- ×10, 10..100; NULL — отзыв без оценки (в среднее не входит)
  body       TEXT NOT NULL,
  lang       TEXT NOT NULL DEFAULT 'und',    -- язык оригинала по определению модели
  spoiler    INTEGER NOT NULL DEFAULT 0,     -- 1: автор отметил или модель заметила спойлер; приложение размывает текст до нажатия
  watched    INTEGER,                        -- серий просмотрено на момент отзыва (со слов приложения, сервер не проверяет)
  total      INTEGER,
  text_hash  TEXT NOT NULL,                  -- SHA-256 текста: перевод считается устаревшим, когда хеш не совпал
  status     TEXT NOT NULL DEFAULT 'ok',     -- 'ok' — проверен и виден; 'pending' — принят, но ИИ-модератор был недоступен: скрыт, пока cron не проверит
  attempts   INTEGER NOT NULL DEFAULT 0,     -- сколько проходов очереди модель не смогла разобрать именно этот текст (на 3-м он удаляется)
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);
-- Очередь непроверенных: cron (scheduled в worker.js) разбирает её, когда модель снова отвечает; порядок (attempts, updated_at).
-- Если таблица создана до колонки attempts: ALTER TABLE reviews ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0; DROP INDEX IF EXISTS reviews_pending;
CREATE INDEX IF NOT EXISTS reviews_pending ON reviews (status, attempts, updated_at);
-- Один отзыв на пару (тайтл, автор): повторная отправка заменяет прежний.
CREATE UNIQUE INDEX IF NOT EXISTS reviews_one_per_author ON reviews (vetro_id, author);
CREATE INDEX IF NOT EXISTS reviews_by_title ON reviews (vetro_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS reviews_by_author ON reviews (author);
CREATE INDEX IF NOT EXISTS reviews_by_install_time ON reviews (install_id, created_at);

-- Перевод отзыва на язык приложения: делается один раз, дальше отдаётся из таблицы. Правка отзыва стирает его переводы.
CREATE TABLE IF NOT EXISTS review_translations (
  review_id INTEGER NOT NULL,
  lang      TEXT NOT NULL,
  text_hash TEXT NOT NULL,
  body      TEXT NOT NULL,
  at        INTEGER NOT NULL,
  PRIMARY KEY (review_id, lang)
);

-- Суточный потолок обращений к модели (проверка текста и перевод): нейроны Workers AI общие с субтитрами и агентом.
-- key = 'YYYY-MM-DD:mod' | 'YYYY-MM-DD:tr' (общие потолки) | 'YYYY-MM-DD:try-install:<id>' | 'YYYY-MM-DD:try-author:<хеш>' (попытки модерации,
-- включая отклонённые). Строки прошлых дней удаляются при создании первой строки нового дня.
CREATE TABLE IF NOT EXISTS reviews_budget (
  key TEXT PRIMARY KEY,
  n   INTEGER NOT NULL DEFAULT 0
);
