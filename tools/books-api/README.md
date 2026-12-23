# vetro-books-api

Cloudflare Worker для `https://api.vetrostudio.bid`: каталог книг Vetro. Только чтение, без аккаунтов, ничего о
вызывающем не сохраняется (`observability` выключена; лимитер запросов не хранит IP).

| Маршрут | Что отдаёт |
|---|---|
| `GET /v1/health` | `{"ok":true}` |
| `GET /v1/manifest` | манифест телефонного индекса (R2 `index/manifest.json`), ETag + `max-age=300` |
| `GET /v1/index/{base\|delta}/<файл>` | версионные файлы индекса (zstd), `immutable`, поддерживается `Range` |
| `GET /v1/search?q=&limit=` | FTS5 по всему серверному каталогу (268 840 произведений, D1): `{items:[{id,ru,en,ra,ea,y,f,cv}]}` |
| `GET /v1/books/{id9}` | книга и карточка деталей `detail`: `orig`, `type`, `alts`, `authors`, `series`, `tr`, `ed`, `ext`, `cover` и (с 2026-11-13) `desc{t,l}` описание, `gen[]` ключи жанров, `ol` язык оригинала, `coll` сборник, `ch` главы, `dur` типичная длина (мин), `rate{v,n}` оценка FantLab. Все ключи необязательны; жанры — канонические ключи (`scifi`, `fantasy`…), названия на стороне клиента. Сборка: `book-dictionary/v2/build/details.py` |
| `GET /v1/books/{id9}/files` | где взять текст книги: `{id, files:[{n,fmt,lang,url,page,src,lic,size?,t?}]}`; `fmt` = `epub`/`fb2`/`txt`/`pdf`, `src` = `wikisource`/`gutenberg`/`standardebooks`/`archive`; сами файлы Vetro не хранит, `page` нужен для атрибуции (CC BY-SA). У Standard Ebooks по `url` приходит HTML-страница с `meta refresh` на сам файл. В карточке `/v1/books/{id9}` есть сводка `read{fmt[],lang[]}`. Сборка и отбор ссылок: `book-dictionary/v2/build/build_files.py`, таблица D1 `book_files` |
| `GET /v1/facts/search?q=&kind=&limit=` | поиск по фактам о произведениях (`src/facts.js`, отдельная D1 `vetro-facts`): `{items:[{id,facts:[{cat,type,name,text,lang,part?,url?}]}]}`, лучшие произведения первыми; `kind` = `anime`/`movie`/`tv`/`book`, `limit` до 30. Обычный FTS5 без векторов: сначала все слова, затем любые; длинные слова ищутся по префиксу без окончания. Всегда нужен ключ или токен приложения, даже в режиме `open` |
| `GET /v1/facts/{id}?limit=&offset=` | все факты одного произведения (`A`/`M`/`S` + 8 цифр или 9 цифр книги): `{id, facts, next?}`, по умолчанию 100, до 500. Тот же доступ |
| `GET /v1/books?ids=1,2,3` | до 40 строк без деталей |
| `GET /covers/{small\|large}/{id9}.avif?v={cv}` | обложки из R2, `immutable` (версия `cv` лежит в индексе) |
| `GET /v1/media/search?q=&type=&limit=` | аниме, фильмы и сериалы (`src/media.js`, таблицы D1 `media` + `media_fts`): `{items:[{id,t,ru,en,ro,orig,y,st,f,cv}]}`; `type` = `anime`/`movie`/`tv`; FTS5 + поправка на популярность (`pop`) |
| `GET /v1/media/{id}`, `GET /v1/media?ids=` | карточка (`detail`: `desc`, `gen`, `fr`, `ol`, `seas`, `eps`, `dur`, `st`, `ext`, `cover`, с 2026-12-01 `nat`, `rate{v,n}`, `stu`, `prod`, `dirs`, `cast`, `net`, `attr`, `rel`) и до 40 строк; id = буква `A`/`M`/`S` + 8 цифр. `/v1/find` кладёт эту карточку в каждую запись выдачи. Те же поля в боевую базу без пересборки добавляет `media-dictionary/cloud/enrich_cards.py` |
| `GET /covers/media/{small\|large}/{id}.avif?v={cv}` | обложки аниме и кино из R2 (`covers/media/...`) |
| `GET /v1/subs/status` | файлы субтитров для всех установок (`src/subs.js`): `{enabled, sources}`, без тарифов и прав; `/v1/subs/sources` и `/v1/subs/file` тоже открыты любой установке (Wyzie, ключ остаётся на сервере). Перевод, агент и речь приложение выполняет на ключе пользователя (BYOK), маршруты `translate`/`transcribe`/`agent`/`admin` ниже приложением больше не вызываются. Только с токеном приложения `va_`, без него 401 даже при `ACCESS_MODE = "open"` |
| `GET /v1/agent/status`, `GET /v1/agent/tools` | разговорный агент (`src/agent.js`, манифест `skills/agent/tools.json`): статус `{enabled, entitled, plan, used, limit, skill, modes}` и манифест v4 (`skill: 4`: режимы `modes`, вложения `attachments`, потолки ответа; id записей коллекции строковые) со списком инструментов с JSON-схемами для приложения; только токен установки `va_`, ключи `vk_` получают 403 |
| `POST /v1/agent/chat` | `{messages:[…], client_tools?:[имена инструментов телефона], lang?, question_id?, mode?:"quick"|"full", thinking?:bool}` → поток NDJSON (`meta{…,mode,thinking,question_id}`, `step`, `tool_call`, `need_tools{append,pending,question_id}`, `message`, `surface`, `done{append,steps,usage}`, `error`). `mode:"quick"` — быстрый пузырёк у поиска: вопрос до 600 знаков, короткий ответ (потолок 700 токенов), рассуждение всегда выключено; `full` (по умолчанию) — вопрос до 50000 знаков, `thinking:true` включает рассуждение (потолок 4000 токенов) и занимает 3 места месячной квоты вместо одного; на продолжении (`need_tools`) рассуждение остаётся только у вопроса, который за него заплатил. `attachments` у последнего сообщения `user`: `{kind:"title", title, id?, year?, status?, rating?}`, `{kind:"file", name?, text}`, `{kind:"image", mime, data_b64}` (до 4 штук, из них картинок 2 по 600000 знаков base64, файл до 20000 знаков); текст идёт в модель как данные в `<attachment>`, картинки видит только основная модель (запасной уходит пометка). Событие `surface` перед `done` — готовая карточная A2UI v0.9 поверхность (`createSurface` + `updateComponents`: до 5 карточек с обложкой, названием и подписью) из результатов `search_catalog` и `get_catalog_item` этого вопроса; без результатов каталога события нет, как и для запросов без явного `mode` (старые версии приложения неизвестное событие считают ошибкой протокола). История (OpenAI-сообщения `user` / `assistant{tool_calls}` / `tool`) лежит в запросе. Инструменты каталога (`search_catalog`, `get_catalog_item`) выполняет Worker по своим маршрутам, инструменты коллекции — телефон: `tool_call` → приложение выполняет → следующий запрос с сообщениями `tool` на каждый id из `pending` и `question_id` из `need_tools`. Продолжение без id получает 400 (`reason: question_id`), для неизвестного, чужого или истёкшего id (15 минут) — 409 `unknown_question`. Запись (`add_to_collection`, `set_status`, `set_rating`, `merge_duplicates`) приходит с `confirm:true` и `action_id` = id вызова, только через карточку подтверждения; не больше 3 предложений записи на вопрос. Вопрос = запрос, где последнее сообщение от пользователя: `pro` 150 / `ultra` 500 в месяц (атомарно, возврат при сбое модели), не больше 10 за 10 минут и один запрос одновременно на установку; до 6 обращений к модели на вопрос (счётчик в D1, включает запасную модель). Последнее обращение без инструментов, после исчерпания — событие `step_limit`. Gemma 4 (запасная GLM-4.7-flash) через `AI`. Права — те же `subs_entitlements`; таблицы учёта — `schema/agent.sql`; пока `AGENT_MODE != "on"` — 503 `agent_disabled`. Коды: 400, 401, 403, 402 `subscription_required`, 409, 413, 429 `quota_exceeded`/`rate_limited`/`busy` Язык ответа — язык вопроса (`lang` интерфейса только запасной для голого названия); подписи и кнопки карточек идут на языке ответа. Модель сама решает, что показать: серверный инструмент `show_titles{ids[1..5]}` выбирает карточки в её порядке из id, увиденных в результатах каталога этого вопроса (чужие id отбрасываются и возвращаются модели как `unknown`); без вызова карточки — сырые результаты поиска. `search_catalog` ставит названия, равные запросу, первыми и отдаёт 10 кандидатов. |
| `POST /v1/admin/unlock` · `POST /v1/admin/lock` · `GET /v1/admin/status` | Админский доступ для тестирования, только токен установки. `unlock {pin}` при верном PIN даёт этой установке тариф `admin` (без месячных квот и без ограничения частоты агента) на 90 суток; неверный PIN → 403 `wrong_pin{attempts_left}`, 5 промахов за 15 минут на установку или 30 за час на весь Worker → 429 `locked{retry_after}`. PIN хранится только как секрет `ADMIN_PIN_HASH` (sha256 hex от `vetro-admin-v1:<pin>`; `wrangler secret put ADMIN_PIN_HASH`), нет секрета — 503. Права лежат в таблице `admin_installs` (`schema/admin.sql`) отдельно от платной подписки. |
| `POST /v1/subs/translate` | `{srt, target, provider_language?, from_ms?, title?, titleRu?, year?, type?, season?, episode?, synopsis?, vetro_id?}` → поток NDJSON (`meta`, `batch{cues:[{i,a,b,x}]}`, `done`) или JSON `{same_language:true}`; квота месяца `pro` 60 / `ultra` 200 списывается атомарно за уникальную серию; Gemma 4 (запасная Llama 3.3 70B) через привязку `AI`, кэш в R2 `subs/tr/`. Права — таблица D1 `subs_entitlements` (`schema/subs.sql`) или секрет `SUBS_FREE_INSTALLS`; пока `SUBS_MODE != "on"` — 503 `subs_disabled`. Коды: 401, 402 `subscription_required`, 413, 422, 429 `quota_exceeded`/`rate_limited` |

