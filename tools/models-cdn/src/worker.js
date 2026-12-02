// Отдача весов моделей из R2 (бакет vetro-models): Whisper Q4 и языковые пакеты переводчика.
// Только чтение, без логов и без учёта клиентов. Range обязателен: приложение докачивает файлы.
// Ключи: whisper/<файл>, translate/<язык>/<версия>.pack, manifest.json (размер и sha256 каждого файла).

const ALLOWED = /^(whisper|translate)\/[A-Za-z0-9._\-/]+$/;
const IMMUTABLE = "public, max-age=31536000, immutable";
const MANIFEST_CACHE = "public, max-age=300";

function parseRange(header, size) {
  const m = /^bytes=(\d*)-(\d*)$/.exec(header || "");
  if (!m || (m[1] === "" && m[2] === "")) return null;
  let start;
  let end;
  if (m[1] === "") {
    const suffix = Number(m[2]);
    start = Math.max(size - suffix, 0);
    end = size - 1;
  } else {
    start = Number(m[1]);
    end = m[2] === "" ? size - 1 : Math.min(Number(m[2]), size - 1);
  }
  if (start > end || start >= size) return "unsatisfiable";
  return { start, end };
}

export default {
  async fetch(request, env) {
    if (request.method !== "GET" && request.method !== "HEAD") {
      return new Response("method not allowed", { status: 405, headers: { Allow: "GET, HEAD" } });
    }
    const key = decodeURIComponent(new URL(request.url).pathname.replace(/^\/+/, ""));
    const isManifest = key === "manifest.json";
    if (!isManifest && (!ALLOWED.test(key) || key.includes(".."))) {
      return new Response("not found", { status: 404 });
    }

    const head = await env.MODELS.head(key);
    if (!head) return new Response("not found", { status: 404 });

    const base = {
      "Accept-Ranges": "bytes",
      "Content-Type": isManifest ? "application/json" : "application/octet-stream",
      "Cache-Control": isManifest ? MANIFEST_CACHE : IMMUTABLE,
      ETag: head.httpEtag,
      "Access-Control-Allow-Origin": "*",
    };

    const range = parseRange(request.headers.get("Range"), head.size);
    if (range === "unsatisfiable") {
      return new Response(null, { status: 416, headers: { ...base, "Content-Range": `bytes */${head.size}` } });
    }
    if (request.method === "HEAD") {
      return new Response(null, { status: 200, headers: { ...base, "Content-Length": String(head.size) } });
    }
    if (range) {
      const length = range.end - range.start + 1;
      const part = await env.MODELS.get(key, { range: { offset: range.start, length } });
      if (!part) return new Response("not found", { status: 404 });
      return new Response(part.body, {
        status: 206,
        headers: {
          ...base,
          "Content-Length": String(length),
          "Content-Range": `bytes ${range.start}-${range.end}/${head.size}`,
        },
      });
    }
    const full = await env.MODELS.get(key);
    if (!full) return new Response("not found", { status: 404 });
    return new Response(full.body, { status: 200, headers: { ...base, "Content-Length": String(head.size) } });
  },
};
