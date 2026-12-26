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
//   BACKUP_MODEL               plain setting: a Cloudflare-run model to fall back on (optional)
//   LISTEN_GAP_MS              plain setting: how long to hold each reply back, so the caller can carry on (optional)
//   LIVE                       the small store the live conversation is kept in

import { withSchedule, usable, mentionsTime, askedTimeQuestion, parseAsked, clean, meetingQuestion, parseMeeting } from "./calendar.mjs";
import { DurableObject } from "cloudflare:workers";
import { bolnaClient, syncStore, listCalls, forApp } from "./shared.mjs";
import { linesFrom, tidy, hear, reply, view, replyCollector, saysGoodbye, endCallEvents } from "./live.mjs";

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
    const noted = await noteMeetings(env, store);
    if (changed || noted) await env.CALLS.put("store", JSON.stringify(store));
  }
  return store;
}

// A short side question to a language model, answered in one piece. These
// are the calendar questions, which are extra to the conversation itself. They
// go to Cloudflare's model first, so the main model's small daily allowance
// (100 requests a day on its free plan) is kept for what the assistant says.
// Returns the answer as text, or null.
async function quickAsk(env, messages, waitMs) {
  const giveUp = new Promise((done) => setTimeout(() => done(null), waitMs));
  const ask = (async () => {
    if (env.AI && env.BACKUP_MODEL) {
      try {
        const out = await env.AI.run(env.BACKUP_MODEL, { messages, max_tokens: 200, temperature: 0, chat_template_kwargs: { enable_thinking: false } });
        const text = out?.response ?? out?.choices?.[0]?.message?.content;
        if (typeof text === "string" && text.trim()) return text;
      } catch {
        // fall through to the main model
      }
    }
    if (!env.UPSTREAM_BASE_URL || !env.UPSTREAM_API_KEY) return null;
    const answer = await fetch(`${env.UPSTREAM_BASE_URL.replace(/\/+$/, "")}/chat/completions`, {
      method: "POST",
      headers: { Authorization: `Bearer ${env.UPSTREAM_API_KEY}`, "Content-Type": "application/json" },
      body: JSON.stringify({ model: env.UPSTREAM_MODEL, messages, temperature: 0, max_tokens: 200 }),
    });
    return answer.ok ? (await answer.json())?.choices?.[0]?.message?.content ?? null : null;
  })().catch(() => null);
  return Promise.race([ask, giveUp]);
}