`/v1/search` и `/v1/books*` ходят в D1: ответы кэшируются на краю (10 минут / сутки) и ограничены лимитером
(120 запросов в минуту на клиента; привязка `LIMITER`, без неё лимита нет).

## Доступ по ключам (docs/adr/0003-api-access-keys-and-tiers.md)

Всё, кроме `/v1/health`, закрывается ключом при `ACCESS_MODE = "enforce"` (в `wrangler.toml` сейчас `"open"`: ключ необязателен, но если пришёл,
проверяется). Ключ передаётся заголовком `Authorization: Bearer vk_…` или `X-Api-Key`; для `<img>` на обложках допустим `?key=`.

| Тариф | В секунду | В минуту | В сутки | `limit` / `ids` | Обложки | Индекс | Цена (⭐ за 30 дней, заготовка) |
|---|---|---|---|---|---|---|---|
| basic | 2 | 30 | 2 000 | 20 / 10 | нет | нет | 100 |
| pro | 5 | 120 | 20 000 | 50 / 40 | да | нет | 400 |
| ultra | 20 | 600 | 200 000 | 50 / 40 | да | да | 1 500 |
| app (не продаётся) | – | 120 | – | 50 / 40 | да | да | – |

Лимиты и цены лежат в таблице `tiers` и правятся без деплоя (кэш на краю 60 с). Отказы — JSON `{"error": …}`: `401 missing_key | invalid_key |
expired_key`, `403 key_revoked | key_expired | origin_not_allowed | tier_forbids_route`, `429 rate_limited` (поля `scope`: `second|minute|day`,
`retry_after`, заголовок `Retry-After`). Успешные ответы несут `X-RateLimit-Limit/Remaining-Minute|Day`. `limit=` и `ids=` сверх потолка тарифа
обрезаются, а не отклоняются.

