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
| Scripted spoken calls with the right verdict | Not run as a set yet | Web call page | |
| Real forwarded calls with a sensible verdict | 2 of 3 | The first was marked "unsure" and led to the rule change below. The two after it were right. | 25 Dec 2026 |
| Real forwarded calls with a sensible priority | 2 of 2 | One ordinary (medium), one where the caller said it was urgent (high) | 25 Dec 2026 |
| Time from the call starting to the result notification | About 40 seconds | App log, one call of 19 seconds | 25 Dec 2026 |
| Live transcript: delay our server adds before the AI's first word | About 13 thousandths of a second, on a laptop | `node tests/live-proxy.mjs`: 40 requests straight to a pretend language model against 40 through our server run locally. Not a real call and not over the internet: the real figure will be higher and is not measured yet. | 26 Dec 2026 |
| Live transcript: time for a new line to be readable by the app | 10 to 15 thousandths of a second after the AI finishes the line, on a laptop | Same test, three turns | 26 Dec 2026 |

## Notes
- The first real caller gave her name and said she just wanted to talk. The verdict rule treated "no reason given" as unsure. The rule now counts a named caller with nothing to sell as personal. The written check has a case for this.
- Not measured yet: how long the caller waits in silence between the call being cut and the AI speaking, as heard on the caller's phone.
- 26 Dec 2026: the after-call questions moved from GPT-4.1 mini (retired by Bolna on 31 Dec 2026) to GPT-5.4 mini. The written check was re-run on the new model: 8 of 8 verdicts, 7 of 7 priorities. Cost per call on the new models is not measured yet.