// For each fresh call from a real person, ask the language model once whether
// the caller asked for a particular day and time, and keep the answer with
// the call as `meeting` ({ at, what }, or null for "no"). The app shows it
// with an "Add to calendar" button. At most two calls are looked at per pass,
// so opening the list never waits long.
async function noteMeetings(env, store) {
  let noted = false;
  let asked = 0;
  for (const call of Object.values(store)) {
    if (!call.ready || call.meeting !== undefined) continue;
    const at = Date.parse(call.createdAt);
    if (!Number.isFinite(at) || Date.now() - at > 24 * 3600 * 1000) continue;
    const worthAsking = !["spam", "sales"].includes(call.verdict) && (call.conversation || []).some((x) => x.role === "caller");
    if (!worthAsking) {
      call.meeting = null;
      noted = true;
      continue;
    }
    if (asked++ >= 2) break;
    const said = await quickAsk(env, meetingQuestion(call), 8000);
    if (said === null) continue; // try again on a later pass
    call.meeting = parseMeeting(said, at);
    noted = true;
  }
  return noted;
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

  // The owner's busy stretches, sent by the phone (see calendar.mjs). Kept
  // here and not in the key-value store because the phone sends them at the
  // moment "Send to AI" is tapped and the assistant needs them two seconds
  // later; the key-value store can take a minute to show a new value.
  async setBusy(busy) {
    this.busyTimes = busy;
    if (busy) await this.ctx.storage.put("busy", busy);
    else await this.ctx.storage.delete("busy");
  }
  async busy() {
    if (this.busyTimes === undefined) this.busyTimes = (await this.ctx.storage.get("busy")) || null;
    return this.busyTimes;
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
  // What the app shows is the conversation exactly as it was said.
  const said = linesFrom(body.messages);

  // Only the spoken conversation is streamed. The voice platform may also ask
  // side questions in one piece (for example "should I hang up now?"). Those
  // are passed on like any other but are not lines of the call.
  const spoken = body.stream === true;
  // What the model is asked is a tidied copy: replies the caller talked over
  // are taken out, so the model does not start copying its own half sentences.
  if (spoken) body.messages = tidy(body.messages);
  // The calendar check. If the phone has sent the owner's busy times and the
  // caller has said something that could be a time, one quick side question
  // asks the model which time that is. The server then works out whether it
  // is clear and tells the assistant what to say (see calendar.mjs). Any
  // failure here leaves the assistant taking a message as before.
  if (spoken) {
    try {
      const busy = await liveStore(env).busy();
      const now = Date.now();
      if (usable(busy, now)) {
        let asked = null;
        const callerSaid = body.messages.filter((m) => m?.role === "user" && typeof m.content === "string").map((m) => m.content).join(" ");
        if (mentionsTime(callerSaid)) {
          asked = parseAsked(await quickAsk(env, askedTimeQuestion(body.messages, now), 2500), now);
        }
        body.messages = withSchedule(body.messages, busy, now, asked);
      }
    } catch {
      // No note this turn.
    }
  }

  // Ending the call. The voice platform does not hang up by itself: it hands
  // the model an "end_call" button and waits for the model to press it after
  // its goodbye. The free model says goodbye and never presses it, so the
  // assistant kept answering "Goodbye." to every "okay" until the time limit.
  // So the button is pressed here, by rule, not left to the model:
  //   - if the assistant has already said goodbye and the caller speaks again,
  //     answer with the button press alone, without asking the model;
  //   - if the model's new reply ends in a goodbye, add the button press to
  //     the end of it (see pressEndCall, below).
  const canEnd = spoken && (body.tools || []).some((x) => x && x.function && x.function.name === "end_call");
  if (canEnd) {
    const lastReply = [...(body.messages || [])].reverse().find((m) => m.role === "assistant" && typeof m.content === "string");
    const lastOne = (body.messages || [])[(body.messages || []).length - 1];
    if (lastReply && lastOne && lastOne.role === "user" && saysGoodbye(lastReply.content)) {
      ctx.waitUntil(liveStore(env).heard(said).catch(() => null));
      const encoder = new TextEncoder();
      const lines = endCallEvents(`chatcmpl-${crypto.randomUUID()}`, body.model).map((e) => `data: ${JSON.stringify(e)}\n\n`).join("") + "data: [DONE]\n\n";
      return new Response(encoder.encode(lines), { status: 200, headers: { "Content-Type": "text/event-stream", "Cache-Control": "no-store" } });
    }
  }

  // Send the question to the real model first: any wait here is silence on
  // the phone line.
  // For testing the backup on its own: a request can ask to skip the first model.
  const backupOnly = spoken && env.AI && env.BACKUP_MODEL && request.headers.get("x-use-backup") === "1";
  const asked = backupOnly ? Promise.resolve(new Response(null, { status: 429 })) : fetch(`${env.UPSTREAM_BASE_URL.replace(/\/+$/, "")}/chat/completions`, {
    method: "POST",
    headers: { Authorization: `Bearer ${env.UPSTREAM_API_KEY}`, "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });

  // With the question on its way, note the conversation so far, so the
  // caller's newest line shows in the app straight away. This is NOT waited
  // for: it happens while the model is thinking.
  let heard = null;
  if (spoken) {
    heard = liveStore(env).heard(said).catch(() => null);
    ctx.waitUntil(heard);
  }

  // A listening gap. The voice platform asks for a reply the moment it thinks
  // the caller has stopped, and it is often wrong: people say their name,
  // breathe, and carry on. Holding the answer back for a moment costs a short
  // silence, and if the caller does carry on, the platform throws this answer
  // away and asks again with the whole sentence. The model is already working
  // during the wait, so the gap is not added on top of its thinking time.
  // A caller who has only said a word or two ("It's Karan.") has almost
  // certainly not finished, so the gap is tripled for those.
  const lastSaid = said.length && said[said.length - 1].role === "caller" ? said[said.length - 1].message : "";
  const fewWords = lastSaid.split(/\s+/).filter(Boolean).length <= 3;
  const gap = spoken ? Math.min((Number(env.LISTEN_GAP_MS) || 0) * (fewWords ? 3 : 1), 3000) : 0;
  if (gap) await new Promise((r) => setTimeout(r, gap));
  let upstream = await asked;
  // The free tier of the first model allows only so many words a minute, and a
  // single call can use that up. When it says "too many" (429) or fails, ask
  // the same question of the backup model that Cloudflare runs for us.
  if (spoken && env.AI && env.BACKUP_MODEL && (upstream.status === 429 || upstream.status >= 500)) {
    upstream = await askBackup(env, body).catch(() => upstream);
  }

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
  return new Response(canEnd ? toCaller.pipeThrough(pressEndCall()) : toCaller, { status: upstream.status, headers });
}

// Passes the model's answer through as it arrives, and watches the words go
// by. If the finished answer ends in a goodbye and the model did not press
// "end_call" itself, the press is added just before the answer's last piece.
function pressEndCall() {
  const decoder = new TextDecoder();
  const encoder = new TextEncoder();
  let waiting = "";
  let text = "";
  let pressed = false;
  const handle = (event, controller) => {
    const data = event.startsWith("data: ") ? event.slice(6).trim() : null;
    let piece = null;
    if (data && data !== "[DONE]") {
      try { piece = JSON.parse(data); } catch { piece = null; }
    }
    const choice = piece && piece.choices && piece.choices[0];
    if (choice && choice.delta) {
      if (typeof choice.delta.content === "string") text += choice.delta.content;
      if (choice.delta.tool_calls) pressed = true;
    }
    if (choice && choice.finish_reason === "stop" && !pressed && saysGoodbye(text)) {
      pressed = true;
      const [press, done] = endCallEvents(piece.id, piece.model);
      controller.enqueue(encoder.encode(`data: ${JSON.stringify(press)}\n\n`));
      controller.enqueue(encoder.encode(`data: ${JSON.stringify({ ...piece, choices: done.choices })}\n\n`));
      return;
    }
    controller.enqueue(encoder.encode(event + "\n\n"));
  };
  return new TransformStream({
    transform(chunk, controller) {
      waiting += decoder.decode(chunk, { stream: true });
      let cut;
      while ((cut = waiting.indexOf("\n\n")) !== -1) {
        handle(waiting.slice(0, cut), controller);
        waiting = waiting.slice(cut + 2);
      }
    },
    flush(controller) {
      if (waiting.trim()) handle(waiting, controller);
    },
  });
}

// Ask the backup model, and hand its answer back in the same shape the first
// model uses (OpenAI's streaming format), so nothing downstream can tell.
async function askBackup(env, body) {
  const stream = await env.AI.run(env.BACKUP_MODEL, {
    messages: body.messages,
    max_tokens: body.max_tokens || 100,
    temperature: body.temperature ?? 0.2,
    // This model thinks before answering unless told not to. Thinking is
    // silence on the phone line, so it is switched off.
    chat_template_kwargs: { enable_thinking: false },
    stream: true,
  });
  const decoder = new TextDecoder();
  const encoder = new TextEncoder();
  const id = "chatcmpl-backup-" + Date.now();
  const chunk = (delta, finish = null) =>
    encoder.encode(
      "data: " +
        JSON.stringify({ id, object: "chat.completion.chunk", created: Math.floor(Date.now() / 1000), model: env.BACKUP_MODEL, choices: [{ index: 0, delta, finish_reason: finish }] }) +
        "\n\n"
    );
  let tail = "";
  let ended = false;
  const reshape = new TransformStream({
    start(controller) {
      controller.enqueue(chunk({ role: "assistant", content: "" }));
    },
    transform(value, controller) {
      tail += decoder.decode(value, { stream: true });
      let at;
      while ((at = tail.indexOf("\n")) >= 0) {
        const line = tail.slice(0, at).trim();
        tail = tail.slice(at + 1);
        if (!line.startsWith("data:")) continue;
        const data = line.slice(5).trim();
        if (data === "[DONE]") continue;
        try {
          const parsed = JSON.parse(data);
          // Cloudflare's models answer in one of two shapes. Accept both.
          const piece = typeof parsed.response === "string" ? parsed.response : parsed.choices?.[0]?.delta?.content;
          if (typeof piece === "string" && piece) controller.enqueue(chunk({ content: piece }));
        } catch {
          // Not JSON. Ignore it.
        }
      }
    },
    flush(controller) {
      if (ended) return;
      ended = true;
      controller.enqueue(chunk({}, "stop"));
      controller.enqueue(encoder.encode("data: [DONE]\n\n"));
    },
  });
  return new Response(stream.pipeThrough(reshape), { status: 200, headers: { "Content-Type": "text/event-stream" } });
}

export default {
  async fetch(request, env, ctx) {
    try {
      const { pathname } = new URL(request.url);
      if (pathname.startsWith("/llm/")) return await llm(request, env, ctx, pathname);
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
      // The phone hands over the owner's busy stretches (start and end only),
      // or says the calendar check has been switched off.
      if (pathname === "/api/busy" && request.method === "POST") {
        const sent = await request.json().catch(() => null);
        if (!sent || (sent.off !== true && !Array.isArray(sent.blocks))) return json(400, { error: "Expected blocks" });
        if (sent.off === true) await liveStore(env).setBusy(null);
        else await liveStore(env).setBusy({ blocks: clean(sent.blocks).slice(0, 300), updatedAt: Date.now() });
        return json(200, { ok: true });
      }
      if (request.method !== "GET") return json(405, { error: "Not allowed" });

      // The call the AI is on right now. Read every second by the app while it waits.
      if (pathname === "/api/live") return json(200, await liveStore(env).read());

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
