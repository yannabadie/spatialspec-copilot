# Gemini proposals: how they work, what was tested and what can go wrong

The app works without Gemini and without a network. If you turn the AI on, you say what must be possible, Google's `gemini-4-neon` proposes a move, and the app checks that move on the device. The signed v1.0 release has no Gemini client and no network permission. To try it, follow the [guide for judges](JUDGE-TEST-GUIDE.md#ask-the-ai-yourself).

## How it works

1. **You turn it on.** The AI is off by default. `Ask the AI` first says what each sentence takes with it and to whom, and how long Google may keep it. `Details` gives the rest and the address of the [privacy policy](../PRIVACY.md). The app remembers your choice until you press `Turn off the AI`, under the sentences.
2. **You press a ready sentence, or write your own** (up to 200 characters). One press on a ready sentence sends it. None of the three has a number: the AI has to choose how much room is needed.

   | Ready sentence | What the AI has to choose |
   |---|---|
   | A gloved hand must fit between the black box and the blue column. | The room for a hand |
   | Someone must be able to lift the lid of the box. | The room above the box |
   | Everything shakes at launch. Give both gaps some margin. | The margin of each gap |

3. **It may move two parts.** The black box (the avionics bay): up to 90 mm left or right, 70 mm down, 100 mm up. The LiDAR: up to 8 mm up. The foot, the column and the radiator never move. Among the engineer's tools, `Bracket only` keeps the box within 12 mm.
4. **The request goes over HTTPS** to the project's relay on Google Cloud Run ([`relay/`](../relay/)). It holds your sentence, the size and position of the five parts, the two clearance rules, how much may change and the size of the table. No image, no sound, no device identifier. The relay checks it, applies its limits and asks `gemini-4-neon` on Vertex AI. The instructions given to the model are in [`contracts/change-request-v1/`](../contracts/change-request-v1/). With `Engineer's tools` on, `What will be sent` shows the exact request.
5. **The app checks the answer.** An answer that does not match the `ChangeRequest` v1 format exactly is discarded. The app then recomputes every clearance with the engine of the offline cases, starting from the original layout.
6. **You decide.** The card says first what the AI assumed, then the moves. A bright frame shows where each part would go; a part that stays has none. Nothing moves until you press `Apply`: the part then goes to its frame in half a second.
7. **You can change the number.** `Too tight? Say how much.` writes the sentence again with the length that the AI assumed. Change it, and ask again.

The app refuses a proposal that:

- moves a part beyond its limits;
- contains neither a move nor a distance, for example after a view command;
- misses one of the distances that it read in your sentence or chose itself or, when it has none, fixes none of the clearances that are too short;
- makes an existing clearance that is already too short even smaller;
- leaves a distance written in your sentence without an answer;
- does not fit on your table;
- would pass the edge of your table from the place where the module stands.

| Sign above the module | With the engineer's tools | Meaning | `Apply` |
|---|---|---|---|
| `This answer works` | `VERIFIED · all clearances pass` | The distances of the answer and the two existing rules pass | Yes |
| `1 gap is too small` | `PARTIAL · existing rule still short` | The distances of the answer pass, but an existing rule is still too short | Yes |
| `NOT HERE` | `NOT HERE · nothing was changed` | The answer is right, but the module stands too close to the edge of the table for it. A red piece shows what would go past the edge, and by how much. Slide the module: the app measures the same answer again on the way, without a new request | No, until it fits |
| `This cannot be done` | `REJECTED · nothing was changed` | At least one check failed. The card says which one and, for a distance, the most that this design allows | No |

**The table can say no to a right answer.** The app keeps 5 cm free along the edge. The recorded answer to the first sentence moves the black box 80.5 mm out. At the left edge of the coffee table, that is 6.5 cm past this usable edge, and 1.4 cm past the table itself. The answer is measured again at each step of a slide. `Apply` counts only for the place where the module has stopped: the app refuses a verdict that was measured anywhere else.

After a sentence that asks only for a view, such as a cut, there is nothing to verify: the app proposes nothing, and says so. Views are among the engineer's tools.

The sign-off file uses schema 2.1 as soon as the session contains a Gemini proposal, live or recorded. It records the source, the model, the level, the moves, the rules, the verdict and the reasons for a refusal.

## What uses the network

Field by field, and with what is kept and for how long: the [privacy policy](../PRIVACY.md).

| Action | Network |
|---|---|
| Placement, pulling and sliding, diagnosis, export, `Same sentence offline`, recorded answers | None |
| `Turn on`, after the consent text | One check that the relay is available, without any sentence. A relay that nobody used for a while needs about 12 s to start; the app waits up to 35 s |
| A press on a sentence, or on `Ask the AI` beside the field | One request |
| Sliding the module while an answer is open | None: the app measures the same answer again |
| `Cancel` | Closes the connection. A request that has already left finishes on the relay and counts against the limits |
| `Turn off the AI` | Cancels a request on its way, as `Cancel` does, then none: every request passes one gate in the app, which is shut while Gemini is off (`ConsentGate`, `GeminiOffTest`) |

Requests go over HTTPS; only a debug build can also use a test relay on `127.0.0.1`. The app never retries by itself and stops waiting after 55 s: a relay that was asleep needs about 12 s to start, then gives the model 35 s. The relay application does not log the sentence or the IP address, and uses the address only to limit abuse. Cloud Run writes its own request logs, which contain the address: they are excluded from storage, but 15 were kept from the first minute after deployment on 22 December, before the exclusion took effect. See [section 3.1 of the relay runbook](../relay/RUNBOOK.md#31-wait-for-the-exclusion-before-opening). Google may store the request and the answer for up to 30 days to check for abuse; if its filters flag them, people at Google may read them. Do not type personal or confidential information.

| Message on the card | With the engineer's tools | Cause |
|---|---|---|
| `No network. Nothing was changed.` | `Gemini unavailable — no network. Nothing was changed.` | No connection. On the emulator, check airplane mode first |
| `Our server does not answer.` or `Our server cannot be checked.` | `Gemini unavailable — service unreachable.` | The relay is stopped or cannot be reached. The second message asks whether the date of the headset is right |
| `Too many requests. Try again in … min.` | `Too many requests — try again in … min.` | More than 5 requests in 10 minutes or 20 in a day from your network address, without a judge code |
| `All live answers of today are used.` or `… of this demo are used.` | `Gemini unavailable — today's demo quota is used up.` or `… the demo quota is used up.` | The daily or total limit of the demo is reached |
| `No answer in time.` | `Gemini unavailable — timed out after 35 s.` or `… after 55 s.` | The model or the connection was too slow |
| `The answer could not be read.` | `Gemini proposal failed validation — discarded.` | The answer did not match the expected format |

