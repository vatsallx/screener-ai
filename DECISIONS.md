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
- **Options:** build speech to text, a language model and text to speech ourselves (the 2024 approach); or use a hosted voice agent platform.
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
- **Picked:** ElevenLabs for speaking, Sarvam for listening, and a small OpenAI model to write the replies (gpt-4.1-mini at first, GPT-5.4 mini since 26 Dec 2026).
- **Model change, 26 Dec 2026:** Bolna retires gpt-4.1-mini on 31 Dec 2026. Both the replies and the after-call questions moved to GPT-5.4 mini, the model Bolna recommends for voice, set to answer without a reasoning pause. Bolna also offered an automatic rewrite of the assistant's instructions for its Gemma 4 model. We read it and did not use it: it was several times longer and asked for fuller sentences, and this assistant's whole job is to be brief.
- **Why:** the voice is the first thing a caller, or someone watching the demo, notices. Sarvam stays for listening because callers in India switch between Hindi and English mid sentence.
- **Gave up:** cost. The higher tier voice moves the whole agent from about 4 US cents a minute to about 6. Bolna charges in 30 second blocks, so every call so far, at 15 to 27 seconds, has cost a flat 3 cents. Bolna's own figure for what such a call uses is under 2 cents.
- **Turn taking:** the agent waits 1.5 seconds after the caller stops before replying. At 0.9 it started its sign-off between a caller's name and their reason, which both the scripted calls and the owner's own test calls showed. It is also told not to thank or close until it has both who and why. Gave up: every reply is about half a second slower.
- **Verdict:** decided after the call, not during it. Bolna reads the finished transcript and answers six fixed questions: caller name, purpose, a two line summary written to the owner as "you", what to do next in eight words or fewer, a verdict chosen from five allowed answers (spam, sales, delivery, personal, unsure), and a priority (high, medium, low).
- **Why after the call:** the agent's only job on the call is to be short and polite. Judging the caller is a separate step, so the agent never tells someone they are spam.
- **Call limits:** one follow up question at most, ask "are you still there?" after 7 seconds of silence and hang up after 12, hard stop at 60 seconds. The assistant is told to aim for under 45.

### 7. React Native shell or Kotlin screens
- **Options:** keep the 2024 React Native shell with Kotlin call handling underneath; or write the screens in Kotlin too.
- **Picked:** Kotlin for everything, using Android's own screen toolkit (Jetpack Compose).
- **Why:** the call handling has to be Kotlin either way. Three screens do not justify a second language, a bridge between the two, and several hundred extra packages. The 2024 project had about a thousand packages; this one has three direct dependencies.
- **Gave up:** reusing the 2024 screens, and any easy path to iOS (which could not do call screening anyway).

### 8. How results reach the app
- **Options:** the app asks Bolna directly (the Bolna key would sit on the phone); Bolna pushes each finished call to us; or a small server of our own fetches finished calls from Bolna and keeps a copy.
- **Picked:** our own small server, hosted on Cloudflare Workers' free tier. The app sends a private secret with every request for call data, and the server refuses any such request without it.
- **Why:** the Bolna key stays off the phone, the app keeps its history even if Bolna drops old calls, and it costs nothing.
- **Gave up:** calls appear when the app asks (open or pull to refresh), not pushed the instant a call ends. One secret is shared by every copy of the app, which is fine for one user and would need real sign in for many.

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

### 11. Priority, and telling the user the result
- **Options:** show only the kind of call (spam, sales, delivery, personal); or also rate how soon the user needs to know, and notify them.
- **Picked:** the AI rates each call high, medium or low. High shows a red "Urgent" tag in the app and a notification that pops up on screen with sound. Medium is an ordinary notification. Low (spam, sales) arrives silently.
- **Why:** after "Send to AI" the user otherwise hears nothing. Priority is judged by what the caller needs, not how urgent they claim to be, because scam callers always claim urgency. A rider waiting at the gate counts as high.
- **Gave up:** the notification waits inside the app for up to three minutes. If Android closes the app in that time, nothing is shown and the call is just in the list.

