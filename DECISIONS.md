# Decisions

Each entry: the question, the options, what we picked, why, and what we gave up.

## Decided

### 1. How does the AI talk to the caller?
- **Options:** have the app listen and speak on the call; or forward the caller to a voice agent in the cloud.
- **Picked:** forward to a cloud voice agent.
- **Why:** Android does not let an ordinary app listen or speak on a phone call. Forwarding is the only route open to an app that is not the phone's own dialer.
- **Gave up:** the conversation never happens on the phone, so it depends on the mobile network's forwarding and costs money per minute.

### 2. Screen every unknown caller, or let the user choose?
- **Options:** send every unknown caller to the AI automatically; or show a popup and let the user tap "send to AI".
- **Picked:** popup with a manual choice, including on the lock screen.
- **Why:** an unknown number is often a delivery or a call you are expecting. The user keeps control of each call.
- **Gave up:** it needs a tap while the phone is ringing. Automatic screening stays a possible later setting.

### 3. Android only
- **Picked:** Android, installed directly on the phone, not through the Play Store.
- **Why:** iOS does not offer the call screening hooks this needs. Direct install means Play Store policy is not a constraint.
- **Gave up:** nobody else can install it from a store.

### 4. Voice agent platform
- **Options:** build speech to text, a language model and text to speech ourselves (the 2024 approach, on Exotel); or use a hosted voice agent platform.
- **Picked:** Bolna, hosted, with an Indian number.
- **Why:** it handles Hindi, English and mixed speech, rents Indian numbers, and keeps a record of each finished call (transcript, cost, and the answers to our questions) that our server can fetch.
- **Gave up:** less control over the voice pipeline, and a per-minute price set by the platform.

### 5. Reuse the 2024 call code, and whose code goes in
- **Options:** copy the whole 2024 call layer, which began from an MIT licensed open source call SDK and would need that credit kept; or carry over only the files written in 2024 for this app and write the rest new.
- **Picked:** in the end, neither: all the call code in this repo was written new in 2026. What carried over from 2024 is the approach, which was worked out on a real phone then: draw a small window over the call screen, ask Android to show it when locked, and end the call with Android's "end call" function. No file from the open source SDK is copied or adapted.
- **Why:** the repo should contain only our own code. The MIT licence requires its notice on any copy of that SDK's code, so the honest way to carry no credit is to carry none of that code.
- **Gave up:** a little time. The new call code is about 360 lines.

### 6. Which voice models, and how the verdict is decided
- **Options for the voice:** Sarvam (built for Hindi mixed with English, cheapest tier), Azure (what the 2024 version used, clear but more robotic), ElevenLabs (most natural, higher tier).
- **Picked:** ElevenLabs for speaking, Sarvam for listening, and a small OpenAI model (gpt-4.1-mini) to write the replies.
- **Why:** the voice is the first thing a caller, or someone watching the demo, notices. Sarvam stays for listening because callers in India switch between Hindi and English mid sentence.
- **Gave up:** cost. One higher tier model moves the whole agent from about 4 US cents a minute to about 6.
- **Turn taking:** the agent waits for 0.8 seconds of quiet before replying. At 0.4 it cut callers off mid thought.
- **Verdict:** decided after the call, not during it. Bolna reads the finished transcript and answers five fixed questions: caller name, purpose, a two line summary, a verdict chosen from five allowed answers (spam, sales, delivery, personal, unsure), and a priority (high, medium, low).
- **Why after the call:** the agent's only job on the call is to be short and polite. Judging the caller is a separate step, so the agent never tells someone they are spam.
- **Call limits:** one follow up question at most, ask "are you still there?" after 7 seconds of silence and hang up after 12, hard stop at 60 seconds. The assistant is told to aim for under 45.

### 7. React Native shell or Kotlin screens
- **Options:** keep the 2024 React Native shell with Kotlin call handling underneath; or write the screens in Kotlin too.
- **Picked:** Kotlin for everything, using Android's own screen toolkit (Jetpack Compose).
- **Why:** the call handling has to be Kotlin either way. Three screens do not justify a second language, a bridge between the two, and several hundred extra packages. The 2024 project had about a thousand packages; this one has three direct dependencies.
- **Gave up:** reusing the 2024 screens, and any easy path to iOS (which could not do call screening anyway).

### 8. How results reach the app
- **Options:** the app asks Bolna directly (the Bolna key would sit on the phone); Bolna pushes each finished call to us; or a small server of our own fetches finished calls from Bolna and keeps a copy.
- **Picked:** our own small server, hosted on Cloudflare Workers' free tier. The app sends a private secret with every request, and the server refuses anyone without it.
- **Why:** the Bolna key stays off the phone, the app keeps its history even if Bolna drops old calls, and it costs nothing.
- **Gave up:** calls appear when the app asks (open or pull to refresh), not pushed the instant a call ends. One secret is shared by every copy of the app, which is fine for one user and would need real sign in for many.

