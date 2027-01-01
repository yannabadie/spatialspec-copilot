![A docking module near the edge of a coffee table, in PICO Emulator 6.3.1, under a red sign: NOT HERE. The answer is right. The place is not. The black box would go 6.5 cm past the usable edge: that piece is red, and a white arrow shows which way to slide the module. Above, the words: The AI proposes. The ruler decides.](docs/pictures/cover.jpg)

# SpatialSpec Copilot
**AI says yes. Your table says: NOT HERE.**

A five-part docking module stands on your own coffee table, at true size. It fits. But the cable beside its black box needs 30 mm to bend, and it has 19.5.

Pull the box, and the number follows your hand. Or say what must be possible: "A gloved hand must fit between the black box and the blue column." The AI chooses how much room a hand needs, and proposes a move in millimetres. The app measures that move on your table. Too close to the edge, it answers `NOT HERE`: the answer is right, the place is not. Slide the module, and the same answer passes.

It is made for a design reviewer. Before you approve a change, you see at true size whether the gaps are right, and whether the module still has room where it stands.

**[Watch the film (2:29)](https://youtu.be/_UdEU0-RAFw) · [Install the app](https://github.com/yannabadie/spatialspec-copilot/releases/tag/v1.2) · [Guide for judges](docs/JUDGE-TEST-GUIDE.md) · [Privacy](PRIVACY.md)**

Made for the Pico Space Program, in Kotlin, with PICO Spatial SDK 6.3.4. Tested in PICO Emulator 6.3.1 only: no physical headset has run it yet.

## Try it

No account and no key. Once the app is installed, these steps need no network. You need:

- PICO CLI 1.0.0 or later, on [Node.js](https://nodejs.org) 20 or later: `npm install -g @picoxr/pico-cli@1.0.1`;
- PICO Emulator 6.3.1, open;
- `SpatialSpec-Copilot-v1.2-release.apk`, from the [v1.2 release page](https://github.com/yannabadie/spatialspec-copilot/releases/tag/v1.2).

In the folder of that file:

```bash
pico-cli emulator config set background livingroom_day
pico-cli camera reset
pico-cli app install SpatialSpec-Copilot-v1.2-release.apk --replace
pico-cli app launch com.yannabadie.spatialspeccopilot
```

1. Press **Place it on my table**, then **Allow**, and look down, with the mouse or with this command. The sign says `2 gaps are too small`.

   ```bash
   pico-cli camera move --text "turn right 12 degrees then look down 50 degrees"
   ```

2. Hold the mouse button down on the black box, and pull it slowly to the left. At 30 mm, its number turns green.
3. Press **Start again**, then take the blue column, and slide the whole module to the left until it stops. Press **Replay a recorded answer**, then the first sentence. The sign says `NOT HERE`: the box would go past the edge of the table.
4. Slide the module the way the arrow shows. The app measures the same answer again on the way, until `This answer works`. Press **Apply**.
5. Press **Start again**, **Replay a recorded answer**, then **Ask for too much: 110 mm**. The sign says `This cannot be done`: this design can give 83 mm, and there is no **Apply** button.

To ask the AI yourself, press **Close**, then **Ask the AI**. Read what will be sent, press **Turn on**, then press a sentence or write your own. If the sentences come at once, the AI is already on. [The guide](docs/JUDGE-TEST-GUIDE.md#ask-the-ai-yourself) says what to expect.

## Same module, another table

The app measures the module against the table under it. On the coffee table of the living room, and on the table of the museum, it fits. On the side table of the bedroom, 32 cm wide, the sign says by how much it does not, and the app offers to show only the two parts in conflict, at 65% of true size. [How to change rooms](docs/JUDGE-TEST-GUIDE.md#two-more-rooms).

The switch **Engineer's tools**, at the foot of the card, goes further: exploded views and cuts that stay inside the edge of each table, the exact request and answer, and the report of what was approved. [The buttons](docs/REFERENCE.md).

## Can you trust the answer?

![A green sign: This answer works. A green frame shows where the black box would go, 100.0 mm from the column and 25.0 mm from the LiDAR. The card says: Not moved yet.](docs/pictures/proposal.jpg) ![A red sign: This cannot be done. The card says: You asked for 110 mm. 83.0 mm is the most this design allows. There is no Apply button.](docs/pictures/refusal.jpg)

*Two recorded answers of Gemini, measured again by the app, in PICO Emulator 6.3.1.*

The app never takes Gemini's word. It reads the answer in a strict format, applies the moves to a copy of the original layout, and measures again both gaps and every distance that the answer gives, with the same code as without Gemini. It refuses an answer that misses one of these distances, forgets one that the app can read in your sentence, leaves the limits of the design, or makes a short gap shorter.

We tested this with 30 sentences, sealed before the test and sent once each. The sentences and the raw answers are not published. The app accepted 23 of the 24 requests that the design allows, and none of the 6 that it does not. Six is few: the true rate of wrong acceptances could still be as high as 39% (95% confidence). Half of the answers came within 16.5 seconds, 95% within 20.9.

The three sentences ready on the card have no number: the AI has to choose one. The card says it first: `The AI assumed 100 mm for a gloved hand.` On 28 December 2026, we sent each of them six times, and gave the 18 answers to the checks of the app. On the coffee table of the emulator, they accept all 18 in the place where the module arrives, and refuse all 18 at the left edge.

One thing the app cannot check is the meaning of your sentence. If Gemini measures the wrong pair of parts, the numbers can still pass. So read what the AI assumed, and look at both gaps on the module, before you press **Apply**. [What else can go wrong](docs/LIVE-COPILOT-DEMO.md#what-can-go-wrong).

## How AI agents built it

AI agents wrote the app, and one person directed them: [what that person decided](docs/ENGINEERING-NOTES.md#what-the-person-decided). One agent wrote, another reviewed, a third ran the app in the emulator, each in its own git worktree. Every test was green, and the app was still wrong. Five of the 17 problems they caught in each other's work:

- The outline of the table was drawn 25.6 cm off. An agent saw it by checking screenshots against the room's own data: the television and the table.
- "Do not apply Rev B" applied Rev B.
- A debug build sent Gemini the answer that it was supposed to find.
- Screenshots of an empty room were given as proof of a clean install.
- In the bedroom, the module lost its table after 23 seconds.

[If you open only three](docs/agent-workflow-logs/SUMMARY.md#if-you-open-only-three) · [The 17 problems, each with its trace](docs/ENGINEERING-NOTES.md#how-the-agents-built-and-checked-it--what-the-loop-found) · [Which model did what](docs/ENGINEERING-NOTES.md#ai-tools--models-disclosure) · [The dated logs](docs/agent-workflow-logs/SUMMARY.md)

## What it does not do

- It has not run on a headset. Depth sensing, optics, hands and sound still have to be checked on a real one.
- The open hand on the white arrow is a flat drawing ([`MainMarksRig.kt`](app/src/main/java/com/yannabadie/spatialspeccopilot/content/MainMarksRig.kt#L73)). It shows where to take the module: it is not a hand that the app tracks. In our tests, the hand that pulled and slid was the simulated one of the emulator.
- It checks two gaps, and the distances that Gemini writes down or that the app can read in your sentence, not every tolerance. The cable is a rule, not a drawn part.
- It knows this module only, and does not read CAD files yet.
- With the AI on, the app talks to our relay on Google Cloud, which limits calls and spending. Everything else works without a network.

## The file, and what was checked

| | |
|---|---|
| File | `SpatialSpec-Copilot-v1.2-release.apk`: version 1.2 (`versionCode 3`), 34,199,722 bytes, signed on 29 December 2026 |
| SHA-256 | `fbf02509be61e20eff210f294a19809f33b1fa6572e5e2db0a0d7fba6c7983cd` |
| Source | commit `4debb56` of our development history. This public repository has a history of its own |
| Tests | 775 on the debug build, 776 on the release build, 166 on the relay. No failure on 29 December 2026 |
| Scripted walkthrough | [`judge-walkthrough.sh`](scripts/judge-walkthrough.sh) passes in the three rooms, on a debug build of the same commit: [19 captures and the journal](docs/evidence/judge-walkthrough/README.md). No request to Gemini |
| Where it ran | PICO Emulator 6.3.1 only. No physical headset has been tested |

[What was run, on which build](docs/submission/APK-RELEASE-NOTES.md#release-notes-12) · [What is new in 1.2](docs/v12/RELEASE-NOTES-1.2.md)

## Where to look

| To see | Open |
|---|---|
| How the app finds and measures the table | [`SceneSurfacePlacement.kt`](app/src/main/java/com/yannabadie/spatialspeccopilot/scene/SceneSurfacePlacement.kt) |
| How it checks an answer from Gemini | [`ProposalVerifier.kt`](app/src/main/java/com/yannabadie/spatialspeccopilot/copilot/ai/ProposalVerifier.kt) |
| Exactly what is sent to Gemini | [`AiRequestSerializer.kt`](app/src/main/java/com/yannabadie/spatialspeccopilot/copilot/ai/AiRequestSerializer.kt) and [the format](contracts/change-request-v1/) |
| What the card and the sign say at each step | [`MainScreen.kt`](app/src/main/java/com/yannabadie/spatialspeccopilot/content/MainScreen.kt) |
| The relay, which keeps our Google Cloud access out of the app | [`relay/`](relay/) |
| How to run the 775 app tests and the 166 relay tests | [Build and test](docs/ENGINEERING-NOTES.md#build--test-locally-macos-apple-silicon) |
| The buttons, the commands and the log lines | [`docs/REFERENCE.md`](docs/REFERENCE.md) |
| The measurements, the limits and the decisions | [`docs/ENGINEERING-NOTES.md`](docs/ENGINEERING-NOTES.md) |

[Apache License 2.0](LICENSE) · [Third-party notices](THIRD-PARTY-NOTICES.md)
