// The live transcript: the plain logic, with nothing Cloudflare-specific in it.
//
// How the live transcript is possible at all:
// the voice platform (Bolna) lets an agent use a "custom language model", which
// is any web address that speaks the same protocol as OpenAI. We give it OUR
// server's address. So every time the caller finishes a sentence, Bolna sends
// our server the whole conversation so far and asks "what should the AI say
// next?". Our server passes the question on to the real language model, hands
// the answer straight back, and keeps a copy of the lines as they go past.
//
// This file answers three questions:
//   1. Which lines of a request are the conversation?           (linesFrom)
//   2. Is this request the same phone call as before, or a new one?  (hear)
//   3. What did the AI just say, given the raw stream of its answer? (replyCollector)

// A call counts as "live" if something was said this recently. A caller can
// talk for a while before the AI is asked for its next line, so this is generous.
export const ACTIVE_FOR_MS = 45_000;
// After this much silence, the next request must be a different phone call.
export const NEW_CALL_AFTER_MS = 3 * 60_000;

export const NOTHING_LIVE = { active: false, lines: [] };

// A message's text. Usually a plain string; some senders split it into parts.
function textOf(content) {
  if (typeof content === "string") return content.trim();
  if (Array.isArray(content)) {
    return content.map((part) => (typeof part === "string" ? part : part?.text || "")).join("").trim();
  }
  return "";
}

// A reply the caller talked over arrives here as a half sentence ("Thank").
// Left in, the model starts copying the habit and answers in half sentences
// itself. So before asking the model, take those out and join the caller's
// pieces on either side into one line. The opening line always stays.
const ENDS_A_SENTENCE = /[.?!।॥…"')\]]\s*$/;
export function tidy(messages) {
  const out = [];
  let seenAssistant = false;
  for (const m of Array.isArray(messages) ? messages : []) {
    if (m?.role === "assistant" && typeof m.content === "string") {
      const first = !seenAssistant;
      seenAssistant = true;
      if (!first && !ENDS_A_SENTENCE.test(m.content)) continue;
    }
    const last = out[out.length - 1];
    if (m?.role === "user" && last?.role === "user" && typeof m.content === "string" && typeof last.content === "string") {
      out[out.length - 1] = { ...last, content: `${last.content} ${m.content}` };
    } else {
      out.push(m);
    }
  }
  return out;
}

// Pick the spoken lines out of a request. The system prompt (our instructions
// to the AI) and anything empty are left out: only what was said on the call.
export function linesFrom(messages) {
  const lines = [];
  for (const m of Array.isArray(messages) ? messages : []) {
    const role = m?.role === "assistant" ? "agent" : m?.role === "user" ? "caller" : null;
    const message = textOf(m?.content);
    if (role && message) lines.push({ role, message });
  }
  return lines;
}

// Is `incoming` the stored call carried on? It is when it is at least as long
// and everything the caller said before is still there, in the same places.
// The AI's own earlier lines are allowed to differ: when a caller talks over
// the AI, Bolna shortens that line to the part that was actually spoken.
function continues(stored, incoming) {
  if (incoming.length < stored.length) return false;
  return stored.every((line, i) => {
    const now = incoming[i];
    return now.role === line.role && (line.role === "agent" || now.message === line.message);
  });
}

// A request has arrived. Returns the record to store.
// Every request carries the whole conversation so far, so the stored lines are
// simply replaced. The only real decision is whether the clock starts again.
export function hear(stored, lines, now) {
  const sameCall =
    stored && now - stored.updatedAt < NEW_CALL_AFTER_MS && continues(stored.lines, lines);
  return { startedAt: sameCall ? stored.startedAt : now, updatedAt: now, lines };
}

// The AI's answer to a request has finished. `expected` is how many lines the
// conversation had when that request came in. If the count has moved on, a
// newer request has already replaced the conversation (the caller cut the AI
// off, or a new call began), and this late answer must not be added on the end.
export function reply(stored, expected, text, now) {
  if (!stored || !text || stored.lines.length !== expected) return stored;
  return { ...stored, updatedAt: now, lines: [...stored.lines, { role: "agent", message: text }] };
}

// What the app is given.
export function view(stored, now) {
  if (!stored) return NOTHING_LIVE;
  return { ...stored, active: now - stored.updatedAt < ACTIVE_FOR_MS };
}

// Reads the AI's answer as it streams past and pieces the text together.
// The stream is a series of lines like:   data: {"choices":[{"delta":{"content":"Hel"}}]}
// ending with:                            data: [DONE]
// A network chunk can end in the middle of a line, or in the middle of a Hindi
// letter, so the unfinished tail is kept until the rest arrives.
export function replyCollector() {
  const decoder = new TextDecoder();
  let tail = "";
  let text = "";
  let done = false;
  const takeLine = (line) => {
    if (!line.startsWith("data:")) return;
    const data = line.slice(5).trim();
    if (data === "[DONE]") { done = true; return; }
    try {
      const piece = JSON.parse(data).choices?.[0]?.delta?.content;
      if (typeof piece === "string") text += piece;
    } catch {
      // Not JSON: a keep-alive or something we do not know. Ignore it.
    }
  };
  return {
    push(bytes) {
      tail += decoder.decode(bytes, { stream: true });
      const parts = tail.split("\n");
      tail = parts.pop();
      for (const line of parts) takeLine(line.trim());
    },
    // Call when the stream has ended. Returns the full reply.
    finish() {
      if (tail.trim()) takeLine(tail.trim());
      tail = "";
      return text.trim();
    },
    get sawDone() { return done; },
  };
}

// ---- Ending the call ------------------------------------------------------------

// Does this reply end with a goodbye? English or Hindi, with or without a
// full stop. Only the end counts: "Goodbye" in the middle of a sentence does not.
export function saysGoodbye(text) {
  return /(good\s?bye|bye|नमस्ते|अलविदा)\s*[.!।]*\s*$/i.test(String(text || "").trim());
}

// The two pieces that press the voice platform's "end_call" button, in the
// streaming format the platform expects from a language model: the press
// itself, then the piece that says the answer is finished.
export function endCallEvents(id, model) {
  const base = { id, object: "chat.completion.chunk", created: Math.floor(Date.now() / 1000), model };
  const press = {
    index: 0, id: "call_end", type: "function",
    function: { name: "end_call", arguments: JSON.stringify({ reason: "conversation_complete" }) },
  };
  return [
    { ...base, choices: [{ index: 0, delta: { role: "assistant", tool_calls: [press] }, finish_reason: null }] },
    { ...base, choices: [{ index: 0, delta: {}, finish_reason: "tool_calls" }] },
  ];
}
