import assert from "node:assert/strict";
import { test } from "node:test";
import { createLiveClient, gemma, liveCredentials, priorMeasuredSpend } from "./live.mjs";
import { measureVision } from "./vision.mjs";
import { score } from "./score.mjs";

const credentials = { account: "test-account", token: "cfut_test-token" };
const request = { messages: [{ role: "user", content: "OK" }], max_completion_tokens: 16 };
const aiResult = (input = 10, output = 1) =>
  Response.json({ success: true, result: { response: "OK", usage: { prompt_tokens: input, completion_tokens: output } } });
const failure = (status, code, headers) =>
  Response.json({ success: false, errors: [{ code, message: credentials.token }] }, { status, headers });

test("credentials come from the two environment variables and reject Wrangler OAuth", () => {
  assert.throws(() => liveCredentials({}), /CF_ACCOUNT_ID/);
  assert.throws(() => liveCredentials({ CF_ACCOUNT_ID: "id", CF_API_TOKEN: "cfoat_dummy" }), /OAuth Wrangler/);
  assert.deepEqual(liveCredentials({ CF_ACCOUNT_ID: credentials.account, CF_API_TOKEN: credentials.token }), credentials);
});

test("token type selects the free verification route and the smoke request is metered", async () => {
  for (const [token, route] of [
    [credentials.token, "/user/tokens/verify"],
    ["cfat_account-token", "/accounts/test-account/tokens/verify"],
  ]) {
    const calls = [];
    const usage = [];
    const client = createLiveClient({ account: credentials.account, token }, {
      onUsage: (row) => usage.push(row),
      fetchImpl: async (url, options) => {
        calls.push({ path: url.split("/client/v4")[1], method: options.method, auth: options.headers.authorization });
        return options.method === "GET" ? Response.json({ success: true, result: { status: "active" } }) : aiResult();
      },
    });
    await client.verify();
    assert.equal((await client.run(gemma, request, "smoke")).response, "OK");
    assert.deepEqual(calls, [
      { path: route, method: "GET", auth: `Bearer ${token}` },
      { path: `/accounts/test-account/ai/run/${gemma}`, method: "POST", auth: `Bearer ${token}` },
    ]);
    assert.deepEqual(usage.map(({ phase, input, output }) => [phase, input, output]), [["smoke", 10, 1]]);
    assert.equal(client.snapshot().measuredCalls, 1);
    assert.equal(client.snapshot().spentUsd, 0.0000013);
  }
});

test("an inactive token stops before inference", async () => {
  let calls = 0;
  const client = createLiveClient(credentials, { fetchImpl: async () => {
    calls++;
    return Response.json({ success: true, result: { status: "expired" } });
  } });
  await assert.rejects(client.verify(), /token_verify_expired/);
  await assert.rejects(client.run(gemma, request), /token_verify_expired/);
  assert.equal(calls, 1);
});

test("401, 403, 410, and Cloudflare code 5028 abort the entire run with only numeric details", async () => {
  for (const [status, code] of [[401, 1000], [403, 1001], [410, 5028], [400, 5028]]) {
    let calls = 0;
    const client = createLiveClient(credentials, { fetchImpl: async () => {
      calls++;
      return failure(status, code);
    } });
    const expected = `workers_ai_http_${status}_cf_${code}`;
    await assert.rejects(client.run(gemma, request), { message: expected });
    await assert.rejects(client.run(gemma, request, "vision"), { message: expected });
    assert.equal(calls, 1);
    assert.equal(client.snapshot().spentUsd, 0);
  }
});

test("429 observes Retry-After and stops after the third consecutive attempt", async () => {
  let calls = 0;
  const waits = [];
  const client = createLiveClient(credentials, {
    sleep: async (ms) => waits.push(ms),
    fetchImpl: async () => {
      calls++;
      return failure(429, 3036, { "Retry-After": "2" });
    },
  });
  await assert.rejects(client.run(gemma, request), /three_attempts/);
  await assert.rejects(client.run(gemma, request), /three_attempts/);
  assert.equal(calls, 3);
  assert.deepEqual(waits, [2000, 2000]);
});

