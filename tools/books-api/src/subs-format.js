// Оформление переведённой реплики (skills/subtitle-translate/README.md, «Оформление»): две строки по 42 знака, курсив, ноты, диалоговые тире.

const BREAK_AFTER = /[,.;:!?…—–»)]$/u;
const MUSIC = "♪";

const length = (s) => Array.from(s).length;

/** Одна строка, если влезает; иначе две — с переносом у знака препинания или пробела ближе к середине. */
export function wrapText(text, max = 42) {
  if (length(text) <= max) return [text];
  const words = text.split(" ");
  let best = null;
  for (let k = 1; k < words.length; k++) {
    const left = words.slice(0, k).join(" ");
    const right = words.slice(k).join(" ");
    const overflow = Math.max(0, length(left) - max) + Math.max(0, length(right) - max);
    const score = overflow * 1000 + Math.abs(length(left) - length(right)) - (BREAK_AFTER.test(left) ? 6 : 0);
    if (!best || score < best.score) best = { score, lines: [left, right] };
  }
  return best ? best.lines : [text];
}

/**
 * Реплика → {text, overflow, fast}. `cue` — исходная (italic, music, dialogue, start, end), `x` — перевод одной строкой.
 * Диалог из двух говорящих: исходные реплики были склеены « – », перевод делится по ней и получает по тире на строку.
 */
export function formatCue(cue, x, { chars = 42, lines: maxLines = 2, cps = 21 } = {}) {
  let rows;
  if (cue.dialogue && x.includes(" – ")) {
    const [first, ...rest] = x.split(" – ");
    rows = [first, rest.join(" – ")].map((r) => `– ${r.trim()}`);
  } else {
    rows = wrapText(x.trim(), chars);
  }
  if (cue.music) {
    rows = rows.map((r) => r.replace(/^♪\s*/u, "").replace(/\s*♪$/u, ""));
    rows[0] = `${MUSIC} ${rows[0]}`;
    rows[rows.length - 1] = `${rows.at(-1)} ${MUSIC}`;
  }
  const overflow = rows.length > maxLines || rows.some((r) => length(r) > chars);
  const seconds = Math.max(0.001, (cue.end - cue.start) / 1000);
  const fast = length(rows.join(" ")) / seconds > cps;
  const text = (cue.italic ? rows.map((r) => `<i>${r}</i>`) : rows).join("\n");
  return { text, overflow, fast };
}

const pad = (n, w = 2) => String(n).padStart(w, "0");

/** Миллисекунды → `00:01:02,345`. */
export function srtTime(total) {
  const t = Math.max(0, Math.round(total));
  return `${pad(Math.floor(t / 3_600_000))}:${pad(Math.floor(t / 60_000) % 60)}:${pad(Math.floor(t / 1000) % 60)},${pad(t % 1000, 3)}`;
}

/** Собранные реплики [{a, b, x}] → SRT (UTF-8 без BOM — кодирует вызывающий). */
export function toSrt(cues) {
  return cues.map((c, n) => `${n + 1}\n${srtTime(c.a)} --> ${srtTime(c.b)}\n${c.x}\n`).join("\n");
}
