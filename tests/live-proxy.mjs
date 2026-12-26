// Checks the live transcript plumbing on this laptop. No call is placed, no
// real language model is used, nothing is deployed and nothing costs money.
//
// What it does:
//   1. Starts a pretend language model (tests/mock-llm.mjs).
//   2. Starts the hosted server's code locally (wrangler's local mode), told
//      that the pretend model is the real one.
//   3. Plays the part of the voice platform: sends a conversation, one caller
//      line at a time, to /llm/v1/chat/completions.
//   4. Checks the answer streams back word by word and unchanged, that
//      /api/live shows the lines in order, that a wrong secret is refused,
//      and measures how much delay our server adds before the first word.
//
// Run from the repo root:  node tests/live-proxy.mjs
//
// Local secrets go in server/.dev.vars (never committed). If that file does not
// exist the test writes one with made-up values and removes it afterwards. If
// you have your own, the test leaves it alone and stops, so it can never be
// pointed at a real, paid model by accident.

import { spawn } from "node:child_process";
import { existsSync, readFileSync, writeFileSync, rmSync, mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";
import { startMock, answerFor } from "./mock-llm.mjs";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const serverDir = join(root, "server");
const devVars = join(serverDir, ".dev.vars");
const MARK = "# Written by tests/live-proxy.mjs. Made-up values. Safe to delete.";
const PORT = Number(process.env.TEST_PORT) || 8799;
const GAP_MS = 40;

// Made-up secrets, only for this run.
const APP_TOKEN = "test-app-token-" + Math.random().toString(36).slice(2);
const PROXY_TOKEN = "test-proxy-token-" + Math.random().toString(36).slice(2);
const UPSTREAM_KEY = "test-upstream-key-" + Math.random().toString(36).slice(2);

let passed = 0;
let failed = 0;
function check(name, ok, detail = "") {
  if (ok) passed++; else failed++;
  console.log(`${ok ? "PASS" : "FAIL"}  ${name}${detail ? "  (" + detail + ")" : ""}`);
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const median = (xs) => [...xs].sort((a, b) => a - b)[Math.floor(xs.length / 2)];
const p95 = (xs) => [...xs].sort((a, b) => a - b)[Math.min(xs.length - 1, Math.floor(xs.length * 0.95))];

// ---- Start the two servers -----------------------------------------------------

if (existsSync(devVars) && !readFileSync(devVars, "utf8").startsWith(MARK)) {
  console.error("server/.dev.vars already exists and was not written by this test. Move it aside and run again.");
  process.exit(2);
}

const mock = await startMock({ gapMs: GAP_MS, key: UPSTREAM_KEY });
const MOCK = `http://127.0.0.1:${mock.port}/v1`;
writeFileSync(
  devVars,
  [
    MARK,
    `APP_TOKEN=${APP_TOKEN}`,
    `LLM_PROXY_TOKEN=${PROXY_TOKEN}`,
    `UPSTREAM_API_KEY=${UPSTREAM_KEY}`,
    `UPSTREAM_BASE_URL=${MOCK}`,
    "UPSTREAM_MODEL=mock-model",
    // No listening gap here: this test measures what the server itself adds.
    "LISTEN_GAP_MS=0",
    "BACKUP_MODEL=",
    "BOLNA_API_KEY=not-used-in-this-test",
    "",
  ].join("\n")
);

// A fresh, throwaway folder for the local server's stored data.
const state = mkdtempSync(join(tmpdir(), "screener-live-test-"));
const wrangler = spawn(
  "npx",
  ["--yes", "wrangler@latest", "dev", "--local", "--port", String(PORT), "--inspector-port", String(PORT + 1), "--persist-to", state],
  { cwd: serverDir, env: { ...process.env, WRANGLER_SEND_METRICS: "false", CI: "1" }, detached: true, stdio: ["ignore", "pipe", "pipe"] }
);
let wranglerLog = "";
wrangler.stdout.on("data", (d) => (wranglerLog += d));
wrangler.stderr.on("data", (d) => (wranglerLog += d));
console.log(`Mock model on port ${mock.port} (pid ${process.pid}), local server starting on port ${PORT} (pid ${wrangler.pid})`);

async function cleanUp() {
  // Stop only what this test started, by process id (the whole group wrangler runs in).
  try { process.kill(-wrangler.pid, "SIGTERM"); } catch {}
  await sleep(500);
  try { process.kill(-wrangler.pid, "SIGKILL"); } catch {}
  await mock.stop();
  if (existsSync(devVars) && readFileSync(devVars, "utf8").startsWith(MARK)) rmSync(devVars);
  rmSync(state, { recursive: true, force: true });
}

const BASE = `http://127.0.0.1:${PORT}`;
async function waitUntilUp() {
  for (let i = 0; i < 120; i++) {
    if (wrangler.exitCode !== null) throw new Error("The local server stopped:\n" + wranglerLog);
    try {
      const r = await fetch(BASE + "/");
      if (r.ok) return;
    } catch {}
    await sleep(500);
  }
  throw new Error("The local server did not start in 60 seconds:\n" + wranglerLog);
}

// ---- Helpers that play the voice platform and the app ---------------------------

// Ask for the AI's next line. Returns the raw bytes, when each piece arrived,
// and the text pieced together from the stream.
async function ask(base, token, messages, { stream = true, abortAfterFirst = false, thinkMs = 0 } = {}) {
  const controller = new AbortController();
  const t0 = performance.now();
  const res = await fetch(base + "/chat/completions", {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify({ model: "mock-model", stream, max_tokens: 100, messages, ...(thinkMs ? { mock_think_ms: thinkMs } : {}) }),
    signal: controller.signal,
  });
  if (!res.ok || !stream) return { status: res.status, body: await res.text() };
  const arrivals = [];
  const pieces = [];
  const reader = res.body.getReader();
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    arrivals.push(performance.now() - t0);
    pieces.push(Buffer.from(value));
    if (abortAfterFirst && pieces.length >= 3) { controller.abort(); break; }
  }
  const body = Buffer.concat(pieces).toString("utf8");
  const text = body
    .split("\n")
    .filter((l) => l.startsWith("data: {"))
    .map((l) => JSON.parse(l.slice(6)).choices[0].delta.content || "")
    .join("");
  return { status: res.status, body, text, arrivals };
}

const live = async () =>
  (await fetch(BASE + "/api/live", { headers: { Authorization: `Bearer ${APP_TOKEN}` } })).json();

// Wait (up to a second) for /api/live to show this many lines.
async function liveWith(count) {
  const t0 = performance.now();
  let got;
  for (;;) {
    got = await live();
    if (got.lines.length === count || performance.now() - t0 > 1000) break;
    await sleep(20);
  }
  return { got, tookMs: Math.round(performance.now() - t0) };
}

const SYSTEM = { role: "system", content: "You are an assistant taking a message. SECRET-PROMPT-MARKER" };
const WELCOME = { role: "assistant", content: "Hi, this is an AI assistant taking a message. Who's calling, and what's it about?" };
const PROXY = BASE + "/llm/v1";

// ---- The checks ------------------------------------------------------------------

try {
  await waitUntilUp();

  // 1. Secrets.
  check("wrong secret on /llm is refused (401)", (await ask(PROXY, "wrong-token", [SYSTEM, WELCOME])).status === 401);
  const none = await fetch(PROXY + "/chat/completions", { method: "POST", body: "{}" });
  check("no secret on /llm is refused (401)", none.status === 401);
  check("the app's secret does not open /llm (401)", (await ask(PROXY, APP_TOKEN, [SYSTEM, WELCOME])).status === 401);
  const liveWrong = await fetch(BASE + "/api/live", { headers: { Authorization: `Bearer ${PROXY_TOKEN}` } });
  check("/api/live needs the app's secret (401 with the other one)", liveWrong.status === 401);
  check("refused requests never reached the model", mock.seen.length === 0, `${mock.seen.length} reached it`);
  const before = await live();
  check("/api/live is empty before any call", before.active === false && before.lines.length === 0);

  // 2. The model list.
  const models = await fetch(PROXY + "/models", { headers: { Authorization: `Bearer ${PROXY_TOKEN}` } });
  const modelList = await models.json();
  check("GET /llm/v1/models gives a model list", models.status === 200 && modelList.object === "list" && modelList.data[0].id === "mock-model");

  // 3. A three turn call. Each turn sends the whole conversation so far.
  const callerLines = [
    "Hello, this is Rohit from QuickCash about a personal loan.",
    "हाँ, मैं loan के बारे में बात करना चाहता था।",
    "Okay, thank you, bye.",
  ];
  const history = [SYSTEM, WELCOME];
  const expected = [{ role: "agent", message: WELCOME.content }];
  for (let turn = 0; turn < callerLines.length; turn++) {
    history.push({ role: "user", content: callerLines[turn] });
    expected.push({ role: "caller", message: callerLines[turn] });

    const direct = await ask(MOCK, UPSTREAM_KEY, history);
    const viaUs = ask(PROXY, PROXY_TOKEN, history);

    // While the AI is still answering, the caller's new line should already show.
    await sleep(GAP_MS * 3);
    const during = await live();
    check(
      `turn ${turn + 1}: caller's line is in /api/live while the AI is still answering`,
      during.active === true && during.lines.length === expected.length && during.lines.at(-1).message === callerLines[turn]
    );

    const got = await viaUs;
    check(`turn ${turn + 1}: stream is byte for byte what the model sent`, got.body === direct.body, `${got.body.length} bytes`);
    check(`turn ${turn + 1}: stream ends with data: [DONE]`, got.body.trimEnd().endsWith("data: [DONE]"));
    const words = answerFor(history).split(/(?<= )/).length;
    const spread = got.arrivals.at(-1) - got.arrivals[0];
    check(
      `turn ${turn + 1}: arrived word by word, not in one lump`,
      got.arrivals.length >= words * 0.6 && spread >= (words - 1) * GAP_MS * 0.7,
      `${got.arrivals.length} pieces over ${Math.round(spread)} ms for ${words} words sent ${GAP_MS} ms apart`
    );

    const reply = answerFor(history);
    check(`turn ${turn + 1}: reply text is intact, Hindi included`, got.text === reply);
    history.push({ role: "assistant", content: reply });
    expected.push({ role: "agent", message: reply });
    const after = await liveWith(expected.length);
    check(
      `turn ${turn + 1}: the AI's reply is in /api/live, lines in order`,
      JSON.stringify(after.got.lines) === JSON.stringify(expected),
      `visible ${after.tookMs} ms after the stream ended`
    );
  }
  const call1 = await live();
  check("the system prompt is not stored", !JSON.stringify(call1).includes("SECRET-PROMPT-MARKER"));
  check("no secret is stored", ![APP_TOKEN, PROXY_TOKEN, UPSTREAM_KEY].some((s) => JSON.stringify(call1).includes(s)));
  check("the model got our upstream key, not the voice platform's secret",
    mock.seen.filter((s) => s.authorization === `Bearer ${UPSTREAM_KEY}`).length === mock.seen.length &&
    !mock.seen.some((s) => (s.authorization || "").includes(PROXY_TOKEN)));

  // 4. A side question sent in one piece (not streamed) is answered but is not a line of the call.
  const side = await ask(PROXY, PROXY_TOKEN, [{ role: "system", content: "Should the call end?" }, { role: "user", content: "transcript" }], { stream: false });
  const sideJson = JSON.parse(side.body);
  check("a one-piece (non streamed) request is passed through", side.status === 200 && sideJson.choices[0].message.content.startsWith("You said:"));
  check("...and does not change the live conversation", JSON.stringify((await live()).lines) === JSON.stringify(expected));

  // 5. A new call: a shorter conversation arrives. The old lines must go.
  await sleep(30);
  const second = [SYSTEM, WELCOME, { role: "user", content: "Courier here, I am at your gate." }];
  const got2 = await ask(PROXY, PROXY_TOKEN, second);
  const call2 = (await liveWith(3)).got;
  check(
    "a shorter conversation starts a new call",
    call2.lines.length === 3 && call2.lines[1].message === "Courier here, I am at your gate." &&
      call2.lines[2].message === got2.text && call2.startedAt > call1.startedAt
  );

  // 6. The caller talks over the AI: the voice platform drops the stream part
  //    way and asks again. The dropped answer must not turn up later as a line.
  const cut = [...second, { role: "assistant", content: got2.text }, { role: "user", content: "Wait, one more thing." }];
  await ask(PROXY, PROXY_TOKEN, cut, { abortAfterFirst: true }).catch(() => {});
  const next = [...cut, { role: "assistant", content: "You said:" }, { role: "user", content: "Are you there?" }];
  const got3 = await ask(PROXY, PROXY_TOKEN, next);
  await sleep(600);
  const call3 = await live();
  const want3 = [...next.slice(1).map((m) => ({ role: m.role === "user" ? "caller" : "agent", message: m.content })), { role: "agent", message: got3.text }];
  check("an answer the caller cut off does not appear later, out of place",
    JSON.stringify(call3.lines) === JSON.stringify(want3) && call3.startedAt === call2.startedAt,
    `${call3.lines.length} lines`);

  // 7. A wrong upstream key: the model's own error comes back unchanged.
  // (Not run: it would need a second local server. The pass-through of error
  //  statuses is the same code path as the non streamed case above.)

  // 8. Added delay before the first word. Alternate direct and via our server.
  //    Measured twice: against a model that answers instantly (the worst case
  //    for us: our note-taking overlaps the answer), and against one that
  //    thinks for 300 ms first, as a real model does.
  const one = [SYSTEM, WELCOME, { role: "user", content: "Timing." }];
  for (let i = 0; i < 5; i++) { await ask(MOCK, UPSTREAM_KEY, one); await ask(PROXY, PROXY_TOKEN, one); } // warm up
  // For scale: how long the local server takes to answer a request that does
  // no work at all. Wrangler's local mode has its own overhead per request,
  // which is part of the "added" figures and is not there once deployed.
  const floorMs = [];
  for (let i = 0; i < 40; i++) {
    const t0 = performance.now();
    await (await fetch(BASE + "/")).text();
    floorMs.push(performance.now() - t0);
  }
  console.log(`\nTime to first byte, 40 runs each way, on this laptop:`);
  console.log(`  local server answering an empty request: median ${median(floorMs).toFixed(1)} ms (the local tooling's own overhead)`);
  let worst = 0;
  for (const thinkMs of [0, 300]) {
    const directMs = [];
    const viaMs = [];
    for (let i = 0; i < 40; i++) {
      directMs.push((await ask(MOCK, UPSTREAM_KEY, one, { thinkMs })).arrivals[0]);
      viaMs.push((await ask(PROXY, PROXY_TOKEN, one, { thinkMs })).arrivals[0]);
    }
    const added = median(viaMs) - median(directMs);
    worst = Math.max(worst, added);
    console.log(
      `  model that thinks for ${thinkMs} ms:\n` +
        `    straight to it:      median ${median(directMs).toFixed(1)} ms, 95th percentile ${p95(directMs).toFixed(1)} ms\n` +
        `    through our server:  median ${median(viaMs).toFixed(1)} ms, 95th percentile ${p95(viaMs).toFixed(1)} ms\n` +
        `    added by our server: ${added.toFixed(1)} ms at the median, ${(p95(viaMs) - p95(directMs)).toFixed(1)} ms at the 95th percentile`
    );
  }
  check("our server adds under 50 ms before the first word (local)", worst < 50, `worst median ${worst.toFixed(1)} ms`);
} catch (e) {
  failed++;
  console.error("FAIL  the test itself broke:", e.message);
} finally {
  await cleanUp();
}

console.log(`\n${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
