# Reference

Platform and files, build, commands, logs, buttons, and what was run on which build. To try the app, follow the [guide for judges](JUDGE-TEST-GUIDE.md): it needs none of this page.

## Platform and published files

- **Main route** — about 2 min after setup (100% offline, `$0` API cost, zero API keys or accounts). The guide adds an optional [live test of the AI](JUDGE-TEST-GUIDE.md#ask-the-ai-yourself), which needs a network.
- **Target platform**: **PICO OS 6** — compiled with **PICO Spatial SDK 6.3.4**, `minSdk = 35`, `compileSdk = 35`, `arm64-v8a` and `x86_64`
- **Verified emulator**: **PICO Emulator 6.3.1** (`swan_oversea_arm64`, API 36, guest display id `6.3.2`, Spatial runtime `6.3.0-rls.20261209`, `angle_indirect` + Vulkan/MoltenVK)
- **Minimum emulator**: **PICO Emulator 6.3+** (PICO Emulator 6.3.1 verified; the official rules say "the official PICO emulator" without a version).
- **v1.2 signed release, the version of these pages**, 29 December 2026: release asset `SpatialSpec-Copilot-v1.2-release.apk` on the [v1.2 release page](https://github.com/yannabadie/spatialspec-copilot/releases/tag/v1.2) — 34,199,722 B, SHA-256 `fbf02509be61e20eff210f294a19809f33b1fa6572e5e2db0a0d7fba6c7983cd`, commit `4debb56`, `versionCode = 3`, `versionName = "1.2"`, the same signing certificate as v1.0 and v1.1. [What was run on it](submission/APK-RELEASE-NOTES.md#release-notes-12).
- **v1.1 signed APK, never released**, 27 December 2026: `SpatialSpec-Copilot-v1.1-release.apk`. v1.2 took its place — 33,951,785 B, SHA-256 `aec39bda295601db726c7bb3996aae56bcc478d1915e21ec71a699d74fc0d0ad`, `versionCode = 2`, `versionName = "1.1"`, the same signing certificate as v1.0. [What was run on it](submission/APK-RELEASE-NOTES.md#release-notes-11).
- **Published APK — v1.0 signed jury release**: release asset `SpatialSpec-Copilot-v1.0-release.apk` (built at v1.0 as `app/build/outputs/apk/release/app-release.apk`) — 33,417,114 B, SHA-256 `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc` (v3 signature, one RSA-3072 signer, cert SHA-256 `1eec1c632806221c8db273232c2e59330796c491570b47588c593d4b63dcfa13`; label `SpatialSpec Copilot`; no `INTERNET` permission, no live Gemini client or HTTP transport class, inert debug labels/screens only, no `PreviewActivity`/`ProfileInstallReceiver` in manifest, backup disabled, no ADB command receiver/`ACTION_SPATIAL_COMMAND` in DEX). Signing uses a keystore outside the repository, supplied only through environment variables at build time (see the [engineering notes](ENGINEERING-NOTES.md#rebuild-and-verify-the-signed-jury-apk)). The v1.1 measurements below come from debug builds, except those of 25 and 26 December 2026, which come from test builds signed with the release key, and those of 27 December, which come from the signed v1.1 APK.

## The first screen

The screen holds the module, one sign and one card. The card is about one thing at a time:

| When | The sign says | The card says | Buttons |
|---|---|---|---|
| At the start | Nothing | `Uses the shape of your room. No picture leaves your headset.` | **Place it on my table** |
| The app looks for a table | Nothing | `Looking for your table…` | None |
| The table is too far | Nothing | `Come closer to your table.`, on which side it is, and how many metres are left | **Stay without a table** |
| No access to the room, no table, or a table that is gone | Nothing | `The app cannot find your table.`, `No table found here.` or `The headset no longer sees your table.` | **Place it on my table** or **Try again**, **Stay without a table** |
| The module stands on the table | `2 gaps are too small`, `1 gap is too small` or `Both gaps are right`. Under it, `The module fits your table`, or `The module stops at the edge` | `Pull the black box out, or ask the AI.`, then what is left to pull | **Ask the AI**, **Replay a recorded answer**, **Start again**, **Save a report** |
| The module is wider than the table | `This table is too small`, and by how much | `The module is too big for this table.` | What fits, for example **Show only the 2 parts in conflict**, then **Show the whole module** |
| **Ask the AI**, the first time | The same as before. Nothing while the **Details** are read: their card is tall, and takes its place | `Turn on the AI?`, and what is sent | **Turn on**, **Not now**, **Details** |
| Then | The same as before | The three ready sentences | One for each sentence, **Write your own**, **Turn off the AI** |
| **Too tight? Say how much.**, **Change the sentence** or **Write your own** | The same as before | `What must be possible?`, and `Press the sentence to change it.` when one is already written | **Ask the AI** |
| The AI works | `The AI is thinking…` | The sentence and the seconds. The hands stay free | **Cancel** |
| **Replay a recorded answer** | The same as before | `Recorded answers` | One for each sentence, **Ask for too much: 110 mm** |
| The AI cannot answer | The same as before | `Recorded answers`, what failed, then `These answers work offline: press one.` | One for each sentence, **Try live again**. After **Cancel**, or an answer that cannot be read, the live sentences stay |
| An answer | `This answer works`, `NOT HERE`, `This cannot be done` or `1 gap is too small` | What the AI assumed, then the moves or the reason. When it works, `Not moved yet.` until you press **Apply** | **Apply**, **Close**, **Too tight? Say how much.** or **Change the sentence** |
| **Save a report** | The same as before | `Report saved on this headset.` | **OK** |

**On the module and the table:**

- **The two gaps** are drawn at their place and true size, with their number beside them: red when too short, green when right. They follow the hand. A second bar shows the 30 mm that the cable needs beside the 19.5 it has.
- **`Pull`**, on the black box, shows that it comes out. It goes away once somebody has done it, and comes back with **Start again**. It is not there on a table too small for the module: the size comes first.
- **`NOT HERE`** draws the usable edge as a dashed line, 5 cm inside the table. The piece that would go past it is red, with its length. A white arrow and `Slide the whole module this way` show where to go.

**What a hand does:** the black box comes out alone. Any other part, or the bare table, slides the whole module. While the sign says `NOT HERE`, the box slides the module too. Turning the module, and scaling it with two hands, are among the engineer's tools.

**`Engineer's tools`**, the switch at the foot of the card, brings the whole screen of v1.1: header, part inspector, Copilot panel, command bar. It is off each time the app starts. Turned off again, on the first line of the Copilot panel, it leaves the module as it is. Everything below that names another button starts with this switch.

`MainScreenTest` checks the texts of each step, and this table with them. It also counts the words: never more than sixty at these steps, the numbers on the module included. Two screens are longer: the **Details** of the consent, for a person who asks for them, and the message when the AI cannot answer for a rarer reason than the network, such as a limit reached: 67 words at most. `JudgeGuideTest` follows the guide and the README step by step on the code of the app.

## The scripted walkthrough

The script uses the engineer's tools: it presses **`Engineer's tools`** once in each room, and stops if the switch does not open them. The last run, `20261229T133538Z`, was made on 29 December 2026 on a debug build of commit `4debb56`, the commit of the signed APK: [19 captures and the journal](evidence/judge-walkthrough/README.md). The runs of v1.1, whose screen had no switch, are in the same folder, under `runs/`.

**Scripted walkthrough prerequisites and two paths**: build the compiled v1.2 debug APK first (`./gradlew assembleDebug --no-daemon`; `versionCode 3`, `versionName 1.2`, package `com.yannabadie.spatialspeccopilot`, debuggable); the script installs it. The script refuses a missing or invalid APK, or one of another version, `--ui tap` (the Advanced drawer, `+5 mm TEST` and `Close` require published UI nodes), room lists other than `livingroom` or `livingroom,museum,bedroom`, and non-emulator, generic or ambiguous ADB targets. Two paths are documented: **(1) cold full route** — uninstall wipes app data, permission is granted once in the living room via `Place it on my table` → `Allow`; **(2) already-granted route** — after the living-room pass, museum and bedroom relaunches reuse the retained permission, auto-seat without an `Allow` dialog and do not reset the app data. The script calls `pico-cli camera reset` before every camera move (living-room framing, museum 35°/12.1 m move, bedroom visible-table move). On an emulator that already carries a build with another signature (e.g. the signed v1.0 APK), start from a clean target or remove the old build first (its app data is lost).

**Emulator audio**: mute the emulator after boot and before launching the app with `adb -s <serial> shell cmd audio adj-mute 3`; the script runs it before any install/launch, then checks that the single `STREAM_MUSIC` block in `dumpsys audio` reports `Muted: true`. It also stops on a volume above zero (`cmd audio get-stream-volume 3`, `streamVolume`) or on `Muted Internally: true`, when Android gives them. Any failure or contradiction stops the run before uninstall/install/launch. It never uses an input-key volume toggle or `cmd media_session volume --set 0`. `pico-cli emulator start` has no audio or mute option, in 1.0.0 and in 1.0.1.

**Journal filtering**: every journal line passes through one sanitizer before storage; absolute/home/relative paths, hostname, domains, email addresses and internal ids are removed and anchor UUIDs/simulated surface ids become stable per-run whole-token aliases (`ANCHOR-01`, `SURFACE-01`). Both published hold files (`bedroom-seat-hold.log` and `metadata.txt`) are revalidated by the independent validator before publication.

**Scripted walkthrough safety**: [`scripts/judge-walkthrough.sh`](../scripts/judge-walkthrough.sh) requires a single online PICO Emulator target (validated via QEMU and PICO product properties before any uninstall; non-emulator, generic or ambiguous ADB targets are refused), requires a compiled debug APK with the expected package (`com.yannabadie.spatialspeccopilot`), `versionCode=3`, `versionName=1.2` and `application-debuggable`, stages each run in a private temporary directory and publishes an immutable `<out-dir>/runs/<run-id>/` archive plus managed files only after success, leaving foreign files untouched; partial room lists publish in their own run directory rather than replacing the full documented root set. **Cold install removes the app first:** existing app data (preferences, exported sign-off JSON) on the emulator is lost; the script prints this warning before uninstalling.

**Stability hold and manifest**: the scripted 25 s bedroom hold succeeds only when the same app process is alive at T+25, logcat is read with a marker and the app PID, a fresh positive `ANCHOR_PRESENCE` check arrives on the same anchor with the same viewer/view, and no loss marker or verdict drift appears; started and stopped tracking managers must match (`managers=mesh`). Capture names and the SHA-256 manifest are then verified against the requested rooms (all hashes pairwise distinct) and `git ls-files` requires the archived journal before publication.

---

## 1. Build & package locally

Requires **OpenJDK 21 LTS**, Android SDK (platform-tools + API 35), and **PICO Spatial SDK 6.3.4** artifacts resolvable through the PICO Gradle repository.

```bash
export JAVA_HOME="<path-to-jdk21>"
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PICO_HOME="$HOME/Library/PICO/sdk"

# debug: 775 JVM tests in 121 suites, then the v1.2 debug APK with versionCode 3 and versionName 1.2, debug-signed and not bit-reproducible
./gradlew testDebugUnitTest assembleDebug --no-daemon
# release: 776 JVM tests in 122 suites, then the release APK
./gradlew testReleaseUnitTest assembleRelease --no-daemon
# signed jury release, maintainer only: needs the signing environment variables, then runs apksigner and prints the SHA-256, see the engineering notes
./scripts/build-jury-apk.sh
```

Artifacts:
- `app/build/outputs/apk/debug/app-debug.apk` — debug-signed automation target; `adb shell run-as` works for reading `files/signoff_orbital_dock_m4.json`; debug-only ADB test commands are documented in section 5.
- `app/build/outputs/apk/release/app-release.apk` — **v1.2 release build target** (unsigned unless the signing environment variables are present); it is **not** a published signed artifact. Since v1.1 the manifest has `android.permission.INTERNET` with cleartext traffic turned off; only the AI of section 7 uses it. A build contains a relay address only when `-Pspatialspec.aiRelayBaseUrl=https://<service>.run.app` is passed, and release builds refuse any other kind of address. Without the signing variables, Gradle produces `app-release-unsigned.apk`. The release has no ADB command receiver.

Release permission check (without the signing variables the file is `app-release-unsigned.apk`, and `apksigner verify` applies only to a signed APK):

```bash
"$ANDROID_HOME/build-tools/36.0.0/aapt2" dump permissions app/build/outputs/apk/release/app-release.apk
# v1.1 and v1.2 list SPATIAL_DATA, INTERNET and DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION
# v1.0 lists the same without INTERNET
# full check of a v1.2 release built with a relay address
./scripts/check-release-apk.sh app/build/outputs/apk/release/app-release.apk
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```

All 5 `.usdz` parts and 11 48 kHz `.wav` assets are packaged uncompressed for direct `AssetManager` / ECS `LoadType.FROM_ASSETS` use. Licence notices: [`LICENSE`](../LICENSE), [`THIRD-PARTY-NOTICES.md`](../THIRD-PARTY-NOTICES.md), [`MODELS-LICENSE-MANIFEST.md`](../app/src/main/assets/models/MODELS-LICENSE-MANIFEST.md), [`AUDIO-LICENSE-MANIFEST.md`](../app/src/main/assets/audio/AUDIO-LICENSE-MANIFEST.md).

---

## 2. Emulator startup & cold install (PICO Emulator 6.3.1)

### PICO CLI 1.0.0 or later (required for `pico-cli emulator config set background`)

`pico-cli emulator config set background <scene>` was tested with **PICO CLI 1.0.0** and **1.0.1**, the latest version of the `@picoxr/pico-cli` npm package on 26 December 2026 (PICO CLI 0.7.0 fails with `Error: Unknown command: emulator config set background`). Install or update it with:

```bash
npm install -g @picoxr/pico-cli@1.0.1
# put the npm global bin directory on PATH
export PATH="$(npm prefix -g)/bin:$PATH"
# expected output starts with pico-cli/1.0.1
pico-cli --version
```

If `pico-cli` is not found or is an older version, check `npm prefix -g` and add its `bin` directory to your `PATH` (the package binary is `pico-cli`). No other scene command is available in 0.7.0.

### Without PICO CLI

**The room.** Open the emulator window, click the landscape icon in the left sidebar (second icon, under the home icon) to open **Environment Preview**, then select **Livingroom Day**. The six tiles are Bedroom Day, Bedroom Night, Livingroom Day, Livingroom Night, **Mesume Day** (the museum tile is spelled `Mesume Day`, not Museum Day) and **Mesume Night**. Clicking a tile leaves the **Environment Preview** window open with the chosen tile highlighted in blue; close the window with the **X at the top right** to return to the scene. The emulator log confirms `setScene: requested=...` and `SWITCH_MR_SCENE sceneCode=...` (the `livingroom_day` scene was exercised this way with `sceneCode=2`, `Mesume Day` with `sceneCode=4`, and `Bedroom Day` with `sceneCode=0`). After the scene change, stop the app and launch it again, or turn on **`Engineer's tools`** and press **`Rescan`** in the inspector: a launch alone only brings back an app that is already open, without a new search.

**The app.** In the folder of the signed APK, with `adb` from the [Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools):

```bash
adb install -r SpatialSpec-Copilot-v1.2-release.apk
adb shell am start -W -n com.yannabadie.spatialspeccopilot/.platform.LaunchActivity
```

To stop it, for example after a change of room:

```bash
adb shell am force-stop com.yannabadie.spatialspeccopilot
```

**The view.** Look around with the mouse. `W` walks forward and `S` walks back, at about 1.1 m a second.

### Start the emulator

Start the `Pico_Emulator_6_3_1` AVD via the PICO Emulator app (`PICO Emulator.app`) or PICO Developer Center with `-gpu angle_indirect`, `ANGLE_DEFAULT_PLATFORM=vulkan`, `-allow-host-audio`, and `-writable-system`. The 6.3.1 bundle has no `-no-window` headless mode; run the emulator window on a desktop. Wait for `adb devices` to list `emulator-5554 device`. `pico-cli emulator start` starts an emulator too, but not always 6.3.1: it can take another installed version, or offer to download a newer one.

```bash
# Tested scene-selection command on PICO Emulator 6.3.1 / PICO CLI 1.0.0 and 1.0.1:
# the other scenes are museum_day and bedroom_day
pico-cli emulator config set background livingroom_day
# For the scripted walkthrough, build and install the debug APK:
./gradlew assembleDebug --no-daemon
pico-cli app install app/build/outputs/apk/debug/app-debug.apk --replace
# The signed v1.2 APK is on the v1.2 release page: https://github.com/yannabadie/spatialspec-copilot/releases/tag/v1.2
# The signed v1.0 APK is on the v1.0 release page: https://github.com/yannabadie/spatialspec-copilot/releases/tag/v1.0
pico-cli app launch com.yannabadie.spatialspeccopilot
# Equivalent ADB path for this debug build. The uninstall deletes the data of the app:
adb logcat -c
adb uninstall com.yannabadie.spatialspeccopilot || true
adb install app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n com.yannabadie.spatialspeccopilot/.platform.LaunchActivity
adb logcat -d -s SpatialSpecStage SpatialSpecAudio SpatialSpecSurface
```

The signed v1.2 APK is on the [v1.2 release page](https://github.com/yannabadie/spatialspec-copilot/releases/tag/v1.2). Release asset of v1.0: **[SpatialSpec-Copilot-v1.0-release.apk](https://github.com/yannabadie/spatialspec-copilot/releases/download/v1.0/SpatialSpec-Copilot-v1.0-release.apk)** ([release page](https://github.com/yannabadie/spatialspec-copilot/releases/tag/v1.0); `SpatialSpec-Copilot-v1.0-release.apk`, 33,417,114 B, SHA-256 `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`). The repository only carries the `.sha256` file; the APK itself is attached to the release. The signed v1.0 APK remains unchanged as the published v1.0 artifact. The scripted walkthrough uses a debug APK (hash of the last run in [`evidence/judge-walkthrough/README.md`](evidence/judge-walkthrough/README.md)).

Dated verification of all three scenes and of `pico-cli app install` / `pico-cli app launch` on the **v1.0 signed APK**: [`docs/evidence/b2-scene-command.log`](evidence/b2-scene-command.log).

Healthy startup markers:
- `ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5`
- `PICO Spatial SDK 6.3.4 ECS audio graph attached: 1 AmbientAudioComponent + 10 ObjectAudioComponent 3D emitters`
- no `FATAL EXCEPTION` / crash.

**With the engineer's tools on**, the screen is that of v1.1: the prompt, the Gemini card, Rev A/B, `Export Sign-Off`, overlays, separation stroke and summary. The collapsed **`Advanced`** drawer, under the Gemini card, holds the preset prompts, the `Tilt` and `Yaw` buttons, `This layout`, `ALPHA`, `BETA`, `+5 mm TEST`, the direct steps `AVN −1 mm` and `AVN +1 mm`, the buttons that compute a CUSTOM case (`OPT −1`, `OPT +1`, `R1 −1`, `R1 +1`, `R2 −1`, `R2 +1`), the quick scenarios and the `JOURNAL`. The blocking v1.0 eye-level `Got it` card is gone; floating/fallback restores initial panel rotations and near-vertical gaze keeps an orthonormal horizontal panel basis with a unit fallback at zero distance. After **Allow** at the emulator's horizontal eye-level pose the low table and model are below the field of view (the header and the verdict sit at the bottom edge of the screen); once the assembly is seated on that below-view table, and if the table is in front of you, a compact non-blocking **`↓ Look down at your table`** guide appears about 1 s later, anchored 1.2 m away and 12° below the gaze axis, and hides at −22° with hysteresis or when seat or pose is lost. Lower the gaze ~50° and turn right ~12° (camera move in §3) to frame the seated cockpit. The live table preview is not implemented. v1.1 had **682 debug tests in 110 suites and 683 release tests in 111 suites** on 28 December 2026 (including 11 `LookDownGuidePolicyTest` cases and the v1.1 correction and review regression tests); its scripted walkthrough of 27 December, **195-line** journal and 19 captures (run `20261227T132734Z`, debug APK SHA-256 `bc7899f5…`, 42,918,891 bytes, 2026-12-27T13:27:34Z) are in [their archive](evidence/judge-walkthrough/runs/20261227T132734Z/). The signed-release evidence bullet below documents the published v1.0 artifact.

- The final **v1.0** signed jury release (`816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`, 33,417,114 B) was cold-installed on PICO Emulator 6.3.1 (`adb uninstall` + `adb install`; installed `base.apk` matched local SHA-256) and driven through the on-screen flow with versioned evidence in [`docs/evidence/`](evidence/README.md): `01-onboarding.jpg` → `Place it on my table`, `02-permission-dialog.jpg` → **Allow** (no `pm grant`, probe `observedMs=2024`, `TABLE_READY`, `nearestTable=0.431 m`) → auto-seat `DEVICE_SPATIAL_SURFACE pivotY=0.73235166 contourPoints=32` → `03-start-card.jpg` → `S` 1.6 s → `04-step-back.jpg` → `05-alpha-room-plan.jpg` + Apply plan → `06-beta-room-plan.jpg` + Apply plan → `07-export.jpg` → cold relaunch `08-cold-relaunch.jpg` (`observedMs=8255`, `nearestTable=2.245 m`, auto-seat) → bedroom switch `09-table-lost.jpg` → back to living room + UI `Rescan` `10-new-scan.jpg` (`observedMs=3315`, new surface ID `PICO-MESH-941BB608`). Additional release re-runs (signed APK `816cc69a…`, 2026-12-17/18): museum table auto-seated (`11-museum-far.jpg`, `12-museum-seated.jpg`), four `Scale +` taps to 1.65× (`13-museum-scaled165.jpg`) and ALPHA amber plan (`14-museum-alpha-amber.jpg`, logs `b1-museum-*.log`); in the bedroom, the initial scan found the table too far away (15). A relaunch closer to it seated the model (16). A second relaunch showed ALPHA’s red refusal (17). The chair partly blocks these forward views; at the visible-table pose (`18-bedroom-visible-table-clean.jpg`–`22-bedroom-visible-table-alpha-red.jpg`, logs `b1-bedroom-visible-table.log`) the round table is visible, the signed v1.0 APK seats on it (`nearestTable=1.377 m`, `tableY=0.743 m`), and ALPHA shows the same red refusal at `+42.0 cm`. Logs: [`runtime-session.log`](evidence/runtime-session.log), [`build-and-verify.log`](evidence/build-and-verify.log) and `b1-*`/`b2-scene-command.log`. Contour uses ±2 cm tabletop vertices (`tabletopVerts=404/922`, contour `1.56 × 0.93 m`), sorted behind UI via `SortAsUIElementComponent(-1.0f)`; camera calibration from two views of the TV and table gives front/back edge errors **−0.83/+1.20 cm** and **−1.25/+0.58 cm** (<3 cm, [`contour-offset-table.md`](evidence/contour-offset-table.md)). `HMDTrackingProvider` real pose (`HMD_POSE`) replaced the old bogus `VIEWER_POSE` runtime pose; head tracking restarts on resume after `ON_STOP`. Release has no ADB receiver and `run-as` is unavailable, so sign-off is verified through the UI card, JVM tests and logs.

### Optional scene surface probes

Granting `SPATIAL_DATA` is a runtime permission. In the UI the judge path is **`Place it on my table`** on the Quick start card (inspector/bottom-bar **`Grant Scene Data`** is also available) — both launch the system permission request and prompt again after a revoked permission. For automated testing, the recorded method used:

```bash
adb shell pm grant com.yannabadie.spatialspeccopilot com.picovr.permission.SPATIAL_DATA
```

This is an automated test grant, not proof of a human consent tap. Debug scans wait up to 15 s for anchors:

```bash
CMD=(adb shell am broadcast -a com.yannabadie.spatialspeccopilot.ACTION_SPATIAL_COMMAND)
"${CMD[@]}" --es cmd SURFACE_PROBE --es probe planes
"${CMD[@]}" --es cmd SURFACE_PROBE --es probe mesh
"${CMD[@]}" --es cmd SURFACE_PROBE --es probe both
adb logcat -d -s SpatialSpecSurface SpatialSpecStage | grep -E 'PROBE|DECISION|ANCHOR|SURFACE_STATE'
```

What to expect:
- **No permission**: fallback badge `SURFACE · SCENE PERMISSION REQUIRED · REFERENCE ONLY`, log `perm=DENIED` and `fallbackReason=PERMISSION_DENIED`. No scene scan runs. Use the visible **`Grant Scene Data`** button (inspector top or bottom bar) to launch the runtime permission dialog; after granting, the app scans and seats on a suitable nearby table.
- **Probe timing**: mesh is started before planes. The probe reads the anchors after **1.5 s** in which no table appears or goes away, and none moves or grows by more than 2 cm, but never before the first mesh: the planes come first, and a plane labelled `TABLE` can be one side of a table, or the rectangle around an oval one. It waits for that mesh for **10 s** at most, and goes on, up to **15 s** in all, while no table can carry the module. It calls `loadAllAnchors()` only once the manager state is `RUNNING`. Logs show `calmMs`, `maxWaitMs`, `firstPlaneMs`, `firstMeshMs`, `planes`, `meshes`, `tables`, `floors`, `other`, `nearestTable`, `discovery`.
- **TABLE-gated selection**: with a known head pose, eligible TABLE surfaces within **2.5 m** pass the range check; there is no distance-minimum or height preference (living-room coffee table at ~0.43 m / 0.54 m works). A table beyond 2.5 m is not used (`TABLE_TOO_FAR`): the model keeps floating in front of you, never on a table that does not exist, and an arrow on the floor points to the real one. Without a head position there is no distance limit, neither for the search nor for `Snap Surface`; the panels show `POSE MISSING` and `HEAD POSITION UNKNOWN · 2.5 m limit off`, and the look-down guide is suspended until the position returns. A table found too far away then gets no distance, no direction and no arrow: the badge says `SURFACE · TABLE FOUND · FLOATING`. Unlabeled horizontal mesh-top fits matched to a TABLE anchor (`MESH_TABLE_SURFACE`, centre ≤0.25 m horizontally and |ΔtopY| ≤0.20 m) can supply the seated surface with `method=MESH_GEOMETRY_FIT_UNLABELED` — this is how the bedroom scene seats on its 0.318 × 0.318 m round wooden table (the TABLE anchor and mesh fit match by position and height). FLOOR-only, other-label, no-data, permission and probe-error states have distinct badges/messages. Mesh TABLE extents come from Stage-space vertices (living-room table ≈ **1.564×0.927 m**, top `y=0.542 m`); planes use vertex extents when available.
- **Default `bedroom_day` nuance**: its probe reveals 3 semantic `TABLE` anchors but all are `HORIZONTAL_DOWNWARD` and the nearest is `3.396 m` away, so the result is `discovery=TABLE_TOO_FAR rejectedTableDistance=3.396163` with `farTable` chosen from an unlabeled horizontal mesh-top fit matched near a TABLE anchor; the assembly stays in floating mode under the badge `SURFACE · TABLE TOO FAR (3.4 m > 2.5 m) · FLOATING`, and the compact inspector + gaze bar show the amber guidance `Table 3.4 m away · left (78°) · move 1.0 m closer` (distance and step from the head position; the direction is counted from where the head looks, and says `ahead` once one faces the table). With no data, floor only or other labels and no TABLE anchor, the message is `No table found here. Look at a clear table, then press Rescan.` When you come within 2.40 m of the table, the model seats by itself: covered by JVM tests, and seen on the emulator on 26 December 2026 in the bedroom and in the museum, on signed test builds. The simulated bedroom includes a 0.318 m round wooden table beside the chair, with a cup on top; the app matches the TABLE anchor and mesh top by position and height. The chair partly blocks the table. From the initial pose, use the command `pico-cli camera move --text "move left 4 meters then move backward 0.5 meters then turn right 25 degrees then look down 29 degrees"` (pose `[-4, 0, 0.5]`, rotation `[0.945198608554187, -0.24444489876526346, -0.2095459132183759, -0.05419217755677928]`) and relaunch the app: it seats on the visible round table (`nearestTable=1.377 m`, `tableY=0.743 m`); on the signed v1.0 APK `ALPHA` gave the red refusal at `+42.0 cm` (`18-bedroom-visible-table-clean.jpg`–`22-bedroom-visible-table-alpha-red.jpg`, `b1-bedroom-visible-table.log`), while v1.1 shows the amber `Proposed · avionics bay + core manifold` proposal and `Apply plan` isolates the pair at 0.65x (§3). Known v1.0 bedroom issue: one run showed `TABLE_LOST` after 23.1 s; launch `ALPHA` right after seating or tap `Rescan` to seat again and launch `ALPHA` immediately (the Quick start card with `Place it on my table` is hidden once seated); for the observed loss see `b1-bedroom-visible-table-first-run.log`. The v1.1 anchor-watchdog change fixes it: the scripted bedroom route holds the isolated state for 25 s with no `SURFACE_LOST`, and a separate 102 s hold (`docs/evidence/stability-90s/`) logs 20 positive `ANCHOR_PRESENCE` checks, one every five seconds, and 25 in the 115 s of its journal (pre=2, hold=20, between=1, post=2, last check 10.525 s after the hold end), with same PID 10361 and no `SURFACE_LOST`/`TABLE_LOST`.
- **Selection & contour**: up to four TABLE candidates get thin outlines from the hull or an estimated ellipse (selected emerald, hovered violet, others cyan; no torus ring, no rectangular frame; deck nearly invisible) plus invisible collider boxes. Hover + tap/pinch on another table seats the assembly there; on the table in use it changes nothing. Panels/command bar translate with the assembly anchor and use an outward seated layout. At zero separation, the nominal collar foot rests on the tabletop (`pivotY = tableY + 0.190 m × scale`), with no display clamp/teleport.
- **Active look-down guide**: after the assembly is seated on a detected table that is in front of you and below the view (`downAngle > 32°`), `LookDownGuidePolicy` uses the HMD rotation from `HMDTrackingProvider` (converted through the SpatialView root) to compute gaze pitch. If the gaze stays above **−15°** for **1 s**, a small pill **`↓ Look down at your table`** (420 × 84 dp, non-blocking) is anchored 1.2 m along the gaze and 12° below the gaze axis, facing the viewer and following the head pose. It hides immediately when pitch reaches **−22°** (7° hysteresis band −15°…−22° prevents flicker), when the table enters view, or when seat/pose is lost; once you have looked at the table it does not come back until the model is seated again (another table, or `Rescan`); it never shows before seating, without pose, or on an eye-level table already in view (museum) / a 29° down gaze (bedroom). The scripted living-room route logs `HMD_POSE ... pitch=0.0`, `LOOK_DOWN_GUIDE visible=true pitch=0.0 seated=true poseKnown=true`, then after the look-down camera move `LOOK_DOWN_GUIDE visible=false pitch=-22.2 seated=true poseKnown=true`; capture `03-livingroom-after-allow.jpg` shows the guide and `04-livingroom-seated.jpg` shows it absent with the model visible. The larger live table preview is documented as a proposal, not implemented.
- **Panels & camera**: the inspector is compact by default (part title/code, `StatusPill`, R1/R2 live margins, surface/guidance/table-fit line) and **`Details`** expands the full inspector (`Hide Details` collapses). Panel placement depends on the viewpoint. In the living room, the floating layout lowers the gaze bar below the copilot bottom row and model foot, nudges copilot below onboarding, places the inspector clear of the avionics bay; seated layout keeps copilot/bar apart. On a fresh living-room launch after auto-seating, the table/model sit low in the default emulator view: look down (the scripted route turns right 12° and looks down 50°) to bring table, assembly and both panels into frame. The duplicate `SURFACE · SURFACE` badge is fixed; permission state reads `SURFACE · SCENE PERMISSION REQUIRED · REFERENCE ONLY`. On emulator anchors the surface badge/row shows a separate `SIMULATED` pill and `Surface Origin = EMULATOR_SIMULATED`; the export carries `surfaceProvenance: EMULATOR_SIMULATED` and `surfaceSimulated: true`.
- **State truth / single calculation**: a successful scan (including a cold relaunch with permission already granted, or the inspector **`Rescan`** button) auto-seats on a valid TABLE; when the table is too far, the Quick start card closes all the same and the panels show the way; if the assembly is deliberately floating on a detected table the badge is amber `SURFACE · TABLE READY — NOT SEATED` and table-fit/FITS stays hidden. `5. Reset Nominal Stage` keeps a native seat when already seated. While seated, the app checks periodically. If it detects anchor loss the app switches to `SURFACE · TABLE LOST · RESCAN`, clears the detected evidence/candidates and offers `Rescan` (a real new probe, not a snap). If the Android `SPATIAL_DATA` permission is revoked (2 s check, anchor-loss check or Rescan callback), the app dispatches `SurfacePermissionLost` → floating reference tabletop with `SURFACE · SCENE PERMISSION REQUIRED · REFERENCE ONLY` / `Scene Permission Required`, never `TABLE_LOST`. Live margins, pin callouts, header audit, expanded constraints and sign-off export are all derived from the same effective geometry (`EffectiveGeometry` + `GeometryDiagnosisEngine`, including active computed case, variant and AVN displacement); changing variant clears the active case. Moving AVN by hand updates R1/R2, pins and the export together. The exported file lists only the pins of the parts shown, gives the badge of the screen, and records as requests what was asked for, never what the headset reports by itself (the position of the head, the result of a search).
- **Bedroom direction cue**: when the model is floating and a distant table is tracked, amber text and a floor arrow guide the viewer. The v1.0 captures `docs/evidence/15`–`17` show the initial warning, seating and refusal across separate launches; the chair partly blocks the forward views. The v1.0 captures `18`–`22` show the table and cup clearly and the same v1.0 refusal after relaunch (`b1-bedroom-visible-table.log`). The v1.0 capture `09` shows the loss of the previous room’s table. Since v1.1 the same round table seats the full assembly and `Apply plan` isolates and recentres the avionics bay + core manifold pair at 0.65x (`docs/evidence/judge-walkthrough/17-bedroom-seated.jpg`–`19-bedroom-alpha-isolated.jpg`).
- **Table fit / live margins**: the inspector shows `Table Fit` (projected XZ corners of the displayed view — case boxes, explosion, yaw and scale — against the usable table area and the real TABLE contour polygon inset 50 mm: the app keeps 5 cm free at the edge of a table, the line drawn there is the usable edge, and every overrun on the sign, on the panels and in the exported file starts from it; contour-aware max fitting scale/explode, overflow refusal) and the live `Cable gap` and `LiDAR gap`, with their margins. Auto placement applies only when the table centre is within **1.20 m** of the viewer, caps the search at **0.60 m** along the viewer-to-table direction, and uses the same offset bounds as sliding and diagnosis. Drag the `M4-AVN-210` part in 3D to move it within bounds and watch both margins update; a slide by hand stops at the edge of the usable area, and a command that would go past it is refused with the previous offset kept. The compact inspector and bottom bar show short amber warnings. Limits are rounded. If neither adjustment fits, the full recommendation says `re-center on TABLE / enlarge table`. On `livingroom_day`, the app seats the module near you, at the usable edge: there, even the first `Scale +` is refused. At the centre of the table (`Snap (0,0)`), Rev A fits at 1.65x. Rev B opened at 100% would run 3 cm past the usable edge at that scale, so the app closes it and cuts it.
- **Prompt safety**: negated requests (`not`, `no`, `n't`, `never`, `without`, `sauf`, …) and sentences the offline planner does not know return `Unrecognized prompt — no changes applied` with zero actions; `diagnose the weather` returns `No diagnosis case named — no changes made`, and `diagnose case GAMMA` returns `Unknown diagnosis case — no changes made`; out-of-range case values return `Values out of bounds — no changes made` and never show `Infinity`. Provider probes are guarded by a mutex and a newer Rescan cancels the previous `LaunchedEffect` scan; the anchor-presence check shares the same mutex.

> Emulator anchors are simulated scene data tied to the selected VST background (`livingroom_day`/`museum_day`). They are not real depth sensing. Scene switches or cold tracking service can return `0` anchors inside a bounded probe; the background image is never treated as a detected surface.

---

## 3. The engineer's route without a network, step by step

This is the route of v1.1. Since v1.2 it starts with the switch of the third row. The numbers and captures come from the [scripted run of 29 December](evidence/judge-walkthrough/README.md), on v1.2.

| Time | Action | What to observe |
| :--- | :--- | :--- |
| **0:00–0:20** | **Authorize** — scene, cold launch & `Place it on my table` | Select the scene with `pico-cli emulator config set background livingroom_day` (or the emulator window fallback in §2), install/launch the APK with `pico-cli app install` / `pico-cli app launch`. `ORBITAL-DOCK-M4` renders in Mixed Stage (`USDZ PBR 5/5`, Rev A 2 warnings). On the card, press **`Place it on my table`** → PICO dialog **`Allow`** (no `pm grant`). The probe runs automatically (`TABLE_READY`) and seats on the living-room TABLE (`DEVICE_SPATIAL_SURFACE`, contour 32 points). |
| **0:20–0:35** | **After Allow** | At the horizontal eye-level pose the low table and seated model are below the field of view, and only the sign shows, at the bottom edge of the screen (the v1.0 `Seated on your table` / `Got it` card is removed). About one second after seating the non-blocking **`↓ Look down at your table`** guide appears 12° below the gaze axis, 1.2 m away (capture `03-livingroom-after-allow.jpg`); it never appears before seating or when the table is already in view. The app does not move the headset; the 0.54 m coffee table sits below the vertical field of view. |
| **0:35–0:50** | **Look down** | Lower the gaze ~50° and turn right ~12° with the mouse, or run `pico-cli camera move --text "turn right 12 degrees then look down 50 degrees"`. As soon as the pitch reaches −22° the look-down guide disappears; the seated model, green tabletop contour, sign and card enter view. Turn on **`Engineer's tools`**, at the foot of the card: the large 3D `FITS THE TABLE · 2 gaps too small` verdict, Part Inspector on the left, Copilot panel on the right and gaze bar below take the place of the card, without stepping back (capture `04-livingroom-seated.jpg` before the switch; `05-livingroom-alpha-proposal.jpg` after it, with the proposal of the next row). The inspector reads `TABLE 1.56x0.93 m @ y=+0.54 · FITS 1.00x / 0%`, and the bar at the bottom shows `SIMULATED`. |
| **0:50–1:10** | **Open Advanced → ALPHA** | Press **`Advanced`**, under the Gemini card, then **`ALPHA`** under `COMPUTED DIAGNOSIS CASES (OFFLINE RULE-BASED)`. (`This layout`, above it, measures the plan on the table.) The **room-constrained plan** leads the card: requested→planned scale/explode, max fitting scale/explode and any overrun in centimetres (contour amber if reduced, red if refused). Findings show R1 `−0.50 / 30.00 / −30.5 mm / WARN`, R2 `0.00 / 25.00 / −25.0 mm / WARN`; source `RULE_BASED_OFFLINE`, provider `offline-rule-diagnosis-v1`, inputs `AVN X=-140.0 mm, OPT Y=155.0 mm`. Nothing has moved yet: the sign still says `FITS THE TABLE · 2 gaps too small`, with the two gaps. Press **`Apply plan`**: on the coffee-table contour **ALPHA requests 62% explode and applies 62%** (0.62450004, yaw −24°, no clamp), with AVN selected, an X section at depth ≈ 0.355 and envelopes/pins ON. The contour stays green, and the sign gets the subtitle `exploded view 62% fits inside the measured table edge`. |
| **1:10–1:35** | **BETA** | With the Advanced drawer open press **`BETA`** → distinct findings R1 `34.50 / 30.00 / +4.5 mm / PASS`, R2 `−13.00 / 25.00 / −38.0 mm / WARN`, and the line `Moves the module to the middle of the table.` Press **`Apply plan`**: **requested 69% explode is applied at 69%** (0.6919999, yaw −32°) after the single recentring of the yawed view on the table, with OPT selected and a Y section at depth ≈ 0.632. The contour is green and the amber sign now says `FITS THE TABLE · 1 gap too small`, with the subtitle `exploded view 69% fits inside the measured table edge`. |
| **1:35–2:00** | **+5 mm TEST, Export & verify** | Optional: with Advanced open press **`+5 mm TEST`** for the red `INFEASIBLE` card (best −18.5 mm, shortfall 23.5 mm, limiting R1, `Close` only); press **`Close`**, then **`Hide Advanced`** for the compact panel. Press **`Export Sign-Off`**; the app shows the amber Engineering Sign-Off receipt card (`1 of 2 gaps right` and `CHECKED ON DEVICE`; before v1.2 it said `4 of 5 parts clear`, and the number of steps recorded; the file and the log write `4/5 PASS (1 WARN)`) over the scene with the verdict hidden, and logs `Exported Engineering Sign-Off Brief -> files/signoff_orbital_dock_m4.json` (scripted run of 29 December, on v1.2: `7825 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 12 DSL ops` at journal line 81). The JSON is readable with the debug APK via `run-as` (schema 2.0: `roomPlan.applied` / `roomPlan.pending` with pending case identity, status and target offset/yaw, `renderedVisiblePartIds`, `effectiveIsolation`, `dslLog.appliedMutations`, `requests`, `events`, `dslLog.retention` with 128 commands / 6 copilot intents, `surfacePlacement`, `copilotPlans`); the signed release has no `run-as`. |

**Color meaning in the living-room route.** `FITS THE TABLE` = the view actually displayed fits inside the measured table edge: green `FITS THE TABLE · true size` when both clearances also pass, amber `FITS THE TABLE · 2 gaps too small` (or `1 gap too small`) while one is short; a scale other than 1 is always written. When the table stops a change, the line around it turns red, and the sign turns amber with `Stopped at the edge of the table` as its second line, until the next change that fits. Amber contour/plan = the requested explode/scale was reduced to fit or cut against the real contour and current offset (the plan card shows requested → applied: **ALPHA 62% → 62%** and **BETA 69% → 69%** after the single recentring, both green contour on captures `05`–`08`); the verdict is also amber for an adjusted or proposed view (section cut or pending proposal). Red = `TOO SMALL · assembly overflows` before a proposal, or `TOO SMALL · showing the 2 parts in worst conflict` only once the isolated pair is actually displayed; when an approved plan settles both gaps, as `REC-1` does, the sign says `TOO SMALL · showing 1 of 5 parts · all gaps pass`. The two strips under the title are about the distances between parts: `cable gap` (avionics bay to core manifold) and `LiDAR gap` (avionics bay to LiDAR turret) are dark brown with the distance they need, then green with `OK`. They are hidden in exploded views, where only the title counts the gaps.

**Optional — museum room (1.00 × 1.00 m table, v1.1 route; since v1.2, turn on `Engineer's tools` once the model is seated):**
1. `pico-cli emulator config set background museum_day`, reset the camera, relaunch and grant access if prompted. The default probe logs `TABLE_TOO_FAR` at `14.478 m` (about 14.5 m). Turn the view left about 35° with the mouse and hold **`W` for 10.8 s** (about 12.1 m at ~1.12 m/s; the scripted route uses the equivalent PICO CLI camera move), then relaunch with permission retained for a fresh scan until the app auto-seats on the about one metre TABLE (`nearestTable=2.379 m`). Without the relaunch, the model seats by itself once you are within 2.40 m of the table. The scripted route captures `11-museum-far.jpg` and `12-museum-seated.jpg`.
2. Press **`Scale +`** four times until the HUD reads **`1.65x`**. Since v1.1 the table-fit guard automatically engages the schematic section cut from the **1.60×** preview threshold because the 62% exploded preview would run `11 cm` past the usable edge; the contour turns amber and the 3D verdict reads **`1.65× · 62% exploded preview · 11 cm past the usable edge → schematic section cut`** (`CUT Y 65%`; scripted capture `13-museum-scaled-165.jpg`). The cut is schematic: each partly crossed part is masked or axially compressed to a minimum 18% and triangles are not sliced; between 1.001× and 1.60× a section is engaged only when the displayed exploded view actually overflows while the assembled view fits. Open **`Advanced`** and press **`ALPHA`** to show the pending amber 3D verdict **`Proposed · section cut`** with the distinct subtitle **`1.65× · 62% requested explode · 8 cm past the usable edge → schematic section cut`** over the section-cut scene (`14-museum-alpha.jpg` and the journal in [`evidence/judge-walkthrough/`](evidence/judge-walkthrough/README.md)). The v1.0 signed-APK run (`62% → 18%`, `+15.7 cm`; `docs/evidence/11-museum-far.jpg`–`14-museum-alpha-amber.jpg`, `b1-museum-*.log`) remains the published v1.0 evidence.

**Optional — bedroom scene (round wooden table 0.318 × 0.318 m, v1.1 route; since v1.2, turn on `Engineer's tools` once the model is seated):**
1. `pico-cli emulator config set background bedroom_day`, reset the camera, relaunch and grant access if prompted. Default probe logs `TABLE_TOO_FAR` at `3.396 m`. The room has a small round wooden table 0.318 m beside the armchair (with a cup on it); the semantic `TABLE` anchor and the unlabeled mesh fit match by position and height.
2. **Visible-table view (recommended proof):** start from the default camera pose, run the move below, then relaunch with permission retained (the scripted walkthrough force-stops the app, moves the camera and relaunches with permission kept) and press **`ALPHA`**:

```bash
pico-cli camera move --text "move left 4 meters then move backward 0.5 meters then turn right 25 degrees then look down 29 degrees"
# pose: position -4, 0, 0.5 and rotation quaternion 0.945198608554187, -0.24444489876526346, -0.2095459132183759, -0.05419217755677928
```

The round table and its cup are visible in the foreground; relaunch seats the full assembly on it (`PROBE ... nearestTable=1.377 m`, `DECISION ... tableTopY=0.743 center=(0.106,-1.629) size=(0.318,0.318) method=MESH_GEOMETRY_FIT_UNLABELED`, `DEVICE_SPATIAL_SURFACE pivotY=0.93313736`), draws the red contour and shows the red 3D verdict **`TOO SMALL · assembly overflows`** before any proposal.
3. Open **`Advanced`**, press **`ALPHA`**: the pending proposal shows the amber 3D verdict **`Proposed · avionics bay + core manifold`** and the subtitle **`32 cm table · assembly too wide → avionics bay + core manifold, 0.65x`**; press **`Apply plan`**. The full assembly disappears; only the `M4-AVN-210` avionics bay + `M4-FLD-104` core manifold pair remains at 0.65x, recentred on the visible round table, and the verdict becomes red **`TOO SMALL · showing the 2 parts in worst conflict`** (`docs/evidence/judge-walkthrough/15-bedroom-far.jpg`–`19-bedroom-alpha-isolated.jpg`). Press **`This layout`** instead of `ALPHA` to measure the plan as first drawn: the pair that stays is then the LiDAR turret and the avionics bay, 5.0 mm apart, at 0.65x. While the pair is shown, `Rev A`, `Rev B`, a larger scale and scenarios 1 to 4 are refused, because the whole module would pass the edge: the bar at the bottom says so. `5. Reset Nominal Stage`, under `Advanced`, brings the original module back. The scripted route then holds this isolated state for 25 s (on v1.2: PID 4228, 13 dated positive `ANCHOR_PRESENCE` checks on ANCHOR-03, 6 of them after isolation, no `SURFACE_LOST`; journal lines 155/164/171/175 with `ANCHOR_PRESENCE_TRACKING started managers=mesh` then `stopped managers=mesh` after `Float Stage`); a separate 102 s untouched hold on the round table (PID 10361, `docs/evidence/stability-90s/`) logs 20 positive `ANCHOR_PRESENCE` checks, one every five seconds, and 25 in the 115 s of its journal (pre=2, hold=20, between=1, post=2, last check 10.525 s after the hold end), 0 `SURFACE_LOST`/`TABLE_LOST`, and a distinct third capture after a 5° camera move showing the model still seated. The v1.0 ~20 s seat loss (23.1 s measured; [`evidence/b1-bedroom-visible-table-first-run.log`](evidence/b1-bedroom-visible-table-first-run.log)) is fixed by the anchor-watchdog change. The v1.0 signed-APK refusal (`+42.0 cm`) and visible-table captures `18`–`22` remain in `docs/evidence/` as historical v1.0 evidence.

Optional tests after the main route — open **`Advanced`** and press **`+5 mm TEST`** for the red INFEASIBLE card (target +5.0 mm, best achievable −18.5 mm, shortfall 23.5 mm, limiting R1, actions none, **`Close`** only); the `AVN −1 mm` and `AVN +1 mm` buttons move the bay directly and update live margins, while `OPT −1`, `OPT +1`, `R1 −1`, `R1 +1`, `R2 −1` and `R2 +1` compute a `CUSTOM` case that still requires `Apply plan`; toggle **Envelopes**, **3D Pins (2)** (the number of pins this view can carry: 1 while the avionics bay or the LiDAR is hidden, 0 while both are), **Section Cut**, **Rev B · 0 to fix** (once a plan is applied, the other button reads **Rev A, moved**: it puts the original layout back); tap **`Rescan`** to re-probe the table. `Hide Advanced` returns the compact main panel. Invalid case values return `Values out of bounds — no changes made`. Dragging `M4-AVN-210` in 3D was not verified on the signed v1.0 release; v1.1 adds an explicit 1.75× grab collider (`AvionicsGrabPolicyTest`) and direct AVN 1 mm steps. On 25 and 26 December 2026 the simulated hand of the emulator pulled the bay slowly on signed test builds: the gap followed the hand, up to 33.5 mm, and its line turned green at 30. The same reducer path is covered by JVM tests and the debug-only `MOVE_AVN` command.

---

## 4. Five historical offline presets (still available)

The 5 original demo scenarios remain available under **`Advanced`**, at `QUICK COPILOT SCENARIOS (5)`, and delegate to `OfflineDeterministicCopilotClient` (`offline-deterministic-v2`, badge `OFFLINE · PRESET`); they are **not** computed diagnosis and are labelled as presets:

1. **Full Clearance Audit** (`INT-AUDIT-01`) — Rev A, 45% explode, envelopes + both pins ON.
2. **Isolate Critical Gaps** (`INT-ISO-02`) — Rev A, 75% explode, −28° yaw, `cable gap` margin −10.5 mm and `LiDAR gap` margin −20.0 mm.
3. **Thermal/Avionics Cut** (`INT-SEC-03`) — Rev A, 22% explode, X section at 0.00 m, THM masked, FLD sliced, pins ON.
4. **Simulate Rev B Fix** (`INT-REVB-04`) — Rev B offsets, 35% explode, 2 of 2 gaps right, +31.5/+30.0 mm pins.
5. **Reset Nominal Stage** (`INT-RST-05`) — Rev A, 0% docked, seat on the table and journal kept.

These percentages are the most a scenario asks for. It opens the module only as wide as the table allows where it stands: in the living room, at the place where the model arrives, scenario 2 opens 55% and says `Explode 55%, all this table allows here`.

The buttons put the named revision back, as `Rev A` or `Rev B` does. The same words typed in the field change only the view, and leave an approved plan on the table, unless the sentence names a revision or resets the stage.

These presets and the computed engine use separate evidence sets; the UI/export always labels which source produced the findings (`OFFLINE · PRESET` vs `OFFLINE · COMPUTED`). A proposal or a plan that comes from Gemini has its own badge, `LIVE · gemini-4-neon` or `RECORDED · gemini-4-neon`.

---

## 5. Gestures and debug-only ADB

These gestures and buttons are those of the engineer's tools. Without them, the hand does what [the first screen](#the-first-screen) says.

- **Tap**: select a 3D part, or another detected table, which seats the model there. On the table in use it changes nothing: `Snap (0,0)` centers the model.
- **Drag**: on the avionics bay, move it; on another part, orbit yaw/pitch with `Drag: Orbit 3D` or slide X/Z with `Drag: Slide XZ` (a button of the bottom bar switches between the two); on the bare table, slide X/Z in both modes. Raising the hand pushes the model away from you and lowering it brings it closer. Native-table slides stop at the edge: they are bounded by the table/contour and displayed footprint (`TableFitPlanner.offsetBounds`; the living-room native pose has Z = −0.2394239 m), while the ±0.24 m X / ±0.16 m Z constants only clamp the reference/fallback surface; 32 mm magnetic centre snap (distinct from the < 1 mm step tolerance).
- **Pinch / `Scale -` and `Scale +`**: from `0.65x` to `1.65x`, collar clearance adjusted when surface-locked.
- **`Amb ON`**: turns off the ambient bed (`Amb OFF`). **`SFX ON`**: turns off every sound, the ambient bed included (`MUTED`).
- **`Hide panels`**, on the bottom bar once the model is on the table: leaves the model, its sign and the bar. `Show panels` brings the rest back.

```bash
CMD=(adb shell am broadcast -a com.yannabadie.spatialspeccopilot.ACTION_SPATIAL_COMMAND)

# Computed diagnosis, two-step confirmation
"${CMD[@]}" --es cmd CASE_DIAGNOSE --es case ALPHA
"${CMD[@]}" --es cmd DIAGNOSIS_CONFIRM
"${CMD[@]}" --es cmd CASE_DIAGNOSE --es case BETA
"${CMD[@]}" --es cmd DIAGNOSIS_CONFIRM
"${CMD[@]}" --es cmd CASE_DIAGNOSE --es case INFEASIBLE
# the next confirm is a no-op on the INFEASIBLE proposal, state unchanged:
"${CMD[@]}" --es cmd DIAGNOSIS_CONFIRM
"${CMD[@]}" --es cmd DIAGNOSIS_DISMISS
"${CMD[@]}" --es cmd CASE_DIAGNOSE --es case CUSTOM --es avn_dx_mm -120 --es opt_y_mm 180
"${CMD[@]}" --es cmd CASE_OVERRIDE --es avn_dx_mm -120 --es opt_y_mm 180

# Surface probes
"${CMD[@]}" --es cmd SURFACE_PROBE --es probe planes
"${CMD[@]}" --es cmd SURFACE_PROBE --es probe mesh
"${CMD[@]}" --es cmd SURFACE_PROBE --es probe both
"${CMD[@]}" --es cmd SURFACE_SCAN
"${CMD[@]}" --es surface snap

# Historical presets / direct controls
"${CMD[@]}" --es cmd SCENARIO --es scenario FULL_CLEARANCE_AUDIT
"${CMD[@]}" --es cmd SELECT_PART --es part M4-OPT-402
"${CMD[@]}" --es cmd SET_VARIANT --es value REV_B
"${CMD[@]}" --es cmd SET_EXPLODE --es value 1.0
"${CMD[@]}" --es cmd SET_SCALE --es value 1.65
"${CMD[@]}" --es cmd MOVE_AVN --es dx_mm 30 --es dy_mm -20
# debug-only reducer fixture, not the runtime pose source:
"${CMD[@]}" --es cmd VIEWER_POSE --es x -2.05 --es z -0.45
"${CMD[@]}" --es cmd export_signoff
"${CMD[@]}" --es cmd RESET
```

Log markers:
- `Copilot computed proposal provider=offline-rule-diagnosis-v1 mode=OFFLINE_COMPUTED case=ALPHA status=CANDIDATE ...`
- `DIAGNOSIS action=... decision=APPLIED|DISMISSED|INFEASIBLE source=RULE_BASED_OFFLINE caseId=... bestAchievable=... shortfall=... limitingRule=R1`
- `SpatialSpecSurface: PROBE ...`, `ANCHOR ...`, `DECISION ...`
- `SpatialSpecStage: SURFACE_STATE ...`
- `SpatialSpecStage: LEVER action=... manualAvn=... scale=... explode=... variant=... liveAvnCoreMargin=... liveOptAvnMargin=... fit=... contourOverflow=... headline=... advisory=...`
- `SpatialSpecStage: HMD_PROVIDER started=... restartNonce=...`, `HMD_POSE raw=... content=... pitch=... poseAvailable=true`, `HMD_POSE unavailable poseAvailable=false ...`, `LOOK_DOWN_GUIDE visible=<true|false> pitch=<deg> seated=<bool> poseKnown=<bool>`
- `SpatialSpecSurface: COORD_CONVERSION rootId=... rawOriginContent=... viewer=(...) viewerPoseAvailable=true`
- `SpatialSpecStage: PERMISSION_REVOKED ... -> SurfacePermissionLost`

Only the debug build registers the ADB command receiver. Its viewer pose command is a test fixture; the receiver and `MOVE_AVN` exist only in the debug source set, and runtime viewer pose comes from `HMDTrackingProvider`. The signed release has no receiver and no `ACTION_SPATIAL_COMMAND` string. The code that reads `SET_VARIANT`, `SET_EXPLODE` and `SET_SCALE` is in the main source set, where nothing calls it.

---

## 6. Honest runtime boundary: emulator 6.3.1 vs physical PICO OS 6 headset

See [SCENE-UNDERSTANDING-AND-EMULATOR-MATRIX.md](SCENE-UNDERSTANDING-AND-EMULATOR-MATRIX.md) for the full matrix.

- **v1.2**: what was run on it, and on which build, is in the [release notes](submission/APK-RELEASE-NOTES.md#release-notes-12). The [scripted walkthrough](evidence/judge-walkthrough/README.md) of 29 December (run `20261229T133538Z`, debug build of commit `4debb56`, SHA-256 `76962a4438191e85d14c85acbd3d66435c3ccb5823a83884559be202a46d1e6e`) passes in the three rooms, with no request to Gemini. The lines below are about v1.1 and v1.0.
- **v1.1 verified on emulator**: scripted route on a v1.1 debug build of the final source, 27 December (run `20261227T132734Z`, 2026-12-27T13:27:34Z, PICO CLI 1.0.1, APK SHA-256 `bc7899f5c0c053bdb2f1b94fb97331f06baab9baa4582f09c4c9eb67b24fcebb`, 42,918,891 bytes, 195-line journal `aa676b47…`, 19 distinct captures) in [its archive](evidence/judge-walkthrough/runs/20261227T132734Z/): active `↓ Look down at your table` guide visible at horizontal after Allow (`LOOK_DOWN_GUIDE visible=true pitch=0.0`) and absent after look-down at the −22° hysteresis threshold (`visible=false pitch=-22.2`), ALPHA requested/applied 62% (−24°) and BETA requested/applied 69% (−32°) after one recentring, both with a green contour and an amber sign that counts the gaps too small, Advanced drawer for `ALPHA`/`BETA`/`+5 mm TEST`, amber receipt `4 of 5 parts clear` with the 3D verdict hidden (`12 DSL ops` at journal line 80), 1.65× museum preview 11 cm and ALPHA requested 8 cm, visible-table bedroom red `TOO SMALL · assembly overflows` then amber `Proposed · avionics bay + core manifold` then red `showing the 2 parts in worst conflict` only after Apply, isolation held for 25 s with PID 7464, 12 dated positive (7 of them after isolation) anchor checks and no `SURFACE_LOST`, then `ANCHOR_PRESENCE_TRACKING started managers=mesh` / `stopped managers=mesh` (journal lines 154/172), plus a separate 102 s bedroom round-table hold on the build of 19 December (PID 10361, 20 positive checks, 25 in the 115 s of its journal, pre=2/hold=20/between=1/post=2, last check 10.525 s after the hold end, `--sanitize-only` byte-exact replay from restricted raw inputs outside the repo) (`evidence/stability-90s/`); **682 debug / 110 suites and 683 release / 111 suites** on 28 December 2026. The low table and model remain below the field of view until the user looks down; no blocking card remains, and the live table preview is not implemented. The signed v1.0 APK stays published, unchanged.
- **Signed v1.1 APK on emulator**, 27 December 2026: clean install, access to the room refused then given, the three rooms, an approved and a refused plan, the export, the network off, and two live requests to Gemini. [What was run on which build](submission/APK-RELEASE-NOTES.md#release-notes-11).
- **Verified on emulator**: SDK 6.3.4 build, cold install/launch, 5 USDZ parts, ECS audio attach, scene probe APIs, thin contour + compact panels, permission-revoked relaunch, computed diagnosis flows, room-plan foreground/amber-red tones, sign-off export with `roomPlan`, signed release packaging and on-screen signed-release journey. On the final v1.0 signed `816cc69a…` (tests 93/93 debug, 81/81 release): `Place it on my table` → `Allow` → auto-seat, step back, ALPHA propose→Apply plan, BETA propose→Apply plan, Export (`7083 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 19 DSL ops`), cold relaunch auto-seat, table lost, UI Rescan new scan, museum table auto-seat + 1.65× + ALPHA amber plan, and bedroom auto-seat on the 0.318 m round wooden table + ALPHA red refusal in both the partly obstructed forward view and the clear view (`18`–`22`, `b1-bedroom-visible-table.log`); captures `docs/evidence/01…22*.jpg`, logs `docs/evidence/runtime-session.log`, `build-and-verify.log` and `b1-*`/`b2-scene-command.log`.
- **Not verified**: physical PICO OS 6 headset optical/depth sensors, real-room table measurement with a tape, hardware binaural HRTF listening, the new sounds for bay moves, refusals and `Apply` through headphones (so far checked only in the log), and store-ready publication. No physical headset was connected in this pass. The release runs used PICO CLI camera moves and relaunches; keyboard timings are approximate (keyboard speed measured at 1.12 m/s), and physical headset approach remains untested. The bedroom table is partly obscured in the forward view and visible at the documented PICO CLI 1.0.0 pose.
- **VST background vs surface**: the emulator scene background is a backdrop; surface claims come only from granted Sense API anchors or the explicitly labelled reference tabletop.
- **Gemini**: the v1.1 proposals were tested live on PICO Emulator 6.3.1 on 22 December 2026 with a debug build, separately from the scripted walkthrough, then ten times from 25 to 27 December: twice with a debug build, six times with test builds signed with the release key, twice with the signed v1.1 APK. Never on a headset. The [guide](JUDGE-TEST-GUIDE.md#ask-the-ai-yourself) gives the steps of v1.2; results and limits are in [LIVE-COPILOT-DEMO.md](LIVE-COPILOT-DEMO.md). The offline route needs none of it. The live run of 17 December 2026 on Emulator 6.2.1 used a v1.0 debug client that v1.1 no longer contains.
- **Film**: it shows the signed v1.2 APK, except two outlines of the table, recorded with earlier versions, and seven cards on how AI agents built the app, drawn by a program. [`docs/FILM.md`](FILM.md) gives its link, what each shot shows, and the earlier film of v1.0 (v3.1, 2:34.49). The first film, 1:41, is retired from the public repository.

## 7. Live answers of the AI: build, network and details

The steps are in the [guide for judges](JUDGE-TEST-GUIDE.md#ask-the-ai-yourself). This section keeps what they leave out, and what the engineer's tools add.

The offline route above never needs a network. This part does, and it needs a build that contains the relay address. The signed releases since v1.1 contain it. A build without it has no **Ask the AI** button, and only replays the recorded answers. To build it yourself:

```bash
./gradlew assembleDebug --no-daemon -Pspatialspec.aiRelayBaseUrl=https://spatialspec-relay-cctvcfzcqq-uc.a.run.app
```

The restored `Pico_Emulator_6_3_1` image can start in airplane mode with Wi-Fi off, and a wrong date breaks HTTPS. `adb shell cmd connectivity airplane-mode disable`, `adb shell svc wifi enable` and `adb shell date` put the first two right and show the third.

- **`Ask the AI`**, on the card, turns the AI on the first time. Among the tools, **`Turn on the AI`** is in the Copilot panel, under the prompt field. The app remembers the choice until you press **`Turn off the AI`**, which takes the place of the first button and is there at any moment. While a recorded proposal is open and the AI is off, the Copilot panel gives its place to the proposal: press `Dismiss` or `Close` to see the button again.
- **`Ask the AI`**, beside the field of the Copilot panel, stays grey until the sentence can be sent, and while a proposal is open. The key of the keyboard only closes the keyboard. `Same sentence offline` shows what the offline planner makes of the same sentence, and changes nothing.
- **Rev A only.** Proposals start from the original layout: with `Rev B` on the table, the Copilot panel asks for `Rev A` first, and the card offers **Back to the first design**.
- **The expected answers.** For the sentence of `REC-1`, the two clearances became 45.0 mm and 30.0 mm in the test of 22 December. The app stops waiting after 55 seconds. `Show request and answer` is on the open proposal only: it goes away with `Apply`, `Dismiss` or `Close`.
- **`Export Sign-Off`** gives the margins of the layout you approved: for clearances of 45.0 mm and 30.0 mm, `Rev A -10.5 / -20.0 → approved +15.0 / +5.0 mm` and `Rev A, moved by Gemini`. The JSON uses schema 2.1: it records the model, the moves, the verdict and your decision.
- **Without a network** the badge says `NO NETWORK`. `Same sentence offline` still shows what the built-in planner makes of the sentence, and `Replay a recorded proposal`, under `More` once the AI is on, replays three stored answers (`REC-1` to `REC-3`) with a fresh geometry check on the device.
- **The first answer can take longer.** A relay that nobody used for a while needs about 12 s to start. `Turn on` wakes it up.
- **`NOT HERE · nothing was changed`**: the answer is right, but the model stands too close to the edge of the table for it. Slide the model away from the edge: the app measures the same answer again on the way, without a new request.
- **Answers vary.** Gemini can propose different moves for the same sentence. The app checks each answer again, so the verdict, not the exact numbers, is what to look at.
- **Requests are limited**: 5 per 10 minutes and 20 per day for one network address, plus daily and total limits for the whole demo. Judges receive a private code with the Devpost testing instructions; with the engineer's tools on, enter it under `More` → `Judge code (optional)` → `Save` to get higher limits.
- **`Cancel`** stops waiting. A request that has already left still counts. **`Turn off the AI`** also closes an open Gemini proposal: the app cancels a request on its way and starts no other one.
- **What can go wrong**, with examples: [LIVE-COPILOT-DEMO.md](LIVE-COPILOT-DEMO.md#what-can-go-wrong).
