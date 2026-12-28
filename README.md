# Screener AI

An AI call screener for Android in India. An unknown number rings, you tap **Send to AI**, and an assistant takes the message in English, Hindi or a mix. Under a minute later your phone tells you who it was, what they wanted, and what to do.

<p>
  <img src="docs/screenshots/popup.png" width="300" alt="The popup over an incoming call, with a Send to AI button">
  <img src="docs/screenshots/list.png" width="240" alt="The list of screened calls, with the one that needs you marked">
</p>

The callers shown are invented.

## How it works

1. An unknown number calls. A popup appears over the ringing call, on the lock screen too.
2. You tap **Send to AI**. The app ends the call, and your mobile network forwards the caller to an AI voice assistant.
3. The assistant asks who is calling and why, with one follow-up at most. The app shows the conversation live.
4. You get a notification with what to do ("Go to the gate now"), the kind of call, how urgent it is, the recording and the transcript.

## Why it is built this way

- **Android does not let an ordinary app hear or speak on a phone call.** So the AI cannot answer on the phone. The caller is forwarded to another number instead.
- **You tap for each call.** A missed call from a doctor or a school is worse than a spam call answered.
- **Urgency is judged by what the caller needs, not what they claim.** Scam callers always say it is urgent.

Every choice, with what it cost, is in [DECISIONS.md](DECISIONS.md).

## Numbers

First readings from one phone, not averages. How each was measured is in [NUMBERS.md](NUMBERS.md).

| | |
|---|---|
| Call starting to result on your phone | about 40 seconds |
| Length of a screened call | 15 to 27 seconds |
| Cost of a screened call | about 3 US cents |
| Kind of call and urgency right, on 21 scripted phone calls | 21 of 21 (16 and 15 of 20 on the first run) |

## Limits

- Tested on one phone: a Pixel 8a on Android 17, on Airtel. Not on the Play Store.
- While forwarding is on, every call you decline or miss goes to the assistant too.
- The assistant sometimes starts to speak while a caller pauses mid-sentence.
- You can watch a call but cannot step in.

## History

I built the first version in November 2024 with Cursor, at a startup where I worked. This is a rebuild from scratch in December 2026 with Claude Code: I directed the product, made the decisions and tested each step on my own phone, and Claude Code wrote the code.

To run it yourself, see [docs/SETUP.md](docs/SETUP.md).