test("metering stops at the review threshold before issuing another inference", async () => {
  let calls = 0;
  const usage = [];
  const client = createLiveClient(credentials, {
    onUsage: (row) => usage.push(row),
    fetchImpl: async () => {
      calls++;
      return aiResult(256_000);
    },
  });
  for (let i = 0; i < 20; i++) await client.run(gemma, request, i === 0 ? "smoke" : "tools");
  await assert.rejects(client.run(gemma, request, "vision"), /budget_review_0.50_usd/);
  assert.equal(calls, 20);
  assert.equal(usage.at(-1).spentUsd, client.snapshot().spentUsd);
  assert.ok(client.snapshot().spentUsd > 0.50 && client.snapshot().spentUsd < 1.00);
});

test("missing or unexpected usage stops instead of estimating or continuing", async () => {
  for (const [response, expected] of [
    [Response.json({ success: true, result: { response: "OK" } }), /workers_ai_unreported_usage/],
    [aiResult(300_000), /workers_ai_unexpected_usage/],
  ]) {
    const usage = [];
    const client = createLiveClient(credentials, { onUsage: (row) => usage.push(row), fetchImpl: async () => response });
    await assert.rejects(client.run(gemma, request), expected);
    await assert.rejects(client.run(gemma, request), expected);
    assert.equal(usage.length, 1);
  }
});

test("a follow-up run carries forward measured usage and rejects unknown costs", async () => {
  const recorded = { model: gemma, input: 10, output: 1, costUsd: 0.0000013, spentUsd: 0.51 };
  assert.equal(priorMeasuredSpend([recorded]), 0.51);
  assert.throws(() => priorMeasuredSpend([recorded, { ...recorded, costUsd: null }]), /нельзя подтвердить/);
  assert.throws(() => priorMeasuredSpend([recorded, { ...recorded, spentUsd: 0.52 }]), /нельзя подтвердить/);
  const client = createLiveClient(credentials, {
    priorUsd: priorMeasuredSpend([recorded]),
    fetchImpl: async () => { throw new Error("Budget should prevent the request"); },
  });
  await assert.rejects(client.run(gemma, request), /budget_review_0.50_usd/);
  assert.equal(client.snapshot().measuredCalls, 0);
});

test("vision searches between accepted and rejected batches and persists each probe", async () => {
  const recorded = [];
  const rows = await measureVision(async (_model, payload) => {
    const count = payload.messages[0].content.length - 1;
    if (count > 6) throw new Error("workers_ai_http_413");
    return { response: "blue", usage: { prompt_tokens: 100 + count * 250, completion_tokens: 1 } };
  }, [0, 1, 4, 8, 16], 64, gemma, { onRow: (row) => recorded.push(row) });
  assert.deepEqual(recorded, rows);
  assert.deepEqual(rows.filter((row) => row.boundaryProbe).map((row) => [row.count, row.error ?? null]), [
    [6, null], [7, "workers_ai_http_413"],
  ]);
  assert.equal(rows.find((row) => row.count === 6).tokensPerFrameOverBaseline, 250);
});

test("a merge of the requested pair passes in either orientation when the question has no keeper", () => {
  const question = { lang: "en", category: "duplicates", localId: "original", dropId: "copy",
    expected: [["find_duplicates", "merge_duplicates"]] };
  const grade = (keep, drop) => score(question, { turns: [
    { text: "", calls: [{ name: "find_duplicates" }] },
    { text: "", calls: [{ name: "merge_duplicates", args: { keep_id: keep, drop_ids: [drop] } }] },
    { text: "Done", calls: [] },
  ] }).chain;
  assert.equal(grade("original", "copy"), true);
  assert.equal(grade("copy", "original"), true);
  assert.equal(grade("copy", "unrelated"), false);
});
