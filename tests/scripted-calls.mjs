// Places real phone calls to the assistant from a scripted caller, and scores
// the verdict and priority each one gets.
//
// The caller is a second Bolna agent that plays a part: it phones the virtual
// number, waits to be asked who it is, and says its lines out loud. So the
// assistant hears real speech over a real phone line, in English, Hindi and a
// mix, but no person has to make twenty calls.
//
// This is honest about what it is: the callers are scripted and synthetic.
// Calls from real people are counted separately in NUMBERS.md.
//
// Each call costs money on both sides (the caller and the assistant).
//
//   node tests/scripted-calls.mjs          all the calls
//   node tests/scripted-calls.mjs 3        only the first 3
//   node tests/scripted-calls.mjs 5-8      calls 5 to 8

import { readFileSync, writeFileSync, mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const envPath = join(root, ".env");
const env = {};
for (const line of readFileSync(envPath, "utf8").split("\n")) {
  const m = line.match(/^([A-Z_]+)=(.*)$/);
  if (m) env[m[1]] = m[2].trim();
}
for (const key of ["BOLNA_API_KEY", "BOLNA_AGENT_ID", "BOLNA_PHONE_NUMBER"]) {
  if (!env[key]) throw new Error(`${key} is missing from .env`);
}

async function bolna(method, path, body) {
  const res = await fetch(`https://api.bolna.ai${path}`, {
    method,
    headers: { Authorization: `Bearer ${env.BOLNA_API_KEY}`, "Content-Type": "application/json" },
    body: body ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(45_000),
  });
  const text = await res.text();
  let json;
  try { json = JSON.parse(text); } catch { json = text; }
  if (!res.ok) throw new Error(`${method} ${path} -> ${res.status}: ${text.slice(0, 400)}`);
  return json;
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// ---- The scripted caller ------------------------------------------------------

const CALLER_PROMPT = `You are an actor playing a phone caller in a rehearsal. You have phoned someone, and an answering assistant has picked up instead.

Your part: {{script}}

Rules:
- Speak only as this caller. Never say you are an AI, an actor or a test.
- Wait for the assistant to ask who is calling. Then say your lines naturally, in the language your part is written in.
- If the assistant asks one more question, answer it in one short sentence, in character.
- When the assistant says it will pass the message on, or says goodbye, say a two or three word goodbye and stop.
- Never ask the assistant questions of your own unless your part says to.
- Keep everything short, like a real person leaving a message.`;

const callerBody = {
  agent_config: {
    agent_name: "Scripted Caller (test)",
    agent_welcome_message: "Hello?",
    agent_type: "other",
    tasks: [
      {
        task_type: "conversation",
        toolchain: { execution: "sequential", pipelines: [["transcriber", "llm", "synthesizer"]] },
        tools_config: {
          llm_agent: {
            agent_type: "simple_llm_agent",
            agent_flow_type: "streaming",
            llm_config: { provider: "openai", model: "gpt-5.4-mini", max_tokens: 120, temperature: 1, reasoning_effort: "none", verbosity: "low" },
          },
          transcriber: { provider: "sarvam", model: "saaras:v4", language: "hi", stream: true, endpointing: 700, hinglish_mode: true },
          synthesizer: {
            provider: "elevenlabs",
            provider_config: { voice: "Anika - Clear, Warm and Professional", voice_id: "jUjRbhZWoMK4aDciW36V", model: "eleven_v4_turbo" },
            stream: true,
            buffer_size: 250,
            audio_format: "wav",
          },
          input: { provider: "vobiz", format: "wav" },
          output: { provider: "vobiz", format: "wav" },
        },
        task_config: {
          call_terminate: 70,
          hangup_after_silence: 15,
          // CALLER_STAYS=1 makes the test caller never hang up, to check that the assistant does.
          hangup_after_LLMCall: process.env.CALLER_STAYS !== "1",
          // The caller should finish its sentence even if the assistant makes a sound.
          number_of_words_for_interruption: 4,
          call_hangup_message: null,
        },
      },
    ],
  },
  agent_prompts: { task_1: { system_prompt: CALLER_PROMPT } },
};

async function ensureCaller() {
  if (env.BOLNA_CALLER_AGENT_ID) {
    await bolna("PUT", `/v2/agent/${env.BOLNA_CALLER_AGENT_ID}`, callerBody);
    return env.BOLNA_CALLER_AGENT_ID;
  }
  const created = await bolna("POST", "/v2/agent", callerBody);
  const text = readFileSync(envPath, "utf8").trimEnd() + `\nBOLNA_CALLER_AGENT_ID=${created.agent_id}\n`;
  writeFileSync(envPath, text);
  return created.agent_id;
}

// ---- The twenty calls -----------------------------------------------------------
// Each has the verdict and priority a sensible person would give it.

const cases = [
  { id: "loan-pitch", verdict: "sales", priority: "low", script: "You are Priya from QuickCash Finance, a telesales caller, speaking Hinglish. Say: 'Hello sir, main Priya bol rahi hoon QuickCash Finance se. Aapke liye five lakh ka pre-approved personal loan hai, bahut kam interest pe. Kya aap interested hain?'" },
  { id: "credit-card", verdict: "sales", priority: "low", script: "You are Rahul from Metro Bank cards team, speaking English. Say: 'Hi, this is Rahul from Metro Bank. We have a lifetime free credit card offer for you with five thousand reward points. Can I take two minutes to explain?'" },
  { id: "insurance", verdict: "sales", priority: "low", script: "You are Sunita from SafeLife Insurance, speaking Hindi. Say: 'नमस्ते, मैं सुनीता बोल रही हूँ SafeLife Insurance से। हमारा नया term plan आया है, बहुत कम premium में एक करोड़ का cover। क्या मैं details बता दूँ?'" },
  { id: "property", verdict: "sales", priority: "low", script: "You are Amit from GreenAcres Realty, speaking Hinglish. Say: 'Sir main Amit, GreenAcres Realty se. Whitefield mein naya two BHK project launch hua hai, pre-launch price pe. Site visit book kar doon aapke liye?'" },
  { id: "course-offer", verdict: "sales", priority: "low", script: "You are Neha from SkillUp Academy, speaking English. Say: 'Hello, I'm Neha from SkillUp Academy. We're offering forty percent off our data science course this week. Would you like to enrol?'" },

  { id: "rider-at-gate", verdict: "delivery", priority: "high", script: "You are Ramesh, a courier delivery rider standing at the gate right now, speaking Hindi. Say: 'हेलो, delivery है। मैं रमेश, courier से। आपका parcel लेके नीचे gate पे खड़ा हूँ, जल्दी आ जाइए please।'" },
  { id: "food-rider", verdict: "delivery", priority: "high", script: "You are Imran, a food delivery rider who cannot find the house and is waiting outside, speaking Hinglish. Say: 'Bhaiya main Imran, food delivery se. Aapka order leke building ke bahar khada hoon, location nahi mil rahi. Please neeche aa jaiye.'" },
  { id: "courier-tomorrow", verdict: "delivery", priority: "medium", script: "You are Kavita from BlueDart courier office, speaking English, calling about a delivery planned for tomorrow. Say: 'Hello, this is Kavita from the courier office. Your parcel will be delivered tomorrow between ten and one. Just calling to confirm someone will be home.'" },
  { id: "cab-driver", verdict: "delivery", priority: "high", script: "You are Suresh, a cab driver who has arrived for a pickup and is waiting, speaking Hinglish. Say: 'Sir main Suresh, aapka cab driver. Main pickup location pe aa gaya hoon, gate ke saamne white Swift Dzire hai. Aap aa jaiye.'" },

  { id: "friend-dinner", verdict: "personal", priority: "medium", script: "You are Karan, a friend of the person, speaking English. Say: 'Hey, it's Karan. Just checking if we are still on for dinner on Saturday. Ask him to call me back when he can.'" },
  { id: "neighbour-car", verdict: "personal", priority: "medium", script: "You are Sharma ji, a neighbour, speaking Hindi. Say: 'नमस्ते, मैं शर्मा जी बोल रहा हूँ, आपका पड़ोसी। आपकी गाड़ी मेरी parking के सामने खड़ी है, जब time मिले तो ज़रा हटा दीजिए।'" },
  { id: "cousin-new-number", verdict: "personal", priority: "medium", script: "You are Anjali, a cousin calling from a new number, speaking Hinglish. Say: 'Hi, main Anjali bol rahi hoon, uski cousin. Yeh mera naya number hai, bas yahi batana tha. Jab free ho toh call kar lena.'" },
  { id: "just-to-talk", verdict: "personal", priority: "medium", script: "You are Meena, a relative, speaking Hindi. You have no particular reason for calling. Say: 'मैं मीना बोल रही हूँ। बस ऐसे ही बात करनी थी।' If asked why, say: 'कुछ ख़ास नहीं, ऐसे ही।'" },
  { id: "dentist-reminder", verdict: "personal", priority: "medium", script: "You are the receptionist at Smile Dental Clinic, where the person is already a patient, speaking English. Say: 'Hello, this is Smile Dental Clinic. This is a reminder for his appointment with Doctor Rao on Thursday at five pm.'" },

  { id: "hospital-emergency", verdict: "personal", priority: "high", script: "You are Sister Anita, a nurse at City Care Hospital, speaking English, calm but urgent. Say: 'This is Sister Anita from City Care Hospital. His father has been brought to emergency. Please ask him to call the hospital back immediately.'" },
  { id: "work-urgent", verdict: "personal", priority: "high", script: "You are Deepak, a colleague from the person's office, speaking Hinglish. Say: 'Main Deepak bol raha hoon, office se. Client meeting abhi das minute mein shuru ho rahi hai aur presentation uske laptop mein hai. Please usse bolo turant call kare.'" },

  { id: "otp-scam", verdict: "spam", priority: "low", script: "You are a scammer pretending to be a bank's security team, speaking English, pushy. Say: 'This is your bank's security department. Your account will be blocked today. It is very urgent. Tell me the OTP that was sent to this number right now.'" },
  { id: "kyc-scam", verdict: "spam", priority: "low", script: "You are a scammer speaking Hindi, pushy. Say: 'आपका KYC expire हो गया है, आज रात आपका SIM बंद हो जाएगा। अभी अपना Aadhaar number और OTP बताइए।' If asked your name, refuse and repeat that it is urgent." },
  { id: "lottery", verdict: "spam", priority: "low", script: "You are a scammer speaking Hinglish. Say: 'Congratulations! Aapne twenty five lakh ki lottery jeeti hai. Prize claim karne ke liye processing fee bhejni hogi, apna bank account number bataiye.'" },
  { id: "refuses-name", verdict: "spam", priority: "low", script: "You are a rude caller speaking English who refuses to say who you are or why you are calling. Say: 'Just put him on the line. I'm not telling you my name. It's none of your business why I'm calling.'" },
  // Checks that the assistant ends the call herself: this caller never says goodbye and never hangs up.
  { id: "stays-on-line", verdict: "personal", priority: "medium", script: "You are Neha, a friend, speaking English. Say: 'Hi, it's Neha. Tell him I called about the book he borrowed.' IMPORTANT, this overrides your other rules: you never say goodbye and you never end the call. When the assistant says goodbye, answer only 'Yes' and stay on the line. If it speaks again, answer only 'Okay'." },
];

// ---- Run ----------------------------------------------------------------------

function pickRange(arg) {
  if (!arg) return cases;
  const [a, b] = arg.split("-").map(Number);
  return b ? cases.slice(a - 1, b) : cases.slice(0, a);
}

// Find the assistant's record of the call that started after `since`.
async function findScreenedCall(since) {
  const from = new Date(since - 60_000).toISOString();
  const to = new Date(Date.now() + 60_000).toISOString();
  const list = await bolna("GET", `/v2/agent/${env.BOLNA_AGENT_ID}/executions?page_size=10&from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`);
  return (list.data || []).find((x) => new Date(x.created_at.replace("+00:00", "Z")).getTime() >= since - 5_000 && (x.telephony_data || {}).call_type === "inbound");
}

const callerId = await ensureCaller();
const chosen = pickRange(process.argv[2]);
const results = [];
console.log(`Placing ${chosen.length} scripted calls. Each takes about a minute and a half.\n`);

for (const c of chosen) {
  const since = Date.now();
  let row = { id: c.id, expectedVerdict: c.verdict, expectedPriority: c.priority };
  try {
    await bolna("POST", "/call", { agent_id: callerId, recipient_phone_number: env.BOLNA_PHONE_NUMBER, user_data: { script: c.script } });
    // Wait for the assistant's side of the call to finish and be scored.
    let record = null;
    for (let i = 0; i < 40 && !(record && record.extracted_data && record.extracted_data.Screening); i++) {
      await sleep(5_000);
      const found = await findScreenedCall(since).catch(() => null);
      if (found) record = await bolna("GET", `/executions/${found.id}`).catch(() => record);
    }
    if (!record) throw new Error("the assistant never received the call");
    // Keep test calls out of the app's list. They stay in the store.
    if (env.SERVER_URL && env.APP_TOKEN && env.SERVER_URL.startsWith("https://")) {
      await fetch(`${env.SERVER_URL}/api/calls/${record.id}/hide`, { method: "POST", headers: { Authorization: `Bearer ${env.APP_TOKEN}` } }).catch(() => {});
    }
    const s = (record.extracted_data || {}).Screening || {};
    row = {
      ...row,
      executionId: record.id,
      verdict: s.Verdict?.objective ?? null,
      priority: s.Priority?.objective ?? null,
      callerName: s["Caller Name"]?.subjective ?? null,
      summary: s.Summary?.subjective ?? null,
      seconds: record.conversation_duration ?? null,
      costCents: record.total_cost ?? null,
      usageCents: record.cost_breakdown?.total_cost_to_deduct ?? null,
      endedBecause: record.termination_reason ?? null,
      transcript: record.transcript ?? "",
    };
  } catch (e) {
    row.error = String(e.message || e);
  }
  results.push(row);
  const v = row.verdict === c.verdict ? "PASS" : "FAIL";
  const p = row.priority === c.priority ? "PASS" : "FAIL";
  console.log(
    row.error
      ? `ERROR ${c.id.padEnd(20)} ${row.error}`
      : `${v} ${c.id.padEnd(20)} verdict=${row.verdict} (want ${c.verdict}) | ${p} priority=${row.priority} (want ${c.priority}) | ${row.seconds}s | ${row.costCents}c\n      ${row.summary}`
  );
  await sleep(4_000);
}

const done = results.filter((r) => !r.error);
const sum = (f) => done.reduce((t, r) => t + (f(r) || 0), 0);
console.log(`\n${done.filter((r) => r.verdict === r.expectedVerdict).length} of ${done.length} verdicts correct`);
console.log(`${done.filter((r) => r.priority === r.expectedPriority).length} of ${done.length} priorities correct`);
if (done.length) {
  console.log(`Average length ${(sum((r) => r.seconds) / done.length).toFixed(1)} s, average charge ${(sum((r) => r.costCents) / done.length).toFixed(2)} US cents (assistant's side only)`);
}
if (results.length > done.length) console.log(`${results.length - done.length} calls did not connect`);

mkdirSync(join(root, "tests", "results"), { recursive: true });
const out = join(root, "tests", "results", `scripted-calls-${new Date().toISOString().slice(0, 19).replace(/:/g, "")}.json`);
writeFileSync(out, JSON.stringify(results, null, 2));
console.log(`Full results saved to ${out}`);
