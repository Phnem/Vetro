# Озвучка книг ИИ

Два исполнителя одного задания: API по ключу пользователя и Vetro Mind на ПК (режим VCA).

## Этап 1 — по ключу (сделан)

Код: `app/.../audiobooks/narration/`, UI: `audiobooks/ui/details/NarrationUi.kt`.

1. На странице книги рядом с «Слушать» круг «Озвучить ИИ».
2. Подключения берутся из Universal BYOK. Google Gemini → `gemini-3.8-flash-tts`; OpenRouter →
   `heygen/heygen-voice-1-turbo`. Нет ни одного → предлагается подключить (мастер AI Connect).
3. Текст: сначала библиотека Vetro (`BookFilesApi`), иначе файл пользователя (EPUB/FB2/TXT). Озвучиваются
   только русский и английский (`NarrationText.detectLanguage`).
4. Перед стартом показаны объём, длительность, примерное время и цена.
5. `NarrationWorker`: текст нарезан на куски, каждый оплаченный кусок сразу на диске; после обрыва или
   кончившихся денег «Продолжить» не платит повторно. Глава = один `.m4a` (AAC 64 кбит/с).
6. Готовое подключается ещё одной озвучкой той же книги (вариант `tts:<workId>`).

Голоса — встроенные пресеты сервиса (`NarrationVoices`). Клонирование по записям аудиокниг не подключено:
это голос конкретного чтеца без его согласия.

Оценки времени и цены (`NarrationEstimate`) приблизительные: уточнить по первым настоящим книгам.

## Этап 2 — на своём ПК: Vetro Mind, режим «Vetro collection audiobook» (сделан, на телефоне не проверен)

Код в Collection: `audiobooks/narration/vca/` (QR, клиент, ход задания), `audiobooks/ui/details/VcaScanner.kt`.
Код в Vetro Mind (соседний репозиторий): `core-daemon/src/vca.rs`, `app-kmp/.../ui/screens/VcaScreen.kt`.

1. Страница книги → «Озвучить ИИ» → «На своём ПК»: инструкция, ссылка на релизы Vetro Mind, «Сканировать QR».
2. В Vetro Mind кнопка «Озвучка книг для Vetro Collection» показывает QR и ход заданий.
3. Телефон сканирует QR (CameraX + ZXing, без Google Play Services) и получает токен с правом `vca`:
   таким токеном на ПК доступны только `/api/v1/vca/*`. Токен лежит в `secure_vca_pc` (шифрован, не в копиях).
4. Если текст готов, задание уходит сразу: язык проверен и текст нарезан на телефоне (куски до 350 знаков).
5. ПК выбирает файл по свободной видеопамяти (от 6,5 ГБ оригинал bf16; от 4,5 — Q8_0; от 3,6 — Q4_K_M;
   меньше — Q4_K_M на процессоре), скачивает стандартную `ggml-org/Qwen3-TTS-12Hz-1.7B-Base-GGUF`,
   меряет скорость и присылает `eta_seconds` для того же кольца.
6. Каждая готовая глава кодируется в Ogg Opus (32 кбит/с) и сразу скачивается телефоном в `book/NNN.opus`
   с проверкой SHA-256; после последней — `NarrationManager.register`.

Голос: у Base встроенных голосов нет; ПК синтезирует одну фиксированную фразу с постоянным seed и берёт её
образцом тембра для всей книги.

### Связь

Модуль — `libvetro_tunnel.so` (крейт `tunnel/` в Vetro Mind): локальный прокси на 127.0.0.1. В git Collection
библиотека не лежит: `tools/vca/sync-tunnel.ps1` копирует её в `app/src/tunnel/`; без неё сборка проходит, а
озвучка на ПК сообщает, что недоступна. Только arm64.

Прямой LAN-маршрут туннеля — открытый TCP, поэтому телефон выбрасывает `lan` из QR. Остаются iroh (шифрованный
QUIC, внутри дома соединяется напрямую) и релей Cloudflare самого пользователя (сквозное шифрование).

### Протокол

| Запрос | Тело / ответ |
|---|---|
| `POST /api/v1/pairing/complete` | `{one_time_token, app_name, device_name, public_key_b64, scopes:["vca"]}` → `{access_token}` |
| `POST /api/v1/vca/jobs` | `{work_id, title, language, chapters:[{title, chunks}]}` → задание; та же книга — то же задание |
| `GET /api/v1/vca/jobs/{id}` | `{id, stage, error, total_chars, done_chars, download_done, download_total, eta_seconds, chapters:[{title, bytes, sha256}]}` |
| `GET /api/v1/vca/jobs/{id}/chapters/{n}` | Ogg Opus; 404, пока глава не готова |
| `DELETE /api/v1/vca/jobs/{id}` | отмена и удаление файлов на ПК |

`stage`: `queued`, `preparing_engine`, `downloading_model`, `measuring`, `narrating`, `done`, `failed`.

### Не сделано

- «Cloudflare приложения и бакет пользователя» (`VETRO-TAIL[vca-app-cloud]`): сейчас вне дома связь идёт только
  через iroh или релей пользователя. Задумка: телефон запрашивает presigned-ссылки R2 (PUT для ПК, GET для себя)
  на каждую главу и передаёт ПК только их; сессия Supabase на ПК не попадает. Нужна доработка
  `r2-presign-upload` (сейчас ключ всегда `*.jpg`) и шифрование глав ключом из сопряжения.
- Пороги видеопамяти взяты по размерам файлов; уточнить замером на разных картах.
