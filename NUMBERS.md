# Numbers

Measured on a Google Pixel 8a (Android 17) on Airtel. Small sample: treat these as first readings, not averages.

| Measure | Value | How it was measured | Date |
|---|---|---|---|
| Time from tapping "Send to AI" to the AI's line being reached | Under 1 second | App log time of the tap against Bolna's start time for the forwarded call. One call. | 25 Dec 2026 |
| Length of a screened call | 15 to 27 seconds | Three real forwarded calls | 25 Dec 2026 |
| Cost of a screened call | 3 US cents | Bolna's charge, the same on all three real calls. Rupee figure to be added at the day's exchange rate. | 25 Dec 2026 |
| Cost of a browser test call (18 to 29 seconds) | 2.75 US cents each | Bolna's charge, six test calls | 25 Dec 2026 |
| Fixed cost | 5 US dollars a month | Rent for the virtual number | 25 Dec 2026 |
| Priority on seven written transcripts (no call placed) | 7 of 7 | `node tests/verdict-dryrun.mjs` | 25 Dec 2026 |
| Verdict on eight written transcripts (no call placed) | 8 of 8 | `node tests/verdict-dryrun.mjs` | 25 Dec 2026 |
| Scripted spoken calls with the right verdict | 16 of 20 | `node tests/scripted-calls.mjs`: a second voice agent phones the virtual number and speaks 20 caller parts in English, Hindi and a mix. 26 Dec 2026, before the assistant was slowed down | The callers are scripted and synthetic, not people |
| Scripted spoken calls with the right priority | 15 of 20 | Same run | |
| Why the scripted calls missed | In 5 of the 7 calls with a miss, the assistant closed before the caller gave their reason. The other two were judgement calls: an urgent work call rated medium, and a caller who refused to give a name marked unsure, not spam | Read from each call's transcript | This led to the longer wait before replying (decision 6) |
| Length and charge of a scripted call | 17 seconds and 3 US cents on average | Same run; Bolna's charge for the assistant's side | Bolna bills in 30 second blocks |
| Scripted spoken calls after the listening and hang-up fixes: right verdict | 21 of 21 | `node tests/scripted-calls.mjs`, the same 20 callers plus one who never hangs up. One run, on the free language model | 26 Dec 2026 |
| Same run: right priority | 21 of 21 | Same run | 26 Dec 2026 |
| Same run: length and charge of a call | 22 seconds and 2.7 US cents on average (13 to 34 seconds) | Bolna's charge for the assistant's side | 26 Dec 2026 |
| Same run: who ended the call | The assistant in 10, the test caller in 11 | Bolna's record of each call. Before the fix the assistant never ended a call when the caller stayed on: it ran to the 60 second limit | 26 Dec 2026 |
| Same run: times the assistant started to speak and was talked over | 12, across the 21 calls | Counted from the transcripts: assistant lines that stop mid-sentence with the caller carrying on | 26 Dec 2026 |
| Real forwarded calls with a sensible verdict | 2 of 3 | The first was marked "unsure" and led to the rule change below. The two after it were right. | 25 Dec 2026 |
| Real forwarded calls with a sensible priority | 2 of 2 | One ordinary (medium), one where the caller said it was urgent (high) | 25 Dec 2026 |
| Time from the call starting to the result notification | About 40 seconds | App log, one call of 19 seconds | 25 Dec 2026 |
| Live transcript: delay our server adds before the AI's first word | About 13 thousandths of a second, on a laptop | `node tests/live-proxy.mjs`: 40 requests straight to a pretend language model against 40 through our server run locally. Not a real call and not over the internet: the real figure will be higher and is not measured yet. | 26 Dec 2026 |
| Live transcript: time for a new line to be readable by the app | 10 to 15 thousandths of a second after the AI finishes the line, on a laptop | Same test, three turns | 26 Dec 2026 |
| Calendar check: arithmetic and wording rules (no call, no network) | 24 of 24 | `node tests/calendar.mjs` | 26 Dec 2026 |
| Calendar check on the hosted server, written callers, invented busy stretch | 6 of 7 replies right: taken time (offered the next clear one), clear time, an agreed alternative, a seller (no verdict), Hinglish twice. The miss: one Hinglish try where the side question ran out of time, so the assistant only said it would pass the time on | Requests sent straight to the server as the voice platform sends them. No phone call placed, so not yet heard on a real call | 26 Dec 2026 |
| Calendar check: time to the assistant's reply in that run | 3 to 7 seconds, once 12 | Same run. The main model's daily allowance was used up, so replies came from the slower backup model; a normal day should be faster, not measured | 26 Dec 2026 |
| Free allowance of the main language model | 100 requests a day | The service's own refusal message. A call uses about one request per caller sentence. Past 100 the backup model answers | 26 Dec 2026 |

## Notes
- The first real caller gave her name and said she just wanted to talk. The verdict rule treated "no reason given" as unsure. The rule now counts a named caller with nothing to sell as personal. The written check has a case for this.
- Not measured yet: how long the caller waits in silence between the call being cut and the AI speaking, as heard on the caller's phone.
- 26 Dec 2026: the after-call questions moved from GPT-4.1 mini (retired by Bolna on 31 Dec 2026) to GPT-5.4 mini. The written check was re-run on the new model: 8 of 8 verdicts, 7 of 7 priorities. Cost per call on the new models is not measured yet.
