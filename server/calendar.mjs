// The calendar check: lets the assistant tell a caller whether a time they
// ask for is likely to work, without telling them anything else.
//
// What the server holds is a list of busy stretches, each just a start and an
// end. The phone sends them; it never sends what the events are called, where
// they are or who is in them. This file turns that list into a short private
// note for the assistant, and afterwards reads the time a caller asked for out
// of the finished conversation.
//
// All times are worked out in India time (five and a half hours ahead of UTC,
// no daylight saving).

const IST = 5.5 * 3600 * 1000;
const DAY = 24 * 3600 * 1000;
const DAYS = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"];
const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];

// Busy times older than this are not trusted: better to say nothing than to
// answer from a calendar that may have changed.
export const STALE_AFTER_MS = 36 * 3600 * 1000;
// Only hours when someone might reasonably ask to meet or call.
const DAY_STARTS = 7;
const DAY_ENDS = 23;
const DAYS_AHEAD = 7;

const india = (ms) => new Date(ms + IST);

export function clock(ms) {
  const d = india(ms);
  const h = d.getUTCHours();
  const m = d.getUTCMinutes();
  return `${h % 12 || 12}${m ? ":" + String(m).padStart(2, "0") : ""} ${h < 12 ? "am" : "pm"}`;
}

export function dayName(ms) {
  const d = india(ms);
  return `${DAYS[d.getUTCDay()]} ${d.getUTCDate()} ${MONTHS[d.getUTCMonth()]}`;
}

// Keep only well-formed stretches, sorted, with overlapping ones joined up.
export function clean(blocks) {
  const good = (Array.isArray(blocks) ? blocks : [])
    .filter((b) => Array.isArray(b) && Number.isFinite(b[0]) && Number.isFinite(b[1]) && b[1] > b[0])
    .map((b) => [Math.floor(b[0]), Math.floor(b[1])])
    .sort((a, b) => a[0] - b[0]);
  const out = [];
  for (const b of good) {
    const last = out[out.length - 1];
    if (last && b[0] <= last[1]) last[1] = Math.max(last[1], b[1]);
    else out.push([...b]);
  }
  return out;
}

// True if nothing in the list overlaps the stretch from start to end.
export function isFree(blocks, start, end) {
  return !clean(blocks).some((b) => b[0] < end && b[1] > start);
}

// What the assistant is always told when the calendar check is on.
const RULES = `- Never confirm, book or promise anything. The owner confirms later, himself.
- Never say why a time does or does not work. Never say he is busy, in a meeting, away or anywhere. Never mention a calendar or a schedule.
- Never say when he is free or busy. If asked when he is free, say you can't share that, and ask what time suits them.
- If the caller does not ask for a time, never bring any of this up.`;

// A quick test for whether anything said so far could be about a time, so the
// extra question to the model is only asked when it might matter.
const TIME_WORDS =
  /\d|o'?clock|\b(today|tonight|tomorrow|morning|afternoon|evening|night|noon|weekend|monday|tuesday|wednesday|thursday|friday|saturday|sunday|aaj|kal|parso|subah|dopahar|shaam|sham|raat|baje|somvar|mangalvar|budhvar|guruvar|shukravar|shanivar|ravivar)\b|आज|कल|परसों|सुबह|दोपहर|शाम|रात|बजे/i;
export const mentionsTime = (text) => TIME_WORDS.test(String(text || ""));

// The question put to the model in the middle of a call: which time, if any,
// is the caller asking for right now? The model only reads the time out of the
// conversation. Whether it works is decided by arithmetic, below, because a
// small model gets "does 8 pm fall inside 7:30 to 9:30" wrong too often.
export function askedTimeQuestion(messages, now) {
  const said = (messages || [])
    .filter((m) => (m?.role === "user" || m?.role === "assistant") && typeof m.content === "string" && m.content.trim())
    .map((m) => `${m.role === "user" ? "Caller" : "Assistant"}: ${m.content}`)
    .join("\n");
  return [
    {
      role: "system",
      content:
        `You read a phone conversation that is still going on. Right now it is ${dayName(now)} ${india(now).getUTCFullYear()}, ${clock(now)}, India time. ` +
        `Report the particular day and time the caller is currently asking for to meet, visit, call back or do something with the owner. ` +
        `If the assistant offered another time and the caller agreed, report the agreed time. A meal with no time given counts as: lunch 13:00, dinner 20:00. ` +
        `Also report whether the caller is selling something or is from a bank, loan, card, insurance or prize scheme. ` +
        `Answer with one line of JSON and nothing else: {"when":"YYYY-MM-DDTHH:MM","sales":false} using the 24-hour clock in India time, ` +
        `or {"when":null,"sales":false} if the caller has not asked for a particular day and time.`,
    },
    { role: "user", content: said },
  ];
}

// Reads that answer. Returns { at } for a usable time, { sales: true } for a
// seller, or null.
export function parseAsked(text, now) {
  const m = String(text || "").replace(/<think>[\s\S]*?<\/think>/g, "").match(/\{[^{}]*\}/);
  if (!m) return null;
  let answer;
  try {
    answer = JSON.parse(m[0]);
  } catch {
    return null;
  }
  if (answer.sales === true) return { sales: true };
  if (typeof answer.when !== "string" || !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/.test(answer.when)) return null;
  const at = Date.parse(`${answer.when}:00+05:30`);
  if (!Number.isFinite(at) || at < now - 10 * 60 * 1000 || at > now + 62 * DAY) return null;
  return { at };
}

