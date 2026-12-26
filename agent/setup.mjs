// Creates or updates the Screener AI voice agent on Bolna, and the questions
// Bolna answers after each call (caller name, purpose, summary, next step, verdict, priority).
//
// Run from the repo root:  node agent/setup.mjs
// Needs BOLNA_API_KEY in .env. Writes BOLNA_AGENT_ID back into .env.

import { readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const envPath = join(root, ".env");

function readEnv() {
  const env = {};
  for (const line of readFileSync(envPath, "utf8").split("\n")) {
    const m = line.match(/^([A-Z_]+)=(.*)$/);
    if (m) env[m[1]] = m[2].trim();
  }
  return env;
}

function writeEnvValue(key, value) {
  let text = readFileSync(envPath, "utf8");
  const re = new RegExp(`^${key}=.*$`, "m");
  text = re.test(text) ? text.replace(re, `${key}=${value}`) : `${text.trimEnd()}\n${key}=${value}\n`;
  writeFileSync(envPath, text);
}

const env = readEnv();
if (!env.BOLNA_API_KEY) throw new Error("BOLNA_API_KEY is missing from .env");

async function bolna(method, path, body) {
  const res = await fetch(`https://api.bolna.ai${path}`, {
    method,
    headers: { Authorization: `Bearer ${env.BOLNA_API_KEY}`, "Content-Type": "application/json" },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let json;
  try { json = JSON.parse(text); } catch { json = text; }
  if (!res.ok) throw new Error(`${method} ${path} -> ${res.status}: ${text.slice(0, 600)}`);
  return json;
}

// ---- The agent -------------------------------------------------------------

// Kept short on purpose: Bolna plays the greeting to the end and the caller
// cannot cut it off, so every extra word is time the caller has to wait.
const WELCOME = "Hi, this is an AI assistant taking a message. Who's calling, and what's it about?";

// Which language model writes the assistant's replies.
//
// Normally Bolna talks to OpenAI itself. For the live transcript, Bolna is
// told to use a "custom" model instead, at our own server's address
// (LIVE_LLM_URL in .env). Our server passes each question on to a model we
// choose (LIVE_LLM_MODEL) and keeps a copy of the lines, which is what the app
// shows live. Leave LIVE_LLM_URL empty to go back to the normal set-up.
//
// Bolna must also be given the secret our server expects (LLM_PROXY_TOKEN).
// That is registered once with Bolna, not here: see the README.
const llmConfig = env.LIVE_LLM_URL
  ? {
      provider: "custom",
      model: env.LIVE_LLM_MODEL,
      base_url: env.LIVE_LLM_URL.replace(/\/+$/, ""),
      family: env.LIVE_LLM_FAMILY || "openai",
      max_tokens: 100,
      temperature: 0.2,
    }
  : // temperature must be 1 on this model family. reasoning_effort "none" means the model
    // answers straight away, which keeps the silence before each reply short.
    { provider: "openai", model: "gpt-5.4-mini", max_tokens: 100, temperature: 1, reasoning_effort: "none", verbosity: "low" };
if (env.LIVE_LLM_URL && !env.LIVE_LLM_MODEL) throw new Error("LIVE_LLM_URL is set but LIVE_LLM_MODEL is not");
console.log(env.LIVE_LLM_URL ? "Language model: through our server (live transcript on)" : "Language model: OpenAI direct (live transcript off)");

const agentBody = {
  agent_config: {
    agent_name: "Screener AI",
    agent_welcome_message: WELCOME,
    agent_type: "other",
    call_summary_enabled: true,
    tasks: [
      {
        task_type: "conversation",
        toolchain: { execution: "sequential", pipelines: [["transcriber", "llm", "synthesizer"]] },
        tools_config: {
          llm_agent: {
            agent_type: "simple_llm_agent",
            agent_flow_type: "streaming",
            llm_config: llmConfig,
          },
          // Sarvam's speech to text is built for Indian languages and for
          // callers who mix Hindi and English in one sentence.
          transcriber: {
            provider: "sarvam",
            model: "saaras:v4",
            language: "hi",
            stream: true,
            // Bolna ignores this setting for this speech recogniser, which decides
            // for itself when a sentence has ended. The wait that matters is
            // incremental_delay, further down.
            endpointing: 1000,
            hinglish_mode: true,
            context:
              "A phone call in India answered by an assistant that takes a message. Callers say their name, " +
              "their company and why they are calling, in Hindi, English or a mix of both.",
          },
          // ElevenLabs: the most natural sounding voice on offer. One voice
          // speaks both Hindi and English.
          synthesizer: {
            provider: "elevenlabs",
            provider_config: {
              voice: "Anika - Clear, Warm and Professional",
              voice_id: "jUjRbhZWoMK4aDciW36V",
              model: "eleven_v4_turbo",
            },
            stream: true,
            buffer_size: 250,
            audio_format: "wav",
          },
          input: { provider: "vobiz", format: "wav" },
          output: { provider: "vobiz", format: "wav" },
        },
        task_config: {
          // Hard stop. The script aims to finish well before this.
          call_terminate: 60,
          hangup_after_silence: 12,
          hangup_after_LLMCall: true,
          // When to hang up. After each reply the platform asks this question of
          // the conversation so far. Without it, a caller who said "yes" or
          // "okay" after the goodbye was answered again and the call dragged on.
          call_cancellation_prompt:
            "You decide whether this phone call is finished. It is finished if the assistant's most recent " +
            "message says goodbye in any language, for example ends with 'Goodbye.' or 'नमस्ते।'. " +
            "It is also finished if the caller has said goodbye or that they have nothing more to add. " +
            "A caller answering 'yes', 'okay' or 'thank you' after the assistant's goodbye does not reopen the call. " +
            "Otherwise it is not finished.",
          // Once the goodbye has started, the call ends. If this were on, any
          // sound from the caller during the goodbye would cancel the hang-up.
          interruptible_hangup_message: false,
          // How long the assistant waits, after the caller stops, before it
          // replies, in thousandths of a second. This is what stops it jumping in
          // when a caller says their name, pauses, and then says why they called.
          // At 0.9 seconds it still jumped in. Longer feels slow on every reply.
          incremental_delay: 1500,
          // Bolna's "fast" mode trades listening for speed and can start a reply
          // while the caller is mid sentence. Off: this assistant should listen.
          optimize_latency: false,
          // The agent stops talking as soon as the caller says one word.
          number_of_words_for_interruption: 1,
          // The agent says its own goodbye, so no extra closing line is added.
          call_hangup_message: null,
          check_if_user_online: true,
          trigger_user_online_message_after: 7,
        },
      },
    ],
  },
  agent_prompts: {
    task_1: { system_prompt: readFileSync(join(root, "agent", "prompt.md"), "utf8") },
  },
};

// ---- Questions answered after each call ------------------------------------

const CATEGORY = "Screening";
// The model that reads the finished transcript and answers the questions below.
const EXTRACTION_MODEL = "gpt-5.4-mini";
const extractions = [
  {
    name: "Caller Name",
    question:
      "What name did the caller give for themselves? Include their company if they said one, " +
      "for example 'Rohit from HDFC Bank'. If they gave no name, answer 'Not given'. Always write the answer in English letters.",
    is_subjective: true,
  },
  {
    name: "Purpose",
    question:
      "In one short sentence, why did the caller say they were calling? If they did not say, answer 'Not given'. Always write the answer in English.",
    is_subjective: true,
  },
  {
    name: "Summary",
    question:
      "Write a note to the person who was called, in at most two short sentences, in English. Say who rang and " +
      "what they wanted, for example: 'Priya from QuickCash Finance called to offer a pre-approved personal loan.' " +
      "Speak to the person directly as 'you' and 'your': write 'Your mother wants to talk on WhatsApp', never " +
      "'the user's mother' or 'the person'. Do not mention the assistant. If the caller said nothing, answer: " +
      "'The caller did not say anything.'",
    is_subjective: true,
  },
  {
    name: "Next Step",
    question:
      "In at most eight words, in English, what should the person who was called do about this call? Start with a verb. " +
      "Examples: 'Go to the gate now', 'Call Karan back about Saturday', 'Call the hospital back immediately', " +
      "'Nothing to do. It was a sales call.', 'Ignore it. Likely a scam.' " +
      "Never suggest sharing an OTP, a password or bank details, or paying anyone.",
    is_subjective: true,
  },
  {
    name: "Verdict",
    question:
      "Classify this call from the point of view of the person who was called. Use only what the caller said. " +
      "A caller who gives their own name and just wants to talk to the person, with nothing to sell and no delivery, " +
      "is personal even if they give no reason: people who know each other often call without one. " +
      "Choose unsure only if the caller said nothing, could not be understood, or gave neither a name nor a reason.",
    is_objective: true,
    objective_options: [
      { value: "spam", condition: "A scam, a robocall, a recorded message, or a caller who refuses to say who they are or wants an OTP or bank details" },
      { value: "sales", condition: "A real person or company selling or promoting something: loans, credit cards, insurance, property, courses, surveys" },
      { value: "delivery", condition: "A delivery rider, courier, cab driver or service visit about an order, parcel, ride or appointment" },
      { value: "personal", condition: "Someone who knows the person: a friend, relative, colleague, neighbour, or a business the person has an existing relationship with calling about a specific matter. Also a caller who gives their own name and simply wants to talk to the person, without selling anything" },
      { value: "unsure", condition: "The caller said nothing, hung up, could not be understood, or did not give enough to decide" },
    ],
  },
  {
    name: "Priority",
    question:
      "How soon does the person who was called need to know about this call? Judge by what the caller actually needs, " +
      "not by how urgent they say it is. Sales and scam callers often claim urgency ('your account will be blocked today', " +
      "'offer ends today'): that is always low.",
    is_objective: true,
    objective_options: [
      { value: "high", condition: "Needs attention now: an emergency, a hospital, police, school or family member with urgent news, an urgent work matter, or someone waiting right now such as a delivery rider or driver at the door or gate" },
      { value: "medium", condition: "A genuine caller with nothing time critical: a friend, relative or any named caller who just wants to talk even without giving a reason, a routine work or service call, a delivery update with nobody waiting" },
      { value: "low", condition: "Spam, scams, sales or promotions, surveys, or a caller who said nothing at all" },
    ],
  },
];

// ---- Run --------------------------------------------------------------------

let agentId = env.BOLNA_AGENT_ID;
if (agentId) {
  await bolna("PUT", `/v2/agent/${agentId}`, agentBody);
  console.log(`Updated agent ${agentId}`);
} else {
  const created = await bolna("POST", "/v2/agent", agentBody);
  agentId = created.agent_id;
  writeEnvValue("BOLNA_AGENT_ID", agentId);
  console.log(`Created agent ${agentId} and saved it to .env`);
}

const existing = await bolna("GET", `/dispositions/?agent_id=${agentId}`);
const list = existing.agent_dispositions || [];
for (const e of extractions) {
  const found = list.find((d) => d.name === e.name && d.category === CATEGORY);
  if (found) {
    await bolna("PUT", `/dispositions/${found.id}`, e);
    console.log(`Updated extraction: ${e.name}`);
  } else {
    // A new group of questions takes its model from the first question created in it.
    await bolna("POST", "/dispositions/", { ...e, agent_id: agentId, category: CATEGORY, model: EXTRACTION_MODEL });
    console.log(`Created extraction: ${e.name}`);
  }
}
// The model belongs to the group of questions, not to each question. Make sure
// an existing group is on the current model too.
const after = await bolna("GET", `/dispositions/?agent_id=${agentId}`);
const group = (after.agent_dispositions || []).find((d) => d.category === CATEGORY);
if (group && group.category_id && group.model !== EXTRACTION_MODEL) {
  await bolna("PATCH", `/extraction-categories/${group.category_id}`, { model: EXTRACTION_MODEL });
  console.log(`Moved the after-call questions to ${EXTRACTION_MODEL}`);
}
// ---- Answer the virtual number with this agent --------------------------------

if (env.BOLNA_PHONE_NUMBER) {
  const numbers = await bolna("GET", "/phone-numbers/all");
  const mine = (Array.isArray(numbers) ? numbers : numbers.data || []).find((n) => n.phone_number === env.BOLNA_PHONE_NUMBER);
  if (!mine) {
    console.log("The number in .env was not found on this Bolna account. Skipped attaching it.");
  } else if (mine.agent_id === agentId) {
    console.log("The virtual number already rings this agent.");
  } else {
    await bolna("POST", "/inbound/setup", { agent_id: agentId, phone_number_id: mine.id });
    console.log("Attached the agent to the virtual number: calls to it are now answered by the AI.");
  }
}
console.log("Done.");