```powershell
npx wrangler d1 execute vetro-books --remote --file schema/access.sql              # один раз: тарифы, ключи, расход
node scripts/new-key.mjs pro --label site --owner site --origins vetrostudio.bid,phnem.github.io --days 365   # ключ + INSERT
npx wrangler d1 execute vetro-books --remote --command "<напечатанный INSERT>"      # ключ показывается один раз, в базе только хэш
```

Ключ для страниц сайта виден в браузере, поэтому для него обязателен `--origins`: он принимается только с этих сайтов. Учёт по ключам ведёт Durable
Object `KeyMeter` (расход по маршрутам пишется в `usage_daily` раз в минуту). Бот в Telegram и панель — фазы 3–4 ADR 0003.

### Токен установки приложения (аттестация ключа Android)

Приложение получает токен `va_…` (30 дней), доказав серверу, что это настоящий APK, а не скрипт:

```
GET  /v1/auth/challenge                 → {"challenge": "...", "expires_in": 120}
POST /v1/auth/register {"challenge", "chain": [base64 DER, лист первым]}
                                        → {"token": "va_...", "expires_at": ms, "install_id": "..."}
```

Телефон создаёт ключ в аппаратном хранилище с этим `challenge`, цепочка идёт до корня Google (`src/attest-roots.js`, обновление:
`node scripts/fetch-attestation-roots.mjs`). В листе записаны пакет, SHA-256 подписи APK, уровень защиты и состояние загрузчика. Токен выдаётся,
если: цепочка и подписи верны, `challenge` свежий и тот же, защита TEE/StrongBox (не программная), пакет и **все** подписи есть в `app_signatures`,
загрузчик не в состоянии `failed` (`ATTEST_REJECT_BOOT_STATES` ужесточает: `failed,unverified` не пустит и телефоны с разблокированным загрузчиком).
Отказ: `403 {"error":"attestation_failed","reason":…}` (`bad_signature`, `untrusted_root`, `certificate_expired`, `challenge_mismatch`,
`software_attestation`, `package_not_allowed`, `signature_not_allowed`, `boot_state_rejected`…), у приложения в этом случае остаются старые источники.
Установку можно отозвать: `UPDATE installs SET status = 'revoked' WHERE id = '…'` (действует в пределах минуты, повторная регистрация закрыта).

