// The hosted Screener AI server. Runs on Cloudflare Workers (free tier).
//
// It does the same job as the laptop server: keeps its own copy of each
// screened call and gives the app a list. The Bolna key lives here as a
// secret, never on the phone.
//
//   GET /api/calls        the list, newest first
//   GET /api/calls/<id>   one call with its transcript
//   GET /api/live         the call the AI is on right now, line by line
//
// Every request must carry the app's secret, so only your phone can read your calls.
//
// It also has a second job, used only for the live transcript. The voice
// platform is told that this server IS its language model:
//
//   POST /llm/v1/chat/completions   "here is the conversation, what does the AI say next?"
//   GET  /llm/v1/models             the list of models (one)
//
// The server passes each question to the real language model, hands the answer
// straight back, and keeps a copy of the lines as they go past. These two
// addresses have their own secret, because the voice platform calls them, not the app.
//
// Settings (set with wrangler, see the README):
//   BOLNA_API_KEY, APP_TOKEN   secrets
//   BOLNA_AGENT_ID             plain setting
//   CALLS                      the key-value store the calls are kept in
//   LLM_PROXY_TOKEN            secret: what the voice platform must send to use /llm
//   UPSTREAM_API_KEY           secret: our key for the real language model
//   UPSTREAM_BASE_URL          plain setting: where the real language model lives
//   UPSTREAM_MODEL             plain setting: which model to ask for (optional)
//   LIVE                       the small store the live conversation is kept in

import { DurableObject } from "cloudflare:workers";
import { bolnaClient, syncStore, listCalls } from "./shared.mjs";
import { linesFrom, hear, reply, view, replyCollector } from "./live.mjs";

const json = (status, data) =>
  new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  });

