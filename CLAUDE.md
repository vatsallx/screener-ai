# Screener AI: project guide

This file is the full picture of the project in plain words: what it is, how the parts fit, why each choice was made, and how to work on it. Claude Code reads it at the start of every session. It is also the fastest way for a person to get up to speed.

## The product in one paragraph

Unknown numbers are a daily tax in India: loan offers, credit cards, couriers, and now and then something that matters. Screener AI lets you find out which it is without picking up. An unknown number rings, a popup appears over the call, you tap **Send to AI**, and an AI assistant takes a message from the caller. Under a minute later your phone tells you who it was, what they wanted, and whether it needs you now.

## The flow, step by step

1. **A call arrives.** Android tells the app about it, because the app holds the "call screening" role. Android only does this for numbers that are not in your contacts.
2. **The app lets it ring** and draws a small popup on top of the call screen. It works on the lock screen.
3. **You tap Send to AI.** The app ends the ringing call. If you decline the call or let it ring out instead, the network forwards the caller all the same, and the app waits for that result too.
4. **The mobile network forwards the caller.** Call forwarding for busy, unanswered and unreachable calls was switched on during setup, so a call you cut goes to a virtual number.
5. **The AI answers** on that number. It says it is an AI taking a message, asks who is calling and why, asks one follow-up at most, and hangs up within a minute.
6. **After the call, the AI fills in six things:** caller name, purpose, a two-line summary, what to do next, a verdict (spam, sales, delivery, personal, unsure) and a priority (high, medium, low).
7. **The server copies the finished call** from the voice platform and keeps it.
8. **The app asks the server**, shows a notification, and lists the call with its transcript and a Call back button.

## The parts

| Part | Folder | What to know |
|---|---|---|
| App | `android/` | Kotlin with Jetpack Compose. `call/` holds the three files that touch phone calls: `ScreeningService` (hears about the call), `CallPopup` (the popup and ending the call), `ResultNotifier` (the notification). `ui/` holds the screens: `CallsScreen.kt` (the list), `CallScreen.kt` (one call), `AssistantScreen.kt`, `SettingsScreen.kt`, `Onboarding.kt` (first run), `Setup.kt` (the four permissions and the forwarding codes, shared by onboarding and Settings) and `Theme.kt` (colours, type, shared pieces). `MainActivity.kt` holds the three bottom tabs. `data/Calls.kt` reads from the server. `data/Busy.kt` reads busy times from the phone's calendar and sends only those. |
| Voice assistant | `agent/` | `prompt.md` is what the assistant is told. `setup.mjs` creates or updates the assistant on Bolna, including the six questions answered after each call. Run it after any change. |
| Server | `server/` | `worker.mjs` is the hosted version (Cloudflare Workers). `server.mjs` is the laptop version, which also serves two browser pages: a list of calls and a page for placing test calls. `shared.mjs` is the logic both use. `live.mjs` is the live transcript logic (hosted version only). `calendar.mjs` is the calendar check (hosted version only): whether a time a caller asks for is clear, and what the assistant may say about it. |
| Checks | `tests/` | `verdict-dryrun.mjs`: eight written conversations with the verdict and priority each should get, no call placed. `scripted-calls.mjs`: a second voice agent phones the assistant and plays 20 callers. `live-proxy.mjs`: the live transcript plumbing, on the laptop. |
| Records | `DECISIONS.md`, `NUMBERS.md` | Every choice with its trade-off, and every measurement with how it was taken. Keep both current. |

## Why it is built this way

The short version of each choice. The full entries are in `DECISIONS.md`.

