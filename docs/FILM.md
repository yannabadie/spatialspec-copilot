# Demo film — The room is part of the spec (2:34)

Watch the film: **[LINK]**

- **Duration / format**: 2:34.49 (154.5 s), 1920×1080, 30 fps, H.264 High + AAC 48 kHz stereo
- **Master SHA-256**: `2c2b82df70aea7f2ea48f30806f753873280bc870e05fd9d87715b7ad2e8fcae` (59,995,706 B, film v3.1)
- **Capture APK**: signed jury release `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc` (33,417,114 B), PICO Emulator 6.3.1, PICO Spatial SDK 6.3.4 / computed diagnosis
- **Subtitles**: [`docs/demo/room-spec-film-v3.1-en.srt`](demo/room-spec-film-v3.1-en.srt) (45 cues, burned in and sidecar)
- **Manifest / QC**: [`docs/demo/room-spec-film-v3.1-manifest.json`](demo/room-spec-film-v3.1-manifest.json)

## What it shows

Real captures from the signed release on PICO Emulator 6.3.1, in one cut: the coffee table (contour, ALPHA and BETA computed plans), the museum table at 1.65× where **the requested 62% would overrun by 15.7 cm; the plan drops to 18% and fits**, the bedroom red refusal at +42.0 cm (the bedroom has a small round wooden table 0.318 m beside the armchair; the v1.0 app seats on it — the app matches a mesh surface to a nearby TABLE anchor — and the +42.0 cm refusal is computed against that table. For a clear view of the table, start this PICO CLI move from the default camera pose — `pico-cli camera move --text "move left 4 meters then move backward 0.5 meters then turn right 25 degrees then look down 29 degrees"` — pose `[-4, 0, 0.5]`, rotation `[0.945198608554187, -0.24444489876526346, -0.2095459132183759, -0.05419217755677928]`; see README Limits and evidence `18-bedroom-visible-table-clean.jpg`–`22-bedroom-visible-table-alpha-red.jpg`, `b1-bedroom-visible-table.log`), an infeasible margin, room change / table lost / rescan, sign-off export, terminal verification, and the before/after table-contour comparison (under 2 cm front and back). The film narration's bedroom cue calls it a side table; that small round wooden table exists beside the armchair and the armchair hides it from the default forward camera pose in this shot.

## Narration note

The narration simplifies three points: the two-centimetre figure applies to the front and back edges of the table; the proposed plan already incorporates the table limits; and the export log keeps recent steps within a fixed limit.

## v3.1 changes (no new capture)

- The museum card around 1:07 now reads **“62% would overrun by 15.7 cm → 18% fits”**.
- The end card shows the repository address **`github.com/yannabadie/spatialspec-copilot`**.
- Rendered from the existing rushes with the film scripts (`v31_plan.py`, `render_room_spec_film_v31.py`, `verify_room_spec_film_v31.py`); the v3 master remains intact in the film production workspace.

## Controls re-run on v3.1

- Overlap: **0 violation / 21 checks** over 49 shots; subtitle band below the 1920×960 video (min caption top y=1032); 45 cues match the narration word for word; max zoom 1.35×.
- Timing: opening 7.00 s, sequence 7 12.73 s ≤ 13 s, sequence 10 17.71 s ≤ 18 s, total 154.49 s.
- Freezes: none over 3 s (freezedetect n=-50 dB, d=3 s).
- Loudness: −14.0 LUFS integrated, LRA 3.8 LU, true peak −1.3 dBFS.
- Visual QA (SubQ Snap 1.3, 16 native-resolution QC frames): verdict **pass** (pass 0.530, revise 0.434, block 0.036), clean_layout 0.730, confidence 0.295.
- Files: master not committed to the repository; host it and replace **[LINK]** with the public video URL.
