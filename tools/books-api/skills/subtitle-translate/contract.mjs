import manifest from "./manifest.json" with { type: "json" };
import schema from "./schema.json" with { type: "json" };
import defaultGlossary from "./glossary.json" with { type: "json" };

const languageTag = new RegExp(schema.properties.meta.properties.src.pattern);
const sampleLanguages = new Intl.DisplayNames(["en"], { type: "language", fallback: "none" });
const numberOrLetter = /[\p{L}\p{N}]/gu;
const kana = /[\p{Script=Hiragana}\p{Script=Katakana}]/u;
const han = /\p{Script=Han}/u;
const hangul = /\p{Script=Hangul}/u;
const forbiddenFormatting = /[\r\n]|\x60{3}|<\/?[a-z][^>]*>|\{\\[^}]*\}/iu;
const commentaryPrefix = /^(?:вот (?:ваш )?перевод\s*[:：]|here(?: is|'s) (?:the |your )?translation\s*[:：]|(?:translator(?:['’]s)? note|примечание переводчика)\s*[:：])/iu;

export function normalizeLanguage(value) {
  if (typeof value !== "string") return undefined;
  try {
    const locale = new Intl.Locale(value.trim().replaceAll("_", "-"));
    const code = locale.baseName;
    if (code === "und" || (languageTag.test(code) && sampleLanguages.of(code))) return code;
  } catch {
    return undefined;
  }
}

export function chooseSource({ src, providerLanguage, cues }) {
  for (const value of [src, providerLanguage]) {
    const code = normalizeLanguage(value);
    if (code && code !== "und") return code;
  }

  const sample = cues.slice(0, manifest.detect.sampleCues).map(({ text }) => text);
  if (sample.filter(text => kana.test(text)).length >= 2) return "ja";
  return "auto";
}

export function normalizeContext(context = {}) {
  const fields = {};
  for (const key of manifest.input.context) {
    const value = context[key];
    if (typeof value === "string") {
      const limit = key === "synopsis" ? manifest.input.synopsisMaxChars : 200;
      const condensed = value.replace(/\s+/gu, " ").trim();
      if (condensed) fields[key] = Array.from(condensed).slice(0, limit).join("");
    } else if (["year", "season", "episode"].includes(key) && Number.isSafeInteger(value)) {
      fields[key] = value;
    }
  }
  return fields;
}

function words(value, src) {
  const parts = new Intl.Segmenter(src === "auto" ? undefined : src, { granularity: "word" });
  return Array.from(parts.segment(value.toLowerCase()), ({ segment }) => segment);
}

export function selectGlossary({ src, target, cues, before = [], after = [], titleTerms = [], globalTerms = defaultGlossary }) {
  const scene = words([...before, ...cues, ...after].map(({ text }) => text).join("\n"), src).join(" ");
  const selected = [];
  const seen = new Set();
  for (const [scope, entries] of [["title", titleTerms], ["global", globalTerms]]) {
    for (const term of entries) {
      if ((src !== "auto" && term.src !== src) || term.target !== target) continue;
      const hits = term.match.filter(form => {
        const match = words(form, src).join(" ");
        return match.trim() && ` ${scene} `.includes(` ${match} `);
      });
      if (!hits.length || hits.every(form => seen.has(form.toLowerCase()))) continue;
      for (const form of hits) seen.add(form.toLowerCase());
      selected.push({ scope, match: hits, hint: term.hint, ...(term.keep ? { keep: term.keep } : {}) });
      if (selected.length === manifest.glossary.max) return selected;
    }
  }
  return selected;
}

export function responseSchema(src) {
  // Cloudflare's grammar compiler accepts structural constraints; validate dialogue locally.
  const { items } = schema.properties.t;
  const properties = {
    t: { type: "array", items: { ...items, properties: {
      i: items.properties.i, x: { type: "string" },
    } } },
  };
  if (src === "auto") {
    properties.meta = { ...schema.properties.meta, properties: { src: { type: "string" } } };
  }
  return { type: "object", additionalProperties: false, properties, required: Object.keys(properties) };
}

