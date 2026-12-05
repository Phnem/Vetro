# vetro-books-billing

Платёжный Worker Vetro API: `https://billing.vetrostudio.bid/v1/billing/...`. Принимает заказ с сайта Vetro Studio (тариф, проект, подпись договора),
ведёт к оплате и после **подтверждённой вебхуком** оплаты выдаёт ключ API (`vk_<tier>_...`): страница успеха показывает его один раз, ещё он уходит письмом.
Задание и контракт с сайтом: `.scratch/billing/worker-brief.md`. Ключи и тарифы: `docs/adr/0003-api-access-keys-and-tiers.md`.

**Платёжные системы здесь не выбраны и не подключены.** Есть движок, интерфейс провайдера (`src/providers/index.js`) и переходник `mock`
для тестового режима без денег. Боевой приём денег включается только по слову владельца и после того, как он прочитал условия на сайте.

## Маршруты

| Маршрут | Что делает |
|---|---|
| `POST /v1/billing/checkout` | валидация → rate limit → метод настроен? → бан / продление / `max_keys` → запись заказа и подписи → переходник → `{ orderId, url }` |
| `GET /v1/billing/order/{id}` | `{ status: pending\|paid\|failed }`; ключ в поле `key` только при первом чтении после `paid` (KV `REVEAL`, TTL 600 с); у продления `{ status: "paid", renewed: true }` без ключа |
| `POST /v1/billing/webhook/{provider}` | подпись провайдера по сырому телу → сверка суммы, валюты и тарифа → идемпотентная выдача ключа или возврат |
| `GET/POST /v1/billing/test/pay` | страница «Оплатить (тест)»; только при `BILLING_MODE=test`, иначе 404 |
| `GET /v1/billing/health` | `{ ok, mode }` |

CORS строгий: эхо одного из `https://vetrostudio.bid`, `https://www.vetrostudio.bid`, `https://phnem.github.io`, иначе без заголовка. Ключа сайта и авторизации нет.
Адрес возврата `https://vetrostudio.bid/api.html?order=<orderId>` задан в коде (`src/http.js`), из тела запроса он не берётся.

## Модели оплаты и поля запроса

| method | Провайдер | Модель | Срок |
|---|---|---|---|
| `card` | Polar.sh | ежемесячная **подписка** (Recurring Monthly), каждое подтверждённое продление = +1 месяц тому же ключу | 30 дней, `days = 30` |
| `lava` | lava.top | **предоплаченный пакет**, без автопродления | `days` = 30 / 90 / 180 / 365 |
| `usdt` | NOWPayments, крипта (стейблкоины; монету выбирает покупатель) | пакет, как `lava` | 30 / 90 / 180 / 365 |

Провайдеры `polar`, `lava`, `usdt` **пока не подключены** (хвост `billing-provider`): в боевом режиме любой метод даёт `503 method_unavailable`.
В тестовом режиме все три обслуживает `mock`.

Тело `checkout`: `plan`, `method`, `billing` (`subscription` для `card`, `one_time` для `lava`/`usdt`, иначе `400 bad_field`, `field: "billing"`), `days`
(`30` для подписки, `30|90|180|365` для пакета, иначе `bad_field`, `field: "days"`), `expectedAmountUsd` (необязателен, только сверка: расхождение с серверной ценой = `400 price_mismatch`),
`lang`, `policiesAccepted: true`, `email`, `project`, `contract` (`signer`, `signedAt`, `termsVersion`, `documents { terms, refund, privacy }`, `signatureSvg`).

**Цена считается на сервере** (`src/pricing.js`, USD): подписка = `tiers.price_usd_minor` (Basic 3, Pro 7, Ultra 12 в месяц); пакеты:

| | 30 | 90 | 180 | 365 |
|---|---|---|---|---|
| basic | 3 | 9 | 15 | 29 |
| pro | 7 | 20 | 40 | 75 |
| ultra | 12 | 35 | 69 | 129 |

`policiesAccepted` должен быть ровно `true`, время принятия хранится как `web_orders.policies_accepted_at` по серверным часам. Версии трёх документов
(12 hex, `terms` равна `termsVersion`) хранятся в `contract_signatures.terms_hash / refund_hash / privacy_hash`.

