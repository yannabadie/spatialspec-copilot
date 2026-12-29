# SpatialSpec Copilot 1.2: release notes

One object, one sign, one card. The calculations are those of 1.1. What a person sees is new.

*29 December 2026. The file is `SpatialSpec-Copilot-v1.2-release.apk`, signed from commit `4debb56`: 34,199,722 bytes, SHA-256 `fbf02509be61e20eff210f294a19809f33b1fa6572e5e2db0a0d7fba6c7983cd`. The [APK notes](../submission/APK-RELEASE-NOTES.md#release-notes-12) say what was run on it. The app has run in PICO Emulator 6.3.1 only: no physical headset has been tested.*

Version 1.1 was signed two days earlier and never released on its own. If you know 1.0, the AI is new too: [what 1.1 added](../submission/APK-RELEASE-NOTES.md#release-notes-11).

## What is new

- **A first screen with one button.** The module stands in front of you, its two short gaps in red, and the card says **Place it on my table**. Then one sign and one card show one thing at a time. The panels of 1.1 wait behind one switch, **Engineer's tools**.
- **The gaps are drawn where they are**, each with its number: red when too short, green when right. `Pull` shows that the black box comes out. The number follows as it moves.
- **The table can say no to a right answer.** Near the edge, the sign says `NOT HERE`. A dashed line shows the usable edge, 5 cm inside the table. The piece that would go past it is red, with its length, for example `6.5 cm`, and a white arrow shows which way to slide the module. The app measures the same answer again on the way, without a new request. As soon as it fits, the sign says `This answer works`, and you can press **Apply**.
- **Three requests without a number**, ready to press, such as "A gloved hand must fit between the black box and the blue column." The AI chooses the distance, and the card says it first: `The AI assumed 100 mm for a gloved hand.` Their recorded answers need no network.
- **A refusal says how far the design goes.** For 110 mm under the LiDAR: `83.0 mm is the most this design allows: box 70 mm lower, LiDAR 8 mm higher.`

To see all this, [watch the film (2:06)](https://youtu.be/w9ysM4ugAxo). To try it, follow the [guide for judges](../JUDGE-TEST-GUIDE.md).

## What changes when you install it

- **It installs over 1.0 and 1.1.** We tried both on 29 December with a signed test build: the access to the room was kept, and after 1.1 the AI stayed on. Going back to an older version needs an uninstall, which deletes the app's data.
- **One more permission than 1.0: the network** (`INTERNET`), as in 1.1. It is used only after you turn on the AI. Then your sentence leaves only when you press it, or press **Ask the AI**. The card says what is sent, and the [privacy policy](../../PRIVACY.md) says the rest.
- **The buttons of 1.1 are still there.** Turn on **Engineer's tools**, at the foot of the card. The switch is off each time the app starts.

## What was checked, on 29 December 2026

- **In the emulator, on signed builds of that day:** the steps of the guide in the three rooms, both updates, the network off, the access to the room refused, and one live request to Gemini. The pulls and the slides were made by the simulated hand of the emulator (`eye_hand`), never by a real one.
- **In the emulator, on a debug build of the same source:** the scripted walkthrough of the three rooms, start to end, with [19 captures and the journal](../evidence/judge-walkthrough/README.md).
- **On the source:** all the app and relay tests pass.
- **By 20 simulated readers for each screen.** These are AI models, not people. On 18 steps, they gave 991 right answers of 1,160 with 1.2 as it was first read, against 801 with 1.1. Five corrections followed. At the six steps concerned, 20 new readers then went from 262 right answers of 380 to 363; 1.1 has 316. [What changed, and what is still unclear](READING-TEST-1.2.md).

[Which build, which test, which number](../submission/APK-RELEASE-NOTES.md#release-notes-12).

## Known limits

- **No headset has run it.** Depth sensing, optics, hands, comfort and sound still have to be checked on a real one.
- **A distance that the AI chooses is its opinion.** The app measures whether the box leaves that room, not whether a hand needs more. Read what the AI assumed, and look at both gaps, before you press **Apply**.
- **It checks two gaps of one module**, and the distances that the AI writes down or that the app can read in your sentence. The cable is a rule, not a drawn part.
- **The limits of 1.1 remain** for the live answers: they need the project's relay, which has usage limits and will be switched off after the competition.

Found by the simulated readers, and still there:

- **Without a network**, only the card says so. The large sign over the module goes on speaking of its gaps. The three sentences of the card work offline; `Try live again` goes back to the live answers, which need the network.
