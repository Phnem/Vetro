# Хвосты (точки расширения)

Принцип: сначала строим архитектуру и подключаем нужное с нуля, затем оставляем **хвост** — размеченное
место, куда новый источник добавляется как пазл, без переписывания цепочки. Каждый хвост помечен
в коде тегом `VETRO-TAIL[<имя>]`.

Найти все хвосты:

```bash
grep -rn "VETRO-TAIL\[" app core --include=*.kt
```

| Тег | Что добавляется | Как |
|---|---|---|
| `title-id-source` | Источник id/названий/описания/постера (каталоги, словари, индексы) | Класс `TitleIdContributor` (core/network/.../ids/TitleIdContributor.kt) + `single<TitleIdContributor> { … }` в `enrichmentModule`. Резолвер подхватывает через `getAll()` |
| `stream-provider` | Легальный источник кино/сериалов | Класс `MovieSeriesStreamingProvider` + строка в `movieSeriesSources` (`appModule`), порядок = приоритет |
| `connection-type` | Новый способ подключения источников (карточка + страница в панели «Дополнительные источники») | Объект `ConnectionType` и строка в `ConnectionTypes` (`ui/settings/ConnectionTypes.kt`). Только протокол или описание (JSON/HTTP), без загрузки чужого кода в приложение |
| `manga-source` | Источник манги | Класс `MangaSource` + строка в списке `MangaSourceEngine` (`appModule`) |
| `mihon-repo` | Ещё один репозиторий расширений Mihon (кроме Keiyoushi) | Объект `MihonRepo` (адреса индекса + SHA-256 сертификата подписи) в `manga/extensions/MihonRepo.kt`; каталог и установщик берут поля объекта. APK с чужой подписью не грузятся |
| `mihon-js` | JS-движок для расширений, которые считают страницы скриптом сайта | Реализация `evaluate` в `eu/kanade/tachiyomi/network/JavaScriptEngine.kt` (у Mihon — QuickJS, `quickjs-android`). Пока бросает понятную ошибку |
| `mihon-cloudflare` | Обход JS-проверки Cloudflare для источников расширений | Перехватчик в клиенте `eu/kanade/tachiyomi/network/NetworkHelper.kt` (у Mihon — CloudflareInterceptor на невидимом WebView). Куки WebView уже общие |
| `mihon-image-client` | Картинки страниц через клиент источника (перемешанные/подписанные страницы) | Свой фетчер Coil для страниц расширений вместо адреса+заголовков из `imageRequest` (`manga/extensions/MihonSourceAdapter.kt`) |
| `marc-catalogue-sources` | Новый библиотечный MARC21-дамп для словаря книг (например, LC Books All) | Строка в списке источников `book-dictionary/run_v3/marc_links/extract.py`; поля 041$h/240/765/880 разбираются общим парсером. Только метаданные, лицензия дампа — в README линии |
| `online-book-stores` | Онлайн-магазин или каталог книг как источник пар RU↔EN для словаря книг (Яндекс Книги, Литрес, MyBook и т. д.) | Функция `(http, title, author, lang) -> [listing]` и строка в `STORES` в `book-dictionary/run_v3/online_stores/collect_pairs.py`. Нет данных или ключа → `[]`. Выход только `CANDIDATE`, в мастер напрямую не пишется. Яндекс Книги без публичного API, не парсятся |
| `rec-source` | Источник кандидатов рекомендаций (аниме, фильмы, сериалы) | Класс `CandidateProvider` (`domain/recommendations/CandidateProvider.kt`) + строка в `providers` у `RecommendationEngine` (`appModule`). Флаг в `RecommendationFlags`, статус и условия — `docs/recommendations/sources.md` |
| `microml-label-source` | Новый источник честной метки для обучения Identity (действие пользователя, из которого следует «та же сущность» или «разные») | Метод `ContributionService.recordPair(a, b, label, source)` (`microml/contribution/ContributionService.kt`), вызывать из места, где пользователь принял решение; новое значение `source` добавить в `ContributionSchema.PAIR_SOURCES` и в `PAIR_SOURCES` у `tools/microml-collector/src/worker.js`. Без согласия метод ничего не делает; в пару идут только векторы сходства, не названия |