After a message that lasts, such as `No network.`, the three sentences replay their recorded answers, and the card says it: `These answers work offline: press one.` `Try live again` goes back to live answers.

## What was tested

The blind test and the emulator trial ran on 22 December 2026 with the relay on Google Cloud Run and `gemini-4-neon`. Together with the development trials that came before them, they cost $2.11, paid with Google Cloud credits.

### Blind test

30 sentences were sealed before the run, then sent once each through the relay, without any retry. The app's own parser and verifier judged the answers.

| Measure | Result |
|---|---|
| Answers in the exact format | 30 of 30, none truncated |
| Right pair of parts and right axis | 30 of 30 |
| Feasible requests accepted | 23 of 24. Gemini declined the other one |
| Impossible requests accepted | 0 of 6 |
| Response time | median 16.5 s, 95% under 20.9 s, from 9.8 to 24.2 s |
| Cost | $0.905 in total, $0.030 per request on average |

How far these numbers go:

- Six impossible requests is a small sample. With 0 accepted out of 6, the true rate could still be as high as 39% (95% upper bound).
- The way the app reads distances in a sentence was corrected twice after the run. On 23 December the 30 stored answers were judged again with the corrected code, without a new call to Gemini: every verdict was the same.
- The sentences and raw answers are not published. A second sealed set has not been used.

### Emulator trial

An AI agent that had not built the app ran a debug build on PICO Emulator 6.3.1, with the sound muted. All 10 steps passed: cold install, offline route without any request, live `VERIFIED` proposal with `Apply` and export (`5/5 PASS`, schema 2.1), live refusal without `Apply`, airplane mode, recorded answer, network back without a restart, `Cancel`, `HOME` while waiting, and logs. It took 5 live calls ($0.15). There was no crash, and no sentence in the logs.

