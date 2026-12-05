import { setTimeout as delay } from "node:timers/promises";
import { costOf } from "./score.mjs";

export const gemma = "@cf/google/gemma-4-26b-a4b-it";
const glm = "@cf/zai-org/glm-4.7-flash";
const contextWindows = new Map([[gemma, 256_000], [glm, 131_072]]);
export const liveModels = [...contextWindows.keys()];
const hardLimit = 1;
const pauseAt = 0.5;
const cfBase = "https://api.cloudflare.com/client/v4";

export function liveCredentials(env = process.env) {
  const account = env.CF_ACCOUNT_ID?.trim();
  const token = env.CF_API_TOKEN?.trim();
  if (!account || !token) throw new Error("Установите CF_ACCOUNT_ID и CF_API_TOKEN в окружении процесса.");
  if (token.startsWith("cfoat_")) throw new Error("Для замеров требуется отдельный API Token, а не OAuth Wrangler.");
  return { account, token };
}

export function priorMeasuredSpend(rows) {
  let previous = null;
  for (const row of rows) {
    const { input, output, costUsd, spentUsd } = row;
    const cost = costOf(row.model, { input, output });
    if (!Number.isSafeInteger(input) || input < 0 || !Number.isSafeInteger(output) || output < 0 ||
        cost === null || cost !== costUsd || !Number.isFinite(spentUsd) || spentUsd < costUsd ||
        (previous !== null && Math.abs(previous + costUsd - spentUsd) > 1e-12)) {
      throw new Error("В предыдущем прогоне есть обращение с расходом, который нельзя подтвердить по usage.");
    }
    previous = spentUsd;
  }
  if (previous === null) throw new Error("В предыдущем usage.jsonl нет измеренных обращений.");
  return previous;
}

function errorCode(envelope) {
  const codes = Array.isArray(envelope?.errors) ? envelope.errors.map((entry) => entry?.code) : [];
  if (codes.some((code) => code === 5028 || code === "5028")) return 5028;
  const code = Number(codes[0]);
  return Number.isSafeInteger(code) && code > 0 ? code : null;
}

function waitMs(response, attempt) {
  const header = response.headers.get("retry-after");
  if (header && /^\d+$/.test(header)) return Math.max(1_000, Math.min(Number(header) * 1000, 2_147_483_647));
  const timestamp = Date.parse(header);
  if (Number.isFinite(timestamp)) return Math.max(1_000, Math.min(timestamp - Date.now(), 2_147_483_647));
  return 1000 * 2 ** (attempt - 1);
}

export function createLiveClient({ account, token }, { onUsage, fetchImpl = globalThis.fetch, sleep = delay, priorUsd = 0 } = {}) {
  let spentUsd = priorUsd;
  let measuredCalls = 0;
  let stopReason = null;
  const accountPath = `/accounts/${encodeURIComponent(account)}`;
  const redact = (value) => typeof value === "string" ? value.replaceAll(account, "[ACCOUNT]").replaceAll(token, "[TOKEN]") : value;
  const snapshot = () => ({ spentUsd, priorUsd, measuredCalls, stopReason, hardLimitUsd: hardLimit, pauseAtUsd: pauseAt });
  const stop = (reason) => {
    stopReason ??= reason;
    throw new Error(stopReason);
  };

  async function call(path, request, stage) {
    if (stopReason) stop(stopReason);
    let response;
    try {
      response = await fetchImpl(cfBase + path, {
        method: request ? "POST" : "GET",
        redirect: "error",
        signal: AbortSignal.timeout(request ? 120_000 : 20_000),
        headers: { authorization: `Bearer ${token}`, ...(request ? { "content-type": "application/json" } : {}) },
        body: request ? JSON.stringify(request) : undefined,
      });
    } catch {
      stop(`${stage}_network`);
    }
    const envelope = await response.json().catch(() => null);
    const code = errorCode(envelope);
    const detail = `${stage}_http_${response.status}${code ? `_cf_${code}` : ""}`;
    if ([401, 403, 410].includes(response.status) || code === 5028) stop(detail);
    return { response, envelope, detail };
  }

  async function verify() {
    const path = token.startsWith("cfat_") ? `${accountPath}/tokens/verify` : "/user/tokens/verify";
    const { response, envelope, detail } = await call(path, null, "token_verify");
    if (!response.ok || envelope?.success !== true) stop(detail);
    if (envelope?.result?.status !== "active") {
      const status = envelope?.result?.status;
      stop(`token_verify_${["disabled", "expired"].includes(status) ? status : "unknown_status"}`);
    }
  }

  async function run(model, request, phase = "tools") {
    if (stopReason) stop(stopReason);
    const context = contextWindows.get(model);
    const completion = request.max_completion_tokens ?? request.max_tokens;
    if (!context || !Number.isSafeInteger(completion) || completion < 1 || completion > 2000) stop("workers_ai_unbounded_request");
    if (spentUsd >= pauseAt) stop("budget_review_0.50_usd");
    if (spentUsd + costOf(model, { input: context, output: completion }) > hardLimit) stop("budget_ceiling_1.00_usd");
    for (let attempt = 1; attempt <= 3; attempt++) {
      const { response, envelope, detail } = await call(`${accountPath}/ai/run/${model}`, request, "workers_ai");
      if (response.status === 429) {
        if (attempt === 3) stop(detail + "_three_attempts");
        await sleep(waitMs(response, attempt));
        continue;
      }
      if (!response.ok || envelope?.success === false) {
        // Validation responses are kept for contract/vision analysis. An ambiguous provider failure
        // could have run inference without giving us usage, so it cannot be followed by more calls.
        if (phase !== "smoke" && [400, 404, 413, 422].includes(response.status)) throw new Error(detail);
        stop(detail);
      }
      const result = envelope?.result;
      const usage = result?.usage ?? envelope?.usage;
      const input = usage?.prompt_tokens;
      const output = usage?.completion_tokens;
      if (!Number.isSafeInteger(input) || input < 0 || !Number.isSafeInteger(output) || output < 0) {
        onUsage?.({ model, phase, costUsd: null, spentUsd });
        stop("workers_ai_unreported_usage");
      }
      const costUsd = costOf(model, { input, output });
      spentUsd += costUsd;
      measuredCalls++;
      onUsage?.({ model, phase, input, output, costUsd, spentUsd });
      if (spentUsd >= hardLimit || input > context || output > completion) stop("workers_ai_unexpected_usage");
      if (!result || typeof result !== "object" || Array.isArray(result)) stop("workers_ai_response");
      return result.usage ? result : { ...result, usage };
    }
  }

  return { run, verify, redact, snapshot };
}
