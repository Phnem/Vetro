# Покрытие Opus-MT en→xx для 58 языков приложения

Снято 03.12.2026 с Hugging Face (автор Helsinki-NLP, `opus-mt-*`), список приложения: `SubtitleLanguages.kt`
(59 кодов, `en` — исходный, переводчик нужен на остальные 58). Лицензии: `opus-mt-en-*` и `tc-big`/`tc-base` —
CC-BY 4.0; `tc-bible-big` и `opus-mt-en-dra` — Apache-2.0. Все годятся для встраивания с указанием авторства.

## 1. Отдельная модель на язык (39)

`opus-mt-en-<код>`: sq ar af bg cy hu vi ht gl el da he id ga is es it ca zh mk mt mr de nl ro ru sk sw tl uk ur fi fr hi cs sv eo et ja.

Особенности: `ja` → `opus-mt-en-jap`; у `zh` нужен целевой токен варианта (`>>cmn_Hans<<`).
Для ar bg el es et fi fr hu it ro есть более сильные `opus-mt-tc-big-en-*`, но они втрое тяжелее — берём
обычные, большие только если замер качества покажет провал.

## 2. Нет отдельной пары — берём модель группы с токеном целевого языка (19)

| язык | модель | токен |
| --- | --- | --- |
| ko | `opus-mt-tc-big-en-ko` | без токена |
| lv | `opus-mt-tc-big-en-lv` | без токена |
| lt | `opus-mt-tc-big-en-lt` | без токена |
| tr | `opus-mt-tc-big-en-tr` | без токена |
| pt | `opus-mt-tc-big-en-pt` | `>>por<<` |
| no | `opus-mt-tc-big-en-gmq` | `>>nob<<` |
| hr | `opus-mt-tc-base-en-sh` | `>>hrv<<` |
| pl sl be | `opus-mt-tc-bible-big-deu_eng_fra_por_spa-sla` | `>>pol<<` `>>slv<<` `>>bel<<` |
| bn gu | `opus-mt-tc-bible-big-deu_eng_fra_por_spa-inc` | `>>ben<<` `>>guj<<` |
| fa | `opus-mt-tc-bible-big-deu_eng_fra_por_spa-iir` | `>>pes<<` |
| kn ta te | `opus-mt-en-dra` | `>>kan<<` `>>tam<<` `>>tel<<` |
| ms ka th | `opus-mt-tc-bible-big-deu_eng_fra_por_spa-mul` | `>>zsm_Latn<<` `>>kat<<` `>>tha<<` |

Токены проверены по карточкам моделей (языки целей перечислены в README каждой).

## Что из этого следует

- Пакет в R2 — это **модель**, а не язык: одна модель обслуживает несколько языков (sla: 3, dra: 3, mul: 3, inc: 2).
  В манифесте строка языка ссылается на пакет и целевой токен; плашки трёх языков одной группы скачивают один файл
  (после первого остальные сразу «готово»).
- `tc-big` и `tc-bible-big` — 209–241 млн параметров (по HF API: ko 209, pt 233, sla 238, mul 241), int8 порядка 210–240 МБ;
  `tc-base-en-sh` (hr) — 74 млн, лёгкая. У классических `opus-mt-en-*` счётчика в API нет, но это Marian base (~75 млн, ~75–80 МБ в int8).
  Для ko lv lt tr pt no pl sl be bn gu fa ms ka th это тяжёлые пакеты и медленный вывод. Нужен замер на Xiaomi 13;
  если не годится — отказаться от языка в списке или дистиллировать.
- Качество `-mul` для ka th ms ожидаемо слабое (общая модель на сотни языков). Отметить в интерфейсе или убрать.
- Токенайзер: SentencePiece у каждой модели свой (source.spm / target.spm), словарь и токены целей нужно положить в пакет.
