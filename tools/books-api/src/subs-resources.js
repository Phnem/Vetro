// Тексты скилла перевода, подключённые как модули Worker (правило Text для *.md и *.jsonl в wrangler.toml).
// Отдельный файл: тесты под Node не умеют импортировать .md и подставляют ресурсы сами (deps.resources в handleSubs).
import system from "../skills/subtitle-translate/system.md";
import styleDefault from "../skills/subtitle-translate/style/default.md";
import styleEn from "../skills/subtitle-translate/style/en.md";
import styleRu from "../skills/subtitle-translate/style/ru.md";
import fewshotRuEn from "../skills/subtitle-translate/fewshot/ru-en.jsonl";
import fewshotEnRu from "../skills/subtitle-translate/fewshot/en-ru.jsonl";

const lines = (text) => text.trim().split("\n").filter(Boolean).map((line) => JSON.parse(line));

// Новый язык стиля или пара примеров = файл в skills/subtitle-translate + строка здесь.
export const RESOURCES = {
  system,
  styles: { default: styleDefault, en: styleEn, ru: styleRu },
  fewshot: { "ru-en": lines(fewshotRuEn), "en-ru": lines(fewshotEnRu) },
};
