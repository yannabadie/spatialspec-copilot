# Bedroom seating hold — 102 s with real anchor presence and live-render proof

This folder records the final G5 replay of the bedroom seating hold, produced by
the versioned repository script [`scripts/hold-bedroom-stability.sh`](../../../scripts/hold-bedroom-stability.sh)
(not a private log-directory script). The script extracts and sanitizes the
published journal excerpt, sanitizes `metadata.txt` (raw anchor UUIDs and
surface ids become stable per-file aliases), checks the hold criteria and
rejects any published raw identifier. The window is monitored by positive
`ANCHOR_PRESENCE` checks throughout, and a small camera move at the end
produces a third capture that differs from the start/end pair.

## Setup

- **Emulator**: PICO Emulator `Pico_Emulator_6_3_1` (bundle 6.3.1, API 36,
  spatial runtime `6.3.0-rls.20261209`); started with `pico-cli` 1.0.0 at
  14:29:59 CET (`13:29:59Z`) and ready at 14:30:15 CET; audio was muted
  immediately at 14:30:15 CET. The hold script was launched at 14:35:13 CET
  and finished at 14:37:51 CET (G5 session execution registry, kept outside the repository; outcome
  PASS, run id none); the emulator was stopped at 14:38:00–14:38:04 CET. The
  script independently uninstalled and reinstalled the APK and revoked spatial
  permission before the visible-table flow.
- **APK**: `app/build/outputs/apk/debug/app-debug.apk`, v1.1 (`versionCode=2`,
  `versionName=1.1`) built from the v1.1 source of that day (with the E8 audio fix),
  43,092,701 bytes, SHA-256
  `6da1ebe312e7afdd2342071ea68375ae08820fefcebc3369faa41b9e46a2624a`.
- **Audio**: muted by the script with `adb shell cmd audio adj-mute 3` and
  verified before install/launch (`AudioManager.getStreamVolume(3) -> 0`,
  `STREAM_MUSIC Muted: true`, `Muted Internally: false`, `streamVolume: 0`),
  journaled in `metadata.txt`. The operator pre-checks at 14:30:15 CET and
  14:35:10 CET both returned `get-stream-volume 3 -> 0`, `STREAM_MUSIC
  Muted: true` and `streamVolume: 0`; an independent audio-mute
  monitor also polled the emulator during the G5 emulator session.
- **Scene**: `bedroom_day` at the documented visible-table pose (`move left
  4 meters then move backward 0.5 meters then turn right 25 degrees then look
  down 29 degrees`), then `ALPHA` → `Apply plan` before the hold so the
  isolated avionics bay + core manifold pair at 0.65× is held. The start
  capture hash is identical to `19-bedroom-alpha-isolated.jpg` of the
  walkthrough of the same day (`2f6d2218…`, archived in
  [`runs/20261219T133030Z/`](../judge-walkthrough/runs/20261219T133030Z/)),
  confirming the same isolated view.
- **Sanitization (G5 E16 controls, applied and verified in this run)**: published
  aliases are `surfaceId=SURFACE-01` / `anchorUuid=ANCHOR-01` with
  `source=MESH_ANCHOR` (the walkthrough journal uses `SURFACE-03` / `ANCHOR-03`
  for the same bedroom table because its numbering is shared across the three
  scenes). Aliases are produced by whole-token substitution (no prefix
  collision), `metadata.txt` keeps only useful safe camera fields (no
  `/Volumes/` path and no free-form domain), the independent
  `validate-journal.py` is applied to **both** `bedroom-seat-hold.log` and
  `metadata.txt` before publication (both pass on the published files), and
  `--sanitize-only` refuses an empty presence excerpt. The exact minimal raw
  inputs of both transformations are retained locally outside the repository
  in a restricted directory (`$HOME/.local/share/spatialspec/hold-raw`, mode
  `700`; both files mode `600`). Replaying `--sanitize-only` on those two raw
  inputs into a separate verification folder reproduces **both** published
  files byte-for-byte (`cmp` exact, identical SHA-256 for `bedroom-seat-hold.log`
  `be90925a…` and `metadata.txt` `87edfdb0…`).

## Hold and live-render check

- **Window**: start `2026-12-19T13:35:56Z` (`14:35:56 CET`), end
  `2026-12-19T13:37:38Z` (`14:37:38 CET`): **102 s** between start and end
  captures (`sleep 100` untouched plus capture overhead). No UI interaction
  during the window; only non-intrusive screenshot and logcat reads.
- **Same PID**: `adb shell pidof com.yannabadie.spatialspeccopilot` = `10361` at
  T0, at hold end and after the camera move.
- **Logcat reads**: app-tag logcat (`adb logcat -d -s
  SpatialSpecStage:I SpatialSpecSurface:I`) exited **0** and full `adb logcat
  -d` exited **0**. The published journal
  [`bedroom-seat-hold.log`](bedroom-seat-hold.log) is **26 lines** (header
  `--------- beginning of main` plus 25 `ANCHOR_PRESENCE` lines); its first
  timestamp is `12-19 14:35:53.371` (`13:35:53.371Z`) and its last is
  `12-19 14:37:48.525` (`13:37:48.525Z`), covering 115.154 s, read from the
  published log itself (not from an unpublished raw file).
