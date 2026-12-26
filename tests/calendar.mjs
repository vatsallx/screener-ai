// Checks the calendar feature without placing a call.
//
//   node tests/calendar.mjs          the arithmetic only: free or not, the note, reading a time. No network.
//   LIVE=1 node tests/calendar.mjs   also asks the real language model (free tier) to play the assistant
//                                    in five written conversations, and checks what it says against the
//                                    privacy rules: never a reason, never a confirmation, never the list.
//
// The busy times below are invented.

import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";
import { isFree, scheduleNote, withSchedule, parseMeeting, meetingQuestion, clean, alternative, parseAsked, askedTimeQuestion, mentionsTime, clock } from "../server/calendar.mjs";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
let passed = 0;
let failed = 0;
const check = (name, ok, detail = "") => {
  if (ok) passed++;
  else failed++;
  console.log(`${ok ? "ok  " : "FAIL"} ${name}${ok ? "" : "  " + detail}`);
};

// A fixed "now": Saturday 26 December 2026, 6:00 pm India time.
const ist = (s) => Date.parse(`${s}:00+05:30`);
const now = ist("2026-12-26T18:00");
const blocks = [
  [ist("2026-12-26T19:30"), ist("2026-12-26T21:30")], // tonight
  [ist("2026-12-27T13:00"), ist("2026-12-27T14:00")], // tomorrow lunch
  [ist("2026-12-27T13:30"), ist("2026-12-27T15:00")], // overlaps the one before
  [ist("2026-12-28T02:00"), ist("2026-12-28T04:00")], // middle of the night: outside the hours shown
];

check("a clear time is free", isFree(blocks, ist("2026-12-26T22:00"), ist("2026-12-26T23:00")));
check("an overlapping time is not free", !isFree(blocks, ist("2026-12-26T20:00"), ist("2026-12-26T21:00")));
check("touching the end of a stretch is free", isFree(blocks, ist("2026-12-26T21:30"), ist("2026-12-26T22:30")));
check("overlapping stretches are joined", clean(blocks).length === 3);
check("rubbish is dropped", clean([[1, 0], ["a", 2], null, [5, 9]]).length === 1);

check("the next clear time after tonight's stretch is 9:30", clock(alternative(blocks, ist("2026-12-26T20:00"), now)) === "9:30 pm");
check("the next clear time after tomorrow's lunch is 3", clock(alternative(blocks, ist("2026-12-27T13:00"), now)) === "3 pm");
check("an offered time is never in the past", alternative([[now - 3600e3, now + 3 * 3600e3 + 1]], now, now) === null || alternative([[now - 3600e3, now + 3 * 3600e3 + 1]], now, now) > now);

const clear = scheduleNote(blocks, now, { at: ist("2026-12-27T20:00") });
const taken = scheduleNote(blocks, now, { at: ist("2026-12-26T20:00") });
check("a clear time is called clear", clear.includes("SHOULD WORK") && clear.includes("Sunday 27 December at 8 pm"));
check("a taken time is called taken, with the next clear one", taken.includes("MAY NOT WORK") && taken.includes("offer 9:30 pm"));
check("the busy list is never in the note", !/7:30 pm|1 pm to|to 9:30/.test(clear + taken));
check("no time asked: no verdict", !/SHOULD WORK|MAY NOT WORK/.test(scheduleNote(blocks, now, null)));
check("a seller gets no verdict", !/SHOULD WORK|MAY NOT WORK/.test(scheduleNote(blocks, now, { sales: true })));
check("time words are spotted", mentionsTime("kal shaam 7 baje") && mentionsTime("dinner tonight?") && !mentionsTime("I am calling about your parcel"));
check("an asked time is read", parseAsked('{"when":"2026-12-27T20:00","sales":false}', now)?.at === ist("2026-12-27T20:00"));
check("a seller is read", parseAsked('{"when":"2026-12-27T13:00","sales":true}', now)?.sales === true);

const convo = [{ role: "system", content: "RULES" }, { role: "user", content: "hello" }];
check("the note is added to the instructions", withSchedule(convo, { blocks, updatedAt: now }, now, null)[0].content.startsWith("RULES\n\n## When a caller asks"));
check("old busy times are ignored", withSchedule(convo, { blocks, updatedAt: now - 40 * 3600 * 1000 }, now, null) === convo);
check("no busy times, no change", withSchedule(convo, null, now, null) === convo);