## Доступ, срок и квоты

Доступ один для всех: ключ работает, пока `status = active` и `expires_at > now`. Лимиты тарифа (в секунду, в минуту, в сутки UTC) посуточные и от срока **не зависят**:
месячных счётчиков и пула квоты нет ни в `tiers`, ни в `api_keys`, ни в `usage_daily` (проверяет тест).

- **Пакет:** новый ключ живёт `paid_at + days`. Повторная покупка **того же проекта (название) на том же тарифе** при не отозванном ключе = заказ `kind = renew`:
  новый ключ не создаётся, `max_keys` не проверяется, `expires_at = max(now, expires_at) + days` (считается в SQL). Другой тариф или проект = новый ключ.
- **Подписка:** первый платёж создаёт ключ и запись `web_subscriptions`; событие `renewed` продлевает **тот же** ключ (запись в `web_renewals`, `UNIQUE(provider_ref)`: повтор вебхука
  ничего не продлевает). Если провайдер прислал конец оплаченного периода (`periodEnd`), срок = `max(текущий, periodEnd + 1 день запаса)`; без него +30 дней. `canceled`: продлений нет, ключ
  работает до конца оплаченного периода (срок не трогаем). `revoked`: подписка закрыта в учёте, срок тоже не трогаем (его могли продлить пакетом), доступ закончится сам.
  Пока подписка активна, новый заказ на тот же ключ даёт `409 subscription_active`. Сумма продления сверяется с суммой первого заказа (`renewal_mismatch` = не продлеваем).
- Страница заказа у продления: `{ status: "paid", renewed: true }` без ключа.

## Письма и cron

Письма через Resend (`MAIL_TRANSPORT=resend`, домен отправки подтверждает владелец): при выдаче ключ, срок и лимиты; при продлении короткое уведомление; **для пакетов** напоминание за 3 дня
до конца (раз на значение `expires_at`, после продления напомнит снова; подписке напоминание не нужно). Тексты письма о продлении и напоминания — **черновики**, согласовать с сайтом.
Cron раз в час: `pending` старше суток → `expired`, напоминания, очистка счётчиков.

## Возвраты, хранение, логи

Полный возврат: в течение 7 дней с платежа и только при 0 запросов по ключу (подписка и пакеты любой длины; продление подписки — допущение сайта), а также простой больше 72 часов и двойное списание.
Частичных возвратов за неиспользованное время нет. USDT не возвращается (вручную, минус комиссия сети). Сам возврат делает провайдер (Polar / lava / шлюз); его событие `refunded`
отзывает ключ, ставит заказ в `refunded` и **отменяет подписку у провайдера** (`cancelSubscription`; не вышло: `note = refunded_cancel_failed`). Возврат платежа-продления отнимает его период
(ключ отзывается, если срока не осталось). Правила применяет владелец: в панели у заказа сайта видны число запросов по ключу, подсказка «7 дней и 0 запросов» и кнопка «Возврат вручную» (USDT, простой, двойное списание).

Платёжные записи (`web_*`) не удаляются никогда (хранить 7 лет). IP и user-agent не сохраняются нигде и не пишутся в логи (логи Worker выключены; IP живёт только как ключ счётчика rate limit).
Счётчики по ключам (`usage_daily`) очищает cron, **только если задана переменная `USAGE_RETENTION_DAYS`** (по политике 60; по умолчанию не задана, ничего не удаляется).

## Тестовый режим (`BILLING_MODE=test`, сейчас так в `wrangler.toml`)

Любой `method` обслуживает `mock`: `checkout` возвращает `https://billing.vetrostudio.bid/v1/billing/test/pay?order=<id>`, кнопка «Pay (test)» проходит ту же
выдачу, что и вебхук, и возвращает на сайт. Ключи тестового режима: `owner = "web:test"`, `label` начинается с `TEST `, срок сутки; **отозвать после проверки**
(панель → «Ключи»). Они считаются в `max_keys` покупателя, пока активны и не истекли: для повторного прогона с тем же e-mail отзовите ключ или возьмите другой e-mail.
Письма в тестовом режиме не отправляются (нет транспорта = пропуск, не ошибка).

