# The film

- **Watch it**: https://youtu.be/_UdEU0-RAFw
- **Length**: 2:29
- **Format**: 1920 × 1080, 30 pictures a second, H.264 and AAC
- **Size**: 57,791,059 bytes
- **SHA-256**: `0f5819eeefcc08cded4ea684234fe1848a86074caddb1dd37405411ce9a22533`, for the file sent to YouTube
- **Subtitles**: English, in the picture and as a track on YouTube
- **Voice**: synthetic, Gemini 3.8 Flash TTS (`gemini-3.8-flash-tts`, voice `narrateur-cinema`). It is a voice designed for narration, not the copy of a person's voice

The film shows version 1.2 on PICO Emulator 6.3.1, never on a headset. Every picture is a recording of the app, except the seven cards of shot 9, which say how AI agents built it. A program drew these cards: [what is on them](#the-cards-of-shot-9). Nothing comes from an image generator. The edit crops the recordings, writes and draws on them or beside them, and this page says what.

The picture itself says what is simulated or recorded:

- `PICO Emulator 6.3.1 · simulated drag`, under shots 1 to 4, then `PICO Emulator 6.3.1 · no headset`;
- `Recorded Gemini 4 Neon answer`, in shots 3, 4 and 5;
- `White ring: the simulated hand, drawn in the edit`, under shots 1 to 7;
- `From our development history, and the PICO CLI log of 29 December`, under shot 9;
- `Synthetic voice: Gemini 3.8 Flash TTS`, on the last picture.

## Shot by shot

| Shot | Time | What you see |
|---|---|---|
| 1 | 0:00 | A hand pulls the black box out. The gap goes from 19.5 to 30.3 mm, and its number turns green |
| 2 | 0:09 | The title: *Your table gets a veto*. Then **Start again**: the box goes back |
| 3 | 0:14 | The hand slides the module to the left edge. **Replay a recorded answer**, the sentence about the gloved hand, and the answer: the AI assumed 100 mm |
| 4 | 0:26 | `NOT HERE`: the box would go 6.5 cm past the usable edge. The module slides back along the white arrow, the same answer passes, and **Apply** moves the box |
| 5 | 0:46 | **Ask for too much: 110 mm**. `This cannot be done`: 83.0 mm at most, and no **Apply** button |
| 6 | 0:58 | The same module on three tables: the living room, the museum, then a bedside table of 32 cm, too small. There, the app keeps only the two parts in conflict, at 65% |
| 7 | 1:17 | The usual screen, one sign and one card. Then the switch **Engineer's tools**: the exploded view, the section cut, the exact request, the report, and the switch off again |
| 8 | 1:36 | Two results. 18 live answers of 18 met both gaps, and the app refused all 18 at the edge of the table. None of 6 impossible requests got through |
| 9 | 1:48 | How AI agents built the app, on seven drawn cards: their worktrees and the main roles, one commit made by three models, then PICO CLI running the app in three rooms of the emulator |
| 10 | 2:11 | 17 earlier problems that the agents had caught, such as an outline of the table drawn 25.6 cm off: before, then after |
| 11 | 2:20 | The module with the answer applied, `PICO Emulator 6.3.1 only (no headset yet)`, and where to find the app |

All the recordings were made on 29 December 2026 with the signed APK of version 1.2 ([its checksum](submission/APK-RELEASE-NOTES.md#release-notes-12)), except the two outlines of shot 10. These were recorded on 28 December: `Earlier build` is version 1.0 before the correction of 17 December, and `After the fix` is version 1.1.

The emulator was in airplane mode: the film sent no request to Gemini. Nor did the run shown on the cards of shot 9.

## The cards of shot 9

Claude Opus 5.6 wrote a program that drew these seven cards, on 30 December 2026. What looks like a terminal on them was not typed by hand: the program reads each line in its source, and draws nothing when a word is not there, or when a cut inside a line has no `…`.

- **Git**: six lines of `git worktree list`, with shortened paths, and part of commit `1043b68`. They come from our development history, which is not in this repository.
- **A script and its log**: commands of [`judge-walkthrough.sh`](../scripts/judge-walkthrough.sh), with their values in place of its variables, and lines of [its log](evidence/judge-walkthrough/judge-walkthrough.log) of 29 December 2026. The small number is the line in the file.
- **Three captures of the same run**: [`04`, `12` and `19`](evidence/judge-walkthrough/README.md#captures). They show a debug build of commit `4debb56`, not the signed APK made from it.
- **Our own words**, in another typeface. Each rests on a line of these sources, of the [README](../README.md), of the [engineering notes](ENGINEERING-NOTES.md) or of our Devpost page.

## What the edit adds

- **White rings**, where the simulated hand presses or holds. The emulator does not draw its hand, so nothing would show who acts.
- **Titles, labels and subtitles.**
- **The sounds.** The emulator was muted. The app's own sounds are placed at the times that its log gives.

The waits between two presses are cut. Nothing is sped up or slowed down.

## If you look closely

- **The 18 live answers of shot 8 are not in the film.** Gemini gave them on 28 December, and the app's own code judged them: [what they gave](LIVE-COPILOT-DEMO.md#sentences-without-a-number). The picture beside them shows a recorded answer, and says so.
- **Shot 9 shows two days.** Commit `1043b68` is of 26 December. The tests and the run in the emulator are those of version 1.2, on 29 December, which includes that commit.
- **Eight defects, seven corrections.** That commit corrects seven of the eight defects that GPT-6.3 Astra had found. The eighth is left as it is: [why](ENGINEERING-NOTES.md#ai-tools--models-disclosure).
- **17 earlier problems, then 30 more.** The 17 of shot 10 are [this list](ENGINEERING-NOTES.md#how-the-agents-built-and-checked-it--what-the-loop-found), which was full on 18 December. The 12, 10 and 8 defects that the second card gives to GPT-6.3 Astra came after: it found them in version 1.1, on 26 December.
- **124 script checks** are 58 and 26 for the scripted walkthrough and its contracts, and 40 for the check of the release APK.
- **26 worktrees** is what Git counted when the cards were drawn, on 30 December 2026, with the main folder. They hold work on the app, on its documents and on its films.
- **Six impossible requests is few.** The true rate of wrong acceptances could still be as high as 39%: [the blind test](LIVE-COPILOT-DEMO.md#blind-test).
- **30.3 mm, not 30.** The simulated hand moves in steps of about 2 mm. The film writes what the app measured.
- **The request of shot 7 was never sent.** The network was off.
- **Three buttons of shot 7 have no ring**: the section cut, the export of the report, and the switch when it goes off. The test script pressed them by their names.
- **In shot 6, the first two tables show the module after the answer was applied.** The third shows it before.
- **The lines that the app draws on the table stand 3.2 cm to the right of the room**, in every recording. This comes from the emulator: [the measure](evidence/contour-offset-table.md#note-of-28-december-2026-the-offset-to-the-left-and-to-the-right).

## What was checked, and what was not

- **The first ten seconds.** Twenty AI readers who knew nothing of the project saw four silent pictures of the film, at 0:01, 0:03, 0:06 and 0:09. 19 of the 20 said what the user had done and what had happened. The pass mark, set before, was 16. Twenty others saw the same pictures without the subtitles: 18. This was on 29 December 2026, with the first cut of the film. These ten seconds have not changed.
- **No person took this test.** The readers were Claude Sonnet 5.6 and Claude Haiku 5.5. Claude Opus 5.6, which edited the film, marked their answers without knowing which reader or which pictures they came from.
- **The voice.** Two transcription models heard each sentence as it was written. One of them also heard the finished film: 310 words, those of the subtitles.
- **The cards of shot 9.** Another session of Claude Opus 5.6, the model that drew them, copied them by eye. It compared the lines of the log, the commands, the figures and the three captures with this repository, and the list of worktrees with ours: no difference.
- **How it speaks of the agents.** On 31 December 2026, Gemini 4 Neon and GPT-6.3 Astra each read a description of shots 9 and 10 beside the rule of the contest. They did not see the film. Both answered YES, the film explains how the agents were used, and put the risk that a judge disagrees at "Low". Gemini would still give this part more time, and say more about how the person directed the agents: [what that person decided](ENGINEERING-NOTES.md#what-the-person-decided).
- **The whole film.** On 31 December 2026, seven AI readers who knew nothing of the project (five of Claude Sonnet 5.6, two of Claude Haiku 5.5) saw it as still pictures, one every two seconds, with the words of the voice. All seven said what the app does, and which model wrote, reviewed and tested it. The first five set the 17 problems of shot 10 against the 12, 10 and 8 defects of the second card: shot 10 was changed, and the last two, who saw the film as it is now, read the two numbers together. Most of them still asked two things, which the film shows without explaining: who would use the app, and why the edge of a table can stop a right answer. The [home page](../README.md) now says it.
- **No person had listened to the whole film** when these checks ended, on 31 December 2026.

## Who made it

AI agents wrote it, filmed it and edited it.

- **29 December 2026.** Claude Opus 5.6 filmed it and edited it, from the storyboard of another agent of the project. Between two edits, Claude Opus 5.6 and Claude Sonnet 5.6, each starting afresh, went through the whole film, one picture every few seconds, and said where they were lost.
- **30 December.** Gemini 4 Neon (Antigravity) made a first version of shot 9: the edit, the first cards, and three spoken sentences, one of which is in the film. Claude Opus 5.6 then drew the seven cards again, from their sources.
- **31 December.** Claude Opus 5.6 had two sentences of shot 9 spoken again, and timed the cards and their subtitles to the voice. After the readings described above, it added the line that says what Orca and a Git worktree are, and the second number of shot 10. Then it rendered the film.

Every other tool: [AI tools & models](ENGINEERING-NOTES.md#ai-tools--models-disclosure).

## The first cut (29 December 2026)

The film first went online on 29 December 2026, without shot 9. It lasted 2:06: 53,615,034 bytes, SHA-256 `7798a308369c155091cba1e2a482fec6a791adc54fc9526a00a2d5edd08c0887`. For two of its categories, the contest asks the film to explain how the AI agents were used: this is what shot 9 adds. The three results of the old shot 8 are now in shots 8 and 10.

## The film of version 1.1 (December 2026)

It was finished on 28 December 2026, and never put online: version 1.2 took the place of 1.1 the next day. Other pages name it for its takes, which were made with the signed APK of 1.1: [two live answers from Gemini](LIVE-COPILOT-DEMO.md#live-requests-since), and the measure of the 3.2 cm above. [How it was shot](../scripts/film_v4/README.md).

## The film of version 1.0 (December 2026)

This part describes the earlier film, *The room is part of the spec* (v3.1, 2:34). It shows version 1.0, whose interface was different, and has not been changed since.

Watch the film: **[https://youtu.be/Z4ltkuhWaBo](https://youtu.be/Z4ltkuhWaBo)**

- **Duration / format**: 2:34.49 (154.5 s), 1920×1080, 30 fps, H.264 High + AAC 48 kHz stereo
- **Master SHA-256**: `2c2b82df70aea7f2ea48f30806f753873280bc870e05fd9d87715b7ad2e8fcae` (59,995,706 B, film v3.1)
- **Capture APK**: signed jury release `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc` (33,417,114 B), PICO Emulator 6.3.1, PICO Spatial SDK 6.3.4 / computed diagnosis
- **Subtitles**: [`docs/demo/room-spec-film-v3.1-en.srt`](demo/room-spec-film-v3.1-en.srt) (45 cues, burned in and sidecar)
- **Manifest / QC**: [`docs/demo/room-spec-film-v3.1-manifest.json`](demo/room-spec-film-v3.1-manifest.json)

### What it shows

Real captures from the signed release on PICO Emulator 6.3.1, in one cut: the coffee table (contour, ALPHA and BETA computed plans), the museum table at 1.65× where **the requested 62% would overrun by 15.7 cm; the plan drops to 18% and fits**, the bedroom red refusal at +42.0 cm (the bedroom has a small round wooden table 0.318 m beside the armchair; the v1.0 app seats on it — the app matches a mesh surface to a nearby TABLE anchor — and the +42.0 cm refusal is computed against that table. For a clear view of the table, start this PICO CLI move from the default camera pose — `pico-cli camera move --text "move left 4 meters then move backward 0.5 meters then turn right 25 degrees then look down 29 degrees"` — pose `[-4, 0, 0.5]`, rotation `[0.945198608554187, -0.24444489876526346, -0.2095459132183759, -0.05419217755677928]`; see [the limits](ENGINEERING-NOTES.md#limits--evidence-matrix-honest-boundaries) and evidence `18-bedroom-visible-table-clean.jpg`–`22-bedroom-visible-table-alpha-red.jpg`, `b1-bedroom-visible-table.log`), an infeasible margin, room change / table lost / rescan, sign-off export, terminal verification, and the before/after table-contour comparison (under 2 cm front and back). The side table mentioned in the narration is easier to see in the alternate view shown in captures 18–22.

### Narration note

The narration simplifies three points: the two-centimetre figure applies to the front and back edges of the table; the proposed plan already incorporates the table limits; and the export log keeps recent steps within a fixed limit.

### v3.1 changes (no new capture)

- The museum card around 1:07 now reads **“62% would overrun by 15.7 cm → 18% fits”**.
- The end card shows the repository address **`github.com/yannabadie/spatialspec-copilot`**.
- Rendered from the existing rushes with the film scripts (`v31_plan.py`, `render_room_spec_film_v31.py`, `verify_room_spec_film_v31.py`); the v3 master remains intact in the film production workspace.

### Controls re-run on v3.1

- Overlap: **0 violation / 21 checks** over 49 shots; subtitle band below the 1920×960 video (min caption top y=1032); 45 cues match the narration word for word; max zoom 1.35×.
- Timing: opening 7.00 s, sequence 7 12.73 s ≤ 13 s, sequence 10 17.71 s ≤ 18 s, total 154.49 s.
- Freezes: none over 3 s (freezedetect n=-50 dB, d=3 s).
- Loudness: −14.0 LUFS integrated, LRA 3.8 LU, true peak −1.3 dBFS.
- Visual QA (SubQ Snap 1.3, 16 native-resolution QC frames): verdict **pass** (pass 0.530, revise 0.434, block 0.036), clean_layout 0.730, confidence 0.295.
- The video master is hosted separately from the repository.
