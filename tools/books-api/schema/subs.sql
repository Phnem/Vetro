-- Перевод субтитров ИИ (src/subs.js): права подписчиков, учёт серий за месяц, термины тайтлов. Идемпотентно.
--   npx wrangler d1 execute vetro-books --remote --file schema/subs.sql

-- Права установки приложения. Строку пишет платёжный Worker после оплаты (VETRO-TAIL[subs-entitlement]); истёк срок — перевод закрыт.
CREATE TABLE IF NOT EXISTS subs_entitlements (
  install_id TEXT PRIMARY KEY,               -- installs.id (токен установки va_…)
  plan       TEXT NOT NULL,                  -- pro | ultra (месячные квоты — PLAN_QUOTAS в src/subs.js)
  expires_at INTEGER,                        -- мс; NULL = бессрочно
  source     TEXT NOT NULL DEFAULT 'billing',-- billing | owner | promo
  created_at INTEGER NOT NULL                -- мс
);

-- Серии, переведённые в этом месяце. Один файл (job = хеш текстов реплик + язык + версия скилла) считается один раз.
CREATE TABLE IF NOT EXISTS subs_jobs (
  install_id TEXT NOT NULL,
  month      TEXT NOT NULL,                  -- YYYY-MM, UTC
  job        TEXT NOT NULL,                  -- sha256 hex
  created_at INTEGER NOT NULL,               -- мс
  PRIMARY KEY (install_id, month, job)
);

-- Термины тайтла (имена, названия приёмов, сленг сеттинга): подмешиваются в перевод первыми, до 20 на порцию.
-- match — JSON-массив форм слова в исходном языке; keep — JSON-массив написаний, которые допустимо оставить в исходной письменности.
CREATE TABLE IF NOT EXISTS subs_title_terms (
  vetro_id TEXT NOT NULL,                    -- A00000050 | M… | S…
  src      TEXT NOT NULL,                    -- язык реплик: ru, ja, en
  target   TEXT NOT NULL,                    -- язык перевода
  match    TEXT NOT NULL,                    -- ["Гром"]
  hint     TEXT NOT NULL,                    -- как переводить, одной фразой
  keep     TEXT,                             -- ["田中"] или NULL
  PRIMARY KEY (vetro_id, src, target, match)
);

-- Звук, распознанный Whisper (/v1/subs/transcribe) в этом месяце по серии: место в квоте одно на серию, поэтому объём звука на серию
-- ограничен (MAX_AUDIO_PER_JOB в src/subs.js), иначе под одним job можно гнать бесконечно. chars — длина base64 принятых кусков.
CREATE TABLE IF NOT EXISTS subs_transcribe_usage (
  install_id TEXT NOT NULL,
  month      TEXT NOT NULL,                  -- YYYY-MM, UTC
  job        TEXT NOT NULL,                  -- sha256 hex, тот же что в subs_jobs
  chars      INTEGER NOT NULL,
  PRIMARY KEY (install_id, month, job)
);
