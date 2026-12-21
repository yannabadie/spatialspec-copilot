# SpatialSpec Copilot

**Same part. Three rooms. Three answers.**

## What it does

SpatialSpec Copilot puts a five-part docking assembly on your table and checks it there.

- **It finds the table.** Press *Place it on my table* and allow scene access. When a table is within range, the app reads the room mesh, seats the assembly on it and outlines the tabletop in green.
- **It diagnoses the assembly.** Each case checks two clearances. When a plan is possible, the app shows which part to focus on, how far to separate the parts and where to cut the view. The model waits for approval.
- **It checks the plan against your room.** On the coffee table, the plan fits. At 1.65x on the museum table, ALPHA turns the outline amber and proposes reducing separation from 62% to 18%. In the emulator's bedroom scene a small round wooden table 0.318 m sits beside the armchair; against that table the app refuses ALPHA in red and says by how much the requested view overruns: 42 centimetres. The chair partly blocks the forward view. Use the camera move under *Optional — bedroom scene* for a clear view of the table.
- **It says no when the answer is no.** Try +5 mm on ALPHA. The app shows why it’s infeasible and gives the best margin it found.
- **It leaves a record.** The sign-off file holds the measurements, the room plan and the recent steps.

Everything runs offline. The release build does not ask for internet access.

At 1.65x in the museum, the requested separation exceeds the usable width by 15.7 cm. ALPHA proposes 18% instead of 62%. See the [museum](docs/evidence/probe-museum-alpha-165.json) and [bedroom](docs/evidence/probe-bedroom-alpha.json) debug exports and the signed results in `docs/evidence/11-museum-far.jpg`–`22-bedroom-visible-table-alpha-red.jpg`. The chair partly obscures the 0.318 m round table in the two forward views. At the visible-table PICO CLI 1.0.0 pose (command under *Optional — bedroom scene*) the signed v1.0 APK seats on the round table. ALPHA then shows `REFUSED` at `+42.0 cm` (`18-bedroom-visible-table-clean.jpg`–`22-bedroom-visible-table-alpha-red.jpg`, `docs/evidence/b1-bedroom-visible-table.log`).

## Challenges we ran into

Every test was green, and the app was still wrong. One agent had built the placement. Another compared its screenshots with the room mesh, using the television and the table as known points. The table overlay was 25.6 centimetres too close because a coordinate conversion missed the view origin. After the fix, the outline follows the front and back edges of the table within two centimetres.

## Demo film (2:34)

