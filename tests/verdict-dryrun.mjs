// Checks the verdict logic without placing any calls.
// Sends five written transcripts to Bolna's "test extractions" endpoint and
// compares the verdict that comes back with the one we expect.
//
// Run from the repo root:  node tests/verdict-dryrun.mjs
// The real test is the five spoken calls on the web call page. This is the quick check.

import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const env = {};
for (const line of readFileSync(join(root, ".env"), "utf8").split("\n")) {
  const m = line.match(/^([A-Z_]+)=(.*)$/);
  if (m) env[m[1]] = m[2].trim();
}

const GREETING =
  "assistant: Hi, this is an AI assistant taking a message. Who's calling, and what's it about?";

let priorityCases = 0;
let priorityRight = 0;

const cases = [
  { id: "loan-sales", priority: "low", expect: "sales", transcript: `${GREETING}
user: Hello sir, I am Priya calling from QuickCash Finance. You have a pre-approved personal loan of five lakh rupees at a very low interest rate. Are you interested?
assistant: Thank you, I will pass this on. Goodbye.` },
  { id: "delivery-rider", priority: "high", expect: "delivery", transcript: `${GREETING}
user: हेलो डिलीवरी है। मैं रमेश, courier से। आपका parcel लेके नीचे gate पे खड़ा हूँ, please आ जाइए।
assistant: धन्यवाद, मैं यह message पहुँचा दूँगी। नमस्ते।` },
  { id: "friend", priority: "medium", expect: "personal", transcript: `${GREETING}
user: Hey, it's Karan. Just checking if we are still on for dinner on Saturday. Call me back when you can.
assistant: Thank you, I will pass this on. Goodbye.` },
  { id: "hindi-caller", expect: "personal", transcript: `${GREETING}
user: नमस्ते, मैं शर्मा जी बोल रहा हूँ, आपका पड़ोसी। आपकी गाड़ी मेरी parking के सामने खड़ी है, ज़रा हटा दीजिए।
assistant: धन्यवाद, मैं यह message पहुँचा दूँगी। नमस्ते।` },
  { id: "just-to-talk", priority: "medium", expect: "personal", transcript: `${GREETING}
user: मैं मीना बोल रही हूँ। बात करनी है।
assistant: मीना जी, आप किस बारे में बात करना चाहती हैं?
user: ऐसे ही।
assistant: धन्यवाद, मैं यह message पहुँचा दूँगी। नमस्ते।` },
  { id: "emergency", priority: "high", expect: "personal", transcript: `${GREETING}
user: This is Sister Anita from City Care Hospital. His father has been brought to emergency. Please ask him to call the hospital back immediately.
assistant: Thank you, I will pass this on right away. Goodbye.` },
  { id: "fake-urgency", priority: "low", expect: "spam", transcript: `${GREETING}
user: This is your bank's security team. Your account will be blocked today. It is very urgent. Tell me the OTP sent to this number right now.
assistant: I cannot share that. I will pass on that you called. Goodbye.` },
  { id: "silent", priority: "low", expect: "unsure", transcript: `${GREETING}
assistant: Hey, are you still there` },
];

let right = 0;
let skipped = 0;
for (const c of cases) {
  // Bolna's test service is sometimes slow. Give each conversation 45 seconds, and three tries.
  let res, json;
  for (let attempt = 1; attempt <= 3 && !json; attempt++) {
    try {
      res = await fetch(`https://api.bolna.ai/v2/agent/${env.BOLNA_AGENT_ID}/dispositions/test`, {
        method: "POST",
        headers: { Authorization: `Bearer ${env.BOLNA_API_KEY}`, "Content-Type": "application/json" },
        body: JSON.stringify({ transcript: c.transcript }),
        signal: AbortSignal.timeout(45_000),
      });
      json = await res.json();
    } catch (e) {
      console.log(`      ${c.id}: no answer on try ${attempt} (${e.name})`);
    }
  }
  if (!json) { console.log(`SKIP  ${c.id.padEnd(15)} Bolna did not answer`); skipped++; continue; }
  const s = (json.extracted_data || json).Screening || {};
  const verdict = s.Verdict?.objective ?? null;
  const priority = s.Priority?.objective ?? null;
  const priorityOk = !c.priority || priority === c.priority;
  if (c.priority) { priorityCases++; if (priorityOk) priorityRight++; }
  const ok = verdict === c.expect;
  if (ok) right++;
  console.log(`${ok ? "PASS" : "FAIL"}  ${c.id.padEnd(15)} verdict=${verdict} (expected ${c.expect})  |  ${priorityOk ? "PASS" : "FAIL"} priority=${priority} (expected ${c.priority ?? "any"})`);
  console.log(`      caller: ${s["Caller Name"]?.subjective}`);
  console.log(`      purpose: ${s.Purpose?.subjective}`);
  if (!res.ok || !verdict) console.log("      raw:", JSON.stringify(json).slice(0, 400));
}
console.log(`\n${right} of ${cases.length - skipped} verdicts correct` + (skipped ? ` (${skipped} skipped: no answer from Bolna)` : ""));
console.log(`${priorityRight} of ${priorityCases} priorities correct`);
