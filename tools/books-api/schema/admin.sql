-- Админский доступ для тестирования (src/admin.js): безлимитный тариф для отдельных установок по PIN. Идемпотентно.
--   npx wrangler d1 execute vetro-books --remote --file schema/admin.sql
-- PIN лежит только в секрете Worker ADMIN_PIN_HASH (sha256 от "vetro-admin-v1:<pin>"), в репозитории и в приложении его нет.

-- Установки, которым выдан админский доступ. Отдельно от subs_entitlements: платная подписка установки не затирается и после
-- окончания админского срока продолжает действовать.
CREATE TABLE IF NOT EXISTS admin_installs (
  install_id TEXT PRIMARY KEY,               -- installs.id (токен установки va_…)
  expires_at INTEGER NOT NULL,               -- мс
  created_at INTEGER NOT NULL                -- мс
);

-- Неверные PIN: по ним считаются замки (на установку и общий), чтобы семь цифр нельзя было перебрать.
CREATE TABLE IF NOT EXISTS admin_attempts (
  install_id TEXT NOT NULL,
  at         INTEGER NOT NULL                -- мс
);
CREATE INDEX IF NOT EXISTS admin_attempts_by_time ON admin_attempts (at);
CREATE INDEX IF NOT EXISTS admin_attempts_by_install ON admin_attempts (install_id, at);