Watch the film: **[https://youtu.be/Z4ltkuhWaBo](https://youtu.be/Z4ltkuhWaBo)**

A 2:34.49 capture from the signed release on **PICO Emulator 6.3.1** (SDK 6.3.4 / computed diagnosis build): the coffee table, museum reduction, bedroom refusal, offline diagnosis, terminal verification, and before/after table-contour comparison. Film page, subtitles and manifest: [`docs/FILM.md`](docs/FILM.md).

## Try it in two minutes

1. **Install** the signed release APK (`SpatialSpec-Copilot-v1.0-release.apk`) from the GitHub releases page: **[v1.0](https://github.com/yannabadie/spatialspec-copilot/releases/tag/v1.0)** (SHA-256 `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`). For the CLI, use **PICO CLI 1.0.0** (`@picoxr/pico-cli@1.0.0` on the public npm registry; version 0.7.0 returns `Unknown command`): install or update it with `npm install -g @picoxr/pico-cli@1.0.0`, make sure the npm global bin directory is on your `PATH` (for example `export PATH="$(npm prefix -g)/bin:$PATH"`; `pico-cli --version` must report `1.0.0`), then start **PICO Emulator 6.3.1**, select the scene with `pico-cli emulator config set background livingroom_day`, install the downloaded file with `pico-cli app install SpatialSpec-Copilot-v1.0-release.apk --replace`, and launch **SpatialSpec Copilot** with `pico-cli app launch com.yannabadie.spatialspeccopilot` (dated example: [`docs/evidence/b2-scene-command.log`](docs/evidence/b2-scene-command.log); `adb install` also works).
   **Scene-selection fallback (no CLI):** in the PICO Emulator window, click the landscape icon in the left sidebar (second icon, under the home icon) → **Environment Preview** → choose **Livingroom Day** (the museum tile is spelled **Mesume Day**, not Museum Day; the list also holds Bedroom Day/Night, Livingroom Night and Mesume Night). Clicking a tile leaves **Environment Preview** open with the tile highlighted; close it with the **X at the top right** of the window. The emulator log confirms `setScene: requested=...` and `SWITCH_MR_SCENE sceneCode=...`; relaunch the app after the scene change.
2. **Authorize**: On first launch, press **Place it on my table**, then **Allow**. If access is already granted, wait for the scan. The app scans the room and seats the assembly on the detected table.
3. **See it**: press **`Got it`** and step back with the emulator `S` key for 1.6 s. The seated assembly, green tabletop contour, Part Inspector and Copilot panel are visible.
4. **Diagnose**: press **`ALPHA` → `Apply plan`**, then **`BETA` → `Apply plan`**. Optional: press **`+5 mm TEST`** for INFEASIBLE, then **Close**.
5. **Export**: press **`Export Sign-Off`**. The receipt shows an amber warning. The app logs `Exported Engineering Sign-Off Brief -> files/signoff_orbital_dock_m4.json`; to read a separate debug export, use `adb shell run-as com.yannabadie.spatialspeccopilot cat files/signoff_orbital_dock_m4.json` (release has no `run-as`).

**Optional — museum table (1.00 × 1.00 m):** `pico-cli emulator config set background museum_day`, reset the camera, relaunch and grant access if prompted. Turn left about 35°, hold **W** for 10.8 s, then relaunch there for a fresh scan. Press **`Scale +`** four times until the HUD reads **`1.65x`**, then press **`ALPHA`**: the amber room-constrained plan shows `62% → 18%` and `+15.7 cm` overrun (see `docs/evidence/11-museum-far.jpg`–`14-museum-alpha-amber.jpg` and `docs/evidence/b1-museum-*.log`).

**Optional — bedroom scene (round wooden table 0.318 × 0.318 m):** `pico-cli emulator config set background bedroom_day`, reset the camera and relaunch. Grant access if prompted. The room has a small round wooden table 0.318 m beside the armchair (with a cup on it); the app matches a mesh surface to a nearby `TABLE` anchor (`method=MESH_GEOMETRY_FIT_UNLABELED`, `tableY=0.743 m`). For the partly obstructed view, hold **A** for about 3 s and **S** for 1.2 s, relaunch there and press **ALPHA** promptly for **REFUSED** at `+42.0 cm` (`docs/evidence/15-bedroom-far.jpg`–`17-bedroom-alpha-red.jpg`, `b1-bedroom-*.log`). For a clear view, start from the default camera pose. Run the move below, relaunch, grant access if prompted, dismiss any hint and press **ALPHA** promptly.

```bash
pico-cli camera move --text "move left 4 meters then move backward 0.5 meters then turn right 25 degrees then look down 29 degrees"
# resulting pose: position -4, 0, 0.5 and rotation quaternion 0.945198608554187, -0.24444489876526346, -0.2095459132183759, -0.05419217755677928
```

The round table and its cup are then visible in the foreground; the signed v1.0 APK seats on it (`nearestTable=1.377 m`, `pivotY=0.933 m`) and `ALPHA` shows the red **`ROOM-CONSTRAINED PLAN · REFUSED`** at **`+42.0 cm`** (`docs/evidence/18-bedroom-visible-table-clean.jpg`–`22-bedroom-visible-table-alpha-red.jpg`, `b1-bedroom-visible-table.log`). **Known v1.0 issue (bedroom):** in one bedroom run the app lost the table after 23.1 s and displayed its table-lost state (`SURFACE · TABLE LOST · RESCAN`). Launch **`ALPHA`** right after seating (within that window). If the table is lost, tap **`Rescan`** in the inspector to probe and seat again, then launch **`ALPHA`** immediately; the Quick start card with **`Place it on my table`** is hidden once the assembly has been seated, so that button is not available in the table-lost state. The fix is outside this signed build.
Expected checks: 93 debug tests and 81 release tests pass (`docs/evidence/build-and-verify.log`), the release APK has no INTERNET permission, and the film is under three minutes. Full command-level steps and ADB helpers are in [`docs/JUDGE-TEST-GUIDE.md`](docs/JUDGE-TEST-GUIDE.md); the detailed engineering evidence is below.

**Honest limits in one line:** verified on PICO Emulator 6.3.1 only (no physical headset), emulator anchors are simulated scene data, the emulated bedroom has a small round wooden table 0.318 m beside the armchair and the app seats on it (the armchair partly blocks the forward view; use the documented PICO CLI 1.0.0 pose command to see the table), the offline solver covers the two modelled clearance rules rather than arbitrary CAD, and live Gemini is isolated to the debug source set with historical proof on Emulator 6.2.1.

---

## Detailed build, APK and runtime proof

### What was built and tested

| Item | Value |
| :--- | :--- |
| Compiled SDK | **PICO Spatial SDK 6.3.4** (`spatialBom = 6.3.4`), `compileSdk = 35`, `minSdk = 35`, `arm64-v8a` |
| Verified emulator | **PICO Emulator 6.3.1** (`vendor.qemu.version=6.3.1`), guest display id `6.3.2`, Spatial runtime `6.3.0-rls.20261209`, API 36, model `swan_oversea_arm64` |
| Minimum emulator | **PICO Emulator 6.3+** for live scene anchors/probes (6.3.1 verified) |
| Debug APK (automation / `run-as`, debug-signed) | `app/build/outputs/apk/debug/app-debug.apk` — debug-signed automation build from the same source tree; not the judge artifact, and not bit-reproducible (its size and SHA-256 vary with the debug keystore and build environment) |
| Signed jury release APK (primary judge artifact, offline-only) | `app/build/outputs/apk/release/app-release.apk` — **33,417,114 B**, SHA-256 `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`; signed APK Signature Scheme v3 (RSA-3072; certificate SHA-256 `1eec1c632806221c8db273232c2e59330796c491570b47588c593d4b63dcfa13`); app label `SpatialSpec Copilot`; **no `android.permission.INTERNET`**, no Gemini/HTTP client classes, no `PreviewActivity`/`ProfileInstallReceiver` in merged manifest, backup disabled, no ADB command receiver (`ACTION_SPATIAL_COMMAND` absent from DEX). Release hardening covers: coordinate conversion through the real SpatialView root with real HMD pose; eye-level seated-card visibility; clamped room plan with zero refusal lines; authorization first through `Place it on my table`; readable start card; room-plan banner, amber/red contour and `roomPlan` export; HMD resume restart, missing-pose and permission-lost handling; and versioned `docs/evidence/` captures. |
| Physical headset | **Not available on this machine**; real-depth camera/headset surface proof is not claimed (see Limits) |

The signed release APK installs directly with `adb install` and is the judge artifact; it is offline-only and has no ADB command receiver, so the judge flow is entirely on-screen. The debug APK installs immediately, adds debug-only ADB test commands and lets judges inspect the sign-off JSON with `adb shell run-as`. Without the signing environment variables `assembleRelease` still produces an unsigned `app-release-unsigned.apk`; signing uses a jury keystore **outside the repository**, whose path and password are supplied only through environment variables (never in the repo, build files or logs).

### Rebuild and verify the signed jury APK

```bash
export SPATIALSPEC_KEYSTORE="<keystore-path-outside-repo>"
# password, or alternatively: export SPATIALSPEC_KEYCHAIN_SERVICE="<keychain-service>"
export SPATIALSPEC_KEYSTORE_PASS="<password>"
# builds, then runs apksigner verify and prints the SHA-256
./scripts/build-jury-apk.sh
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --verbose --print-certs \
  app/build/outputs/apk/release/app-release.apk
shasum -a 256 app/build/outputs/apk/release/app-release.apk
```

The signing script reads no keystore path or Keychain service from the repository: `SPATIALSPEC_KEYSTORE` is required, and the password comes from `SPATIALSPEC_KEYSTORE_PASS` or, when only `SPATIALSPEC_KEYCHAIN_SERVICE` is set, from the macOS Keychain (`SPATIALSPEC_KEYCHAIN_ACCOUNT` optional). `SPATIALSPEC_KEY_ALIAS` defaults to `spatialspec-jury`.

### Final runtime proof — signed APK `816cc69a…`

The final signed APK (`816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`, 33,417,114 B) was cold-installed on PICO Emulator 6.3.1 (`adb uninstall` + `adb install`; the installed `base.apk` pulled from the device matched the local SHA-256). The exact same signed build was driven through the on-screen flow, with one inspected capture per step and two versioned logs in [`docs/evidence/`](docs/evidence/): `runtime-session.log` and `build-and-verify.log`.

1. **Cold launch + authorize**: [`01-onboarding.jpg`](docs/evidence/01-onboarding.jpg) shows the Quick start card leading with the large **Place it on my table** button; tapping it opens the PICO dialog ([`02-permission-dialog.jpg`](docs/evidence/02-permission-dialog.jpg)); **Allow** (no `pm grant`) runs the probe automatically (`perm=GRANTED`, `observedMs=2024`, `tableCandidates=1 nearestTable=0.431 m`, `rootId=1048576`) and auto-seats (`DEVICE_SPATIAL_SURFACE pivotY=0.73235166 contourPoints=32`, `center=(0.121, −0.672)` in content space).
2. **Start card**: [`03-start-card.jpg`](docs/evidence/03-start-card.jpg) shows the enlarged 760×204 dp card (entity scale 1.55×, title `titleSmall`, subtitle `bodyMedium`, 69° down-angle line, `Got it` `ButtonDefaults.Regular`).
3. **Step back**: holding emulator `S` 1.6 s ([`04-step-back.jpg`](docs/evidence/04-step-back.jpg)) hides the card and shows the seated model, green tabletop contour, inspector, Copilot panel and gaze bar.
4. **ALPHA**: [`05-alpha-room-plan.jpg`](docs/evidence/05-alpha-room-plan.jpg) — the **ROOM-CONSTRAINED PLAN** banner leads the proposal card (scale 1.00x→1.00x, explode 62%→62%, max fitting 1.65x/100%, overrun in cm when any) with `Apply plan`/`Dismiss` directly below it; tapping **Apply plan** logs `decision=APPLIED` and `activeCase=ALPHA`.
5. **BETA**: [`06-beta-room-plan.jpg`](docs/evidence/06-beta-room-plan.jpg) — distinct BETA findings/plan; **Apply plan** logs `decision=APPLIED` and `activeCase=BETA`.
6. **Export**: [`07-export.jpg`](docs/evidence/07-export.jpg) — the amber sign-off warning; log `Exported Engineering Sign-Off Brief -> files/signoff_orbital_dock_m4.json (7083 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 19 DSL ops)`. The JSON includes `roomPlan`.
7. **Cold relaunch (permission kept)**: [`08-cold-relaunch.jpg`](docs/evidence/08-cold-relaunch.jpg) — force-stop + start logs a fresh probe (`observedMs=8255`, `nearestTable=2.245 m` from the real HMD pose) and auto-seats without any tap.
8. **Table lost**: [`09-table-lost.jpg`](docs/evidence/09-table-lost.jpg) — switching to `bedroom_day` logs `SURFACE_LOST surfaceId=PICO-MESH-1431C5F4 discovery=TABLE_LOST`; inspector and gaze bar show `SURFACE · TABLE LOST · RESCAN`.
9. **New scan**: [`10-new-scan.jpg`](docs/evidence/10-new-scan.jpg) — back to `livingroom_day`, tapping UI **Rescan** runs a fresh probe (`observedMs=3315`, `nearestTable=0.431 m`, new surface ID `PICO-MESH-941BB608`) and auto-seats; the seated model/contour/panels are shown after `S` 1.6 s.

Permission revocation was also checked on the final APK: `pm revoke … SPATIAL_DATA` killed the process and relaunch logged `perm=DENIED`, `discovery=PERMISSION_REQUIRED`, `mode=FLOATING_STAGE` (never `TABLE_LOST`); the live revocation transition `SurfacePermissionLost` (2 s check, anchor-loss check and Rescan re-read) is covered by JVM tests. Earlier signed builds are superseded historical artifacts and are not the current judge build.

### Coordinate conversion, contour alignment, and interaction behavior

- **Tracking → content conversion through the root SpatialView**: anchor transforms are converted through the real SpatialView root entity `content.localSpatialCoordinateSpace.origin` with `convertTransformFrom(..., null)` on the main thread (not an identity child and not a hardcoded 0.256). `COORD_CONVERSION rawOriginContent=(0.000,0.000,-0.256)` is logged; the living-room TABLE raw centre z `-0.416` is displayed at `-0.672`. The same converted transforms feed model/contour/arrow/panels/refusal/table search. The real **`HMDTrackingProvider`** pose is converted into content space (`HMD_POSE raw=(0,1.650,z) content=(0,1.650,z-0.256)`); `ViewerPoseTracker` feeds the 2.5 m table rule (`nearestTable=0.431 m` at start, `2.245 m` after stepping back on the final cold relaunch).
- **Measured contour alignment**: camera solved from TV SCREEN anchor (centre `-0.02, 1.55, -3.87 m`, half-sizes `1.030 × 0.585 m`) and table silhouette boundary points (focal 1287.1 px at 2160 px from emulator 80° FOV), cross-checked with `HMD_POSE raw`. On the two final captures ([`04-step-back.jpg`](docs/evidence/04-step-back.jpg) raw z `+1.811 m`, solved camera `(-0.0085, 1.6424, +1.8047)`; [`10-new-scan.jpg`](docs/evidence/10-new-scan.jpg) raw z `+1.800 m`, solved camera `(-0.0079, 1.6477, +1.7997)`), fitted contour front/back edges vs table anchor (`front z=+0.055`, `back z=-0.885`, height `0.542`) are: 04 **front −0.83 cm, back +1.20 cm**; 10 **front −1.25 cm, back +0.58 cm** — all within the 3 cm requirement. Table/JSON/script: [`docs/evidence/contour-offset-table.md`](docs/evidence/contour-offset-table.md), `contour-offset-raw.json`, `measure_contour.py`.
- **Authorization and start card**: the Quick start card's primary action is the large **`Place it on my table`** button, which launches the runtime `SPATIAL_DATA` request; the start card is 760×204 dp with entity scale 1.55× (~1.9× on screen), title `titleSmall`, subtitle `bodyMedium`, `Got it` `ButtonDefaults.Regular`. `SeatedViewHintPolicy` still hides it on **Got it**, on a tap/drag/scale, or automatically once stepping back brings the model into view; when the head pose is unavailable it stays visible until dismissed and displays `Head pose unavailable · step back with S or tap Got it`.
- **Room plan, contour colors and export**: the diagnostic card shows a colour-bordered **ROOM-CONSTRAINED PLAN** banner first (requested→planned scale/explode, max fitting values, overrun in cm when over, or "no seated native TABLE"). For a proposed change, choose Apply plan or Dismiss. For a refusal, choose Close. The tabletop contour turns **amber** when the plan is reduced and **red** when refused (default emerald when snapped). `lastAppliedRoomPlan` keeps the plan after apply and clears on float/variant/reset/loss/fallback; the sign-off JSON serializes `roomPlan` (table size, contour availability, requested and planned values, limits, overrun, fit, refusal and separate change flags, summary). The confirmation fix still applies clamped plans with the new case active and removes zero `+0.0 mm` refusal lines; the `0.45×0.30` refusal has no mutation and `infeasibleSummaryLine() == null`.
- **Head tracking, sleep and permission changes**: the HMD provider starts once and restarts only after a real background/sleep cycle (`ON_STOP` sets `poseAvailable=false`, `ON_RESUME` increments the restart nonce; permission dialogs pause without invalidating the stream). When the pose stream ends, the app logs `HMD_POSE unavailable poseAvailable=false` and shows `POSE MISSING`. Selection skips the range limit and approach seating stops. Snapping still checks the last position. An undismissed seating hint remains visible on a detected table. The probe waits up to 1.2 s for the first pose. If the running app detects a permission loss, it clears the seat and shows `Scene Permission Required`. Rescan can reopen the permission dialog.

### State truth, room-aware diagnosis and prompt safety (adversarial review hardening)

- **Contour truth**: the mesh tabletop outline uses vertices within **±2 cm of the detected tabletop height** (`SurfaceAnchorAnalyzer.tabletopVertices`), used identically by the labeled/unlabeled mesh paths and by `TableFitPlanner`'s contour overflow refusal. Runtime log on the living-room TABLE: `tabletopVerts=404/922`, `contourBounds=(-0.661..0.899, -0.880..0.047)` in raw room terms after the SDK conversion = `1.56 × 0.93 m` matching the announced footprint and `fitWidth=1.564 fitDepth=0.927`. Every contour segment carries PICO `SortAsUIElementComponent(distanceBias=-1.0f)` behind UI; measured front/back edge errors vs the real table in two views after stepping back are within 1.75 cm (see coordinate section).
- **No false green state**: a cold relaunch with `SPATIAL_DATA` already granted now auto-seats after the automatic scan (`FLOATING → DEVICE_SPATIAL_SURFACE`, logged); if the user deliberately floats on a detected table the badge turns amber `SURFACE · TABLE READY — NOT SEATED` and `Table Fit`/`FITS` is hidden until seated. `Reset` keeps a native seat when already seated. A real `Rescan` button rescans when authorized (never a snap of stale results), and while seated a tracking check detects scene switch/anchor removal and moves the app to `SURFACE · TABLE LOST · RESCAN` with the detected surface/candidates cleared.
- **One calculation for everything**: `EffectiveGeometry` builds the active case (variant baseline or confirmed computed case + manual AVN displacement) and `LiveClearanceEvaluator` calls the same `GeometryDiagnosisEngine.measureRule` used by computed diagnoses. Live margins, pins, audit and export use that result. R1/R2 buttons use the pending or active case, otherwise ALPHA; switching variant clears the active case and pending proposal. Manual AVN movement updates R1/R2, pins and the export together.
- **Room-dependent computed diagnosis**: when seated on a detected native TABLE, each computed proposal carries a room plan computed from the real table dimensions/contour (with 50 mm inset): it keeps the requested plan if it fits, clamps explode/scale (and adds `SET_SCALE`/updated `SET_EXPLODE` actions) if needed, or refuses the case as `ROOM OVERFLOW REFUSED` with the overrun in centimetres when even the reduced plan cannot fit. The banner leads the card with scale and explode before→after, max fitting scale/explode and overrun; the banner also indicates when the model is not on a detected table. A small 0.70 × 0.40 m test table clamps the ALPHA plan; a 0.45 × 0.30 m table is refused without mutation; the clamped ALPHA confirm on 0.70×0.40 keeps its planned scale/explode with the new case active.
- **Prompt/number safety**: `not`/`no`/`n't`/`never`/`without`/`sauf` negations and unknown/unnamed diagnosis cases return `Unrecognized prompt — no changes applied` with zero actions; out-of-range or non-finite values (part centres beyond ±500 mm, thresholds outside 0–200 mm, 60-digit input) return `Values out of bounds — no changes made` without `Infinity`. Provider probes are guarded by a mutex and a newer Rescan cancels the previous `LaunchedEffect` scan; the anchor-presence check shares the same mutex.
- **Table-fit edge**: Limits use nominal boxes and the current offset when a contour is available. Displayed maxima are rounded. On a detected table, slides that fail the footprint check keep the previous offset.
- **Packaging hygiene**: `androidx.ui.tooling` is debug-only, `PreviewActivity`/profile installer are removed from the release manifest merge, app label is `SpatialSpec Copilot`, backup is disabled, the release DEX still contains inert debug labels and screens (`DebugGeminiCardKt`, `debugGeminiConsent`, `onToggleDebugGeminiConsent`, `showDebugGeminiControls`, and the label `LIVE · GEMINI (DEBUG RELAY)`) but no Gemini client, no HTTP transport and no `INTERNET` permission, per-anchor probe logs are gated to debug, and licence notices are shipped: [`LICENSE`](LICENSE), [`THIRD-PARTY-NOTICES.md`](THIRD-PARTY-NOTICES.md), [`app/src/main/assets/models/MODELS-LICENSE-MANIFEST.md`](app/src/main/assets/models/MODELS-LICENSE-MANIFEST.md), [`app/src/main/assets/audio/AUDIO-LICENSE-MANIFEST.md`](app/src/main/assets/audio/AUDIO-LICENSE-MANIFEST.md).

### Cold install on PICO Emulator 6.3.1

Both APKs install with the same adb install flow. The debug build additionally supports ADB broadcasts and `run-as`; the signed release has no receiver and is driven from the on-screen UI:

```bash
adb devices -l
adb uninstall com.yannabadie.spatialspeccopilot || true
adb logcat -c
# For a debug install, use this command instead of the release install below.
# adb install -r app/build/outputs/apk/debug/app-debug.apk
# or the judge artifact:
adb install app/build/outputs/apk/release/app-release.apk
adb shell am start -W -n com.yannabadie.spatialspeccopilot/.platform.LaunchActivity
adb logcat -d -s SpatialSpecStage SpatialSpecAudio SpatialSpecSurface
```

Expected startup markers:
- `ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5`
- `PICO Spatial SDK 6.3.4 ECS audio graph attached: 1 AmbientAudioComponent + 10 ObjectAudioComponent 3D emitters`
- no `FATAL EXCEPTION`

No API key, account, relay or Internet connection is needed. The debug build ships with live Gemini **off by default** and requires both an explicit consent toggle and a loopback relay token; the release build has no network permission or Gemini client at all.

### Surface permission

Scene probes require `com.picovr.permission.SPATIAL_DATA`. The judge path starts on the Quick start card: press **`Place it on my table`**, then **Allow** in the PICO dialog (no `pm grant`); the probe runs automatically and seats on a valid native TABLE when in range (`livingroom_day`). `Grant Scene Data` remains available in the inspector/bottom bar whenever permission is missing, and Rescan/returning from a revoked state re-prompts it. If permission is revoked while running, the state becomes `SCENE PERMISSION REQUIRED` / `REFERENCE ONLY` (not `TABLE LOST`). Automated debug tests also used `adb shell pm grant com.yannabadie.spatialspeccopilot com.picovr.permission.SPATIAL_DATA` (recorded as a test fixture, not proof of a user tap). Without permission the model floats in reference mode. After granting permission the probe runs automatically; with the emulator camera looking straight ahead at a low seated table, move back with the emulator `S` key (1.6 s) or look down to bring table, model and panels into the frame. On `bedroom_day` the default probe shows three semantic TABLE anchors downward/far and an amber guidance line (`Table 3.4 m away · left (78°) · move 1.0 m closer`); in floating mode, approaching within 2.40 m can seat the model on the matched 0.318 m mesh top. The signed runs used relaunches for seating and the red ALPHA refusal at +42.0 cm (release re-run `15-bedroom-far.jpg`–`17-bedroom-alpha-red.jpg`, `b1-bedroom-*.log`). The same 0.318 m round wooden table is visible at the visible-table PICO CLI 1.0.0 pose (exact command under *Optional — bedroom scene*); from that pose the signed v1.0 APK seats on the table (`18-bedroom-visible-table-clean.jpg`–`22-bedroom-visible-table-alpha-red.jpg`, `b1-bedroom-visible-table.log`). The chair partly obscures the table in the forward views shown in `16`–`17`. On resume after background/sleep the HMD stream is restarted; without a head pose, an undismissed hint stays visible if the model is seated on a detected table. While the pose is unavailable, table selection skips the 2.5 m limit but snapping checks the last position.

### Two-minute judge route

1. **Authorize**: on the Quick start card, press the large **`Place it on my table`** button. In the PICO permission dialog tap **`Allow`** (no `pm grant`); the app scans the scene and seats the assembly on the detected TABLE automatically.
2. **Start card**: the eye-level card shows **`Seated on your table`** and **`Look down, or step back (S in the emulator)`** because the low table is below a horizontal gaze. Press **`Got it`** (or go straight to step 3).
3. **Step back**: hold `S` for 1.6 s to hide the hint. The seated model, green tabletop contour, inspector, Copilot panel and gaze bar are visible. Confirm `USDZ PBR 5/5`, the native `TABLE 1.56 × 0.93 m` readout and the compact inspector surface badge; tap **`Details`** for the full readout and **`Hide Details`** to return.
4. **ALPHA**: in the Copilot panel press **`ALPHA`** under *Computed diagnosis cases (offline rule-based)*. The **room-constrained plan** leads the card: requested→planned **scale** and **explode**, max fitting values and any overrun in centimetres; the contour turns amber if the plan was reduced (red if refused). Findings show R1 `−0.50 mm vs 30.00 mm → −30.5 mm WARN` and R2 `0.00 mm vs 25.00 mm → −25.0 mm WARN`. Press **`Apply plan`**: AVN is selected, explode ≈ 62%, X laser section depth ≈ 0.355, envelopes/pins ON, yaw −24°, and the case offsets are applied with the ALPHA case already active.
5. **BETA**: press **`BETA`** and **`Apply plan`**: distinct findings (`R1 34.5 vs 30.0 → +4.5 mm PASS`, `R2 −13.0 vs 25.0 → −38.0 mm WARN`), OPT selected, Y section depth ≈ 0.632, explode ≈ 69%, yaw −32°.
6. **Export**: press **`Export Sign-Off`** to write `files/signoff_orbital_dock_m4.json` (the exported JSON includes the room plan). On the final signed release the ALPHA→BETA replay logs `Exported Engineering Sign-Off Brief -> files/signoff_orbital_dock_m4.json (7083 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 19 DSL ops)`. To inspect a separate debug export, use the command below.

```bash
adb shell run-as com.yannabadie.spatialspeccopilot cat files/signoff_orbital_dock_m4.json
```

Optional stress checks after the route: press **`+5 mm TEST`** to see the red `INFEASIBLE` card (target +5.0 mm, best achievable −18.5 mm, shortfall 23.5 mm, limiting R1, actions none, `Close` only); use the 1 mm **AVN/OPT** or **R1/R2** step buttons for a CUSTOM case; tap **`Rescan`** to re-probe the table. (Dragging `M4-AVN-210` in 3D was not verified on the signed release: guest drag injection did not hit a 3D part in the emulator slice; the same reducer path is covered by JVM tests and the debug-only `MOVE_AVN` command.)

These ADB commands require debug (see [docs/JUDGE-TEST-GUIDE.md](docs/JUDGE-TEST-GUIDE.md)):

```bash
CMD=(adb shell am broadcast -a com.yannabadie.spatialspeccopilot.ACTION_SPATIAL_COMMAND)
"${CMD[@]}" --es cmd CASE_DIAGNOSE --es case ALPHA
"${CMD[@]}" --es cmd DIAGNOSIS_CONFIRM
"${CMD[@]}" --es cmd CASE_DIAGNOSE --es case BETA
"${CMD[@]}" --es cmd DIAGNOSIS_CONFIRM
"${CMD[@]}" --es cmd CASE_DIAGNOSE --es case INFEASIBLE
"${CMD[@]}" --es cmd DIAGNOSIS_DISMISS
"${CMD[@]}" --es cmd CASE_DIAGNOSE --es case CUSTOM --es avn_dx_mm -120 --es opt_y_mm 190
"${CMD[@]}" --es cmd export_signoff
```

---

## Scenario: what is computed vs preset vs live Gemini

| Mode | Badge | Source of findings/actions | Network / key |
| :--- | :--- | :--- | :--- |
| **Offline computed diagnosis** | `OFFLINE · COMPUTED` | Pure Kotlin deterministic AABB engine (`GeometryDiagnosisEngine`, provider `offline-rule-diagnosis-v1`) on `GeometryCaseSpec` boxes and rules | None |
| **Offline demo presets** | `OFFLINE · PRESET` | Historical 5 deterministic demo scenarios (`OfflineDeterministicCopilotClient`, provider `offline-deterministic-v2`) | None |
| **Live Gemini (debug only)** | `LIVE · GEMINI (DEBUG RELAY)` | Debug source set only, opt-in consent + loopback relay token; fallback is `OFFLINE · COMPUTED (fallback: Gemini unavailable)` | Disabled by default; no release path |

### Computed geometries (calculated analytically, not hard-coded answers)

Base boxes (metres; the CORE, AVN and OPT boxes are the full extents of the authored USDZ models, the STR and THM boxes are simplified and differ from their models): `STR (0.20×0.045×0.20) @ (0,−0.16,0)`, `CORE (0.140×0.226×0.140) @ (0,−0.01,0)`, `AVN (0.141×0.120×0.113) @ (−0.16,0.01,0.02)`, `THM (0.15×0.185×0.042) @ (0.165,0.015,−0.01)`, `OPT (0.130×0.170×0.130) @ (0,0.16,0)`. The collar foot datum is `−0.190 m` below the assembly pivot (USDZ local z min −0.0299 m + basePosition −0.16 m).

Rules: **R1** AVN↔CORE along X, required **30.0 mm** (HV harness bend-radius routing minimum); **R2** OPT↔AVN along Y, required **25.0 mm** (optical FOV-cone keep-out). Rev A nominal gaps are **19.5 mm** and **5.0 mm** (margins −10.5 / −20.0 mm); Rev B offsets (−42 mm AVN X, −18 mm AVN Y, +32 mm OPT Y) give **61.5 mm / 55.0 mm** (margins +31.5 / +30.0 mm). Formula: signed AABB gap along the rule axis → `measuredMm`, `marginMm = measuredMm − requiredMm`; PASS at ≥ −0.0001 mm, else WARN; interface coordinate and section depth derived from the AABB faces.

| Case | Inputs | R1 measured / margin | R2 measured / margin | Worst / derived actions |
| :--- | :--- | :--- | :--- | :--- |
| **ALPHA** | AVN X = −0.140 m, OPT Y = 0.155 m | −0.5 mm / **−30.5 mm** WARN | 0.0 mm / **−25.0 mm** WARN | R1 / AVN; select AVN, explode 0.6245, X section depth ≈ 0.3547, envelopes/pins ON, yaw −24° |
| **BETA** | AVN X = −0.175 m, OPT Y = 0.142 m | 34.5 mm / **+4.5 mm** PASS | −13.0 mm / **−38.0 mm** WARN | R2 / OPT; select OPT, explode 0.692, Y section depth ≈ 0.6323, envelopes/pins ON, yaw −32° |
| **CUSTOM** (runtime overrides) | e.g. `avn_dx_mm=-120 opt_y_mm=190` (absolute part-centre mm) | −20.5 mm / **−50.5 mm** WARN | 35.0 mm / **+10.0 mm** PASS | R1 / AVN; explode 0.80, X section depth 0.3755, computed from overridden boxes |
| **ALPHA target +5.0 mm** | ALPHA + bounded mitigations AVN outboard ≤ 12 mm, OPT riser ≤ 8 mm | best −18.5 mm | best −17.0 mm | **INFEASIBLE**: −30.5 + 12 = −18.5 mm best worst-case, shortfall 23.5 mm vs +5 target, limiting R1, actions **empty**, no mutation |

Computed plans always require explicit confirmation: the outline can change before the model does; `ConfirmCopilotProposal` applies actions once and records `source=RULE_BASED_OFFLINE`, `caseId`, `inputHash`, findings and `decision=APPLIED`; `DismissCopilotProposal` records `DISMISSED` or `INFEASIBLE` without mutating geometry. `ResetWorkspace` or running a historical preset clears the active computed case. The export includes placement details and recent decisions. In the bedroom, the mesh fit can carry the matched plane’s ID. 1 mm step controls (AVN X, OPT Y, R1/R2 thresholds) recompute custom cases with explicit confirmation.

---

## Limits & evidence matrix (honest boundaries)

| Topic | What is verified | What is not claimed |
| :--- | :--- | :--- |
| SDK / runtime | Compiled with PICO Spatial SDK **6.3.4**; cold install/launch on **PICO Emulator 6.3.1** (guest runtime `6.3.0-rls.20261209`, API 36); 5 USDZ parts load; 8-step choreography and sign-off JSON work | No physical PICO OS 6 headset was connected; headset-only depth/optical behaviour is unverified |
| Scene surface probes | On emulator 6.3.1 with `SPATIAL_DATA` granted, real `PlaneTrackingManager` / `MeshTrackingManager` calls execute (no short-circuit). On the final signed APK: `livingroom_day` mesh-first probe logged `observedMs=2024` at cold seat (`8255` on cold relaunch after the viewer stepped back, `3315` on UI Rescan; calm 1500 / max 15000), `planes=97 meshes=69 tables=8 floors=3 other=155 tableCandidates=1 nearestTable=0.431 m discovery=TABLE_READY rootId=1048576` → selected mesh `TABLE` `topY=0.542 m`, vertex extents **1.564×0.927 m**, centre `(0.121, −0.672)` in content space (raw z `−0.416`, SDK conversion `−0.256`), 32-point vertex-hull contour; after auto-seat `pivotY=0.73235 m` (`= 0.54235 + 0.190`), no clamp. **Museum re-run on the signed APK 816cc69a… (2026-12-17/18, scene `museum_day`):** initial TABLE TOO FAR at 14.5 m. After a 35° left turn and a 12.1 m forward move, relaunching seated the assembly on the **0.995 × 0.995 m** TABLE (`PICO-MESH-…`, `tableY=1.565 m`, `nearestTable=2.379 m`); four `Scale +` taps reached **1.65×**; ALPHA proposed 18% in amber because the requested separation exceeded usable width by 15.7 cm (`docs/evidence/11-museum-far.jpg`–`14-museum-alpha-amber.jpg`, `b1-museum-*.log`). **Bedroom re-run on the signed APK 816cc69a… (scene `bedroom_day`):** 3 TABLE anchors, nearest at 3.396 m → `TABLE_TOO_FAR`. The room has a small round wooden table 0.318 × 0.318 m beside the armchair (a horizontal mesh fit matches a nearby TABLE anchor); at the visible-table PICO CLI 1.0.0 pose (`position [-4, 0, 0.5]`, yaw right 25°, pitch down 29°; exact command under *Optional — bedroom scene*) the app auto-seated on the round table (`method=MESH_GEOMETRY_FIT_UNLABELED`, `tableY=0.743 m`, `nearestTable=1.377 m`) and `ALPHA` produced the red **ROOM-CONSTRAINED PLAN · REFUSED** at **+42.0 cm** (`docs/evidence/18-bedroom-visible-table-clean.jpg`–`22-bedroom-visible-table-alpha-red.jpg`, `b1-bedroom-visible-table.log`). The chair partly blocks the table in `16`–`17`. The first seat was 1.200 m away. ALPHA was captured after relaunch at 2.000 m. On the final APK, switching seated `livingroom_day → bedroom_day` logged `SURFACE_LOST discovery=TABLE_LOST` ([`09-table-lost.jpg`](docs/evidence/09-table-lost.jpg)). | Emulator anchors are scene-simulated data tied to the VST scene, not real-world depth sensing. The emulator `S` key updates the real HMD pose (`HMD_POSE raw=(0,1.650,z)` → content z−0.256); `ViewerPoseTracker` feeds the reducer/2.5 m rule (`nearestTable=2.245 m` after stepping back on the final cold relaunch vs `0.431 m` at start). Without a pose, selection skips the limit but snapping checks it. The app warns with `POSE MISSING`. The release APK has no `run-as`; the two archived probe JSONs were exported with the debug-signed automation APK of the same source tree (debug builds are not bit-reproducible) and are indexed with date/method in `docs/evidence/README.md`; release-run captures and logs are 11–22. The background image is never used as proof of a detected surface |
| Judge permission path | On the final signed release APK (`816cc69a…`, cold `adb uninstall` + install; installed `base.apk` pulled and SHA-256 matched), with **no `pm grant`**: pressing **`Place it on my table`** on the Quick start card opened the PICO permission dialog; **Allow** granted `SPATIAL_DATA`, the probe ran automatically (`observedMs=2024`, `TABLE_READY`, `nearestTable=0.431 m`) and auto-seated (`DEVICE_SPATIAL_SURFACE pivotY=0.73235166 contourPoints=32`). Captures: [`01-onboarding.jpg`](docs/evidence/01-onboarding.jpg), [`02-permission-dialog.jpg`](docs/evidence/02-permission-dialog.jpg), [`03-start-card.jpg`](docs/evidence/03-start-card.jpg), [`04-step-back.jpg`](docs/evidence/04-step-back.jpg). Revocation check: `pm revoke` killed the process and relaunch logged `PERMISSION_REQUIRED` / `FLOATING_STAGE`, never `TABLE_LOST`; live `SurfacePermissionLost` is reducer-tested. | Runtime permission dialog interaction used emulator Test Server guest tap injection; no physical headset consent was tested. After a cold launch the eye-level card explains that the model is seated below the horizontal frame; step back with `S` (1.6 s) to see it. Signed release has no ADB receiver and `run-as` is unavailable; sign-off screen values are covered by sealed JVM export tests and the UI/log message. Full-resolution originals are retained locally outside git; versioned 1400-px captures/logs live in `docs/evidence/` |
| Native surface fallback | Semantic `TABLE` anchors are the primary gate; no minimum distance or height preference (living-room coffee table at 0.43 m / 0.54 m accepted). With a known pose, selection rejects tables beyond **2.5 m** and falls back to the reference surface if none qualify. Unlabeled horizontal mesh-top fits (horizontal distance ≤0.25 m and absolute height difference ≤0.20 m from a TABLE anchor, not already a TABLE mesh/duplicate) are labelled `MESH_TABLE_SURFACE`; they can feed `farTable` guidance **and can supply the seated surface when matched to a TABLE anchor** (this is how the emulator bedroom scene seats on the 0.318 m round wooden table at `tableY=0.743 m`, with a nearby TABLE anchor. The chair partly blocks the forward view — see bedroom evidence `18`–`22`). FLOOR-only, other-label, no-data, permission and error states have distinct badges/messages; after no data, floor only or other labels with no TABLE anchor the inspector shows `No table found in this room — try the living room (livingroom_day).` The object never teleports/changes raw coordinates | No native surface is fabricated without a matched TABLE anchor; reference fallback is never labelled detected/locked-as-native. Emulator anchors are scene-simulated; not validated on hardware |
| Table candidates & pose | Eligible tables are kept as candidates. Up to four have thin hull or ellipse outlines (selected emerald, hovered violet, others cyan; no torus ring, no rectangular frame, table deck nearly invisible) and invisible collider boxes; a tap or pinch selects a table and seats the assembly there. Panels and command bar translate with the assembly anchor and switch to an outward seated layout; floating layout places the bottom bar below the model foot and the copilot bottom row, onboarding clears the copilot top, and the inspector stays clear of the avionics bay; at zero separation, the nominal collar foot meets the table (`pivotY = tableY + 0.190 m × scale`). Bedroom `TABLE_TOO_FAR` guidance shows distance, azimuth/direction and step plus an amber floor arrow pointing along the true bearing toward the far table, and can auto-seat if floating within 2.40 m. Final APK runtime verified real HMD pose (`nearestTable=2.245 m` on relaunch after stepping back), table loss (`09-table-lost.jpg`), fresh UI Rescan/new UUID (`10-new-scan.jpg`, `observedMs=3315`, `nearestTable=0.431 m`), museum seat at 1×, then scaling to 1.65× (`11`–`14`), and bedroom auto-seat on the 0.318 m round wooden table — by the semantic TABLE anchor and matched unlabeled mesh fit (mesh top at 0.743 m) — with red REFUSED +42.0 cm at both the forward pose (captures 15–17, partly obscured by the chair) and the visible-table pose (`18`–`22`, `b1-bedroom-visible-table.log`). | Real HMD pose is used (`HMDTrackingProvider`, restarted on resume after `ON_STOP`). Reference tabletop is not governed by `TableFitPlanner`. Manual avionics drag via Test Server `inject_guest_drag` did not target a 3D part in the emulator slice; the same `ManuallyMoveAvionics` reducer path was validated by JVM tests and runtime debug `MOVE_AVN` action. Earlier bedroom floor-arrow capture is not part of the versioned final evidence |
| Mesh table analysis | Extents are computed from Stage-space vertices (not `boundingBoxSize`): living-room TABLE mesh ≈ **1.564×0.927 m** (geometry fit), top `y=0.542 m`, convex-hull contour up to **32** vertices; conservative fit rejects walls/floors/noisy meshes. Debug logs include successful fits on meshes without a TABLE label; semantic TABLE labels remain the primary surface gate, but an unlabeled horizontal mesh-top fit matched to a TABLE anchor is accepted as the seated surface with `method=MESH_GEOMETRY_FIT_UNLABELED` (this is how the emulator bedroom scene seats on the 0.318 m round wooden table at 0.743 m; the fit matches a nearby TABLE anchor and the chair partly blocks the forward view — see `18`–`22`) and is also used for far-table guidance. | PICO mesh vertex extents on emulator measured 2× reported bbox; logged (`deltaBbox`) and handled via vertex extents; not validated on hardware |
| Probe timing | Mesh started before planes; bounded wait for first TABLE then **1.5 s calm**, max **15 s**; `loadAllAnchors()` only when state RUNNING; counts per label logged | Cold/scene-switch probes can still time out with no table (honest fallback, no fake surface) |
| Table fit & manual avionics | Live fit calculation (footprint vs table usable area + **four nominal corners against a usable contour inset 50 mm when available**, max fitting scale/explode, overflow refused). Runtime debug lever captures: manual AVN `+30/−20 mm` changes live R1 margin −10.5 → −40.5 mm WARN and R2 −20.0 → 0.0 mm PASS (inspector + `LEVER` log); Rev B + explode 100% + scale 1.65 is refused (`Table Fit Overrun — Refused`, the inspector and bottom bar show short overrun warnings) while scale stays 1.0; JVM test confirms Rev A 1.65 fits and Rev B 1.65 is refused on the oval contour | Manual drag is bounded ±90 mm X / −70..+100 mm Y and does not change thresholds; Reset clears it. Debug lever captures used debug-only commands (`MOVE_AVN`, `SET_VARIANT`, `SET_EXPLODE`, `SET_SCALE`) to drive the same reducer actions after guest-drag injection did not hit the 3D part; the release has no such commands and uses real UI/gestures |
| Computed diagnosis | JVM tests: 93/93 debug, 81/81 release — ALPHA/BETA/custom/infeasible/confirmation/dismiss/rig offsets, clamped room plan with new case active, zero refusal lines hidden, contour tone, `roomPlan` export, pose-unavailable card/classifier, permission-lost reducer; offline default path; no network/key; debug consent-off path; release has no network permission/client. Replayed end-to-end on the final signed `816cc69a…` APK (Emulator 6.3.1, offline): ALPHA propose→Apply plan (`DIAGNOSIS ... caseId=ALPHA ... APPLIED`), BETA propose→Apply plan (`caseId=BETA ... APPLIED`), Export Sign-Off (`7083 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 19 DSL ops`); captures [`05-alpha-room-plan.jpg`](docs/evidence/05-alpha-room-plan.jpg), [`06-beta-room-plan.jpg`](docs/evidence/06-beta-room-plan.jpg), [`07-export.jpg`](docs/evidence/07-export.jpg), log [`docs/evidence/runtime-session.log`](docs/evidence/runtime-session.log). Earlier Emulator runs also covered INFEASIBLE confirm no-op + dismiss, CUSTOM recomputed, 5 presets regression, and debug consent-off provenance | Rule-based solver covers AABB clearances of the two modelled rules; it is not a generative LLM and does not claim arbitrary CAD feature recognition |
| Gemini live | Kept as debug-only, consent-off-by-default path with loopback-only relay token; historical live proof preserved separately (`docs/LIVE-COPILOT-DEMO.md`, **PICO Emulator 6.2.1 archive**) | Live Gemini was **not** re-run on the final SDK 6.3.4 / computed-diagnosis build in this pass (it requires host ADC/Vertex access and explicit consent); the film and README do not present the historical run as a final-build live test |
| Audio | PICO Spatial SDK 6.3.4 ECS audio graph attaches on emulator (`1 Ambient + 10 Object` emitters), 11 original 48 kHz WAV assets packaged | No physical-headset speaker/HRTF listening test was performed; macOS screen capture omits QEMU CoreAudio streams as documented |
| Release packaging | Signed jury release `app-release.apk`: **33,417,114 B**, SHA-256 `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`; `apksigner verify --verbose --print-certs`: v3 scheme true (v1/v2/v3.1/v4 false), one signer, RSA-3072, certificate SHA-256 `1eec1c632806221c8db273232c2e59330796c491570b47588c593d4b63dcfa13`; exact installed `base.apk` SHA-256 matched local on the final cold install; label `SpatialSpec Copilot`; manifest has no `PreviewActivity`/`ProfileInstallReceiver`, `allowBackup=false`; `aapt2 dump permissions`: `SPATIAL_DATA` + dynamic receiver permission only, **no INTERNET**; DEX scan: no `127.0.0.1:18765`, `DEBUG · GEMINI LIVE`, `GEMINI_API_KEY`, `ACTION_SPATIAL_COMMAND`, `PreviewActivity`; inert debug labels/screens remain (`DebugGeminiCardKt`, `debugGeminiConsent`, `onToggleDebugGeminiConsent`, `showDebugGeminiControls`, `LIVE · GEMINI (DEBUG RELAY)`) with no Gemini client or HTTP transport; per-anchor logs gated to debug; licence manifests shipped (`LICENSE`, `THIRD-PARTY-NOTICES.md`, `MODELS-LICENSE-MANIFEST.md`, `AUDIO-LICENSE-MANIFEST.md`). The debug APK is debug-signed and not bit-reproducible (size and SHA-256 vary with the debug keystore and build environment). Final tests **93/93 debug, 81/81 release**; packaging evidence [`docs/evidence/build-and-verify.log`](docs/evidence/build-and-verify.log). | Signing key is outside the repo and its path/password are supplied through environment variables (macOS Keychain optional; not bundled, not in logs); publication/store distribution and a physical-headset/camera test still require the maintainer. Signed release has no `run-as`/receiver for automation; runtime interaction used guest input injection on the UI; `ProfileInstallReceiver` class symbol can remain in the AndroidX library DEX but its manifest receiver is removed so nothing is exported |
| Film | Film v3.1, 2:34.49, real PICO Emulator 6.3.1 captures on SDK 6.3.4 / computed diagnosis, [youtu.be/Z4ltkuhWaBo](https://youtu.be/Z4ltkuhWaBo), SHA-256 and subtitles in `docs/FILM.md` | The earlier 1:41 film is retired |

Detailed dated evidence is in [`docs/evidence/README.md`](docs/evidence/README.md), [docs/agent-workflow-logs/08-sdk-634-native-surface-computed-diagnosis.md](docs/agent-workflow-logs/08-sdk-634-native-surface-computed-diagnosis.md), [docs/JUDGE-TEST-GUIDE.md](docs/JUDGE-TEST-GUIDE.md) and [docs/SCENE-UNDERSTANDING-AND-EMULATOR-MATRIX.md](docs/SCENE-UNDERSTANDING-AND-EMULATOR-MATRIX.md).

---

## AI tools & models (disclosure)

- **Orca** — orchestrated the isolated AI worker sessions and git worktrees used to plan, implement, review and test the project.
- **Gemini models in Antigravity CLI, including Gemini 4 Carbon and Gemini 4 Neon** — built the first app version on 1–3 December: mixed stage and 3D assembly, spatial DSL and section cut, PBR models and onboarding, spatial audio, hands/gaze input and surface placement, offline sign-off export, licensing and the first workflow logs.
- **GPT-6.2 Sol (Codex CLI)** — wired and checked the debug-only live Gemini path on 17 December: debug network settings, host relay, and the test and capture scripts.
- **DeepSeek V4.1 Flash** — implemented the PICO Spatial SDK 6.3.4 migration, runtime and review fixes, evidence runs, text corrections and film v3/v3.1 scripts.
- **Claude Opus 5.5** — wrote the 17 December recovery plan for the final submission (in a session started with Claude Fable 5.2) and the adversarial critical review of the final dossier and submission materials.
- **Claude Fable 5.2** — did the last read of the public v1.0 texts.
- **GPT-6.3 Astra (Codex CLI)** — reviewed the public v1.0 texts on 18 December; its wording fixes are applied in this repository.
- **SubQ Savant 1.4** — read the competition rules, README, judge guide, Devpost draft and narration for rule compliance.
- **SubQ Snap 1.3** — visual QA on 16 film frames and blind ranking of anonymized README/Devpost texts.
- **Gemini 3.8 Flash TTS via Vertex AI** — synthesized the film v3 narration voice (`ygn-voice narrateur-cinema`).
- **Gemini 4** — optional debug-only Copilot client in the debug source set (consent-gated host relay; absent from the release build).
- **Blender** — generated the five USDZ models used by the app.
- **PICO CLI 1.0.0 / PICO Spatial SDK 6.3.4 / PICO Emulator 6.3.1**: PICO CLI 1.0.0 dependency/emulator tooling; on 2026-12-17 it installed and launched the signed APK, switched `livingroom_day`, `museum_day` and `bedroom_day` with `pico-cli emulator config set background <scene>`, and moved the camera (dated command journal: `docs/evidence/b2-scene-command.log`, `docs/evidence/b1-*.log`).
- **Diagnosis engine**: the computed offline diagnosis is a **local deterministic rule-based solver** written in Kotlin — not a generative model; no model weights are bundled.
- **Applications/frameworks**: PICO Spatial SDK 6.3.4, Kotlin 2.1.20, Gradle 8.13 / AGP 8.13.2, OpenJDK 21 Temurin, Jetpack Compose via PICO UI foundation/design.

---

## Architecture (short)

- **5 USDZ PBR parts** (`UsdzAssetCatalog`, `HomeStage`): `M4-STR-010` collar, `M4-FLD-104` core manifold, `M4-AVN-210` avionics bus, `M4-THM-305` radiator, `M4-OPT-402` LiDAR turret, with procedural fallback.
- **Stage + spatial cockpit** (`HomeStage.kt`, `SpatialPanels.kt`): Mixed Stage (`SpatialView`), Part Inspector, Copilot panel, gaze/surface control bar, world-space 3D caliper pins, X/Y/Z section laser, Rev A/Rev B variants, onboarding and sign-off card.
- **Computed diagnosis engine** (`model/GeometryCaseModels.kt`, `copilot/GeometryDiagnosisEngine.kt`, `OfflineGeometryCases.kt`, `OfflineGeometryCopilotClient.kt`): pure Kotlin AABB rules, deterministic actions, bounded feasibility solver, proposal/confirm/dismiss reducer flow and rig case offsets.
- **Surface probing & placement** (`scene/SceneSurfacePlacement.kt`, `SurfaceAnchorAnalyzer.kt`, `HomeStage.kt`, `SpatialPanels.kt`): mesh-first calm-wait `MeshTrackingManager`/`PlaneTrackingManager` probes with runtime `SPATIAL_DATA` permission, root-entity coordinate conversion, **TABLE-gated selection** (eligible TABLE surfaces within 2.5 m when tracked, a matched mesh top partly obscured by the chair in the bedroom and distinct fallback states), hulls of up to 32 points, thin contour-line candidates with gaze/pinch selection, bedroom far-table guidance (distance/azimuth/step + auto-seat hook), compact panels with Details toggle following the seated assembly, contour-polygon `TableFitPlanner` overflow refusal (shared segment mesh to keep cold start under the ANR threshold) and adaptive tabletop rig — no display clamp/teleport.
- **Manual avionics & live margins** (`LiveClearanceEvaluator`): drag `M4-AVN-210` in 3D within bounded offsets; live AVN↔CORE and OPT↔AVN gaps/margins update from the same USDZ boxes and thresholds.
- **Audio** (`audio/SpatialAudioController.kt`): PICO ECS `AmbientAudioComponent` + 10 3D `ObjectAudioComponent` emitters with Android SoundPool/MediaPlayer fallback and lifecycle cleanup.
- **Sign-off & provenance** (`model/EngineeringSignOffBrief.kt`): UTF-8 JSON with checks, revisions, placement and recent actions. Replacement is atomic when supported.
- **Source-set isolation** (`app/src/debug`, `app/src/release`): Gemini debug client isolated from release; `CopilotPlannerFactory` per source set; release has no INTERNET permission and no HTTP transport/client classes.

---

## Build & test locally (macOS Apple Silicon)

Requires **OpenJDK 21** (e.g. Temurin 21), Android SDK API 35, and **PICO Spatial SDK 6.3.4** artifacts resolvable via the PICO Gradle repository.

```bash
export JAVA_HOME="<path-to-jdk21>"
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PICO_HOME="$HOME/Library/PICO/sdk"

# 93/93 tests + debug APK
./gradlew testDebugUnitTest assembleDebug --no-daemon
# 81/81 tests + offline-only release APK
./gradlew testReleaseUnitTest assembleRelease --no-daemon
```

Emulator 6.3.1 on this machine was launched through the PICO Emulator app (`Pico_Emulator_6_3_1` AVD) with `-gpu angle_indirect`, `ANGLE_DEFAULT_PLATFORM=vulkan`, `-allow-host-audio`, `-writable-system`, and `AEMU_TEST_SERVER_PORT=20178` on a virtual display (no headless mode was available in that bundle). Verify release permissions with:

```bash
"$ANDROID_HOME/build-tools/36.0.0/aapt2" dump permissions app/build/outputs/apk/release/app-release.apk
# expected: SPATIAL_DATA + dynamic receiver only, no android.permission.INTERNET
```

---

## Licenses

Apache-2.0 (see [LICENSE](LICENSE)). Third-party notices: [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md). Shipped asset licence manifests: [MODELS-LICENSE-MANIFEST.md](app/src/main/assets/models/MODELS-LICENSE-MANIFEST.md) and [AUDIO-LICENSE-MANIFEST.md](app/src/main/assets/audio/AUDIO-LICENSE-MANIFEST.md) (CC0-1.0 / Apache-2.0). PICO Spatial SDK and PICO Emulator are subject to PICO's terms and are not bundled as source in this repository.
