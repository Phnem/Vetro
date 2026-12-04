import { crc32, deflateSync } from "node:zlib";
import { modelRequest, parseModelOutput } from "../../src/agent.js";
import { costOf } from "./score.mjs";

const colors = [
  ["blue", [42, 82, 232]], ["red", [221, 33, 32]], ["green", [42, 164, 70]], ["purple", [116, 52, 187]],
  ["yellow", [250, 216, 38]], ["orange", [247, 135, 27]], ["pink", [237, 92, 151]], ["brown", [112, 64, 36]],
];

function chunk(name, bytes) {
  const type = Buffer.from(name, "ascii");
  const header = Buffer.alloc(8);
  header.writeUInt32BE(bytes.length);
  type.copy(header, 4);
  const checksum = Buffer.alloc(4);
  checksum.writeUInt32BE(crc32(bytes, crc32(type)));
  return Buffer.concat([header, bytes, checksum]);
}

function frame(index, width, height) {
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width);
  header.writeUInt32BE(height, 4);
  header[8] = 8;
  header[9] = 2;
  const color = colors[index % colors.length][1];
  const stride = width * 3 + 1;
  const pixels = Buffer.alloc(stride * height);
  const start = Math.floor(width * (index + 1) / (index + 9));
  let noise = index + 1;
  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      // Keep the dominant color recognizable while giving the PNG a realistic compressed size.
      noise = (Math.imul(1664525, noise) + 1013904223) >>> 0;
      const offset = y * stride + x * 3 + 1;
      const shade = (noise >>> 29) - 4;
      for (let channel = 0; channel < 3; channel++) pixels[offset + channel] = color[channel] + shade;
    }
    if (y >= height * 0.3 && y < height * 0.7) {
      const at = y * stride + start * 3 + 1;
      pixels.fill(230, at, at + Math.floor(width / 16) * 3);
    }
  }
  return Buffer.concat([Buffer.from("89504e470d0a1a0a", "hex"), chunk("IHDR", header),
    chunk("IDAT", deflateSync(pixels)), chunk("IEND", Buffer.alloc(0))]);
}

export function validateFrameProbe(counts, width) {
  if (!Number.isInteger(width) || width < 64 || width > 2048 ||
      !counts.length || counts.some((count) => !Number.isInteger(count) || count < 0 || count > 32)) {
    throw new Error("Кадры: от 0 до 32 в одном запросе. Длинная сторона: от 64 до 2048 px.");
  }
}

export async function measureVision(ai, counts, width, model, { stopped = () => false, onRow } = {}) {
  validateFrameProbe(counts, width);
  const height = Math.round(width * 9 / 16);
  const images = Array.from({ length: Math.max(...counts) }, (_, n) => frame(n, width, height));
  let baseline = null;
  const stats = [];
  const probe = async (count, boundary = false) => {
    const frames = images.slice(0, count);
    const parts = [{ type: "text", text: "List the dominant background color of each image in input order. Reply with just comma-separated English color names, or 'none' if there are no images." }];
    for (const png of frames) parts.push({ type: "image_url", image_url: { url: `data:image/png;base64,${png.toString("base64")}` } });
    const request = modelRequest({ messages: [{ role: "user", content: parts }], tools: [] }, { thinking: false });
    request.max_completion_tokens = 192;
    const row = { count, width, height, imageBytes: frames.reduce((total, png) => total + png.length, 0),
      requestBytes: Buffer.byteLength(JSON.stringify(request)), expectedColors: frames.map((_, i) => colors[i % colors.length][0]) };
    if (boundary) row.boundaryProbe = true;
    if (ai) {
      const start = performance.now();
      try {
        const { content, usage } = parseModelOutput(await ai(model, request, boundary ? "vision_boundary" : "vision"), 1);
        row.usage = usage;
        row.response = content;
        row.colorOrderMatches = content.trim().toLowerCase().replace(/[.!]$/, "") === (row.expectedColors.join(", ") || "none");
        row.cost = costOf(model, usage);
        if (count === 0) baseline = usage.input ?? null;
        row.tokensPerFrameOverBaseline = baseline !== null && usage.input !== undefined && count > 0 ? (usage.input - baseline) / count : null;
      } catch (error) {
        row.error = error.message;
      }
      row.latencyMs = Math.round(performance.now() - start);
    }
    stats.push(row);
    onRow?.(row);
    return row;
  };
  for (const count of [...new Set(counts)].sort((a, b) => a - b)) {
    if (stopped()) break;
    await probe(count);
  }
  if (ai && !stopped()) {
    const rejected = (row) => /^workers_ai_http_(400|413|422)(_|$)/.test(row.error ?? "");
    let accepted = stats.findLast((row) => !row.error)?.count;
    let refused = stats.find((row) => row.count > accepted && rejected(row))?.count;
    if (accepted === undefined || refused === undefined) return stats;
    while (refused - accepted > 1 && !stopped()) {
      const count = Math.floor((accepted + refused) / 2);
      const row = await probe(count, true);
      if (!row.error) accepted = count;
      else if (rejected(row)) refused = count;
      else break;
    }
  }
  return stats;
}
