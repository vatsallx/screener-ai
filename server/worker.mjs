// The hosted Screener AI server. Runs on Cloudflare Workers (free tier).
//
// It does the same job as the laptop server: keeps its own copy of each
// screened call and gives the app a list. The Bolna key lives here as a
// secret, never on the phone.
//
//   GET /api/calls        the list, newest first
//   GET /api/calls/<id>   one call with its transcript
//   GET /api/calls/<id>/recording      the call's audio
//   POST /api/calls/<id>/hide or /show  take a call off the list, or put it back
//
// Every request must carry the app's secret, so only your phone can read your calls.
//
// Settings (set with wrangler, see the README):
//   BOLNA_API_KEY, APP_TOKEN   secrets
//   BOLNA_AGENT_ID             plain setting
//   CALLS                      the key-value store the calls are kept in

import { bolnaClient, syncStore, listCalls, forApp } from "./shared.mjs";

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

export default {
  async fetch(request, env) {
    try {
      const { pathname } = new URL(request.url);
      if (!pathname.startsWith("/api/")) return new Response("Screener AI server", { status: 200 });

      const given = (request.headers.get("Authorization") || "").replace(/^Bearer /, "");
      if (!env.APP_TOKEN || !same(given, env.APP_TOKEN)) return json(401, { error: "Not allowed" });
      // Hide a call from the list, or show it again. Nothing is deleted.
      const toggle = pathname.match(/^\/api\/calls\/([0-9a-f-]{8,64})\/(hide|show)$/);
      if (request.method === "POST" && toggle) {
        const hidden = new Set((await env.CALLS.get("hidden", "json")) || []);
        if (toggle[2] === "hide") hidden.add(toggle[1]);
        else hidden.delete(toggle[1]);
        await env.CALLS.put("hidden", JSON.stringify([...hidden]));
        return json(200, { hidden: hidden.size });
      }
      if (request.method !== "GET") return json(405, { error: "Not allowed" });

      if (pathname === "/api/calls") {
        const store = await loadAndSync(env, false);
        // Calls that have been hidden are kept in the store under "hidden".
        const hidden = (await env.CALLS.get("hidden", "json")) || [];
        return json(200, { calls: listCalls(store, hidden).map(({ conversation, ...rest }) => forApp(rest)) });
      }

      const one = pathname.match(/^\/api\/calls\/([0-9a-f-]{8,64})$/);
      if (one) {
        let store = (await env.CALLS.get("store", "json")) || {};
        if (!store[one[1]] || !store[one[1]].ready) store = await loadAndSync(env, true);
        return store[one[1]] ? json(200, forApp(store[one[1]])) : json(404, { error: "No such call" });
      }

      // The recording of one call. Bolna only hands it over with the Bolna key,
      // so the server fetches it and passes the audio straight through.
      const audio = pathname.match(/^\/api\/calls\/([0-9a-f-]{8,64})\/recording$/);
      if (audio) {
        const store = (await env.CALLS.get("store", "json")) || {};
        const source = store[audio[1]]?.recordingSource;
        if (!source || !source.startsWith("https://api.bolna.ai/")) return json(404, { error: "No recording for this call" });
        const upstream = await fetch(source, { headers: { Authorization: `Bearer ${env.BOLNA_API_KEY}` } });
        if (!upstream.ok) return json(502, { error: "Recording not available" });
        return new Response(upstream.body, {
          status: 200,
          headers: { "Content-Type": upstream.headers.get("Content-Type") || "audio/mpeg", "Cache-Control": "private, max-age=3600" },
        });
      }

      return json(404, { error: "Not found" });
    } catch (e) {
      return json(500, { error: String(e.message || e) });
    }
  },
};
