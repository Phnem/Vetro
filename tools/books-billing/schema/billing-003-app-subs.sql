-- Подписка приложения (Pro / Ultra: перевод субтитров ИИ и другие облачные функции). Отдельно от web_orders: покупатель здесь установка
-- приложения (токен va_…), а не e-mail с договором. Идемпотентно:
--   npx wrangler d1 execute vetro-books --remote --file ../books-billing/schema/billing-003-app-subs.sql   (из tools/books-api)
-- Права пишутся в subs_entitlements (tools/books-api/schema/subs.sql), его нужно применить раньше.

CREATE TABLE IF NOT EXISTS app_sub_orders (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  order_ref TEXT NOT NULL UNIQUE,        -- «aso_» + 32 hex; уходит в metadata Polar и возвращается в каждом событии
  install_id TEXT NOT NULL,              -- installs.id из токена установки
  plan TEXT NOT NULL,                    -- pro | ultra
  provider TEXT NOT NULL,                -- polar
  amount_minor INTEGER NOT NULL,         -- центы США; считает сервер (APP_PLANS в src/app-subs.js), не клиент
  currency TEXT NOT NULL DEFAULT 'USD',
  sub_ref TEXT,                          -- id подписки у провайдера; ставится при первой оплате
  status TEXT NOT NULL DEFAULT 'pending',-- pending | active | canceled (продлений не будет, доступ до конца периода) | revoked | failed | expired
  note TEXT,                             -- mismatch_amount | mismatch_plan | refunded | refunded_cancel_failed | ...
  created_at INTEGER NOT NULL,
  canceled_at INTEGER
);
CREATE UNIQUE INDEX IF NOT EXISTS app_sub_orders_sub ON app_sub_orders(sub_ref) WHERE sub_ref IS NOT NULL;
CREATE INDEX IF NOT EXISTS app_sub_orders_install ON app_sub_orders(install_id);

-- Каждая оплата периода (первая и продления). UNIQUE(provider_ref): повтор вебхука ничего не продлевает.
CREATE TABLE IF NOT EXISTS app_sub_payments (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  order_id INTEGER NOT NULL REFERENCES app_sub_orders(id),
  provider_ref TEXT NOT NULL UNIQUE,     -- id заказа Polar (order.paid)
  amount_minor INTEGER NOT NULL,
  status TEXT NOT NULL DEFAULT 'paid',   -- paid | refunded
  paid_at INTEGER NOT NULL,
  access_until INTEGER NOT NULL          -- мс: конец оплаченного периода плюс запас; до этого права действуют
);
CREATE INDEX IF NOT EXISTS app_sub_payments_order ON app_sub_payments(order_id);
