# Screener AI

An AI call screener for Android in India. When a number you don't know rings, one tap sends the caller to an AI assistant. It takes a message in English, Hindi or a mix, and your phone tells you who it was, what they wanted, and whether it needs you now.

## What it does

1. An unknown number calls. Your phone rings as usual, and a small popup appears over the call, on the lock screen too, with a **Send to AI** button.
2. You tap it. The app ends the ringing call.
3. Your mobile network forwards the caller to a virtual number, where an AI voice assistant answers: "Hi, this is an AI assistant taking a message. Who's calling, and what's it about?"
4. The assistant asks at most one follow-up, keeps it under a minute, and never shares anything about you.
5. About half a minute later you get a notification, and the call is in the app with:
   - a two-line summary
   - a verdict: spam, sales, delivery, personal or unsure
   - a priority: urgent calls arrive with sound and a red tag, spam and sales arrive silently
   - the full transcript and a **Call back** button

You choose per call. Nothing is screened unless you tap.

## How it works

```
caller ──► your phone rings ──► popup: "Send to AI" ──► app ends the call
                                                              │
                         mobile network forwards a busy call  ▼
                                                     virtual number
                                                              │
                                              AI voice assistant (Bolna)
                                                              │
                              summary, verdict, priority, transcript
                                                              ▼
              small server (Cloudflare Workers) ──► the app ──► notification
```

| Part | Where | What it is |
|---|---|---|
| The app | `android/` | Kotlin and Jetpack Compose. Three screens: the list, one call, setup. Plus the popup. |
| The voice assistant | `agent/` | The assistant's instructions (`prompt.md`) and a script that sets it up on Bolna (`setup.mjs`). |
| The server | `server/` | Keeps a copy of each screened call and gives the app its list. Holds the Bolna key so the phone never does. Runs on Cloudflare Workers' free tier, or on a laptop for testing. |
| Checks | `tests/` | Eight written conversations run through the verdict and priority rules without placing a call. |

## What Android allows, and what it does not

These shaped the product more than anything else.

- **An ordinary app cannot listen or speak on a phone call.** So the AI cannot answer on the phone. The caller has to be sent somewhere else, which is why this uses call forwarding.
- **An app cannot switch call forwarding on by itself.** The setup screen opens the dialer with the code typed in, and you press call.
- **Android only tells a screening app about callers who are not in your contacts.** That is what makes the popup appear for unknown numbers only, with no need to read your contacts.
- **Showing something over the lock screen needs the "display over other apps" permission**, which you switch on once in settings.
- **Ending a ringing call uses a function Android has marked as deprecated** since Android 10. It works on Android 17. It may not work forever.

## Limits

- Android only. Tested on one phone: a Google Pixel 8a on Android 17, on Airtel.
- Installed directly from a computer, not from the Play Store. It has not been through Play Store review.
- Forwarding depends on your mobile network treating a declined call as "busy". Airtel does. Other networks are untested.
- While forwarding is on, every call you decline or miss goes to the assistant, not only the ones you send.
- The caller cannot interrupt the assistant's opening line, only what it says after.
- The result notification waits inside the app for up to three minutes. If Android closes the app in that time, the call is simply in the list when you next open it.
- You cannot watch the conversation live or step in while the caller is on the line. The voice platform has no way to do that.
- One shared secret protects the server. That is fine for one person and would need real sign in for more.
- The numbers below come from a handful of calls on one evening.

## Numbers

First readings, not averages. The full table is in [NUMBERS.md](NUMBERS.md).

| | |
|---|---|
| Tap to the AI's line being reached | under 1 second |
| Length of a screened call | 15 to 27 seconds |
| Call starting to result notification | about 40 seconds |
| Cost of a screened call | about 3 US cents |
| Fixed cost | 5 US dollars a month for the virtual number |
| Verdict right, on eight written conversations | 8 of 8 |
| Priority right, on seven written conversations | 7 of 7 |

## Why it is built this way

Every real choice is written down in [DECISIONS.md](DECISIONS.md): the question, the options, what was picked, why, and what was given up.

## Running it yourself

You need an Android phone, a Bolna account with an Indian virtual number, and a free Cloudflare account. Nothing secret is in this repo: keys live in a `.env` file that is never committed.

1. Copy `.env.example` to `.env` and fill in your Bolna key and virtual number. Make up a long random `APP_TOKEN`.
2. Set up the assistant: `node agent/setup.mjs`
3. Check the rules: `node tests/verdict-dryrun.mjs`
4. Deploy the server. From `server/`: create a store with `npx wrangler kv namespace create CALLS`, put its id in `wrangler.toml`, run `npx wrangler deploy`, then `npx wrangler secret put BOLNA_API_KEY` and `npx wrangler secret put APP_TOKEN`. Put the address it gives you in `.env` as `SERVER_URL`.
5. Build and install the app. From `android/`: `./gradlew :app:assembleDebug`, then `adb install -r app/build/outputs/apk/debug/app-debug.apk`
6. Open the app and follow the setup screen.

To try the assistant from a browser without a phone call, run `node server/server.mjs` and open `http://127.0.0.1:8787/test`.

## Live transcript (experimental, on the `live-transcript` branch)

While the AI is talking, the app can show the conversation line by line. The voice platform is told that this project's server is its language model; the server passes each question to the real model, hands the answer straight back, and keeps a copy of the lines. It is checked on a laptop (`node tests/live-proxy.mjs`) and not yet on a real call. It needs your own OpenAI key, which is billed separately from Bolna.

1. From `server/`: `npx wrangler secret put LLM_PROXY_TOKEN` (make up a long random string) and `npx wrangler secret put UPSTREAM_API_KEY` (a key for the model provider; `wrangler.toml` points at Groq, which has a free tier), then deploy.
2. In Bolna's dashboard: Settings, Integrations, LLM, Custom LLM, Add model. Model name the same as `UPSTREAM_MODEL` in `wrangler.toml`, endpoint URL your server's address followed by `/llm/v1`, API key the `LLM_PROXY_TOKEN` you made up.
3. Put the same endpoint URL in `.env` as `LIVE_LLM_URL`, the model name as `LIVE_LLM_MODEL`, and run `node agent/setup.mjs`.
4. Rebuild and install the app. To switch it off again, empty `LIVE_LLM_URL` and run `node agent/setup.mjs`.

## History

I built the first version in November 2024 with Cursor, at a startup where I worked. It proved the hard part on a real phone: a popup over an incoming call, on the lock screen, that could hand the caller to an AI.

This is a rebuild from scratch in December 2026 with Claude Code. I directed the product, made the decisions in [DECISIONS.md](DECISIONS.md) and tested every step on my own phone. Claude Code wrote the code. Nothing from the 2024 codebase is copied here; what carried over is the approach.

## What I would build next

- Screen automatically for numbers that look like spam, with the tap kept for everything else.
- Live transcript while the assistant is talking, and the option to pick up mid-call.
- A proper notification service, so results arrive even if the app has been closed.
- Other mobile networks, and a Play Store release.