// Compare two strings without leaking how much of them matched.
function same(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

let lastSync = 0;

async function loadAndSync(env, force) {
  const store = (await env.CALLS.get("store", "json")) || {};
  if (force || Date.now() - lastSync > 5000) {
    lastSync = Date.now();
    const changed = await syncStore(bolnaClient(env.BOLNA_API_KEY), env.BOLNA_AGENT_ID, store);
    if (changed) await env.CALLS.put("store", JSON.stringify(store));
  }
  return store;
}

// ---- The live conversation's store -------------------------------------------
//
// Where the live lines are kept, and why not in the same key-value store as
// the finished calls:
//
//   - That store (Workers KV) is "eventually consistent": after a write, a
//     read can return the old value for up to a minute. A live transcript that
//     is a minute behind a 30 second call is no use.
//   - On the free plan it also allows 1,000 writes a day and one write a
//     second to the same key. A call writes twice per caller sentence.
//
// A Durable Object is one small, single copy of a program with its own
// built-in database (SQLite), also on Cloudflare's free plan. Because there is
// exactly one copy, a read straight after a write always sees that write, and
// requests are handled one at a time, so two writes cannot trample each other.
// We keep one object for everything, holding only the current or most recent
// call. It is replaced by the next call, so nothing piles up.
export class LiveCall extends DurableObject {
  // Kept in memory between requests, and in the database in case Cloudflare
  // restarts the object in the middle of a call.
  async load() {
    if (this.call === undefined) this.call = (await this.ctx.storage.get("call")) || null;
    return this.call;
  }
  async save(call) {
    this.call = call;
    await this.ctx.storage.put("call", call);
  }

  // A question has arrived from the voice platform, carrying the conversation
  // so far. Returns how many lines there are now (see `replied`).
  async heard(lines) {
    await this.save(hear(await this.load(), lines, Date.now()));
    return lines.length;
  }

  // The AI's answer to that question has finished streaming.
  async replied(expected, text) {
    const before = await this.load();
    const after = reply(before, expected, text, Date.now());
    if (after !== before) await this.save(after);
  }

  async read() {
    return view(await this.load(), Date.now());
  }
}

// There is only ever one live conversation, so one object with a fixed name.
const liveStore = (env) => env.LIVE.get(env.LIVE.idFromName("live"));

// ---- Standing in for the language model ----------------------------------------

async function llm(request, env, ctx, pathname) {
  // The voice platform sends "Authorization: Bearer <secret>" and nothing else.
  // The header is checked and then dropped: it is never logged or stored.
  const given = (request.headers.get("Authorization") || "").replace(/^Bearer /, "");
  if (!env.LLM_PROXY_TOKEN || !same(given, env.LLM_PROXY_TOKEN)) {
    return json(401, { error: { message: "Not allowed", type: "invalid_request_error" } });
  }

  if (pathname === "/llm/v1/models" && request.method === "GET") {
    const id = env.UPSTREAM_MODEL || "screener-ai";
    return json(200, { object: "list", data: [{ id, object: "model", created: 0, owned_by: "screener-ai" }] });
  }
  if (pathname !== "/llm/v1/chat/completions") return json(404, { error: { message: "Not found" } });
  if (request.method !== "POST") return json(405, { error: { message: "POST only" } });
  if (!env.UPSTREAM_BASE_URL || !env.UPSTREAM_API_KEY) {
    return json(500, { error: { message: "The server has no language model set up" } });
  }

  let body;
  try {
    body = await request.json();
  } catch {
    return json(400, { error: { message: "The request was not JSON" } });
  }
  if (env.UPSTREAM_MODEL) body.model = env.UPSTREAM_MODEL;

  // Only the spoken conversation is streamed. The voice platform may also ask
  // side questions in one piece (for example "should I hang up now?"). Those
  // are passed on like any other but are not lines of the call.
  const spoken = body.stream === true;

  // Send the question to the real model first: any wait here is silence on
  // the phone line.
  const asked = fetch(`${env.UPSTREAM_BASE_URL.replace(/\/+$/, "")}/chat/completions`, {
    method: "POST",
    headers: { Authorization: `Bearer ${env.UPSTREAM_API_KEY}`, "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });

  // With the question on its way, note the conversation so far, so the
  // caller's newest line shows in the app straight away. This is NOT waited
  // for: it happens while the model is thinking.
  let heard = null;
  if (spoken) {
    heard = liveStore(env).heard(linesFrom(body.messages)).catch(() => null);
    ctx.waitUntil(heard);
  }

  const upstream = await asked;

  const headers = {
    "Content-Type": upstream.headers.get("Content-Type") || "application/json",
    "Cache-Control": "no-store",
  };
  if (!spoken || !upstream.ok || !upstream.body) {
    return new Response(upstream.body, { status: upstream.status, headers });
  }

  // Split the answer into two identical streams. One goes straight back to the
  // voice platform, untouched and unbuffered. The other is read here, on the
  // side, to piece together what the AI said. The side reader never holds the
  // first one up.
  const [toCaller, toUs] = upstream.body.tee();
  ctx.waitUntil(
    (async () => {
      const collector = replyCollector();
      const reader = toUs.getReader();
      try {
        for (;;) {
          const { done, value } = await reader.read();
          if (done) break;
          collector.push(value);
        }
      } catch {
        // The stream broke part way. Keep nothing: half a line would mislead.
        return;
      }
      const expected = await heard;
      const text = collector.finish();
      if (expected !== null && text) await liveStore(env).replied(expected, text).catch(() => {});
    })()
  );
  return new Response(toCaller, { status: upstream.status, headers });
}

export default {
  async fetch(request, env, ctx) {
    try {
      const { pathname } = new URL(request.url);
      if (pathname.startsWith("/llm/")) return await llm(request, env, ctx, pathname);
      if (!pathname.startsWith("/api/")) return new Response("Screener AI server", { status: 200 });

      const given = (request.headers.get("Authorization") || "").replace(/^Bearer /, "");
      if (!env.APP_TOKEN || !same(given, env.APP_TOKEN)) return json(401, { error: "Not allowed" });
      if (request.method !== "GET") return json(405, { error: "Read only" });

      // The call the AI is on right now. Read every second by the app while it waits.
      if (pathname === "/api/live") return json(200, await liveStore(env).read());

      if (pathname === "/api/calls") {
        const store = await loadAndSync(env, false);
        return json(200, { calls: listCalls(store).map(({ conversation, ...rest }) => rest) });
      }

      const one = pathname.match(/^\/api\/calls\/([0-9a-f-]{8,64})$/);
      if (one) {
        let store = (await env.CALLS.get("store", "json")) || {};
        if (!store[one[1]] || !store[one[1]].ready) store = await loadAndSync(env, true);
        return store[one[1]] ? json(200, store[one[1]]) : json(404, { error: "No such call" });
      }

      return json(404, { error: "Not found" });
    } catch (e) {
      return json(500, { error: String(e.message || e) });
    }
  },
};