- **Presence checks by window**: **25** `ANCHOR_PRESENCE` lines, all for
  `surfaceId=SURFACE-01`, `source=MESH_ANCHOR`, `anchorUuid=ANCHOR-01`, every
  one `present=true verificationOk=true state=PRESENT`; the first check
  (`14:35:53.371`) has `origin=tracking-update` and the other **24** have
  `origin=loaded-anchor`: **2 before** the hold start (14:35:53.371 and
  14:35:53.515), **20 during** the hold window `[14:35:56, 14:37:38]`
  (14:35:58.515 through 14:37:33.521), **1 between** the hold end and the
  camera move (`14:37:38.524`), and **2 after** the camera move
  (14:37:43.525 and 14:37:48.525). Maximum window gap is 5.01 s (cadence
  5.0 s, tolerance ±2.5 s, continuous coverage verified); watchdog gaps: min
  0.14 s, max 5.01 s, average 4.798 s; the last check is **10.5 s** after the
  hold end epoch (**10.525 s** exact: `13:37:48.525 − 13:37:38.000`), so the
  post-move checks are fresh.
- **Small camera move**: PICO CLI `camera move` plan
  `{"version":1,"steps":[{"kind":"in-place","horizontalDegrees":-5,"verticalDegrees":0,"durationMs":400}]}`,
  status `SUCCESS`, at `2026-12-19T13:37:40Z`; third capture at
  `2026-12-19T13:37:42Z`; post-move PID read at `13:37:50Z`.
- **No loss / crash**: `grep -cE 'SURFACE_LOST|TABLE_LOST'` = **0** in the app
  log and **0** in the full device logcat; `FATAL EXCEPTION` = **0**;
  `look_down_guide_visible_lines` = **0** at the 29° down pose.
- **Captures**:
  - [`bedroom-seat-hold-start.jpg`](bedroom-seat-hold-start.jpg) and
    [`bedroom-seat-hold-end.jpg`](bedroom-seat-hold-end.jpg): independent
    frames 102 s apart. Here they are **byte-identical** (`357,499` bytes each,
    SHA-256 `2f6d221873dbc0a60b8f7c3e69566f0eddcc24abdcee865a139993f77c2dcb8c`,
    the same hash as capture 19 of that walkthrough): the renderer is deterministic
    while the scene is untouched. **Size difference: 0 bytes; differing bytes:
    0.**
  - [`bedroom-seat-hold-after-move.jpg`](bedroom-seat-hold-after-move.jpg):
    third capture after the 5° camera turn; **different** from start/end
    (`356,432` bytes, SHA-256
    `53e7d6557570b46e313677744c585d62e47cccb47d484a73e10dd8276c82e4dd`).
    Compared with the start capture: size differs by **1,067 bytes** and
    **355,271 bytes** differ. Visually checked: the viewpoint has shifted and
    the isolated pair is still seated on the round table with the red contour
    and `TOO SMALL · showing the part in conflict` verdict. Two positive
    watchdog checks follow the move with the same PID and anchor.

Live rendering is therefore proven: the still-running process (`PID 10361`)
repaints a different view after the camera move, the seated pair remains on the
round table, and anchor presence stays positive with real anchor observations.
The hold script itself ends with the app still seated and does not perform a
leave-seat action; the D8 tracking-stop path is verified separately by the
walkthrough script after leaving the bedroom seat with `Float Stage`
(`ANCHOR_PRESENCE_TRACKING started managers=mesh` at journal line 155 and
`ANCHOR_PRESENCE_TRACKING stopped managers=mesh` at journal line 171 of the
`20261219T133030Z` run).

## Files and SHA-256

| File | SHA-256 |
|---|---|
| `bedroom-seat-hold-start.jpg` | `2f6d221873dbc0a60b8f7c3e69566f0eddcc24abdcee865a139993f77c2dcb8c` |
| `bedroom-seat-hold-end.jpg` | `2f6d221873dbc0a60b8f7c3e69566f0eddcc24abdcee865a139993f77c2dcb8c` |
| `bedroom-seat-hold-after-move.jpg` | `53e7d6557570b46e313677744c585d62e47cccb47d484a73e10dd8276c82e4dd` |
| `bedroom-seat-hold.log` | `be90925a4c1fd06e8bfc7dd48697e48604170965d05480f7a222cddf3caf3396` |
| `metadata.txt` | `87edfdb0c6303e2a455044d73685f86d969c7a012370780b99c823b894e138fe` |

`shasum -a 256 -c SHA256SUMS` passes for all five entries. The journal is
sanitized with stable aliases (`SURFACE-01` / `ANCHOR-01`) and contains no
absolute path, host name, email address or orchestration identifier; the
independent validator passes on both `bedroom-seat-hold.log` and
`metadata.txt`.
