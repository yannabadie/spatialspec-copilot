# Demo film — The room is part of the spec (2:34)

Watch the film: **[LINK]**

- **Duration / format**: 2:34.49 (154.5 s), 1920×1080, 30 fps, H.264 High + AAC 48 kHz stereo
- **Master SHA-256**: `2c2b82df70aea7f2ea48f30806f753873280bc870e05fd9d87715b7ad2e8fcae` (59,995,706 B, film v3.1)
- **Capture APK**: signed jury release `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc` (33,417,114 B), PICO Emulator 6.3.1, PICO Spatial SDK 6.3.4 / computed diagnosis
- **Subtitles**: [`docs/demo/room-spec-film-v3.1-en.srt`](demo/room-spec-film-v3.1-en.srt) (45 cues, burned in and sidecar)
- **Manifest / QC**: [`docs/demo/room-spec-film-v3.1-manifest.json`](demo/room-spec-film-v3.1-manifest.json)

## What it shows

Real captures from the signed release on PICO Emulator 6.3.1, in one cut: the coffee table (contour, ALPHA and BETA computed plans), the museum table at 1.65× where **the requested 62% would overrun by 15.7 cm; the plan drops to 18% and fits**, the bedroom red refusal at +42.0 cm (v1.0 emulator limitation: the bedroom scene seats on an unlabeled mesh at ~0.74 m and the model appears to float above the armchair, with no bedside table visible; the refusal is computed against the matched 0.318 m TABLE anchor), an infeasible margin, room change / table lost / rescan, sign-off export, terminal verification, and the before/after table-contour comparison (25.6 cm error → under 2 cm). The film narration's bedroom cue calls it a side table; the v1.0 emulator bedroom scene does not show a table under the model (see README Limits).

## v3.1 changes (no new capture)

- The museum card around 1:07 now reads **“62% would overrun by 15.7 cm → 18% fits”**.
- The end card shows the repository address **`github.com/yannabadie/spatialspec-copilot`**.
- Rendered from the existing rushes with the film scripts (`v31_plan.py`, `render_room_spec_film_v31.py`, `verify_room_spec_film_v31.py`); the v3 master (`b7157c5b…`) remains intact in the film worktree.

## Controls re-run on v3.1

- Overlap: **0 violation / 21 checks** over 49 shots; subtitle band below the 1920×960 video (min caption top y=1032); 45 cues match the narration word for word; max zoom 1.35×.
- Timing: opening 7.00 s, sequence 7 12.73 s ≤ 13 s, sequence 10 17.71 s ≤ 18 s, total 154.49 s.
- Freezes: none over 3 s (freezedetect n=-50 dB, d=3 s).
- Loudness: −14.0 LUFS integrated, LRA 3.8 LU, true peak −1.3 dBFS.
- Visual QA (SubQ Snap 1.3, 16 native-resolution QC frames): verdict **pass** (pass 0.530, revise 0.434, block 0.036), clean_layout 0.730, confidence 0.295.
- Files: master not committed to the repository; host it and replace **[LINK]** with the public video URL.