### 11. Priority, and telling the user the result
- **Options:** show only the kind of call (spam, sales, delivery, personal); or also rate how soon the user needs to know, and notify them.
- **Picked:** the AI rates each call high, medium or low. High shows a red "Urgent" tag and a notification with sound. Medium is a normal notification. Low (spam, sales) arrives silently.
- **Why:** after "Send to AI" the user otherwise hears nothing. Priority is judged by what the caller needs, not how urgent they claim to be, because scam callers always claim urgency. A rider waiting at the gate counts as high.
- **Gave up:** the notification waits inside the app for up to three minutes. If Android closes the app in that time, nothing is shown and the call is just in the list.

### 12. Live transcript and steering the AI mid call
- **Options:** show the conversation live and let the user tell the AI what to ask; or show the result when the call ends.
- **Picked:** result when the call ends, plus a "Call back" button.
- **Why:** Bolna's documentation lists no way to read or steer a call while it is running. A screened call lasts about 30 seconds, so the result arrives almost as fast.
- **Gave up:** stepping in while the caller is still on the line. This would need our own voice pipeline in place of Bolna.

### 13. Live transcript, by sitting in the language model's seat
- **Status:** built on the `live-transcript` branch and checked on a laptop with a pretend language model. Not yet tried on a real call. This entry replaces the "result when the call ends" half of entry 12 only if the real call test passes; steering the AI mid call is still not possible.
- **What changed since entry 12:** Bolna still gives no way to read a running call. But it lets an agent use a "custom" language model: any web address that speaks OpenAI's protocol. Every time the caller finishes a sentence, Bolna sends that address the whole conversation so far and asks for the AI's next line.
- **Options:** build our own voice pipeline; or give Bolna our own server's address as the language model, have the server pass each question to the real model and hand the answer straight back, and keep a copy of the lines as they pass.
- **Picked:** our server in the language model's seat. The app shows a "Live" card on top of the call list and asks the server for new lines once a second, only while the app is on screen and a call is expected or under way. After "Send to AI" the app opens itself so the card is in view.
- **Why:** it needs no new service and no new spending. The replies still come from the same model (gpt-4.1-mini), so the assistant should sound the same.
- **Where the lines are kept:** in a Durable Object (one small single-copy program with its own SQLite database, on Cloudflare's free plan), not in the key-value store the finished calls use. The key-value store can be up to a minute behind after a write and allows one write a second to the same key on the free plan; a live transcript needs a read to see the write just before it.
- **Gave up:**
  - Every reply now makes one extra hop through our server. On a laptop the hop added about 13 thousandths of a second before the first word; the real figure, over the internet, is not measured yet. If the AI is slower or sounds worse in Hindi or English, this is dropped.
  - A second bill and a second key: the language model is now paid for on our own OpenAI account instead of being inside Bolna's per-minute price. Whether Bolna's price falls to match is not confirmed. **This is new spending and needs a yes before it is switched on.**
  - The AI's opening line and the caller's first sentence only appear together, once the caller has finished that first sentence, because that is the first time Bolna asks the model anything.
  - The server cannot tell the moment a call ends. The card stays for up to 45 seconds after the last line.
  - Only one live call is kept at a time, and it is replaced by the next. Fine for one person.
  - The words on screen are what the model wrote. If the caller talks over the AI, the line is shortened to what was actually spoken only when the next line arrives.

## Tested on the phone

Google Pixel 8a, Android 17 (API level 37), security patch October 2026. Carrier: Airtel. Tested 25 Dec 2026.

| What | Result |
|---|---|
| Popup over an incoming call, phone unlocked | Works |
| Popup with the phone locked and the screen off | Works |
| "Send to AI" ends the ringing call | Works. Android's end call function returned true. |
| Airtel forwards the ended call to the virtual number | Works. The AI answered, and the caller's own number came through. |
| Result notification after "Send to AI" | Works. Arrived about 40 seconds after the call began. |
| Urgent call: notification with sound and red "Urgent" tag | Works. A caller who said it was urgent was rated high. |
| English opening, then replies in the caller's language | Works. The AI switched to Hindi on the caller's first Hindi sentence. |
| Caller speaks over the AI mid sentence | Works. The AI stopped talking both times. |
| Caller speaks over the opening line | Does not interrupt. Bolna plays the opening line to the end. |

### 9. How the popup is shown
- **Options:** draw our own small window over the call screen ("display over other apps"), as in 2024; or use Android's full screen call notification, which from Android 14 is only given by default to calling and alarm apps.
- **Picked:** our own window, carrying over the 2024 lock screen fix (the window asks to be shown when locked and to turn the screen on).
- **Why:** it worked first time on Android 17, locked and unlocked, so the fallback was never needed.
- **Gave up:** the user has to switch on "display over other apps" once in settings.

### 10. How the ringing call is ended
- **Options:** Android's "end call" function, which Google marked as deprecated in Android 10; or rejecting the call the instant it arrives, before it rings.
- **Picked:** "end call". It still works on Android 17.
- **Why:** rejecting before the ring would mean the user never sees the call, which is automatic screening, not a choice.
- **Gave up:** certainty. A deprecated function can be removed in a later Android version.
