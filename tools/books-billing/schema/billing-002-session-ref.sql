-- id инвойса/сессии у провайдера (lava.top: contractId): по нему заказ находится в вебхуке, где нет нашего номера.
-- ВЫПОЛНЯТЬ ОДИН РАЗ для базы, где billing.sql применён до этой колонки (ALTER ... ADD COLUMN не идемпотентен):
--   npx wrangler d1 execute vetro-books --remote --file ../books-billing/schema/billing-002-session-ref.sql   (из tools/books-api)
-- Новые базы получают колонку из billing.sql и эту миграцию не применяют.
ALTER TABLE web_orders ADD COLUMN session_ref TEXT;
CREATE INDEX IF NOT EXISTS web_orders_session ON web_orders(session_ref);
