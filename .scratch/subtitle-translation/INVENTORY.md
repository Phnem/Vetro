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

## Итог сборки 03.12.2026 (`tools/translate_pack/build_all.py`)

В R2 (`models.vetrostudio.bid/manifest.json`): **50 пакетов, 55 языков из 58**, всего около 6,3 ГБ.
Проверка перед выгрузкой: три фразы на язык, пустой или зациклившийся вывод — отказ; остальное оценено глазами.

- **Не выданы** (в меню остаются «скоро»):
  - `ko` — `tc-big-en-ko` даёт бессмыслицу даже у эталона HF в fp32 (BLEU 13,7 в карточке), это не ошибка конвертации;
  - `ta` — модель `opus-mt-en-dra` зацикливается на тамильском;
  - `ka` — перевод через `-mul` не сохраняет смысл.
- **Слабое качество, но выданы:** `kn`, `te` (dra), `ja` (старая модель `en-jap`, в духе библейских текстов; пробелы между знаками
  убирает `SubtitleTranslationService.tidy`).
- **Токены, которые пришлось подобрать:** `ms` → `>>msa_Latn<<` (`>>zsm_Latn<<` отвечает по-испански), `pt` → `>>por<<`,
  `no` → `>>nob<<`; для `ar bg vi zh lv` токен обязателен.
- **Размеры:** лёгкие пакеты 84–86 МБ; тяжёлые tc-big и tc-bible 266–283 МБ (tr 283, lt 281, pt 273, lv 271, inc/sla 267, iir/mul 266).
  Скорость на Xiaomi 13 не замерена, декодер без кэша ключей и значений.
- Сбои сборки: два раза зависла загрузка весов с Hugging Face (`en-is`, `en-mr`) — теперь таймаут экспорта 25 минут и
  `HF_HUB_DISABLE_XET=1`; у bible-моделей пустой `max_length` в конфиге — экспортёр пишет 512.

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
