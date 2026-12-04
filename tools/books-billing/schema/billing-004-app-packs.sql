-- Предоплаченные пакеты подписки приложения (lava.top и USDT): Pro / Ultra на 30 / 90 / 180 / 365 дней без автопродления.
-- Отдельно от app_sub_orders (Polar, ежемесячное списание): у пакета нет подписки у провайдера и конца периода, срок считает наш сервер.
-- Идемпотентно (применять после billing-003-app-subs.sql и books-api/schema/subs.sql):
--   npx wrangler d1 execute vetro-books --remote --file ../books-billing/schema/billing-004-app-packs.sql   (из tools/books-api)

CREATE TABLE IF NOT EXISTS app_pack_orders (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  order_ref TEXT NOT NULL UNIQUE,         -- «aso_» + 32 hex; уходит в lava.top (clientUtm.utm_content) и NOWPayments (order_id)
  install_id TEXT NOT NULL,               -- installs.id из токена установки
  plan TEXT NOT NULL,                     -- pro | ultra
  days INTEGER NOT NULL,                  -- 30 | 90 | 180 | 365
  provider TEXT NOT NULL,                 -- lava | usdt
  amount_minor INTEGER NOT NULL,          -- центы США; считает сервер (APP_PACK_PRICE_USD в src/pricing.js), не клиент
  currency TEXT NOT NULL DEFAULT 'USD',
  session_ref TEXT,                       -- id инвойса провайдера (по нему lava.top находит заказ: в payment.success нет нашего номера)
  provider_ref TEXT UNIQUE,               -- id платежа; ставится при оплате, повтор доставки ничего не продлевает
  status TEXT NOT NULL DEFAULT 'pending', -- pending | paid | refunded | failed | expired
  note TEXT,                              -- mismatch_amount | mismatch_currency | provider_failed | partially_paid | refunded | ...
  created_at INTEGER NOT NULL,
  paid_at INTEGER,
  applied_at INTEGER,                     -- когда срок записан в subs_entitlements (ровно один раз)
  refunded_at INTEGER                     -- когда срок снят обратно (ровно один раз)
);
CREATE UNIQUE INDEX IF NOT EXISTS app_pack_orders_session ON app_pack_orders(session_ref) WHERE session_ref IS NOT NULL;
CREATE INDEX IF NOT EXISTS app_pack_orders_install ON app_pack_orders(install_id);