У заказа-подписки страница «Pay (test)» после оплаты показывает кнопки «Renewal (test)» и «Cancel subscription (test)»: те же события, что пришлёт Polar.

Вебхук mock (`/webhook/mock`) подписан HMAC-SHA256 от тела секретом `MOCK_WEBHOOK_SECRET` (заголовок `x-mock-signature`); нужен только тестам и ручной проверке.

## Схема

`schema/billing-001-tier-price.sql` (**один раз**, добавляет `tiers.price_usd_minor`: 300 / 700 / 1200) и `schema/billing.sql` (идемпотентно):
`web_customers`, `web_orders`, `contract_signatures`. Применять к боевой D1 только с ведома владельца, из `tools/books-api`:

```powershell
cd tools/books-api
npx wrangler d1 execute vetro-books --remote --file ../books-billing/schema/billing-001-tier-price.sql
npx wrangler d1 execute vetro-books --remote --file ../books-billing/schema/billing.sql
```

Отличие от брифа: в `web_orders` добавлены колонки `billing`, `days`, `note`, `renew_key_id`, `policies_accepted_at`, в `contract_signatures` — `refund_hash` и `privacy_hash`, новые таблицы `web_subscriptions`, `web_renewals`, `web_reminders`. `note` (пометка владельцу: `mismatch_amount`, `mismatch_currency`, `mismatch_tier`, `no_contract`, `banned`,
`duplicate_payment_ref`, `refunded`, `provider_failed`, `provider_error`). IP-адреса и user-agent не пишутся нигде.

## Выдача ключа (`src/issue.js`)

1. Событие провайдера → заказ по `checkout_ref`; сумма, валюта и тариф сверяются с заказом (несовпадение → `failed` + `note`, ключа нет).
2. Нужны принятые условия и подпись, покупатель не забанен.
3. Атомарно `pending → paid` (`WHERE status IN ('pending','expired') AND provider_ref IS NULL`, ровно одно `changes = 1`). Поздний платёж по `expired` тоже оплата.
4. Ключ → `api_keys` (условная вставка + `web_orders.key_id` одной транзакцией) → `REVEAL` + письмо. В D1 только хэш и префикс.
5. Возврат → заказ `refunded`, ключ `revoked`, копия в `REVEAL` удаляется. Cron раз в час: `pending` старше суток → `expired`.

Если вебхук упал между «оплачен» и «ключ записан», повтор той же доставки (тот же `providerRef`) доводит выдачу и не создаёт второй ключ.

## Секреты и привязки

Только через `npx wrangler secret put <ИМЯ>`; в репозиторий, сайт и APK они не попадают.

| Имя | Что |
|---|---|
| `MOCK_WEBHOOK_SECRET` | необязательный, только для проверки вебхука mock |
| `MAIL_API_KEY`, переменная `MAIL_FROM`, `MAIL_TRANSPORT=resend` | письма; транспорт ещё не выбран владельцем, Resend — первый переходник |
| ключи провайдеров и секреты их вебхуков | появятся вместе с переходниками |

Привязки: `DB` (D1 `vetro-books`), `REVEAL` (KV, `npx wrangler kv namespace create REVEAL`, id вписать в `wrangler.toml`), `LIMITER` и `LIMITER_CHECKOUT` (rate limit).

## Деплой

Нужен вход `npx wrangler login` (делает владелец). Порядок: схема → KV → `npx wrangler deploy` из этой папки. Чтобы приём денег случайно не включился,
`BILLING_MODE=test` стоит в `wrangler.toml`; боевой режим = любое другое значение.

## Хвосты

`VETRO-TAIL[billing-provider]` (новый платёжный переходник, `src/providers/index.js`) и `VETRO-TAIL[billing-mail]` (новый почтовый транспорт, `src/mail.js`).
Смена тарифа на существующем ключе (`upgrade`) не реализована: другой тариф = новый ключ.

## Тесты

```powershell
npm test
```

Фейковая D1 поверх `node:sqlite` (`test/helpers.js`), как у `tools/books-bot`.

## Подключение Polar.sh (адаптер `src/providers/polar.js`)

