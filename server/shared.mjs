// Logic shared by the laptop server (server.mjs) and the hosted one (worker.mjs):
// turning Bolna's record of a call into the shape the app uses, and copying
// new calls from Bolna into our own store.

const FINISHED = ["completed", "call-disconnected", "failed", "error", "stopped", "busy", "no-answer", "canceled", "balance-low"];

// "assistant: hello\nuser: hi" -> [{ role: "agent", message: "hello" }, ...]
function toTurns(transcript) {
  const turns = [];
  for (const line of (transcript || "").split("\n")) {
    const m = line.match(/^(assistant|user):\s*(.*)$/);
    if (m) turns.push({ role: m[1] === "user" ? "caller" : "agent", message: m[2].trim() });
    else if (line.trim() && turns.length) turns[turns.length - 1].message += " " + line.trim();
  }
  return turns.filter((t) => t.message);
}

// Turn Bolna's record of a call into the shape the app uses.
export function toCall(x) {
  const screening = (x.extracted_data || {}).Screening || {};
  const pick = (name, key) => (screening[name] || {})[key] ?? null;
  const tel = x.telephony_data || {};
  const finished = FINISHED.includes(x.status);
  const viaPhone = tel.call_type === "inbound";
  return {
    id: x.id,
    createdAt: x.created_at ?? null,
    // Bumped when the shape of a saved call changes, so older copies are fetched again.
    v: 3,
    source: viaPhone ? "phone" : "web",
    // On a forwarded phone call this is the person who rang. Web test calls have none.
    callerNumber: viaPhone ? tel.from_number ?? null : null,
    // True when Bolna kept an audio recording. The address itself stays on the
    // server (recordingSource), because fetching it needs the Bolna key.
    hasRecording: Boolean(tel.recording_url),
    recordingSource: tel.recording_url ?? null,
    callerName: pick("Caller Name", "subjective"),
    purpose: pick("Purpose", "subjective"),
    // What the person should do about the call, in a few words.
    nextStep: pick("Next Step", "subjective"),
    verdict: pick("Verdict", "objective") || (finished ? "unsure" : null),
    // How soon the user needs to know: high, medium or low.
    priority: pick("Priority", "objective"),
    verdictConfidence: pick("Verdict", "confidence_label"),
    summary: pick("Summary", "subjective") || (/^Summary not generated/.test(x.summary || "") ? null : x.summary ?? null),
    conversation: toTurns(x.transcript),
    durationSeconds: x.conversation_duration ?? null,
    costCents: x.total_cost ?? null,
    endedBecause: x.termination_reason ?? null,
    status: x.status,
    finished,
    // Bolna writes the verdict a few seconds after the call ends.
    ready: finished && (Object.keys(screening).length > 0 || !x.transcript),
  };
}

// A function that talks to Bolna with the given key.
export function bolnaClient(apiKey) {
  return async (method, path, body) => {
    const res = await fetch(`https://api.bolna.ai${path}`, {
      method,
      headers: { Authorization: `Bearer ${apiKey}`, "Content-Type": "application/json" },
      body: body ? JSON.stringify(body) : undefined,
    });
    return { status: res.status, json: await res.json().catch(() => ({})) };
  };
}

// Copy any new or unfinished calls from Bolna into the store (a plain object
// keyed by call id). Returns true if anything changed.
export async function syncStore(bolna, agentId, store, limit = 40) {
  const to = new Date(Date.now() + 60_000).toISOString();
  const from = new Date(Date.now() - 6.9 * 24 * 3600 * 1000).toISOString();
  const list = await bolna(
    "GET",
    `/v2/agent/${agentId}/executions?page_size=50&from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`
  );
  if (list.status !== 200) throw new Error(`Bolna list failed: ${list.status}`);
  let changed = false;
  let fetched = 0;
  for (const row of list.json.data || []) {
    // Skip calls we already have in full. Calls saved before recordings were
    // added are fetched once more to pick up their recording.
    const have = store[row.id];
    if (have && have.ready && have.v === 3) continue;
    if (fetched++ >= limit) break;
    const full = await bolna("GET", `/executions/${row.id}`);
    if (full.status !== 200) continue;
    store[row.id] = toCall(full.json);
    changed = true;
  }
  return changed;
}

// Newest first, leaving out calls that never connected.
// What the app is allowed to see of a call: everything except where the recording lives.
export function forApp({ recordingSource, ...call }) {
  return call;
}

// Newest first, leaving out calls that never connected and any call that has
// been hidden (our own scripted test calls are hidden as they are made).
export function listCalls(store, hidden = []) {
  return Object.values(store)
    .filter((c) => (c.durationSeconds || 0) > 0 && !hidden.includes(c.id))
    .sort((a, b) => String(b.createdAt).localeCompare(String(a.createdAt)));
}