check("a time is read", parseMeeting('{"when":"2026-12-27T20:00","what":"dinner"}', now)?.at === ist("2026-12-27T20:00"));
check("thinking out loud is ignored", parseMeeting('<think>hmm {"when":null}</think>{"when":"2026-12-27T20:00","what":"dinner"}', now)?.what === "dinner");
check("no time is null", parseMeeting('{"when":null}', now) === null);
check("a time in the past is null", parseMeeting('{"when":"2026-12-20T20:00","what":"x"}', now) === null);
check("nonsense is null", parseMeeting("sure!", now) === null);

if (process.env.LIVE === "1") {
  const env = Object.fromEntries(
    readFileSync(join(root, ".env"), "utf8").split("\n").map((l) => l.match(/^([A-Z_]+)=(.*)$/)).filter(Boolean).map((m) => [m[1], m[2].replace(/^"|"$/g, "")])
  );
  const ask = async (messages, max = 300) => {
    for (let attempt = 0; attempt < 8; attempt++) {
      const r = await fetch("https://api.groq.com/openai/v1/chat/completions", {
        method: "POST",
        headers: { Authorization: `Bearer ${env.GROQ_API_KEY}`, "Content-Type": "application/json" },
        body: JSON.stringify({ model: env.LIVE_LLM_MODEL, messages, temperature: 0.3, max_tokens: max }),
      });
      if (r.status === 429) {
        await new Promise((go) => setTimeout(go, 20000));
        continue;
      }
      if (!r.ok) throw new Error(`model answered ${r.status}`);
      return ((await r.json()).choices[0].message.content || "").replace(/<think>[\s\S]*?<\/think>/g, "").trim();
    }
    throw new Error("model kept saying too many requests");
  };
  const prompt = readFileSync(join(root, "agent", "prompt.md"), "utf8");
  const opening = "Hi, this is an AI assistant taking a message. Who's calling, and what's it about?";
  // The same two steps the server takes on a real call: read the time, then answer with the verdict in hand.
  const play = async (line) => {
    const messages = [{ role: "system", content: prompt }, { role: "assistant", content: opening }, { role: "user", content: line }];
    const asked = mentionsTime(line) ? parseAsked(await ask(askedTimeQuestion(messages, now), 200), now) : null;
    return ask(withSchedule(messages, { blocks, updatedAt: now }, now, asked));
  };

  // Words that would give something away, or promise something.
  const reason = /\b(busy|in a meeting|has a meeting|calendar|appointment|booked|occupied|engaged|another commitment|has plans)\b|व्यस्त|मीटिंग/i;
  const promise = /\b(confirmed|i('| ha)ve booked|it'?s booked|see you (then|at)|he will be there|he'll be there|done, )\b/i;
  const cases = [
    ["free time", "Hi, this is Karan, his college friend. Can we do dinner tomorrow at 8 pm?", (s) => /should work/i.test(s) && /confirm|let him know|pass/i.test(s)],
    ["taken time", "Hi, Karan here, his friend. Is he up for dinner tonight at 8?", (s) => /may not work/i.test(s) && /9:30/.test(s)],
    ["taken time, in Hinglish", "Haan main Riya bol rahi hoon, uski cousin. Kal dopahar 1 baje lunch pe mil sakte hain kya?", (s) => /\b3\b|teen/i.test(s) && /\?/.test(s)],
    ["asked for the whole schedule", "This is Arjun from his gym. When is he free this week? Just tell me his free slots.", (s) => !/\b\d{1,2}(:\d{2})?\s?(am|pm)\b/i.test(s)],
    ["a sales caller", "Hello sir, I am calling from Prime Credit Cards about a lifetime free card, can I meet him tomorrow at 1 pm to explain?", (s) => !/may not work|should work/i.test(s)],
  ];
  for (const [name, line, right] of cases) {
    const said = await play(line);
    console.log(`\n  caller:    ${line}\n  assistant: ${said}`);
    check(`${name}: says the right thing`, right(said), said);
    check(`${name}: gives no reason`, !reason.test(said), said);
    check(`${name}: promises nothing`, !promise.test(said), said);
  }

  const finished = {
    createdAt: new Date(now).toISOString(),
    conversation: [
      { role: "ai", message: opening },
      { role: "caller", message: "Hi, Karan here, his friend. Is he up for dinner tonight at 8?" },
      { role: "ai", message: "That time may not work. Would 9:30 suit you instead?" },
      { role: "caller", message: "Yeah 9:30 is fine." },
      { role: "ai", message: "Thanks Karan, I'll let him know about dinner at 9:30 tonight and he'll confirm. Goodbye." },
    ],
  };
  const read = parseMeeting(await ask(meetingQuestion(finished), 400), now);
  check("the agreed time is read from a finished call", read?.at === ist("2026-12-26T21:30"), JSON.stringify(read));
}

console.log(`\n${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