Секрет подписи токенов и заданий — `APP_TOKEN_SECRET`; задаёт владелец и в репозиторий он не попадает:

```powershell
npx wrangler secret put APP_TOKEN_SECRET      # длинная случайная строка, например: node -e "console.log(require('crypto').randomBytes(48).toString('base64url'))"
node scripts/add-signature.mjs com.phnem.vetro <sha256 подписи релиза> release     # → INSERT для app_signatures (wrangler d1 execute ... --command)
```

Проверено на Xiaomi 13 (Android 16): цепочка из 5 сертификатов, корень «Key Attestation CA1», защита TEE, KeyMint 200; её копия лежит в
`test/fixtures/attestation-xiaomi13.json`, на ней идут тесты (`test/attest.test.js`, `test/auth.test.js`). Промежуточные сертификаты Google
короткоживущие, поэтому проверка срока идёт по времени снятия фикстуры.

## Выкладка

1. Собрать данные: `book-dictionary/v2/README.md` (получатся `out/manifest.json`, `out/index/*`, `out/server/*`).
2. Один раз войти: `npx wrangler login` (откроется браузер; токены никуда не вводятся).
3. Из этой папки:

```powershell
.\scripts\deploy-data.ps1                # бакет vetro-books, база D1 vetro-books, каталог, индекс, обложки (~7.5 ГБ), Worker
.\scripts\deploy-data.ps1 -SkipCovers    # без обложек (их можно догрузить позже тем же скриптом)
.\scripts\deploy-data.ps1 -IndexOnly     # только новая версия индекса и манифест (после build_index.py)
```

Скрипт сам вписывает `database_id` в `wrangler.toml`. Домен `api.vetrostudio.bid` привязывается маршрутом
`custom_domain = true` из `wrangler.toml` (нужна зона `vetrostudio.bid` в этом же аккаунте Cloudflare). Если
`wrangler deploy` не смог привязать домен — удалить блок `[[routes]]` и сделать руками: Workers & Pages → Worker
`vetro-books-api` → Settings → Domains & Routes → Add → Custom Domain → `api.vetrostudio.bid`.

Проверка: `https://api.vetrostudio.bid/v1/health`, `/v1/manifest`, `/v1/search?q=оруэлл`.

### Обновление каталога (новая сборка, без простоя)

`deploy-data.ps1` — первичная выкладка (создаёт бакет и базу). Для новой версии данных — `refresh-data.ps1`: живые таблицы не
трогаются, пока всё не загружено, поэтому API отвечает на всём протяжении. Сборка входных файлов — `book-dictionary/v2/README.md`
(«Обновление каталога»).

```powershell
.\scripts\refresh-data.ps1 -Covers      # только новые обложки (covers-new-*.json), по кускам с отметками; `wrangler r2 bulk put`, ~3 файла/с
.\scripts\refresh-data.ps1 -Load        # D1: works_next + fts_next рядом с боевыми (~10 минут), возобновляется по файлам
.\scripts\refresh-data.ps1 -Publish     # файлы индекса телефона → обмен works_next→works, fts_next→fts → манифест (всегда последним)
```

`-Covers` и `-Load` можно запускать одновременно, `-Publish` — только когда оба закончились (иначе в карточках будут ссылки на
обложки, которых ещё нет в бакете). Каждый вызов wrangler повторяется при 429/5xx. Проверено 2026-11-13: переименование таблицы FTS5
в D1 работает (`ALTER TABLE fts_next RENAME TO fts`), поэтому обмен занимает доли секунды.

### Быстрая заливка обложек (временный Worker)

`wrangler r2 bulk put` ходит через REST API Cloudflare и упирается в `429` (≈4 файла/с, ~10 часов на 176 тысяч).
Через привязку R2 внутри Worker лимита нет (≈60 файлов/с, около 45 минут). Порядок, как это было сделано 2026-11-12:

1. `uploader/` — временный Worker с записью в бакет по секрету `TOKEN` (`wrangler deploy`, затем `wrangler secret put TOKEN`).
2. `book-dictionary/v2/tools/upload_covers.py --base <url uploader> --token-file … --lists covers-small.json covers-large.json`
   (возобновляется по `covers-uploaded.txt`; нужен свой User-Agent — Cloudflare режет `Python-urllib` ошибкой 1010).
3. `wrangler delete vetro-books-uploader --force` и стереть файл токена. Постоянно держать такой Worker нельзя: он пишет в бакет.

### Домен

`api.vetrostudio.bid` привязан с 2026-11-13: регистрация `vetrostudio.bid` (Cloudflare Registrar) переехала на аккаунт с
Worker, `[[routes]]` с `custom_domain = true` включён в `wrangler.toml`, `npx wrangler deploy` ответил `api.vetrostudio.bid
(custom domain)`. (Раньше деплой отвечал `Can't infer zone`: зона жила на другом аккаунте.) Запасной адрес
`https://vetro-books-api.<поддомен аккаунта>.workers.dev` оставлен (`workers_dev = true`, корневой ключ: после заголовка
`[[routes]]` он стал бы полем маршрута и деплой упал бы).

## Тесты

```powershell
npm test      # node --test: подставные D1 (настоящий SQLite + FTS5) и R2; нормализация сверяется с golden_norm.json
```

### Аниме, фильмы и сериалы (media)

Данные собирают демоны в `media-dictionary/` (`anime/run_anime_daemon.py`, `cinema/run_cinema_daemon.py`), в облако их превращает
`media-dictionary/cloud/build_media_server.py`. Маршруты считаются теми же `search`/`books`/`covers`, поэтому тарифы, лимиты и проверки ключей действуют без изменений.
Порядок такой же, как для книг (снимки, потому что демоны пишут в живые базы), только вместо `build_index`:

```powershell
cd media-dictionary
$py = "..\book-dictionary\v2\.venv\Scripts\python.exe"; $d = "20261116"
& $py -I ..\book-dictionary\v2\tools\copy_master.py vetro_media.sqlite cloud\work\vetro_media_$d.sqlite
& $py -I ..\book-dictionary\v2\tools\copy_master.py vetro_media_details.sqlite cloud\work\vetro_media_details_$d.sqlite
& $py -X utf8 cloud\build_media_server.py --master cloud\work\vetro_media_$d.sqlite --details cloud\work\vetro_media_details_$d.sqlite `
      --covers anime=anime\cover_images --covers cinema=cinema\cover_images --out cloud\out
cd ..\tools\books-api
.\scripts\refresh-data.ps1 -Out ..\..\media-dictionary\cloud\out -Load       # D1: media_next + media_fts_next рядом с боевыми
# обложки: временный Worker uploader (см. выше), списки media-dictionary\cloud\out\server\covers-{small,large}.json (ключи covers/media/...)
npx wrangler d1 execute vetro-books --remote --yes --file ..\..\media-dictionary\cloud\out\server\swap.sql   # обмен таблиц, доли секунды
```

Не `-Publish`: у media нет телефонного индекса и манифеста. Идентификаторы стабильны (`A`/`M`/`S` + номер), числовой ключ FTS `n` = номер + 0 / 10 000 000 / 20 000 000.

### Факты (facts)

Источник — `media-dictionary/vetro_deep_facts.sqlite`, в облако идут только факты `supported`. Заливка дополняющая: локальный журнал
`media-dictionary/facts_uploaded.sqlite` помнит, что уже лежит в D1, повторный запуск отправляет новое и удаляет то, что перестало быть
`supported`. База фактов хранится на компьютере сжатой (`media-dictionary/vetro_deep_facts.7z`): сначала распаковать, потом

```powershell
python tools\books-api\scripts\upload_facts.py --dry-run   # сколько нового и сколько удалить
python tools\books-api\scripts\upload_facts.py
```

Журнал не удалять: без него повторная заливка не знает, что уже в облаке.

### Игры (games)

Базу собирает `scripts/build_games_server.py` (команда в его описании), таблицы грузятся так же: `*_next`, потом `swap.sql`.
Обложки залиты в R2 2026-12-13 (439 783 игры после докачки, `covers/games/{small|large}/{id}.avif`), список —
`game-dictionary/cloud/out/server/covers-uploaded.txt`. При пересборке базы **передавайте его в `--uploaded`**, иначе
отметки `f & 1` пропадут и приложение вернётся к ссылкам на источники. Новые обложки заливаются тем же временным Worker;
отметить их без пересборки: `UPDATE games SET f = f | 3 WHERE n IN (…)` (1 — копия в R2, 2 — ограниченная лицензия).
