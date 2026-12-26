// The small Screener AI server.
//
// What it does:
//   1. Keeps a list of screened calls. It copies each finished call from Bolna
//      into its own store (data/calls.json), so the app never needs the Bolna key.
//   2. Serves that list as JSON for the app:  GET /api/calls  and  GET /api/calls/<id>
//   3. Serves two pages for testing in a browser:
//        /       the list of calls, with transcript, summary and verdict
//        /test   place a test call to the agent from the browser
//
// Run from the repo root:  node server/server.mjs   then open http://localhost:8787

import { createServer } from "node:http";
import { readFileSync, writeFileSync, mkdirSync, existsSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";
import { bolnaClient, syncStore, listCalls, forApp } from "./shared.mjs";

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, "..");
const PORT = 8787;
const STORE = join(root, "data", "calls.json");

const env = {};
for (const line of readFileSync(join(root, ".env"), "utf8").split("\n")) {
  const m = line.match(/^([A-Z_]+)=(.*)$/);
  if (m) env[m[1]] = m[2].trim();
}
if (!env.BOLNA_API_KEY || !env.BOLNA_AGENT_ID) {
  console.error("BOLNA_API_KEY or BOLNA_AGENT_ID missing from .env. Run: node agent/setup.mjs");
  process.exit(1);
}

const bolna = bolnaClient(env.BOLNA_API_KEY);

// ---- The store ---------------------------------------------------------------

function loadStore() {
  if (!existsSync(STORE)) return {};
  try { return JSON.parse(readFileSync(STORE, "utf8")); } catch { return {}; }
}
function saveStore(store) {
  mkdirSync(dirname(STORE), { recursive: true });
  writeFileSync(STORE, JSON.stringify(store, null, 2));
}

// Copy any new or unfinished calls from Bolna into the store.
let lastSync = 0;
async function sync(force = false) {
  if (!force && Date.now() - lastSync < 5000) return;
  lastSync = Date.now();
  const store = loadStore();
  if (await syncStore(bolna, env.BOLNA_AGENT_ID, store)) saveStore(store);
}

// ---- The web server ------------------------------------------------------------

function send(res, status, data, type = "application/json") {
  res.writeHead(status, { "Content-Type": type, "Cache-Control": "no-store" });
  res.end(type === "application/json" ? JSON.stringify(data) : data);
}
const page = (name) => readFileSync(join(here, name), "utf8");

createServer(async (req, res) => {
  try {
    const url = new URL(req.url, `http://localhost:${PORT}`);
    const path = url.pathname;

    // Calls are private. Anything under /api needs the app's secret, except when
    // the server is running on the laptop for testing (REQUIRE_TOKEN is not set).
    if (path.startsWith("/api/") && process.env.REQUIRE_TOKEN === "1") {
      const given = (req.headers.authorization || "").replace(/^Bearer /, "");
      if (!env.APP_TOKEN || given !== env.APP_TOKEN) return send(res, 401, { error: "Not allowed" });
    }

    if (req.method === "GET" && path === "/") return send(res, 200, page("calls.html"), "text/html; charset=utf-8");
    if (req.method === "GET" && path === "/test") return send(res, 200, page("test.html"), "text/html; charset=utf-8");

    // The list of screened calls, newest first. This is what the app reads.
    if (req.method === "GET" && path === "/api/calls") {
      await sync();
      const calls = listCalls(loadStore()).map(({ conversation, ...rest }) => forApp(rest));
      return send(res, 200, { calls });
    }

    // One call with its full transcript.
    const one = path.match(/^\/api\/calls\/([0-9a-f-]{8,64})$/);
    if (req.method === "GET" && one) {
      let call = loadStore()[one[1]];
      if (!call || !call.ready) { await sync(true); call = loadStore()[one[1]]; }
      return call ? send(res, 200, forApp(call)) : send(res, 404, { error: "No such call" });
    }

    // The recording of one call, fetched from Bolna with our key and passed through.
    const audio = path.match(/^\/api\/calls\/([0-9a-f-]{8,64})\/recording$/);
    if (req.method === "GET" && audio) {
      const source = loadStore()[audio[1]]?.recordingSource;
      if (!source || !source.startsWith("https://api.bolna.ai/")) return send(res, 404, { error: "No recording for this call" });
      const upstream = await fetch(source, { headers: { Authorization: `Bearer ${env.BOLNA_API_KEY}` } });
      if (!upstream.ok) return send(res, 502, { error: "Recording not available" });
      res.writeHead(200, { "Content-Type": upstream.headers.get("Content-Type") || "audio/mpeg" });
      return res.end(Buffer.from(await upstream.arrayBuffer()));
    }

    // The live transcript only exists on the hosted server, which is where the
    // voice platform can reach. Here the answer is always "nothing live".
    if (req.method === "GET" && path === "/api/live") return send(res, 200, { active: false, lines: [] });

    // The test page asks for a call session; we get it from Bolna with our key.
    if (req.method === "POST" && path === "/api/bolna-session") {
      const r = await bolna("POST", "/web-call/session", { agent_id: env.BOLNA_AGENT_ID });
      return send(res, r.status, r.json);
    }

    send(res, 404, { error: "Not found" });
  } catch (e) {
    send(res, 500, { error: String(e.message || e) });
  }
}).listen(PORT, "127.0.0.1", () => {
  console.log(`Screener AI server: http://localhost:${PORT}  (test calls at /test)`);
});