const HALF_HOUR = 30 * 60 * 1000;
const ASKED_FOR = 2 * HALF_HOUR; // how long we assume the caller wants: an hour
const ROOM_NEEDED = 3 * HALF_HOUR; // an offered time must be clear for an hour and a half

// The nearest time to offer instead: first later the same day, in half-hour
// steps up to three hours on, then earlier. Only between 7 am and 10 pm, never
// in the past. Null if nothing near is clear.
export function alternative(blocks, at, now) {
  const hourOf = (ms) => india(ms).getUTCHours() + india(ms).getUTCMinutes() / 60;
  const ok = (start) => start > now + HALF_HOUR && hourOf(start) >= DAY_STARTS && hourOf(start) <= 22 && isFree(blocks, start, start + ROOM_NEEDED);
  const base = Math.ceil(at / HALF_HOUR) * HALF_HOUR;
  for (let step = 1; step <= 6; step++) if (ok(base + step * HALF_HOUR)) return base + step * HALF_HOUR;
  for (let step = 1; step <= 6; step++) if (ok(base - step * HALF_HOUR)) return base - step * HALF_HOUR;
  return null;
}

// The private note added to the assistant's instructions for this turn.
// `asked` is what parseAsked returned. The busy list itself is never shown to
// the model: it is told only the verdict on the one time the caller named.
export function scheduleNote(blocks, now, asked) {
  let verdict;
  if (!asked || asked.sales) {
    verdict = `If the caller asks for a particular time, say you will pass it on and that he will confirm. Do not say whether the time works.`;
  } else if (asked.at > now + DAYS_AHEAD * DAY) {
    verdict = `The caller is asking for ${dayName(asked.at)} at ${clock(asked.at)}. Say you will pass it on and that he will confirm. Do not say whether the time works.`;
  } else if (isFree(blocks, asked.at, asked.at + ASKED_FOR)) {
    verdict = `The caller is asking for ${dayName(asked.at)} at ${clock(asked.at)}. That time SHOULD WORK. Say so in a few words, and that you will pass it on and he will confirm. For example: "That should work. I'll let him know and he'll confirm."`;
  } else {
    const other = alternative(blocks, asked.at, now);
    verdict = other
      ? `The caller is asking for ${dayName(asked.at)} at ${clock(asked.at)}. That time MAY NOT WORK. Say only that, and offer ${clock(other)} the same day instead, as a question. For example: "That time may not work. Would ${clock(other)} suit you instead?" Offer no other time.`
      : `The caller is asking for ${dayName(asked.at)} at ${clock(asked.at)}. That time MAY NOT WORK. Say only that, and ask what other day would suit them. Offer no time yourself.`;
  }
  return `## When a caller asks for a time (private, never read out)\n${verdict}\n${RULES}`;
}

// True if the phone has sent busy times recently enough to trust.
export const usable = (busy, now) =>
  !!busy && Array.isArray(busy.blocks) && Number.isFinite(busy.updatedAt) && now - busy.updatedAt <= STALE_AFTER_MS;

// Adds the note to the instructions at the top of a conversation. If there are
// no busy times on record, or they are old, the conversation is left as it is
// and the assistant behaves exactly as it did before this feature.
export function withSchedule(messages, busy, now, asked) {
  if (!usable(busy, now)) return messages;
  const at = (messages || []).findIndex((m) => m?.role === "system" && typeof m.content === "string");
  if (at < 0) return messages;
  const out = [...messages];
  out[at] = { ...out[at], content: `${out[at].content}\n\n${scheduleNote(busy.blocks, now, asked)}` };
  return out;
}

// ---- After the call: did the caller ask for a time? ------------------------------

// The question put to the language model about a finished conversation.
export function meetingQuestion(call) {
  const at = Date.parse(call.createdAt) || Date.now();
  const said = (call.conversation || []).map((t) => `${t.role === "caller" ? "Caller" : "Assistant"}: ${t.message}`).join("\n");
  return [
    {
      role: "system",
      content:
        `You read a short phone conversation and report whether the caller asked to meet, visit, call back or do something with the owner at a particular day and time. ` +
        `The call took place on ${dayName(at)} ${india(at).getUTCFullYear()} at ${clock(at)}, India time. ` +
        `If the assistant offered another time and the caller agreed to it, report the agreed time. ` +
        `Answer with one line of JSON and nothing else: {"when":"YYYY-MM-DDTHH:MM","what":"two or three words, e.g. dinner"} using the 24-hour clock in India time, ` +
        `or {"when":null} if no particular day and time was asked for.`,
    },
    { role: "user", content: said },
  ];
}

// Reads the model's answer. Returns { at, what } or null. Anything that is not
// a clear, sensible time (in the past, or more than two months out) is null.
export function parseMeeting(text, callAt) {
  const m = String(text || "").replace(/<think>[\s\S]*?<\/think>/g, "").match(/\{[^{}]*\}/);
  if (!m) return null;
  let answer;
  try {
    answer = JSON.parse(m[0]);
  } catch {
    return null;
  }
  if (typeof answer.when !== "string" || !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/.test(answer.when)) return null;
  const at = Date.parse(`${answer.when}:00+05:30`);
  if (!Number.isFinite(at) || at < callAt - 3600 * 1000 || at > callAt + 62 * DAY) return null;
  const what = typeof answer.what === "string" ? answer.what.trim().slice(0, 40) : "";
  return { at, what: what || null };
}
