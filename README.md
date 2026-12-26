# Screener AI

An AI call screener for Android in India. When a number you don't know rings, one tap sends the caller to an AI assistant. It takes a message in English, Hindi or a mix, and your phone tells you who it was, what they wanted, and what to do about it.

<p>
  <img src="docs/screenshots/list.png" width="240" alt="The Calls tab: what each caller wanted, with the one that needs you marked">
  <img src="docs/screenshots/call.png" width="240" alt="One call: what to do first, then the message and the details">
  <img src="docs/screenshots/call-transcript.png" width="240" alt="The recording and the conversation">
</p>
<p>
  <img src="docs/screenshots/live.png" width="240" alt="The conversation appearing live while the AI talks to the caller">
  <img src="docs/screenshots/popup.png" width="360" alt="The popup shown over an incoming call">
</p>

The first three pictures show invented callers: real phone calls, placed by a second voice agent reading a script (see [Checks](#checks)). The live conversation is a call I placed to myself from a second phone, in Hindi. The popup is the app's own preview, with a made-up number. The live picture was taken before the latest redesign of the screens.

## What it does

1. An unknown number calls. Your phone rings as usual, and a popup appears over the call, on the lock screen too, with a **Send to AI** button.
2. You tap it. The app ends the ringing call.
3. Your mobile network forwards the caller to a virtual number, where an AI voice assistant answers: "Hi, this is an AI assistant taking a message. Who's calling, and what's it about?"
4. The assistant asks one follow-up at most, chosen for the caller: a delivery rider is asked where they are waiting, a friend whether to pass anything on, a sales caller nothing. It closes by saying the message back, and never shares anything about you.
5. While they talk, the app shows the conversation line by line.
6. About half a minute later you get a notification, and the call is in the app with:
   - **what to do**, in a few words: "Go to the gate now", "Nothing to do. It was a sales call."
   - a two-line summary, written to you
   - the kind of call: spam, sales, delivery, personal or unclear
   - how soon it needs you: urgent calls arrive with sound and a red tag, spam and sales arrive silently
   - the recording, the full transcript, and **Call back**, **Text** and **Save** buttons

You choose per call. Nothing is screened unless you tap.

**Optional: checking a time.** If you switch it on, the assistant can tell a caller who asks for a time whether it "should work" or "may not work", and offer one other time. It never says why and never confirms; you do that. Only the start and end of your busy stretches leave the phone. The call's page then shows the time asked for and adds it to your calendar with a tap.

## How the parts fit

```
caller ──► your phone rings ──► popup: "Send to AI" ──► app ends the call
                                                              │
                         mobile network forwards a busy call  ▼
                                                     virtual number
                                                              │
                                    voice platform (Bolna): hears and speaks
                                                              │  each reply is asked of ▼
                         our server (Cloudflare Workers) ──► language model
                              │   keeps the lines as they are said
                              ▼
                           the app: live conversation, then the result
```

| Part | Where | What it is |
|---|---|---|
| The app | `android/` | Kotlin and Jetpack Compose. Three screens (the list, one call, setup) and the popup. |
| The voice assistant | `agent/` | The assistant's instructions (`prompt.md`) and a script that sets it up on Bolna (`setup.mjs`), including the six questions answered after each call. |
| The server | `server/` | Keeps a copy of each screened call, gives the app its list, and holds the keys so the phone never does. It also stands in as the assistant's language model, which is how it sees a conversation while it is happening. Runs on Cloudflare's free tier. |
| Checks | `tests/` | Written conversations, scripted phone calls, and a laptop test of the live plumbing. |

## The main choices, and what each one cost

The full log, with the options that were turned down, is [DECISIONS.md](DECISIONS.md). The ones that shaped the product:

| Choice | Why | What it cost |
|---|---|---|
| Forward the call to an AI on another number, instead of answering inside the app | Android does not let an ordinary app hear or speak on a phone call | It depends on the mobile network, and you cannot pick up mid-call |
| You tap for each call; nothing is screened automatically | A missed call from a doctor or a school is worse than a spam call answered | One tap per call |
| A popup window, not a notification | Android reserves full-screen call notifications for calling and alarm apps | One extra permission to switch on in settings |
| A voice platform (Bolna) for the phone number, hearing and speaking | A working Hindi and English call in a day | About 3 US cents a call and 5 US dollars a month; its limits are our limits |
| Decide the kind of call after it ends, from the whole transcript | During the call the assistant has one job; judging afterwards is consistent and can be tested without phoning anyone | The result arrives a few seconds later |
| Urgency is judged separately, by what the caller needs and not by what they claim | Scam callers always say it is urgent | One more thing the model can get wrong |
| Our server sits in the language model's seat | It is the only way to see a call while it is running | Replies come from a free model (Qwen on Groq, with a Cloudflare model as backup) with tight usage limits |
| Kotlin, not the React Native of the first version | Everything hard here is Android-specific | Android only |

## What Android allows, and what it does not

These shaped the product more than anything else.

- **An ordinary app cannot listen or speak on a phone call.** So the AI cannot answer on the phone. The caller has to be sent somewhere else, which is why this uses call forwarding.
- **An app cannot switch call forwarding on by itself.** The setup screen opens the dialer with the code typed in, and you press call.
- **Android only tells a screening app about callers who are not in your contacts.** That is what makes the popup appear for unknown numbers only, with no need to read your contacts.
- **Showing something over the lock screen needs the "display over other apps" permission**, which you switch on once in settings.
- **Ending a ringing call uses a function Android has marked as deprecated** since Android 10. It works on Android 17. It may not work forever.

## Checks

- **Written conversations.** `node tests/verdict-dryrun.mjs` runs eight written conversations through the after-call questions. No call is placed.
- **Scripted phone calls.** `node tests/scripted-calls.mjs` has a second voice agent phone the assistant and play 21 callers in English, Hindi and a mix: loan and credit card pitches, couriers, a rider at the gate, friends and family, a hospital, an OTP scam, a caller who says nothing, and one who never hangs up. Each call is scored against the kind and urgency it should get. Each costs a few cents.
- **Live plumbing.** `node tests/live-proxy.mjs` checks the server's stand-in for the language model on a laptop, with a pretend model. No call, no cost.

## Numbers

First readings from one phone over two evenings, not averages. The full table, with how each was measured, is [NUMBERS.md](NUMBERS.md).

| | |
|---|---|
| Tap to the AI's line being reached | under 1 second |
| Length of a screened call | 15 to 27 seconds |
| Call starting to result notification | about 40 seconds |
| Cost of a screened call | about 3 US cents |
| Fixed cost | 5 US dollars a month for the virtual number |
| Kind of call right, on eight written conversations | 8 of 8 |
| Urgency right, on seven written conversations | 7 of 7 |
| Kind of call right, on 21 scripted phone calls | 21 of 21 (16 of 20 on the first run) |
| Urgency right, on 21 scripted phone calls | 21 of 21 (15 of 20 on the first run) |

The first run's misses had one main cause: the assistant closed the call before the caller had given their reason. It was told to wait longer and never to close on a name alone, and the set was run again. One run of 21 is a small sample; the score will move.

## Limits

- Android only. Tested on one phone: a Google Pixel 8a on Android 17, on Airtel.
- Installed directly from a computer, not from the Play Store. It has not been through Play Store review.
- Forwarding depends on your mobile network treating a declined call as "busy". Airtel does. Other networks are untested.
- While forwarding is on, every call you decline or miss goes to the assistant, not only the ones you send.
- The caller cannot interrupt the assistant's opening line, only what it says after.
- The assistant still starts to speak while a caller is pausing mid-sentence: 12 times across the last 21 scripted calls. It stops when they carry on.
- You can watch the conversation but cannot step in while the caller is on the line. The voice platform has no way to do that.
- The free language model allows a limited number of replies a minute. When that runs out, the server switches to a backup model, which is slower.
- The result notification waits inside the app for up to three minutes. If Android closes the app in that time, the call is simply in the list when you next open it.
- One shared secret protects the server. That is fine for one person and would need real sign in for more.

- The calendar check has been tested with written callers sent straight to the server, not yet on a real phone call. It adds a pause before the assistant answers, and it assumes India time.

## Running it yourself

You need an Android phone, a computer with Node.js and Android Studio, a Bolna account with an Indian virtual number, and a free Cloudflare account. Nothing secret is in this repo: keys live in a `.env` file that is never committed.

1. Copy `.env.example` to `.env` and fill in your Bolna key and virtual number. Make up a long random `APP_TOKEN`.
2. Set up the assistant: `node agent/setup.mjs`
3. Check the rules: `node tests/verdict-dryrun.mjs`
4. Deploy the server. From `server/`: create a store with `npx wrangler kv namespace create CALLS`, put its id in `wrangler.toml`, run `npx wrangler deploy`, then `npx wrangler secret put BOLNA_API_KEY` and `npx wrangler secret put APP_TOKEN`. Put the address it gives you in `.env` as `SERVER_URL`.
5. Build and install the app. From `android/`: `./gradlew :app:assembleDebug`, then `adb install -r app/build/outputs/apk/debug/app-debug.apk`
6. Open the app and follow the setup screen.

That gives you everything except the live conversation, with the assistant's replies coming from Bolna's own model. To add the live conversation:

1. From `server/`: `npx wrangler secret put LLM_PROXY_TOKEN` (make up a long random string) and `npx wrangler secret put UPSTREAM_API_KEY` (a key for the model provider; `wrangler.toml` points at Groq, which has a free tier), then deploy again.
2. In Bolna's dashboard: Settings, Integrations, LLM, Custom LLM, Add model. Model name the same as `UPSTREAM_MODEL` in `wrangler.toml`, endpoint URL your server's address followed by `/llm/v1`, API key the `LLM_PROXY_TOKEN` you made up.
3. Put the same endpoint URL in `.env` as `LIVE_LLM_URL`, the model name as `LIVE_LLM_MODEL`, and run `node agent/setup.mjs`.
4. Rebuild and install the app. To switch it off again, empty `LIVE_LLM_URL` and run `node agent/setup.mjs`.

To try the assistant from a browser without a phone call, run `node server/server.mjs` and open `http://127.0.0.1:8787/test`. With the phone plugged in, `adb reverse tcp:8787 tcp:8787` lets the app use that laptop server too.

## History

I built the first version in November 2024 with Cursor, at a startup where I worked. It proved the hard part on a real phone: a popup over an incoming call, on the lock screen, that could hand the caller to an AI.

This is a rebuild from scratch in December 2026 with Claude Code. I directed the product, made the decisions in [DECISIONS.md](DECISIONS.md) and tested every step on my own phone. Claude Code wrote the code. Nothing from the 2024 codebase is copied here; what carried over is the approach.

## What I would build next

- Screen automatically for numbers that look like spam, with the tap kept for everything else.
- The option to pick up mid-call, which needs our own voice pipeline.
- A proper notification service, so results arrive even if the app has been closed.
- Other mobile networks, and a Play Store release.
