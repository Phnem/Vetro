// Разбор файлов субтитров (SRT, VTT, ASS) и очистка реплик перед переводом (skills/subtitle-translate/README.md, «Подготовка»).
// В модель уходят только `i` и очищенный `text`; тайминги, курсив, ноты и диалоговые тире остаются здесь и возвращаются при сборке.

const SRT_TIME = /^\s*(?:(\d+):)?(\d{1,2}):(\d{2})[.,](\d{1,3})\s*-->\s*(?:(\d+):)?(\d{1,2}):(\d{2})[.,](\d{1,3})/;
const ASS_TIME = /^(\d+):(\d{2}):(\d{2})[.](\d{1,2})$/;
const LETTER_OR_DIGIT = /[\p{L}\p{N}]/u;
const DASH_LINE = /^[-–—]\s*/;
const MUSIC = /[♪♫♬]/gu;
const SPEAKER_LABEL = /^\p{Lu}[\p{Lu}\d .'’-]{1,24}:\s+/u;
// Пометки для слабослышащих: [music], (laughs), （名前）. Реальная реплика в скобках почти всегда содержит знак конца предложения.
const BRACKETED = /\[[^\]]{0,40}\]|[（(][^）)]{0,40}[）)]/gu;
const SENTENCE_END = /[.!?。！？…]/u;
// Точные сигнатуры служебных вставок провайдеров (только при совпадении текста реплики целиком); Wyzie своих не добавляет.
export const PROVIDER_PROMO = [];

const ENTITIES = { "&amp;": "&", "&lt;": "<", "&gt;": ">", "&quot;": '"', "&#39;": "'", "&nbsp;": " ", "&apos;": "'" };

const ms = (h, m, s, f) => ((+(h ?? 0) * 60 + +m) * 60 + +s) * 1000 + +String(f).padEnd(3, "0").slice(0, 3);

/** Сырые реплики файла: [{start, end, raw}] в порядке следования. Формат определяется по содержимому. */
export function parseSubtitles(text) {
  const body = String(text).replace(/^﻿/, "").replace(/\r\n?/g, "\n");
  if (/^\s*\[Script Info\]/im.test(body) || /^\s*\[Events\]/im.test(body)) return parseAss(body);
  return parseBlocks(body);
}

function parseBlocks(body) {
  const out = [];
  for (const block of body.split(/\n{2,}/)) {
    const lines = block.split("\n");
    const at = lines.findIndex((line) => line.includes("-->"));
    if (at < 0 || /^(?:WEBVTT|NOTE|STYLE|REGION)\b/.test(lines[0].trim())) continue;
    const m = SRT_TIME.exec(lines[at]);
    if (!m) continue;
    out.push({ start: ms(m[1], m[2], m[3], m[4]), end: ms(m[5], m[6], m[7], m[8]), raw: lines.slice(at + 1).join("\n").trim() });
  }
  return out;
}

function assTime(value) {
  const m = ASS_TIME.exec(value.trim());
  return m ? ms(m[1], m[2], m[3], String(m[4]).padEnd(2, "0") + "0") : null;
}

function parseAss(body) {
  let fields = ["layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text"];
  const out = [];
  let inEvents = false;
  for (const line of body.split("\n")) {
    const t = line.trim();
    if (/^\[.+\]$/.test(t)) inEvents = /^\[events\]$/i.test(t);
    if (!inEvents) continue;
    if (/^format\s*:/i.test(t)) fields = t.slice(t.indexOf(":") + 1).split(",").map((f) => f.trim().toLowerCase());
    else if (/^dialogue\s*:/i.test(t)) {
      const parts = t.slice(t.indexOf(":") + 1).trimStart().split(",");
      const text = parts.slice(fields.length - 1).join(",");
      const start = assTime(parts[fields.indexOf("start")] ?? "");
      const end = assTime(parts[fields.indexOf("end")] ?? "");
      if (start === null || end === null || /\\p[1-9]/.test(text)) continue; // рисунок, а не текст
      out.push({ start, end, raw: text });
    }
  }
  return out.sort((a, b) => a.start - b.start);
}

/** Очистка одной реплики → {text, italic, music, dialogue}; text пуст, если после очистки диалога не осталось. */
export function cleanCue(raw) {
  const italic = /<(?:i|em)>|\{\\i1\}/i.test(raw);
  let t = raw.replace(/\\[Nn]/g, "\n").replace(/\\h/g, " ").replace(/\{[^}]*\}/g, "");
  t = t.replace(/<\/?[a-zA-Z][^>]*>|<\d{2}:\d{2}[.:]\d+>/g, "");
  t = t.replace(/&(?:amp|lt|gt|quot|apos|nbsp|#39);/g, (e) => ENTITIES[e]);

  const lines = t.split("\n").map((l) => l.trim()).filter(Boolean);
  const dialogue = lines.filter((l) => DASH_LINE.test(l)).length >= 2;
  const cleaned = lines
    .map((l) => l.replace(DASH_LINE, "").replace(SPEAKER_LABEL, ""))
    .map((l) => l.replace(BRACKETED, (m) => (SENTENCE_END.test(m) ? m : " ")))
    .map((l) => l.replace(/\s+/g, " ").trim())
    .filter((l) => l && LETTER_OR_DIGIT.test(l.replace(MUSIC, "")));
  const music = cleaned.some((l) => /[♪♫♬]/u.test(l));
  const text = cleaned.map((l) => l.replace(MUSIC, "").trim()).filter(Boolean).join(dialogue ? " – " : " ").replace(/\s+/g, " ").trim();
  return { text: LETTER_OR_DIGIT.test(text) ? text : "", italic, music, dialogue: dialogue && cleaned.length >= 2 };
}

/**
 * Файл → реплики для перевода: [{i, start, end, text, italic, music, dialogue}]. Пустые после очистки и точные технические дубли
 * (те же границы и текст) отбрасываются; повтор фразы в другом месте сохраняется. ID — порядковый номер среди оставшихся.
 */
export function prepareCues(text, { promo = PROVIDER_PROMO } = {}) {
  const cues = [];
  let last = null;
  for (const raw of parseSubtitles(text)) {
    const c = cleanCue(raw.raw);
    if (!c.text || promo.includes(c.text)) continue;
    if (last && last.start === raw.start && last.end === raw.end && last.text === c.text) continue;
    last = { start: raw.start, end: raw.end, text: c.text };
    cues.push({ i: cues.length + 1, start: raw.start, end: raw.end, ...c });
  }
  return cues;
}
