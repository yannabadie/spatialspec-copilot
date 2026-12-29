# Scripted walkthrough of the three rooms

19 captures and the journal of one run, made on **29 December 2026** on PICO Emulator 6.3.1, with a debug build of v1.2 (commit `4debb56`, the one of the signed APK). The script passed from start to end. Nothing was sent to Gemini: this build has no relay address, so its card has no `Ask the AI`. Nothing here was seen on a headset.

[`scripts/judge-walkthrough.sh`](../../../scripts/judge-walkthrough.sh) made it. The script installs the app, presses the buttons of the screen, moves the head with PICO CLI, and writes the journal, `SHA256SUMS` and the captures. It only accepts a debug build. The signed APK was run on the same day, without this script: [what was run, on which build](../../submission/APK-RELEASE-NOTES.md#release-notes-12).

## The run

| | |
|---|---|
| Run | `20261229T133538Z`, from 14:35:38 CET (`2026-12-29T13:35:38Z`) to 14:41:11 CET |
| Tools | PICO Emulator 6.3.1, spatial runtime `6.3.0-rls.20261209`, PICO CLI 1.0.1 |
| App | debug build, `versionCode=3`, `versionName=1.2`, 43,265,484 bytes, SHA-256 `76962a4438191e85d14c85acbd3d66435c3ccb5823a83884559be202a46d1e6e` |
| Journal | [`judge-walkthrough.log`](judge-walkthrough.log), 198 lines, SHA-256 `3a6c7fd9d1ee3b1dcd05fd19f897c892be0dac2175638c85245abc0e1ac809ec` |
| List of checksums | [`SHA256SUMS`](SHA256SUMS), SHA-256 `3cee2870b2702f3588d94bbfb8fb2f01211ceef54aee67ea1b45127cf6476d2f`: 19 captures, all different |
| Sound | off before the installation, and checked: journal line 9 |
| Copy | [`runs/20261229T133538Z/`](runs/20261229T133538Z/) holds the same 21 files, and is never changed |

The journal holds no user name, computer name, address or raw identifier. Its lines 5 and 16 say where the APK was on the computer that ran the script, with the home folder written `<home>`. [`validate-journal.py`](../../../scripts/tests/validate-journal.py) checks it. The three tables are called `SURFACE-01` to `SURFACE-03`, and their anchors `ANCHOR-01` to `ANCHOR-03`.

## What the run shows

- **Living room.** After `Allow`, the app finds the coffee table in 5.4 seconds (`observedMs=5448`), 0.43 m away, and sets the module on it. The guide `↓ Look down at your table` is there while the head looks ahead (line 48) and gone once it looks down (line 52). The script then turns on `Engineer's tools`. `ALPHA` asks for an exploded view of 62% and gets it, turned by −24°. `BETA` asks for 69% and gets it, turned by −32°, after moving to the middle of the table. `+5 mm TEST` is refused: −18.5 mm at best, 23.5 mm short. The export writes `7825 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 12 DSL ops` (`W:81`, line 81 of the journal), and its card reads `1 of 2 gaps right`.
- **Museum.** From the start of the room, the table is 14.5 m away: the module floats, and the card gives the way, `It is ahead, to the left: 12.1 m to go.` Near the table, the app sets it down in 8.4 seconds (`observedMs=8409`). At 1.65×, the exploded view would go past the usable edge, so the app shows a cut.
- **Bedroom.** The small table is 3.4 m away, then 1.4 m. The app sets the module on it in 4.0 seconds (`observedMs=3963`) and says that it is too small. `ALPHA` keeps two parts at 0.65×. The script then waits for 25 seconds, with the same process and the same anchor. In the journal, 13 checks out of 13 find the table, 6 of them after `Apply plan`, and it is never lost (line 171). When the module leaves the table, the app stops watching it (line 175).

The distances past an edge start at the usable edge, 5 cm inside the edge of the table.

**What the run does not show.** The script follows the route of the engineer's tools. The black box pulled by hand, the recorded answers, `NOT HERE` and `Apply` are not in it: they were run on signed builds, [on the same day](../../submission/APK-RELEASE-NOTES.md#release-notes-12).

## Captures

Each caption was written after opening the picture. The checksums are those of [`SHA256SUMS`](SHA256SUMS).

| File | SHA-256 | What it shows |
|---|---|---|
| `01-livingroom-onboarding.jpg` | `45d40f664d32400546a03bfdb117f660c62fe5ce2d539850b8d6b00cd6a2fd13` | First launch after a fresh install, in the living room. The card has one button, `Place it on my table`, and two lines: `Uses the shape of your room. No picture leaves your headset.` The module floats in front of the television, with its two short gaps in red: `5.0 mm` and `19.5 mm`. |
| `02-permission-dialog.jpg` | `7a63b81f1435104dae875d55e7db7457bda57153f66601e542ddd68612491e81` | The window of PICO OS over the module: `Allow "SpatialSpec Copilot" to Access Spatial Data?`, with `Don't allow` and `Allow`. The card of the app is still there, on the right. |
| `03-livingroom-after-allow.jpg` | `19713044877b01de046a705b36f317f9e364a07f70d015517a2ed4b5451ef6f5` | After `Allow`, looking straight ahead: `↓ Look down at your table`. The module already stands on the table, below the view. Its sign shows at the bottom edge: `2 gaps are too small`, `The module fits your table`. |
| `04-livingroom-seated.jpg` | `5e6cb4492854ad1320f085a2388b69f941748e05f083efa28444a5d4a4d0632a` | Looking down: the module on the coffee table, a green outline around the table, and the amber sign `2 gaps are too small`. The numbers stand beside the gaps, in red: `5.0 mm`, `box to LiDAR`, `needs 25`, and `19.5 mm`, `box to column`, `the cable needs 30`. `Pull` stands beside the black box. The guide has gone. |
| `05-livingroom-alpha-proposal.jpg` | `32297fffefe19a7028f61fc595cfd4a5b2069464e0211db250bd694c68be8cbb` | `Engineer's tools` is on: the panels take the place of the card and of the two numbers. `ALPHA` proposes an exploded view for this table, 1.56 × 0.93 m: 62% asked, 62% planned, with `Apply plan` and `Dismiss`. Nothing has moved. The sign gives both gaps: `FITS THE TABLE · 2 gaps too small`, `cable gap 19.5 mm · needs 30`, `LiDAR gap 5.0 mm · needs 25`. |
| `06-livingroom-alpha-applied.jpg` | `a4e7fe6799be6912107880336b7ca0e2566b91a7e5fbf8c01c77abab85364ff6` | `ALPHA` applied: parts pulled apart to 62%, a cyan cut plane, the avionics bay marked in red. Sign: `FITS THE TABLE · 2 gaps too small`, `exploded view 62% fits inside the measured table edge`. |
| `07-livingroom-beta-proposal.jpg` | `8595cbd74a6e4aff6655029f9a8aaa418db1096d70e4abff2f7eb181e36f2932` | `BETA` proposed over the same scene: 69% asked, 69% planned, `Apply plan` and `Dismiss`. |
| `08-livingroom-beta-applied.jpg` | `7204848f4ce8423a8f17b3d3bb6df7feeb6ba341aa780134e7a385765d1a752c` | `BETA` applied: the module moves to the middle of the table, 69% apart, with a horizontal cut. Sign: `FITS THE TABLE · 1 gap too small`. The cable gap now passes, at 34.5 mm. |
| `09-livingroom-infeasible.jpg` | `fe3f3055c9cbb4d70eb5d074b93b5caadb1295fb2e357b0c4eddc3d0842f901f` | `+5 mm TEST`: the card is red, `INFEASIBLE`, with `Close` and no `Apply plan`. The scene has not changed. |
| `10-livingroom-export.jpg` | `5c790c81cf228240c3808d16047903bcb46405b05c61e4cf8d969de88bfd0fe6` | `Export Sign-Off`: the card `1 of 2 gaps right` takes the place of the sign. `Rev A, offline case BETA`, `CHECKED ON DEVICE`. |
| `11-museum-far.jpg` | `dec30e02b20f45e89fd51305a1217070df8ddd1b7fe0fdb7634db6b8f792b813` | The museum, from the start of the room: the module floats, and the card says `Come closer to your table.`, `It is ahead, to the left: 12.1 m to go.` The module hides most of the arrow on the floor. |
| `12-museum-seated.jpg` | `c09f020593f65478f21f87a3f35ae05d46cb07eac14ea21eb07d2a734be84859` | Near the museum table, one metre wide: the module stands on it by itself. Green outline, amber sign `2 gaps are too small`, `The module fits your table`, and the two numbers. |
| `13-museum-scaled-165.jpg` | `3fab88bac8619ec2f19a39d40a78311d3ab522f8815a85ac6a8087fa5b6dd8f7` | `Engineer's tools` on, enlarged to 1.65×: the app cuts the module instead of opening it. Amber outline and sign: `1.65× · 62% exploded preview · 11 cm past the usable edge → schematic section cut`. |
| `14-museum-alpha.jpg` | `8b141b6557cb1c058e757f6813d5e85f68f5f0abb7d69c41e8595176ac614a80` | `ALPHA` in the museum: `Proposed · section cut`, `1.65× · 62% requested explode · 8 cm past the usable edge → schematic section cut`, with `Apply plan` and `Dismiss`. |
| `15-bedroom-far.jpg` | `cc0f22aec829cbad04bf38d75206d06382d9db0cdfd0c96389a9b8fef3c6e96d` | The bedroom, from the start of the room: the module floats, an amber arrow points to the left, and the card says `Come closer to your table.`, `It is on your left: 1.0 m to go.` |
| `16-bedroom-visible-table-clean.jpg` | `a5decb97b5bcbd5de25bf5b4e5d065b668e86b009271b82921ca3bb880c43b20` | The same room near the small table, without the app: a round table of 32 cm with a cup, between the sofa and the armchair. |
| `17-bedroom-seated.jpg` | `4d46a341fdeed2a6d0034f8abfd2f1228f75170d7de4c58a1a0ec36fc2ce8349` | The whole module on the small table: red outline and red sign, `This table is too small`, `The module goes 13.4 cm past the usable edge`. The card offers `Show only the 2 parts in conflict`. |
| `18-bedroom-alpha-proposal.jpg` | `2f2909063b7ff2d9e52eb7abaaf8de79c5a6f26c40f48cccb03091d1b17dab79` | `Engineer's tools` on: `ALPHA` proposes to keep two parts, `Proposed · avionics bay + core manifold`, `32 cm table · assembly too wide → avionics bay + core manifold, 0.65x`. |
| `19-bedroom-alpha-isolated.jpg` | `e03f5104bbe093237198964f7ba26cfe43e357ac3d5c9d95511bb7246ffaec8a` | Applied: the two parts alone, at 0.65×, on the small table. The sign stays red: `TOO SMALL · showing the 2 parts in worst conflict`. This view was then held for 25 seconds. |

## Earlier runs

These folders keep earlier runs of the same script, each with its journal and its checksums. Nothing in them has changed.

- [`runs/20261227T132734Z/`](runs/20261227T132734Z/): 27 December, on a debug build of the final v1.1 source (commit `1043b68`, debug APK `bc7899f5…`, PICO CLI 1.0.1). It was the one shown here until 29 December. The screen of v1.1 has no switch: the engineer's panels are there from the start, and the sign says `FITS THE TABLE · 2 gaps too small`.
- [`runs/20261219T133030Z/`](runs/20261219T133030Z/): 19 December, on the build of that day, after the fifth round of corrections, called `G5` (debug APK `6da1ebe3…`, PICO CLI 1.0.0). Its signs are those of that build: they do not show the two gaps, stay green when a gap is too small, and say `past the table contour` for a distance that starts at the usable edge. The [hold of 102 seconds](../stability-90s/README.md) was made with the same build.
- [`runs/20261219T100209Z/`](runs/20261219T100209Z/), [`runs/20261219T062520Z/`](runs/20261219T062520Z/) and [`runs/20261218T204649Z/`](runs/20261218T204649Z/): 18 and 19 December, before the corrections of the following reviews.

## Run it yourself

```bash
export PICO_CLI_BIN="<path-to-pico-cli-1.0.1>"
export ADB_BIN="$HOME/Library/Android/sdk/platform-tools/adb"
bash scripts/judge-walkthrough.sh \
  --apk app/build/outputs/apk/debug/app-debug.apk \
  --out-dir docs/evidence/judge-walkthrough
```

It uninstalls the app from the emulator first, with its data. It refuses anything but one PICO emulator, and an APK that is not a debug build of version 1.2. It stops, and publishes nothing over these files, when the sound is not off or when a room, a button, a sign, the export, the 25 seconds or a checksum is not as expected.