The trial found one real defect: `Ask Gemini` was squeezed by its neighbours until its label disappeared. The buttons were stacked at full width the same day and checked again in airplane mode, with the three recorded answers readable.

### Live requests since

From 25 to 27 December 2026, the two sentences that the guide of v1.1 gave were sent five times each from PICO Emulator 6.3.1. They are those of `REC-1` and `REC-3`, [below](#recorded-answers). Gemini met the first sentence each time: `VERIFIED`, then `Apply`. The second one was `REJECTED` each time, with `best possible 83.0 mm`. The ten answers took from 13.9 to 21.5 s.

| Build | Requests | Answers in |
|---|---|---|
| The signed v1.1 APK, 27 December, for a film of v1.1 that was [never put online](FILM.md#the-film-of-version-11-december-2026) | 2 | 15.0 and 13.9 s |
| Test builds signed with the release key, 25 and 26 December | 6 | 14.9 to 18.9 s |
| A debug build, 25 December | 2 | 21.5 and 14.0 s |

### Sentences without a number

On 28 December 2026, twelve sentences without any number were sent through the relay, then the three that the card now offers five times more each. These answers were judged by the app's own code, on the coffee table of the emulator's living room.

| Ready sentence | Answers | What the AI assumed |
|---|---|---|
| A gloved hand | 6 | 50 mm three times, 60, 75 and 100 mm |
| The lid of the box | 6 | 50 mm five times, 60 mm once |
| The launch | 6 | 10 mm more for each gap, six times |

- **Where the module arrives**, the app accepts the 18 answers.
- **At the left edge of the table**, it refuses the 18 for the place alone: `NOT HERE`. The box would go from about 1 to 6.5 cm past the usable edge.
- **Response time**: median 19 s, from 14 to 26 s. Cost: $0.65 for the 18.
- **One of the twelve sentences does not work**: for "A dust cap will go under the LiDAR.", the AI chose two parts that no allowed move separates. The app refused the answer.

### Not tested

- A physical headset.
- On the signed v1.1 APK: `Cancel`, `HOME` while waiting, and a live request after the network comes back. They were tried on the debug build of 22 December. [What was run on which build](submission/APK-RELEASE-NOTES.md#release-notes-11).
- A real move to the background: on this emulator, `HOME` opens a system dialog and the app stays in front.

## What can go wrong

**The check proves the geometry, not the meaning.** The app verifies the distances Gemini wrote down, on the pair of parts Gemini chose. It cannot tell that Gemini chose the wrong pair. For example, if Gemini answers "Give the avionics bay at least 45 mm from the core" with 45 mm between the LiDAR turret and the bay, the proposal can be `VERIFIED` while the gap to the core is only 31.5 mm. The blind test showed no such mistake, but nothing in the app prevents it. Read what the AI assumed, and look at both numbers on the module, before you press `Apply`. With the engineer's tools on, `What Gemini understood` names the two parts.

**A length that the AI chose is only its opinion.** "A gloved hand" gave 50, 60, 75 and 100 mm. The app measures whether the box leaves that room, not whether a hand needs more. That is what `Too tight? Say how much.` is for.

**The app reads distances from a fixed list of phrasings.** It extracts the distances from your sentence to make sure that each one has an answer, but it does not understand English in general. The safe form is one minimum per clearance, in digits: "at least 45 mm".

| You write | What the app does |
|---|---|
| `at least 45 mm`, `greater than 45 mm`, `> 45` | Reads a minimum of 45 mm |
| `at most 45 mm`, `under 45 mm`, `10 mm maximum`, `must not be greater than 45 mm` | Stops before sending: maximums are not supported |
| `at least forty-five mm`, `30-45 mm`, `at least 1/2 inch`, `4 in above the bay`, more than four distances | Stops before sending. Use digits, and `inch`, `inches` or `"` for inches |
| `The minimum is 110`, `at least about 110`, `Keep 110 between the bay and the core` | **Misses the distance** |
| A misspelled unit: `at least 4 inche`, `at least 11 centimters` | **Reads millimetres**: 4 mm, 11 mm |
| Some negations: `must never be greater than 40 mm`, `cannot be greater than 40 mm`, `shouldn't exceed 40 mm`, `rather than 45 mm` | **Takes a maximum for a minimum** |

In the last three cases, a wrong answer from Gemini can still be `VERIFIED`.

**Some good answers are refused.** The app does not know what "it" refers to, so a correct answer to "Lower it 21 mm" is refused; "Lower the bay 21 mm" works. The same happens with "Move the bay 12 mm outboard please", which works without "please". "R1, 30 mm" is stopped before sending.

**Answers vary and take time.** Two identical requests can get different moves. Expect 10 to 25 seconds.

**The relay can be unavailable.** It has a daily and a total budget, and it will be switched off after the competition. The app then keeps everything except live proposals.

**Two display limits, with the engineer's tools on:**

- On a table that is too small, the app isolates the parts in conflict at 0.65x. `Float Stage` ends the isolation but keeps that scale: press `Scale +` until `1.00x`, or `Advanced` → `5. Reset Nominal Stage`.
- From some angles, the 3D label of a part can cross the Copilot panel.

## Recorded answers

Six answers of `gemini-4-neon` are stored in the app. They replay without a network, and without turning the AI on. They are not live, and the card says so with their date. The geometry check runs again each time.

| Answer | Sentence | Date | Verdict on the original layout |
|---|---|---|---|
| `ASK-1` | A gloved hand must fit between the black box and the blue column. | 28 December 2026 | `VERIFIED`: the AI assumed 100 mm |
| `ASK-2` | Someone must be able to lift the lid of the box. | 28 December 2026 | `VERIFIED`: the AI assumed 50 mm |
| `ASK-3` | Everything shakes at launch. Give both gaps some margin. | 28 December 2026 | `VERIFIED`: the AI assumed 10 mm more for each gap |
| `REC-1 · Both clearances met` | Give the avionics bay at least 45 mm of lateral clearance from the core and at least 30 mm of vertical clearance below the LiDAR dome. | 22 December 2026 | `VERIFIED` |
| `REC-2 · One rule still short` | Use the existing bracket play only: get at least 30 mm of bend room between the avionics bay and the core manifold. | 22 December 2026 | `PARTIAL` |
| `REC-3 · Out of reach` | Our wide-angle LiDAR needs at least 110 mm of vertical clearance above the avionics bay. | 22 December 2026 | `REJECTED`: 83.0 mm at best |

On the card, `Replay a recorded answer` offers the first three by their sentence, and the last one as `Ask for too much: 110 mm`. Among the engineer's tools, `Replay a recorded proposal` offers the three of 22 December (once the AI is on, the button is under `More`). `REC-2` was recorded with `Bracket only`.

## Historical proof (archived: PICO Emulator 6.2.1, private development history)

Gemini 4 Neon planned typed spatial actions; the app validated plans before applying them to the same reducer used by the offline Copilot. The recorded session used PICO Emulator 6.2.1, the debug APK, and Google's first-party Gemini 4 Neon endpoint on Vertex AI. The five plans and resulting spatial states were recorded on `2026-12-17T09:31:52Z` (Emulator 6.2.1, `USDZ PBR 5/5`, Vertex AI / `gemini-4-neon`); this historical record is kept in the archive, not in the current release flow. [Gemini 4 Neon reference](https://docs.cloud.google.com/gemini/platform/models/gemini/4-neon)

| Historical scenario | Verified result | In-app time |
|---|---|---:|
| Full clearance audit | Rev A, 45% separation, envelopes and both advisory pins | 8,032 ms |
| Isolate critical gaps | Avionics selected, 75% separation, −28° yaw | 8,171 ms |
| Thermal/avionics cut | X cut at 0 m datum with measurement pins | 11,077 ms |
| Simulate Rev B fix | All five parts pass, both critical margins +4.5 mm | 6,398 ms |
| Reset nominal stage | Rev A docked, section and overlays cleared | 9,911 ms |

The historical operating path was checked with the bridge stopped and with no bridge on cold launch. For the jury zero-key evaluation, use the [guide for judges](JUDGE-TEST-GUIDE.md) or the computed [offline route, step by step](REFERENCE.md#3-the-engineers-route-without-a-network-step-by-step) (`ALPHA`, `BETA`, `+5 mm TEST`).