### 12. Live transcript and steering the AI mid call
- **Options:** show the conversation live and let the user tell the AI what to ask; or show the result when the call ends.
- **Picked:** result when the call ends, plus a "Call back" button.
- **Why:** Bolna shows a live transcript for browser test calls only. For a forwarded phone call its documentation lists no way to read or steer the call while it is running. A screened call lasts 15 to 27 seconds, so the result arrives almost as fast.
- **Gave up:** stepping in while the caller is still on the line. This would need our own voice pipeline in place of Bolna.

### 13. Playing back the recording
- **Options:** transcript only; or let the user hear the call.
- **Picked:** a play button on each call. The audio passes through our server.
- **Why:** a transcript can mishear a name or miss a tone of voice. Bolna already keeps a recording of every call at no extra charge. Fetching it needs the Bolna key, which must stay off the phone, so the server fetches it and hands the audio on.
- **Gave up:** nothing in money. The recording lives on Bolna, so it lasts only as long as Bolna keeps it.

### 14. Live transcript, by sitting in the language model's seat
- **Status:** merged into the main version on 26 Dec 2026 after it held up on real phone calls: the lines appeared in the app second by second and matched the voice platform's own transcript. Steering the AI mid call is still not possible.
- **What changed since entry 12:** Bolna still gives no way to read a running phone call. But it lets an agent use a "custom" language model: any web address that speaks OpenAI's protocol. Every time the caller finishes a sentence, Bolna sends that address the whole conversation so far and asks for the AI's next line.
- **Options:** build our own voice pipeline; or give Bolna our own server's address as the language model, have the server pass each question to a real model and hand the answer straight back, and keep a copy of the lines as they pass.
- **Picked:** our server in the language model's seat. The app shows a "Live" card on top of the call list and asks the server for new lines once a second, only while the app is on screen and a call is expected or under way. After "Send to AI" the app opens itself so the card is in view.
- **Which model answers:** with a custom model Bolna no longer supplies the model, so we must. Picked Qwen 3.8 (27B) on Groq's free tier, so there is no new bill. Three free models were tried with the assistant's real instructions: this one gave its first word in about 0.2 seconds, replied correctly in Hindi and English, and kept the privacy rules. One alternative repeated a name the caller had said, which the rules forbid; another returned nothing in Hindi.
- **A backup model:** Groq's free tier allows 8,000 tokens a minute, and each reply uses about 900, so one call can use it up. Two test calls ended with a model error that way. When Groq says "too many requests", the same model run by Cloudflare answers instead (free up to a daily allowance of roughly 250 replies, then it stops; it never bills).
- **What sitting in this seat also allowed:** two fixes that are not possible on `main`. Replies the caller talked over are taken out before the model is asked, because the model had started copying its own half sentences. And each reply is held back 0.7 seconds (1.4 when the caller has said three words or fewer), so a caller who pauses after their name can carry on. The app still shows the conversation exactly as it was said.
- **Where the lines are kept:** in a Durable Object (one small single-copy program with its own database, on Cloudflare's free plan), not in the key-value store the finished calls use. The key-value store can be up to a minute behind after a write, which is too slow for a live view.
- **Gave up:**
  - The replies now come from a different model than on `main` (Qwen instead of GPT-5.4 mini). If the AI sounds worse in Hindi or English, this is dropped.
  - Every reply makes one extra hop through our server. On a laptop the hop added about 13 thousandths of a second; the real figure is in `NUMBERS.md` once measured.
  - A free tier has limits on requests per minute and per day. Fine for one person; not for many.
  - The AI's opening line and the caller's first sentence only appear together, once the caller has finished that first sentence, because that is the first time Bolna asks the model anything.
  - The server cannot tell the moment a call ends. The card stays for up to 45 seconds after the last line.
  - Only one live call is kept at a time, and it is replaced by the next.

### 15. What the assistant says, and what it hands back
- **Options:** a fixed script (ask who and why, say a set goodbye); or let it ask the one follow-up that fits the caller and close by repeating what it heard.
- **Picked:** the second. A rider is asked where they are waiting, an urgent caller which number to call back, a friend whether to pass anything on, and a sales caller nothing. The closing line says the key detail back, using the caller's name. After the call the app also shows a short "what to do" line, such as "Go to the gate now".
- **Why:** the fixed script worked but felt like a voicemail. Saying the message back tells the caller it was heard, and the "what to do" line saves the owner reading the summary to decide.
- **Gave up:** calls run a few seconds longer, and there is one more thing the after-call model can get wrong. It is told never to suggest sharing an OTP or paying anyone.

### 16. Who ends the call
- **Found:** the voice platform does not hang up by itself. It gives the language model an "end call" button and waits for the model to press it after its goodbye. The free model said goodbye and never pressed it. If the caller stayed on and said "okay", the assistant answered "Goodbye" again, and again, until the 60 second limit.
- **Options:** go back to the platform's own model, which presses the button; plead with the free model in its instructions; or have our server press the button by rule.
- **Picked:** the server presses it. When a reply ends in a goodbye, in English or Hindi, the server adds the button press to the end of that reply. If the caller speaks after the goodbye, the server answers with the press alone and does not ask the model.
- **Why:** a rule cannot forget. It keeps the free model and the live transcript, and it was checked with a test caller who never hangs up: 62 seconds before, 18 after.
- **Gave up:** the rule looks for a goodbye word at the end of the reply. If the model ever closes without one, the call waits for the caller to hang up or for the time limit.

### 17. How the app looks
- **Options:** keep the plain first version; a light theme; or a dark theme.
- **Picked:** dark, in one palette across the icon, popup, notification and screens: near-black pages, a glow that runs indigo to crimson to amber on the summary card and the logo, amber for the one main button on each screen, and an icon for each kind of call. The list opens with the day at a glance and filter chips. A call's page adds Text and Save beside Call back.
- **Why:** the first version was plain text on cards. It worked, but it did not look like something a person would choose to keep on their phone. Dark suits a screen that is mostly glanced at for a second, often at night, and lets the few coloured things (urgent, the main button) stand out.
- **Gave up:** the app ignores the phone's own light or dark setting. The icons are drawn in code, so no icon library was added.

### 18. A second pass on the look, and the shape of the app
- **Options:** polish the version from entry 17; or start the screens again with stricter rules.
- **Picked:** start again. The app is black, white and three greys. The gradient appears in only four places: the logo, the Send to AI button, the outline of a live call and the ring round a call that needs you now. Amber marks "needs you", green marks a permission that is on, and nothing else is coloured. Lists are plain rows with hairlines, not cards. Headings use the phone's own display typeface (Google Sans on a Pixel). The app has three tabs: Calls, Assistant (what callers hear, how she behaves, call forwarding, try the popup) and Settings (the four permissions, notifications, what is kept where). The first run is a seven-page introduction that asks for one permission per page with its reason. The popup is one dark sheet: the number set large, one gradient button, "Not now" underneath. The logo is an S drawn as one stroke in the gradient on a black tile, picked from three options on the phone.
- **Why:** the earlier look had six accent colours, cards inside cards and a decorative panel taking the top third of the list, so nothing stood out. When colour is rare, the one coloured button on the popup is obviously the thing to press.
- **Gave up:** the summary of the day as a panel (it is now one sentence under the title). The typeface falls back to the standard one on phones that are not Pixels, so headings look a little different there. The popup's call flow is unchanged, but the new look was checked with the preview only, not yet on a real incoming call.

### 19. How much a call's page shows
- **Options:** everything about the call in sections down the page; or the answer first and the rest folded away.
- **Picked:** the answer first. A call's page is who rang, what to do, one or two lines of what they said, and Call back, Text, Save. The recording and the conversation sit behind one row, "Hear or read the call", closed until tapped. The separate Details section is gone: the kind of call and the number moved into the line under the name, and the urgency is already the amber line.
- **Why:** the page said the same thing three times, and gave the recording and transcript, which are checked rarely, half the screen. The same pass cut text that explained the obvious across the tabs and the popup, and added three drawn pieces: the caller's initial in the round mark, a moving waveform for the assistant's voice, and a small drawing of the popup in the introduction and the empty list.
- **Gave up:** the conversation is one tap further away. The waveform is a fifth place the gradient appears.

### 20. Checking a time a caller asks for
- **Options:** leave it (the assistant only takes messages); sign in to Google and read the calendar from the server; or read the calendar that is already on the phone.
- **Picked:** the phone's own calendar, as an optional switch on the Assistant tab. The phone sends the server only the start and end of each busy stretch for the next week: no titles, places or people. It sends them when the app opens and again at the moment Send to AI is tapped. When a caller names a time, the server asks a model one side question ("which time is the caller asking for?"), works out by plain arithmetic whether that hour is clear, and tells the assistant what to say: "that should work, I'll let him know and he'll confirm", or "that time may not work, would 9 pm suit you instead?". After the call, the call's page shows the time asked for, whether it is clear, and a tap adds it to the calendar.
- **The privacy limits:** the assistant never says why a time does not work, never confirms or books, never says when the owner is free or busy beyond the one other time it offers, and does none of this for sales callers. The busy list is never shown to the model that speaks: it is told only the verdict on the one time the caller named.
- **Why:** no Google sign-in, no new account or key, and Android's calendar already expands repeating events. Doing the comparison in code came from a test: asked to compare times itself, the free model called a clear time taken and offered alternatives that were also taken.
- **Gave up:** a caller can still learn, one time at a time, whether single hours work, so "0 facts shared" is no longer strictly true when this is on. It only knows calendars synced to this phone. All-day entries and events marked free are ignored. The side question adds a pause before the assistant answers (see NUMBERS.md), and if it takes over 2.5 seconds the assistant just says it will pass the time on. India time is assumed. The laptop server does not have this, only the hosted one.

### 21. Calls that reach the AI without the tap
- **The gap:** forwarding is set at the network for busy, unanswered and unreachable. So a caller reaches the AI not only when Send to AI is tapped, but also when the call is declined or rings out. "Not now" only closes the popup. In those cases the call appeared in the list silently: no notification, no live view.
- **Options:** leave it; rename "Not now"; or have the app wait for a result after any unknown call that ends unanswered.
- **Picked:** wait for the result. The app watches how each unknown call ends. If the phone stops ringing without being answered and without the tap, it waits for the AI's result and notifies, and the Calls tab shows the live conversation if the app is open. It does not open the app by itself, because nobody asked it to.
- **Why:** a call that was ignored may be the urgent one, and it should not depend on opening the app to find out.
- **Gave up:** the app cannot tell a declined call from one the caller gave up on. Then nothing reaches the AI, and the Calls tab shows "Connecting the caller" for up to a minute and a half before giving up. Needs the phone-state permission already asked for in setup. Not yet tried on a real call.

## Tested on the phone

Google Pixel 8a, Android 17 (API level 37), security patch October 2026. Carrier: Airtel. Tested 25 Dec 2026.

| What | Result |
|---|---|
| Popup over an incoming call, phone unlocked | Works |
| Popup with the phone locked and the screen off | Works |
| "Send to AI" ends the ringing call | Works. Android's end call function returned true. |
| Airtel forwards the ended call to the virtual number | Works. The AI answered, and the caller's own number came through. |
| Result notification after "Send to AI" | Works. Arrived about 40 seconds after the call began. |
| Urgent call: pop up notification with sound, and a red "Urgent" tag in the app | Works. A caller who said it was urgent was rated high. |
| English opening, then replies in the caller's language | Works. The AI switched to Hindi on the caller's first Hindi sentence. |
| Caller speaks over the AI mid sentence | Works. The AI stopped talking both times. |
| Caller speaks over the opening line | Does not interrupt. Bolna plays the opening line to the end. |