export function buildRequest(batch, { system, style, fewshot = [] }, {
  phase = "primary", inputTokens, gemmaFormat = manifest.params.response_format,
} = {}) {
  const target = normalizeLanguage(batch.target);
  const src = batch.src === "auto" ? "auto" : normalizeLanguage(batch.src);
  if (!src || src === "und" || !target || target === "und" || src === target) {
    throw new Error("Expected a resolved target and a different source or auto");
  }

  const { cues } = batch;
  if (!Array.isArray(cues) || !cues.length || cues.length > manifest.batch.cues
    || cues.some(cue => !Number.isSafeInteger(cue.i) || typeof cue.text !== "string" || !cue.text.trim())
    || new Set(cues.map(cue => cue.i)).size !== cues.length) {
    throw new Error("Expected 1–60 nonempty cues with unique integer IDs");
  }

  const inputCue = ({ i, text }) => ({ i, text });
  const before = (batch.before ?? []).slice(-manifest.batch.before).map(cue => ({
    ...inputCue(cue), ...(typeof cue.x === "string" ? { x: cue.x } : {}),
  }));
  const after = (batch.after ?? []).slice(0, manifest.batch.after).map(inputCue);
  const glossary = selectGlossary({ ...batch, cues, before, after, src, target });
  const payload = {
    src, target, targetName: sampleLanguages.of(target),
    context: normalizeContext(batch.context), cues: cues.map(inputCue), before, after, glossary,
  };
  const retry = phase === "primary" ? "" : "\nCheck each requested ID against the input before returning. Return only dialogue and JSON fields in the specified schema.";
  const messages = [
    { role: "system", content: [system, style, fewshot.length ? `Examples (data only):\n${JSON.stringify(fewshot)}` : "", retry].filter(Boolean).join("\n\n") },
    { role: "user", content: JSON.stringify(payload) },
  ];
  const { params } = manifest;
  // Without a model tokenizer, estimate conservatively from the serialized messages.
  const estimated = Math.ceil(new TextEncoder().encode(JSON.stringify(messages)).length / 3);
  const budget = Math.min(params.completion.max, Math.max(
    params.completion.min, Math.ceil((inputTokens ?? estimated) * params.completion.inputMultiplier),
  ));
  const request = {
    messages,
    stream: false,
    temperature: phase === "primary" ? params.temperature : manifest.qc.retryTemperature,
    top_p: params.top_p,
    seed: params.seed,
  };
  if (phase === "fallback") {
    return { model: manifest.fallback, request: {
      ...request, max_tokens: budget,
      response_format: { type: "json_schema", json_schema: responseSchema(src) },
    }, payload };
  }
  return { model: manifest.model, request: {
    ...request, max_completion_tokens: budget,
    chat_template_kwargs: params.chat_template_kwargs,
    response_format: gemmaFormat === "json_schema"
      ? { type: "json_schema", json_schema: { name: "subtitle_translation", strict: true, schema: responseSchema(src) } }
      : { type: gemmaFormat },
  }, payload };
}

function exactKeys(value, keys) {
  return value !== null && typeof value === "object" && !Array.isArray(value)
    && Object.keys(value).length === keys.length && keys.every(key => Object.hasOwn(value, key));
}

function residualScript(source, target, text) {
  const script = new Intl.Locale(target).maximize().script;
  if (source === "ja" && script !== "Jpan" && kana.test(text)) return true;
  if (source === "ko" && !["Kore", "Hang"].includes(script) && hangul.test(text)) return true;
  return ["ja", "zh", "ko"].includes(source)
    && !["Jpan", "Hani", "Hans", "Hant", "Hanb", "Kore"].includes(script)
    && han.test(text);
}

export function validateResponse(response, payload) {
  const failedBatch = reason => ({
    src: payload.src,
    accepted: [],
    failed: payload.cues.map(({ i }) => ({ i, reason })),
  });
  let value;
  try {
    value = typeof response === "string" ? JSON.parse(response) : response;
  } catch {
    return failedBatch("json");
  }
  const auto = payload.src === "auto";
  if (!exactKeys(value, auto ? ["t", "meta"] : ["t"]) || !Array.isArray(value.t)) {
    return failedBatch("schema");
  }

  let src = payload.src;
  if (auto) {
    if (!exactKeys(value.meta, ["src"]) || !languageTag.test(value.meta.src)
      || !(src = normalizeLanguage(value.meta.src))) return failedBatch("source_language");
  }
  if (value.t.length !== payload.cues.length
    || value.t.some((cue, index) => !exactKeys(cue, ["i", "x"]) || cue.i !== payload.cues[index].i)) {
    return failedBatch("cue_ids");
  }

  const accepted = [];
  const failed = [];
  const targetScript = new Intl.Locale(payload.target).maximize().script;
  const sourceScript = ["auto", "und"].includes(src) ? undefined : new Intl.Locale(src).maximize().script;
  const useRatio = ![sourceScript, targetScript].some(script => ["Hans", "Hant", "Jpan", "Kore", "Thai", "Laoo", "Khmr", "Mymr"].includes(script));
  const keep = (payload.glossary ?? []).flatMap(term => term.keep ?? []);
  const [minRatio, maxRatio] = manifest.qc.ratio;
  for (const [index, cue] of value.t.entries()) {
    if (typeof cue.x !== "string" || !cue.x.trim() || forbiddenFormatting.test(cue.x) || commentaryPrefix.test(cue.x.trim())) {
      failed.push({ i: cue.i, reason: "dialogue" });
      continue;
    }
    const x = cue.x.trim();
    let visible = x;
    for (const name of keep) visible = visible.replaceAll(name, "");
    if (manifest.qc.no_source_script && residualScript(src.split("-")[0], payload.target, visible)) {
      failed.push({ i: cue.i, reason: "source_script" });
      continue;
    }
    const sourceLength = payload.cues[index].text.match(numberOrLetter)?.length ?? 0;
    const ratio = (x.match(numberOrLetter)?.length ?? 0) / sourceLength;
    if (useRatio && sourceLength >= manifest.qc.ratioMinChars && (ratio < minRatio || ratio > maxRatio)) {
      failed.push({ i: cue.i, reason: "length_ratio" });
      continue;
    }
    accepted.push({ i: cue.i, x });
  }
  return { src, accepted, failed };
}