| `book-catalog-rerank` | Модель переранжирования каталога книг (TitleMatch/MicroML) | Точка в `BookCatalog.search` (`app/.../audiobooks/catalog/BookCatalog.kt`): после `CatalogRanker.rank`, до `take(limit)`. Вход — запрос и `CatalogBook`, выход — порядок. Нет модели → порядок `CatalogRanker` |
| `book-catalog-source` | Ещё один источник каталога книг (кроме BookIndex V2) | Источник строк в сборке индекса `book-dictionary/v2/build/build_index.py` (`load_selection`) и серверных деталей `build_server_data.py` (`load_details`). Только метаданные; флаг `redistribution_allowed` переносится в `f & 2` |
| `billing-provider` | Платёжная система для продажи ключей Vetro API на сайте (Polar.sh = card, lava.top = lava, USDT Solana = usdt) | Файл-переходник в `tools/books-billing/src/providers/` (`name`, `configured(env)`, `createCheckout`, `parseWebhook` с подписью по сырому телу; готовый образец — `polar.js`) + строка в `PROVIDERS` и, для нового метода, в `METHOD_PROVIDER` (`providers/index.js`). Не настроен → `configured() = false` → 503. Секреты только `wrangler secret put` |
| `stream-cache` | Дисковый кэш http-потоков плеера (подключён, выключен) | `media/player/StreamDiskCache.kt`: выполнить проверки из его описания (настоящие HLS/DASH, ключ для подписанных адресов, живые плейлисты, батарея и диск) и включить `ENABLED`. Плеер уже берёт кэш оттуда |
| `billing-mail` | Почтовый сервис для письма с ключом (Resend уже есть; Cloudflare Email Service, MailChannels) | Функция `({ to, subject, text }, env, fetchImpl)` и строка в `TRANSPORTS` (`tools/books-billing/src/mail.js`), выбор переменной `MAIL_TRANSPORT`. Бросает при ошибке: Worker повторит три раза и поставит `email_failed` |
| `subtitle-translation` | Перевод реплик сгенерированных субтитров на выбранный язык (список — `SubtitleLanguages`, ISO 639-1) | Подключён: ветка `SubtitleMenuAction.Translate` в `StreamPlayerActivity` запускает Whisper (задача translate → английский) и `SubtitleTranslationService` (Marian из пакета языка, предложениями целиком); ключ `whisperKeyFor` включает язык и версию пакета. Новый язык = строка в `manifest.json` на R2 (`tools/translate_pack/build_pack.py`), кода не нужно. Не сделано: информационная строка, если модели Whisper на устройстве нет |
| `subs-entitlement` | Откуда берутся права на облачный перевод субтитров (подписка) | `entitlementOf()` в `tools/books-api/src/subs.js`: сейчас строка D1 `subs_entitlements(install_id, plan, expires_at)` (схема `schema/subs.sql`) или секрет `SUBS_FREE_INSTALLS` у владельца. Строку пишет платёжный Worker после оплаты подписки приложения (`tools/books-billing/src/app-subs.js`, Polar, $5/$10); квоты тарифов — `PLAN_QUOTAS`. Маршрут выключен, пока `SUBS_MODE != "on"` |
| `app-sub-provider` | Второй способ оплатить подписку приложения (кроме Polar), например Google Play Billing | В `tools/books-billing/src/app-subs.js` ещё один вход, который вызывает `applyPaid` / `applyRefund` (права пишутся только в `subs_entitlements`); для кнопки в приложении — клиентский вызов `/v1/billing/app/checkout`. Цены — `APP_PLANS` |
| `translate-models` | Модель перевода субтитров (основная и запасная) и её правила | `skills/subtitle-translate/manifest.json` (`model`, `fallback`, `params`) + `contract.mjs` (`buildRequest` собирает запрос под модель, `validateResponse` проверяет). Сменили модель, промпт, стиль или проверки — поднять `version`. Новый язык стиля или пара примеров — файл в скилле + строка в `src/subs-resources.js` |
| `subtitle-sources` | Откуда берётся файл субтитров для облачного перевода ИИ (сейчас лучшее предложение OpenSubtitles; дальше Wyzie Subs, Jimaku для ja, SubSource) | Подключено: Wyzie (сервер, `tools/books-api/src/subs-sources.js`: `/v1/subs/sources`, `source_ref` в `/v1/subs/translate`; секреты `WYZIE_KEY` и при желании `SUBS_REF_SECRET`, ссылки шифруются AES-GCM) и OpenSubtitles (клиент). Новый источник (Jimaku для ja, SubSource): сервер — ещё одна функция поиска и скачивания рядом с Wyzie и ветка в `searchSources`/`fetchSourceText`; клиент — вариант в `CloudSource` и ветка в `CloudSubtitleService.translate` (`media/subtitles/cloud/CloudSubtitles.kt`), порядок выбора — `cloudSource` (`SubtitleMenu.kt`) |
| `translator-beam` | Поиск по лучам (4) в переводчике субтитров вместо жадного | `MarianTranslator.translate` (`media/subtitles/translation/MarianTranslator.kt`): заменить цикл `nextToken` на beam-поиск; жадный путь остаётся запасным. Включать после замера скорости на телефоне |

Правила хвоста:
- новый источник только дополняет, не перезаписывает уже найденное;
- нет данных / выключен ключ → `null`, а не исключение;
- ключи — в `local.properties` и `local.properties.example`, файлы `*.env` в git не попадают;
- добавляя новый хвост, дописать строку в таблицу выше.