- **Why forward the call instead of answering it in the app?** Android does not let an ordinary app hear or speak on a phone call. Only the phone's own dialer can. Forwarding is the one route open.
- **Why a tap, instead of screening every unknown caller?** A missed call from a new doctor or a school is worse than a spam call answered. The person stays in charge; automatic screening can come later as a setting.
- **Why does the popup only show for unknown numbers?** Android only reports non-contacts to a screening app that has no contacts permission. So the app never needs to read your contacts, which is one less permission to ask for.
- **Why a popup window instead of a notification?** Android's full-screen call notification is reserved for calling and alarm apps since Android 14. A window drawn over other apps still works, locked and unlocked.
- **Why can't the app turn forwarding on itself?** Android reserves that for system apps. So the app types the network code into the dialer and the person presses call.
- **Why one forwarding code?** `**004*number#` covers busy, no answer and unreachable together, so a call you cut and a call you ignore both reach the AI.
- **Why Bolna?** It bundles an Indian phone number, speech recognition that handles Hindi and English mixed, a voice, and a language model, and charges by the minute. That made a working call possible in a day.
- **Why is the verdict decided after the call, not during?** During the call the assistant has one job: take a message quickly. Judging afterwards, from the whole transcript and a fixed list of five answers, is more consistent and easy to test without placing calls.
- **Why a separate priority?** The kind of caller and the urgency are different things. A delivery rider at the gate and a delivery update tomorrow are both "delivery". Priority is judged by what the caller needs, not by how urgent they say it is, because scam callers always say it is urgent.
- **Why our own server?** So the Bolna key never sits on the phone, and so the app keeps its history. The hosted version is about 200 lines and runs free.
- **Why Kotlin, when the 2024 version was React Native?** Everything hard about this app is Android-specific. With three simple screens, a second language and a bridge between the two added work and bought nothing.
- **Why is nothing copied from 2024?** The 2024 call layer began from an open source SDK. Writing the call code new, about 360 lines, keeps this repo entirely our own. What carried over is what was learned on a real phone: how to show a window on the lock screen and how to end a call.

## What it cannot do, and why

- **Interrupt the opening line.** The voice platform plays it to the end. Everything after can be interrupted. So the opening line is one short sentence.
- **Let you step in mid call.** The voice platform gives no way to steer a call while it is running. This would need our own voice pipeline.
- **Show the conversation live without a detour.** The voice platform gives no access to a running call. It can be told that our server is its language model, so the server sees each line as it is said and the app shows it. That works on real calls, but it means the assistant's replies come from a free model (Qwen on Groq, with a Cloudflare model as backup) instead of the platform's own. See entry 14 in `DECISIONS.md`.
- **Check a time without a pause, or tell a caller your schedule.** With the calendar switch on, the assistant can say a time "should work" or "may not work" and offer one other time. It never says why and never confirms. Working that out adds a pause, and the main model's free plan allows 100 requests a day. See entry 20 in `DECISIONS.md`.
- **Guarantee the notification.** It waits inside the app for three minutes. If Android closes the app first, the call is in the list but no notification is shown. A push service would fix this.
- **Promise it works on every phone and network.** It is tested on one Pixel 8a, Android 17, Airtel. Forwarding relies on the network treating a cut call as busy.
- **Promise "end call" works forever.** Android marked it as deprecated in Android 10 and offers ordinary apps nothing in its place.
- **Scale past one person.** One shared secret guards the server. Many users would need sign in, and a virtual number or a routing rule per user.

## The numbers that matter

- **About 3 US cents per screened call**, for 15 to 27 seconds. Plus 5 US dollars a month for the number.
- **Under a second** from the tap to the caller reaching the AI's line.
- **About 40 seconds** from the call starting to the result on your phone.
- **8 of 8** verdicts and **7 of 7** priorities right on written conversations. **2 of 3** verdicts right on the first real calls; the miss led to a rule change.
- These come from one evening of testing. They are first readings.

## How to work on this project

- **Explain in plain words.** Say what you are doing and why, and define any technical word you must use.
- **One change, then a check the owner can see** on the phone. Write down what worked on which Android version.
- **Ask before** spending money, changing phone settings, installing system tools, pushing anywhere, or deleting anything.
- **Say plainly when Android does not allow something.** Do not hide a limit behind a workaround that would be hard to explain later.
- **Secrets live in `.env` only.** Never write a key, the app secret, or any real phone number into a file that git tracks. Sample data is invented. Run a scan for these before every push.
- **Keep `DECISIONS.md` and `NUMBERS.md` current** as part of the change, not afterwards.
- **End each session with a short summary:** what changed, what to test, what is next.

## Commands

```bash
node agent/setup.mjs                 # push the assistant's settings to Bolna
node tests/verdict-dryrun.mjs        # check verdict and priority rules, no call placed
node tests/live-proxy.mjs            # check the live transcript plumbing on the laptop, no call, no cost
node tests/calendar.mjs              # check the calendar arithmetic and rules; add LIVE=1 to also ask the real model
node server/server.mjs               # laptop server and browser test page on port 8787
cd server && npx wrangler deploy --config wrangler.local.toml   # update the hosted server
node tests/scripted-calls.mjs        # place the scripted phone calls and score them (costs a few cents each)
adb reverse tcp:8787 tcp:8787        # let a plugged-in phone reach the laptop server
cd android && ./gradlew :app:assembleDebug && adb install -r app/build/outputs/apk/debug/app-debug.apk
```