Адаптер написан и покрыт тестами, но включается только когда заданы все параметры и `BILLING_MODE` не `test` (в тестовом режиме карта идёт на страницу mock).

| Что | Где |
|---|---|
| `POLAR_ACCESS_TOKEN` (Organization Access Token, права на checkouts и subscriptions) | `npx wrangler secret put POLAR_ACCESS_TOKEN` |
| `POLAR_WEBHOOK_SECRET` (секрет endpoint'а, `whsec_…`) | `npx wrangler secret put POLAR_WEBHOOK_SECRET` |
| `POLAR_PRODUCT_BASIC`, `POLAR_PRODUCT_PRO`, `POLAR_PRODUCT_ULTRA` (ID подписочных товаров Recurring Monthly, $3 / $7 / $12) | `[vars]` в `wrangler.toml` (не секрет) |
| `POLAR_SERVER` = `sandbox` для репетиции на sandbox.polar.sh, по умолчанию `production` | `[vars]` |

Endpoint вебхуков в Polar: `https://billing.vetrostudio.bid/v1/billing/webhook/polar`, события `order.paid`, `order.refunded`, `subscription.canceled`, `subscription.uncanceled`, `subscription.revoked`.
Подпись: Standard Webhooks (`webhook-id`, `webhook-timestamp`, `webhook-signature`), допуск по времени 5 минут; поддержаны обе схемы ключа (секреты до и после 8.09.2026).

Как Polar ложится на движок: `order.paid` с `billing_reason` `subscription_create`/`purchase` → выдача ключа, `subscription_cycle` → продление на тот же ключ (срок = конец периода подписки + 1 день запаса),
`subscription.canceled` → продлений не будет (доступ до конца периода), `order.refunded` → ключ отозван (для продления — минус месяц) и подписка отменяется запросом `DELETE /v1/subscriptions/{id}`.
Скидочные коды в checkout выключены; сумма сверяется по `net_amount` без налога. Заказ сайта передаётся в `metadata.order_ref`, цена продукта в Polar должна совпадать с `tiers.price_usd_minor` (3.00 / 7.00 / 12.00 USD).

## Подключение lava.top (адаптер `src/providers/lava.js`)

Разовые пакеты 30 / 90 / 180 / 365 дней (method `lava`), API v3 (`POST https://gate.lava.top/api/v3/invoice`, заголовок `X-Api-Key`).

| Что | Где |
|---|---|
| `LAVA_API_KEY` | `npx wrangler secret put LAVA_API_KEY` |
| `LAVA_WEBHOOK_SECRET` (то же значение, что в настройках вебхука lava.top «API-ключ вашего сервиса», приходит в `X-Api-Key`) | `npx wrangler secret put LAVA_WEBHOOK_SECRET` |
| `LAVA_WEBHOOK_SECRET_FAILED` (ключ вебхука «Неудачная оплата») | `npx wrangler secret put LAVA_WEBHOOK_SECRET_FAILED` |
| `LAVA_WEBHOOK_SECRET_REFUND` (ключ вебхука «Получен запрос на возврат платежа»; годится и для `chargeback.initiated`) | `npx wrangler secret put LAVA_WEBHOOK_SECRET_REFUND` |
| `LAVA_OFFERS` (JSON `{тариф: {дни: offerId}}`, 11 офферов) | `[vars]` в `wrangler.toml` (не секрет) |

Вебхуки в lava.top (все три на один адрес `https://billing.vetrostudio.bid/v1/billing/webhook/lava`, у каждого свой «API-ключ вашего сервиса»):

| Событие в lava.top | Тип в теле | Какой ключ принимается |
|---|---|---|
| Успешная оплата | `payment.success` (и всё прочее) | `LAVA_WEBHOOK_SECRET` |
| Неудачная оплата | `payment.failed` | `LAVA_WEBHOOK_SECRET_FAILED` |
| Запрос на возврат платежа | `refund.success`, `chargeback.initiated` | `LAVA_WEBHOOK_SECRET_REFUND` |

Ключ действует только для своего типа события: ключ вебхука «неудачной оплаты» не может подделать «успешную». Если отдельный ключ не задан, событие принимается основным (`LAVA_WEBHOOK_SECRET`). События других типов безопасно подтверждаются 200 и игнорируются.

- **Basic на 30 дней** в lava.top не продаётся (минимальная цена выше $3): `checkout` отвечает `400 bad_method`, сайт должен скрыть эту кнопку.
- В `payment.success` у lava.top нет `offerId` и нашего номера заказа, только `contractId`. Поэтому id инвойса запоминается при создании заказа (`web_orders.session_ref`, миграция `schema/billing-002-session-ref.sql`), а номер заказа дополнительно лежит в `clientUtm.utm_content`.
  Тариф в событии не указан: его берёт заказ, правильность цены подтверждает сверка суммы и валюты (счёт выставляется в USD).
- Возврат и чарджбек находят заказ по `parent_invoice_id` (= тот же id инвойса) и отзывают ключ; для заказа-продления отнимается только его период.
- Ответ 4xx/5xx lava.top повторяет до 19 раз: неверный `X-Api-Key` даёт 401, неизвестные события подтверждаются 200.
- Если покупатель оплатит в другой валюте и lava.top пришлёт сумму не в USD, заказ закроется как `failed` с `note = mismatch_currency` (деньги нужно вернуть вручную), ключ не выдаётся.

## Состояние подключения (на 04.12.2026)

С 04.12.2026 задеплоено в `BILLING_MODE=live` (см. «Боевой режим» ниже): Polar, lava.top (11 офферов для ключей API, 8 для приложения), NOWPayments и Resend настроены. Подписка приложения (`app-subs.js`) в облаке ещё не развёрнута: нужны схемы `billing-003` и `billing-004`, секрет `APP_TOKEN_SECRET` и деплой (разделы про приложение ниже).

## Подписка приложения (`src/app-subs.js`, Polar)

Платная подписка самого приложения Vetro: Pro $5 и Ultra $10 в месяц (облачный перевод субтитров ИИ и дальше облачные функции). Покупатель здесь установка
приложения, а не e-mail с договором, поэтому всё отдельно от ключей API: свои таблицы (`schema/billing-003-app-subs.sql`: `app_sub_orders`, `app_sub_payments`),
своя пара товаров Polar, права пишутся в `subs_entitlements` (читает `tools/books-api/src/subs.js`, `entitlementOf`).

| Что | Как |
|---|---|
| `POST /v1/billing/app/checkout` | `Authorization: Bearer va_…` (токен установки), тело `{ "plan": "pro" \| "ultra" }` → `{ orderId: "aso_…", url }`; ссылку приложение открывает в браузере |
| Ошибки | 401 нет или неверный токен, 400 тариф, 409 `subscription_active` (живая подписка уже есть), 429 (5 заказов в час на установку), 503 не настроено, 502 Polar отказал |
| Вебхук | тот же `/v1/billing/webhook/polar`; событие с `metadata.kind = app_sub` забирает `processAppEvent`, остальное идёт в выдачу ключей (`issue.js`) |
| Права | оплата периода → `expires_at` = конец периода Polar + сутки запаса; `canceled` и `revoked` срок не трогают; возврат снимает период этого платежа и отменяет подписку у Polar |
| Защита | заказ находится по `order_ref`; сверяются установка, товар (тариф), сумма (`APP_PLANS`: 500 и 1000 центов, `net_amount` без налога) и валюта; повтор платежа (`provider_ref`) ничего не продлевает; строку прав без срока (владелец) платёж не трогает |

Настройка (по слову владельца, ничего из этого не сделано автоматически):
1. В Polar два товара Recurring Monthly: Pro $5, Ultra $10. Их ID — в переменные `POLAR_APP_PRODUCT_PRO` и `POLAR_APP_PRODUCT_ULTRA` (`wrangler.toml`).
2. `npx wrangler secret put APP_TOKEN_SECRET` — то же значение, что у `vetro-books-api` (иначе токены установки не сойдутся).
3. `npx wrangler d1 execute vetro-books --remote --file ../books-billing/schema/billing-003-app-subs.sql` (из `tools/books-api`; перед этим применён `schema/subs.sql`).
4. В панели Polar вебхук тот же, события те же (`order.paid`, `order.refunded`, `subscription.canceled`, `subscription.uncanceled`, `subscription.revoked`).
5. `GET /v1/billing/health` должен показать `appSubs: true`.

В Polar уходит только случайный id установки (поле metadata), не имя и не адрес; e-mail Polar спрашивает на своей странице. Ограничение: апгрейд Pro → Ultra при
живой подписке отказывает с 409 (сначала отмена). Возврат после оплаты идёт на `https://vetrostudio.bid/subscription.html?app_order=aso_…` (задан в коде, `APP_RETURN_BASE` в `src/app-subs.js`); страницу делает сессия сайта, задание: `.scratch/billing/site-handover.md`, раздел 11.

### Подписка приложения пакетами (lava.top и USDT)

Как у ключей API: кроме ежемесячной карты (Polar) приложение продаётся предоплаченными пакетами на 30 / 90 / 180 / 365 дней без автопродления.

| | 30 дн. | 90 дн. | 180 дн. | 365 дн. |
|---|---|---|---|---|
| Pro | $5 | $14 | $26 | $49 |
| Ultra | $10 | $28 | $53 | $98 |

Цены считает сервер (`APP_PACK_PRICE_USD` в `src/pricing.js`); `expectedAmountUsd` с сайта только сверяется. Офферы lava.top: `LAVA_APP_OFFERS` в `wrangler.toml` (8 ID, ключ и вебхуки те же, что у ключей API). USDT идёт через NOWPayments без товаров, по сетке.

| Что | Как |
|---|---|
| `POST /v1/billing/app/checkout` | тот же адрес и тот же `Authorization: Bearer va_…`; тело `{ plan, method: "lava" \| "usdt" \| "card", days, email?, lang?, expectedAmountUsd? }` → `{ orderId: "aso_…", url }`. Без `method` работает прежняя ежемесячная карта (Polar). `days` и `email` нужны пакетам; e-mail обязателен только для lava.top и нигде не сохраняется |
| Ошибки | 401 токен, 400 `bad_field` (`plan`, `days`, `email`, `expectedAmountUsd`) / `bad_method` (нет оффера на этот срок или неизвестный метод) / `price_mismatch`, 409 `subscription_active` (идёт ежемесячное списание Polar) или `plan_conflict` (другой тариф поверх действующего срока; `current` в ответе), 429 (5 пакетов в час на установку), 503 метод не настроен, 502 провайдер отказал |
| Вебхуки | те же `/v1/billing/webhook/lava` и `/webhook/usdt`: `processAppEvent` узнаёт свой заказ по id инвойса (lava.top) или номеру `aso_…` (NOWPayments), остальное отдаёт `issue.js` (ключи API) |
| Права | оплата → `subs_entitlements.expires_at = max(сейчас, текущий конец) + дни` (покупки складываются), `source = lava \| usdt`; возврат отнимает дни этого пакета один раз, но не дальше «сейчас»; строка владельца без срока не меняется |
| Защита | сверка суммы и валюты с заказом; `UNIQUE(provider_ref)` не даёт учесть один платёж дважды; запись прав и отметка `applied_at` в одной транзакции; тариф поверх чужого срока не продаётся |
| `GET /v1/billing/app/order/<aso_…>` | `{ status, paid, plan, days?, method }` для страницы возврата на сайте; номер заказа 128 бит, ни установки, ни e-mail в ответе нет |
| `GET /v1/billing/health` | `appMethods: { card, lava, usdt }`: чем сейчас можно оплатить приложение (`appSubs` = хоть чем-то) |

Как это связывается с приложением (приложение и сайт делаются отдельно, здесь только контракт):
1. Кнопка в приложении (Настройки → «Подписка Vetro») открывает `https://vetrostudio.bid/subscription.html#token=va_…`. CORS этого Worker разрешает заголовок `authorization`, иначе браузер не пропустит оформление с токеном. Токен установки лежит после `#`: он не уходит на сервер и не попадает в логи.
2. Сайт читает `location.hash`, сразу убирает его из адреса (`history.replaceState`), спрашивает тариф, срок, способ и (для lava.top) e-mail и вызывает `POST /v1/billing/app/checkout` с этим токеном.
3. Страница возврата `subscription.html?app_order=aso_…` опрашивает `GET /v1/billing/app/order/<aso_…>`; приложение само видит права через `GET /v1/subs/status` (books-api).
4. Токен живёт столько, на сколько его выдали в приложении; просроченный даёт 401, сайт просит открыть оплату из приложения заново.

Настройка (по слову владельца, ничего из этого не сделано автоматически):
1. `schema/billing-004-app-packs.sql` в удалённую D1 (после `billing-003-app-subs.sql` и `books-api/schema/subs.sql`); пока её нет, пакеты просто не находят заказов, ключи API и Polar работают.
2. Секрет `APP_TOKEN_SECRET` (тот же, что у `vetro-books-api`).
3. Проверить в lava.top, что `LAVA_APP_OFFERS` хранит ID **цены** (`offers[].id` из `GET /api/v2/products`), не ID товара из кабинета, и что цена каждого оффера совпадает с таблицей выше.
4. Деплой; `GET /v1/billing/health` должен показать `appMethods.lava` и `appMethods.usdt`.

Ограничения: пакет поверх живой подписки Polar не продаётся (409); пакет другого тарифа поверх действующего срока не продаётся (409 `plan_conflict`, сначала доживает текущий); ежемесячная карта (Polar) поверх оплаченного пакета складывает сроки через максимум, а не суммой.

## Подключение USDT (адаптер `src/providers/usdt.js`, шлюз NOWPayments)

Разовые пакеты в крипте (method `usdt`). USDT в сети Solana в NOWPayments не продаётся, поэтому монета не фиксируется: покупатель выбирает любую включённую в вашем аккаунте на странице оплаты (на 2026-12-04 это USDC Solana; USDT в TRC20, BSC, TON, Arbitrum, Polygon, OP, Celo; а также LTC, TRX, TON, BNB BSC и др.).

| Что | Где |
|---|---|
| `NOWPAYMENTS_API_KEY` | `npx wrangler secret put NOWPAYMENTS_API_KEY` |
| `NOWPAYMENTS_IPN_SECRET` | `npx wrangler secret put NOWPAYMENTS_IPN_SECRET` |
| `NOWPAYMENTS_PAY_CURRENCY` (необязательно; по умолчанию не задано = покупатель выбирает монету; например `usdcsol` фиксирует USDC в Solana) | `[vars]` в `wrangler.toml` |

Адрес уведомлений (IPN) передаётся в каждом инвойсе (`/v1/billing/webhook/usdt`), в кабинете NOWPayments его настраивать не нужно. Инвойс создаётся с фиксированным курсом на 10 минут, комиссии платит покупатель
(`is_fee_paid_by_user`), поэтому нам приходит ровно цена пакета. Подпись уведомления: HMAC-SHA512 от JSON с рекурсивно отсортированными ключами, заголовок `x-nowpayments-sig`.
Ключ выдаётся только по `payment_status = finished`; недоплата (`partially_paid`) ключа не открывает и помечает заказ `partially_paid` (видно в панели, решать вручную); `failed` и `expired` закрывают заказ.
Номер нашего заказа приходит в `order_id`, по нему заказ и находится. Список включённых монет: `GET https://api.nowpayments.io/v1/merchant/coins` (заголовок `x-api-key`) или кабинет (Settings → Payment settings → Coins). Комиссию шлюза платит покупатель сверх цены; для пакета в $3 ему выгоднее дешёвые сети (USDC Solana, USDT BSC), на странице оплаты это видно.

## Боевой режим

С 04.12.2026 `BILLING_MODE = "live"`: реальные Polar (карта, подписка), lava.top и NOWPayments, страница mock отключена. `GET /v1/billing/health` показывает режим и то, какие способы реально работают (`methods`), без секретов.
Сайт включает продажу флагом на своей стороне (`BILLING.on`). Если создание оплаты у провайдера не удалось, ответ `502 provider_error`, а причина (код HTTP и начало ответа провайдера, без ключей) остаётся в пометке заказа (`web_orders.note`), видна в панели.
Ключ lava.top в `LAVA_OFFERS` хранит ID **цены** (`offers[].id` из `GET /api/v2/products`), не ID товара из кабинета.
