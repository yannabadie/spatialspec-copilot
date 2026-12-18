# SpatialSpec Copilot

**Same part. Three rooms. Three answers.**

## What it does

SpatialSpec Copilot puts a five-part docking assembly on your table and checks it there.

- **It finds the table.** Press *Place it on my table* and allow scene access. The app reads the room mesh, picks the table, seats the assembly on it and draws the edge of the table in green.
- **It diagnoses the assembly.** Each case measures the clearances between parts against their limits, then proposes a plan: which part to isolate, how far to pull the parts apart, where to cut. Nothing changes until you approve.
- **It checks the plan against your room.** On the coffee table, the plan fits. On a smaller museum table, with the model at 1.65x, the outline turns amber and the app shortens the exploded view from 62% to 18%. In the emulator's bedroom scene the v1.0 release seats on an unlabeled mesh fit matched to a small 0.318 m TABLE anchor (no bedside table is visible under the model; it appears to float above the armchair — known v1.0 limitation), and against that TABLE anchor it refuses, in red, and says by how much: 42 centimetres.
- **It says no when the answer is no.** Ask for a margin the geometry cannot give, and you get "infeasible", with the best value it can reach.
- **It leaves a record.** The sign-off file holds the measurements, the room limits and every step.

Everything runs offline. The release build does not ask for internet access.

The requested 62% would overrun by 15.7 cm; the plan drops to 18% and fits. Museum and bedroom numbers are recorded in [`docs/evidence/probe-museum-alpha-165.json`](docs/evidence/probe-museum-alpha-165.json) and [`docs/evidence/probe-bedroom-alpha.json`](docs/evidence/probe-bedroom-alpha.json), and re-run on the signed release in `docs/evidence/11-museum-far.jpg`–`17-bedroom-alpha-red.jpg`. The bedroom captures `16-bedroom-seated.jpg` and `17-bedroom-alpha-red.jpg` also show the known v1.0 limitation in the emulator: the assembly sits on an unlabeled mesh at ~0.74 m and appears to float above the armchair, with no bedside table visible; the +42.0 cm refusal is computed against the matched 0.318 m TABLE anchor.

## Challenges we ran into

Every test was green, and the app was still wrong. One agent had built the placement. Another compared its screenshots with the room mesh, using the television and the table as known points. It found that all our content was drawn 25.6 centimetres too close to the viewer: half the depth of the view was missing from one coordinate conversion. After the fix, the outline follows the front and back edges of the table within two centimetres.

## Demo film (2:34)

Watch the film: **[LINK]**

A 2:34.49 capture from the signed release on **PICO Emulator 6.3.1** (SDK 6.3.4 / computed diagnosis build): the coffee table, museum reduction, bedroom refusal, offline diagnosis, terminal verification, and before/after table-contour comparison. Film page, subtitles and manifest: [`docs/FILM.md`](docs/FILM.md).

## Try it in two minutes

1. **Install** the signed release APK (`SpatialSpec-Copilot-v1.0-release.apk`) from the GitHub releases page: **[LINK]** (SHA-256 `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`). Scene selection requires **PICO CLI 1.0.0** (`@picoxr/pico-cli@1.0.0` on the public npm registry; version 0.7.0 returns `Unknown command`): install or update it with `npm install -g @picoxr/pico-cli@1.0.0`, make sure the npm global bin directory is on your `PATH` (for example `export PATH="$(npm prefix -g)/bin:$PATH"`; `pico-cli --version` must report `1.0.0`), then start **PICO Emulator 6.3.1**, select the scene with `pico-cli emulator config set background livingroom_day`, install the downloaded file with `pico-cli app install SpatialSpec-Copilot-v1.0-release.apk --replace`, and launch **SpatialSpec Copilot** with `pico-cli app launch com.yannabadie.spatialspeccopilot` (dated example: [`docs/evidence/b2-scene-command.log`](docs/evidence/b2-scene-command.log); `adb install` also works).
   **Scene-selection fallback (no CLI):** in the PICO Emulator window, click the landscape icon in the left sidebar → **Environment Preview** → choose **Livingroom Day** (the same list holds the museum and bedroom scenes). The emulator log confirms `setScene: requested=...` and `SWITCH_MR_SCENE sceneCode=...`.
2. **Authorize**: press **`Place it on my table`** on the Quick start card, then **`Allow`** in the PICO permission dialog. The app scans the room and seats the assembly on the detected table.
3. **See it**: press **`Got it`** and step back with the emulator `S` key for 1.6 s. The seated assembly, green tabletop contour, Part Inspector and Copilot panel are visible.
4. **Diagnose**: press **`ALPHA` → `Apply plan`**, then **`BETA` → `Apply plan`**. Optional: press **`+5 mm TEST`** to see the red INFEASIBLE card.
5. **Export**: press **`Export Sign-Off`**. The signed release shows the emerald Engineering Sign-Off receipt card and logs `Exported Engineering Sign-Off Brief -> files/signoff_orbital_dock_m4.json`; the JSON itself is readable with the debug APK via `adb shell run-as com.yannabadie.spatialspeccopilot cat files/signoff_orbital_dock_m4.json` (release has no `run-as`).

**Optional — museum table (1.00 × 1.00 m):** `pico-cli emulator config set background museum_day`, relaunch the app, press **`Place it on my table` → `Allow`**, turn the view left about 35° with the mouse, then hold **`W` for 10.8 s** (about 12.1 m at ~1.12 m/s) until the app auto-seats on the museum table. Press **`Scale +`** four times until the HUD reads **`1.65x`**, then press **`ALPHA`**: the amber room-constrained plan shows `62% → 18%` and `+15.7 cm` overrun (see `docs/evidence/11-museum-far.jpg`–`14-museum-alpha-amber.jpg` and `docs/evidence/b1-museum-*.log`).

**Optional — bedroom scene (0.32 × 0.32 m TABLE anchor; known v1.0 emulator limitation):** `pico-cli emulator config set background bedroom_day`, relaunch the app, press **`Place it on my table` → `Allow`**. Facing forward, hold **`A` for about 3.0 s then `S` for about 1.2 s** (about 3.3 m left and 1.3 m back) until the app auto-seats, then press **`ALPHA`**: the red room-constrained plan is **`REFUSED`** at `+42.0 cm` (see `docs/evidence/15-bedroom-far.jpg`–`17-bedroom-alpha-red.jpg` and `docs/evidence/b1-bedroom-*.log`). **Known v1.0 limitation in this simulated room:** the seat is an **unlabeled** horizontal mesh fit (`method=MESH_GEOMETRY_FIT_UNLABELED`, `tableY=0.743 m`) matched to the `0.318 × 0.318 m` `TABLE` anchor — no bedside table is visible under the model, so the assembly appears to float above the armchair. The `+42.0 cm` refusal is computed against that `TABLE` anchor; the living-room and museum seats are visibly on their tables. Use `livingroom_day` or `museum_day` for a visibly table-seated demonstration.
Expected checks: 93 debug tests and 81 release tests pass (`docs/evidence/build-and-verify.log`), the release APK has no INTERNET permission, and the film is under three minutes. Full command-level steps and ADB helpers are in [`docs/JUDGE-TEST-GUIDE.md`](docs/JUDGE-TEST-GUIDE.md); the detailed engineering evidence is below.

**Honest limits in one line:** verified on PICO Emulator 6.3.1 only (no physical headset), emulator anchors are simulated scene data, in the emulated bedroom scene the v1.0 release seats on an unlabeled mesh at ~0.74 m and the assembly appears to float above the armchair with no bedside table visible (known v1.0 limitation; the +42.0 cm refusal is computed against the matched 0.318 m TABLE anchor), the offline solver covers the two modelled clearance rules rather than arbitrary CAD, and live Gemini is isolated to the debug source set with historical proof on Emulator 6.2.1.

---

## Detailed build, APK and runtime proof

### What was built and tested

| Item | Value |
| :--- | :--- |
| Compiled SDK | **PICO Spatial SDK 6.3.4** (`spatialBom = 6.3.4`), `compileSdk = 35`, `minSdk = 35`, `arm64-v8a` |
| Verified emulator | **PICO Emulator 6.3.1** (`vendor.qemu.version=6.3.1`), guest display id `6.3.2`, Spatial runtime `6.3.0-rls.20261209`, API 36, model `swan_oversea_arm64` |
| Minimum emulator | **PICO Emulator 6.3+** for live scene anchors/probes (6.3.1 verified) |
| Debug APK (automation / `run-as`, debug-signed) | `app/build/outputs/apk/debug/app-debug.apk` — **43,476,317 B**, SHA-256 `73ee527437b523af2c40a4c0770d670ba2f2b2f9ac5d1c70c326ec1861344a85` (rebuilt from final review-hardening tree; debug-signed; not the judge artifact) |
| Signed jury release APK (primary judge artifact, offline-only) | `app/build/outputs/apk/release/app-release.apk` — **33,417,114 B**, SHA-256 `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`; signed APK Signature Scheme v3 (RSA-3072; certificate SHA-256 `1eec1c632806221c8db273232c2e59330796c491570b47588c593d4b63dcfa13`); app label `SpatialSpec Copilot`; **no `android.permission.INTERNET`**, no Gemini/HTTP client classes, no `PreviewActivity`/`ProfileInstallReceiver` in merged manifest, backup disabled, no ADB command receiver (`ACTION_SPATIAL_COMMAND` absent from DEX). Release hardening covers: coordinate conversion through the real SpatialView root with real HMD pose; eye-level seated-card visibility; clamped room plan with zero refusal lines; authorization first through `Place it on my table`; readable start card; room-plan banner, amber/red contour and `roomPlan` export; HMD resume restart, missing-pose and permission-lost handling; and versioned `docs/evidence/` captures. |
| Physical headset | **Not available on this machine**; real-depth camera/headset surface proof is not claimed (see Limits) |

The signed release APK installs directly with `adb install` and is the judge artifact; it is offline-only and has no ADB command receiver, so the judge flow is entirely on-screen. The debug APK installs immediately, adds debug-only ADB test commands and lets judges inspect the sign-off JSON with `adb shell run-as`. Without the signing environment variables `assembleRelease` still produces an unsigned `app-release-unsigned.apk`; the jury keystore lives **outside the repository** and its password is stored in the macOS Keychain — never in the repo, build files or logs.

### Rebuild and verify the signed jury APK

```bash
./scripts/build-jury-apk.sh     # reads Keychain password, builds, apksigner verify, SHA-256
# or with the shared bench lock already held:
SPATIALSPEC_LOCK_HELD=1 ./scripts/build-jury-apk.sh
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --verbose --print-certs \
  app/build/outputs/apk/release/app-release.apk
shasum -a 256 app/build/outputs/apk/release/app-release.apk
```

### Final runtime proof — signed APK `816cc69a…`

The final signed APK (`816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`, 33,417,114 B) was cold-installed on PICO Emulator 6.3.1 (`adb uninstall` + `adb install`; the installed `base.apk` pulled from the device matched the local SHA-256). The exact same signed build was driven through the on-screen flow, with one inspected capture per step and two versioned logs in [`docs/evidence/`](docs/evidence/): `runtime-session.log` and `build-and-verify.log`.

1. **Cold launch + authorize**: [`01-onboarding.jpg`](docs/evidence/01-onboarding.jpg) shows the Quick start card leading with the large **Place it on my table** button; tapping it opens the PICO dialog ([`02-permission-dialog.jpg`](docs/evidence/02-permission-dialog.jpg)); **Allow** (no `pm grant`) runs the probe automatically (`perm=GRANTED`, `observedMs=2024`, `tableCandidates=1 nearestTable=0.431 m`, `rootId=1048576`) and auto-seats (`DEVICE_SPATIAL_SURFACE pivotY=0.73235166 contourPoints=32`, `center=(0.121, −0.672)` in content space).
2. **Start card**: [`03-start-card.jpg`](docs/evidence/03-start-card.jpg) shows the enlarged 760×204 dp card (entity scale 1.55×, title `titleSmall`, subtitle `bodyMedium`, 69° down-angle line, `Got it` `ButtonDefaults.Regular`).
3. **Step back**: holding emulator `S` 1.6 s ([`04-step-back.jpg`](docs/evidence/04-step-back.jpg)) hides the card and shows the seated model, green tabletop contour, inspector, Copilot panel and gaze bar.
4. **ALPHA**: [`05-alpha-room-plan.jpg`](docs/evidence/05-alpha-room-plan.jpg) — the **ROOM-CONSTRAINED PLAN** banner leads the proposal card (scale 1.00x→1.00x, explode 62%→62%, max fitting 1.65x/100%, overrun in cm when any) with `Apply plan`/`Dismiss` directly below it; tapping **Apply plan** logs `DIAGNOSIS action=CONFIRM_DIAGNOSIS() decision=APPLIED caseId=ALPHA activeCase=ALPHA`.
5. **BETA**: [`06-beta-room-plan.jpg`](docs/evidence/06-beta-room-plan.jpg) — distinct BETA findings/plan; **Apply plan** logs `decision=APPLIED caseId=BETA activeCase=BETA`.
6. **Export**: [`07-export.jpg`](docs/evidence/07-export.jpg) — the emerald Engineering Sign-Off card; log `Exported Engineering Sign-Off Brief -> files/signoff_orbital_dock_m4.json (7083 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 19 DSL ops)`. The JSON includes `roomPlan`.
7. **Cold relaunch (permission kept)**: [`08-cold-relaunch.jpg`](docs/evidence/08-cold-relaunch.jpg) — force-stop + start logs a fresh probe (`observedMs=8255`, `nearestTable=2.245 m` from the real HMD pose) and auto-seats without any tap.
8. **Table lost**: [`09-table-lost.jpg`](docs/evidence/09-table-lost.jpg) — switching to `bedroom_day` logs `SURFACE_LOST surfaceId=PICO-MESH-1431C5F4 discovery=TABLE_LOST`; inspector and gaze bar show `SURFACE · TABLE LOST · RESCAN`.
9. **New scan**: [`10-new-scan.jpg`](docs/evidence/10-new-scan.jpg) — back to `livingroom_day`, tapping UI **Rescan** runs a fresh probe (`observedMs=3315`, `nearestTable=0.431 m`, new UUID `PICO-MESH-941BB608`) and auto-seats; the seated model/contour/panels are shown after `S` 1.6 s.

Permission revocation was also checked on the final APK: `pm revoke … SPATIAL_DATA` killed the process and relaunch logged `perm=DENIED`, `discovery=PERMISSION_REQUIRED`, `mode=FLOATING_STAGE` (never `TABLE_LOST`); the live revocation transition `SurfacePermissionLost` (2 s check, anchor-loss check and Rescan re-read) is covered by JVM tests. Earlier signed builds (`f9788f80…` and older) are superseded historical artifacts and are not the current judge build.

### Coordinate conversion, contour alignment, and interaction behavior

- **Tracking → content conversion through the root SpatialView**: anchor transforms are converted through the real SpatialView root entity `content.localSpatialCoordinateSpace.origin` with `convertTransformFrom(..., null)` on the main thread (not an identity child and not a hardcoded 0.256). `COORD_CONVERSION rawOriginContent=(0.000,0.000,-0.256)` is logged; the living-room TABLE raw centre z `-0.416` is displayed at `-0.672`. The same converted transforms feed model/contour/arrow/panels/refusal/table search. The real **`HMDTrackingProvider`** pose is converted into content space (`HMD_POSE raw=(0,1.650,z) content=(0,1.650,z-0.256)`); `ViewerPoseTracker` feeds the 2.5 m table rule (`nearestTable=0.431 m` at start, `2.245 m` at recul on the final cold relaunch).
- **Measured contour alignment**: camera solved from TV SCREEN anchor (centre `-0.02, 1.55, -3.87 m`, half-sizes `1.030 × 0.585 m`) and table silhouette boundary points (focal 1287.1 px at 2160 px from emulator 80° FOV), cross-checked with `HMD_POSE raw`. On the two final captures ([`04-step-back.jpg`](docs/evidence/04-step-back.jpg) raw z `+1.811 m`, solved camera `(-0.0085, 1.6424, +1.8047)`; [`10-new-scan.jpg`](docs/evidence/10-new-scan.jpg) raw z `+1.800 m`, solved camera `(-0.0079, 1.6477, +1.7997)`), fitted contour front/back edges vs table anchor (`front z=+0.055`, `back z=-0.885`, height `0.542`) are: 04 **front −0.83 cm, back +1.20 cm**; 10 **front −1.25 cm, back +0.58 cm** — all within the 3 cm requirement. Table/JSON/script: [`docs/evidence/contour-offset-table.md`](docs/evidence/contour-offset-table.md), `contour-offset-raw.json`, `measure_contour.py`.
- **Authorization first, readable start card (authorization first and readable start card)**: the Quick start card's primary action is the large **`Place it on my table`** button, which launches the runtime `SPATIAL_DATA` request; the start card is 760×204 dp with entity scale 1.55× (~1.9× on screen), title `titleSmall`, subtitle `bodyMedium`, `Got it` `ButtonDefaults.Regular`. `SeatedViewHintPolicy` still hides it on **Got it**, on a tap/drag/scale, or automatically once stepping back brings the model into view; when the head pose is unavailable it stays visible until dismissed and displays `Head pose unavailable · step back with S or tap Got it`.
- **Room plan foreground, contour tones, export (room plan and export)**: the diagnostic card shows a colour-bordered **ROOM-CONSTRAINED PLAN** banner first (requested→planned scale/explode, max fitting values, overrun in cm when over, or "no seated native TABLE"); `Apply plan`/`Dismiss` sit directly under it. The tabletop contour turns **amber** when the plan is reduced and **red** when refused (default emerald when snapped). `lastAppliedRoomPlan` keeps the plan after apply and clears on float/variant/reset/loss/fallback; the sign-off JSON serializes `roomPlan` (table dims/contour, requested/planned scale+explode, max fitting, `overrunMeters`/`overrunCentimeters`, `fits`/`refused`/`changed`, summary). The confirmation fix still applies clamped plans with the new case active and removes zero `+0.0 mm` refusal lines; the `0.45×0.30` refusal has no mutation and `infeasibleSummaryLine() == null`.
- **Head tracking across sleep + missing pose + revoked permission (head tracking and permission changes)**: the HMD provider starts once and restarts only after a real background/sleep cycle (`ON_STOP` sets `poseAvailable=false`, `ON_RESUME` increments the restart nonce; permission dialogs pause without invalidating the stream). On flow end/failure the app logs `HMD_POSE unavailable poseAvailable=false` and disables the 2.5 m range rule (unknown viewer distance accepted, far-table auto-seat guard off), keeps the seated card until dismissed and shows `POSE MISSING` / `HEAD POSE UNAVAILABLE · 2.5 m range rule off`; probe waits briefly (≤1.2 s) for the first pose sample. A revoked/denied permission dispatches `SurfacePermissionLost` → floating reference tabletop with `discovery=PERMISSION_REQUIRED`, `Headline Scene Permission Required` and never `TABLE_LOST`; Rescan/anchor-loss/2 s check re-read the real Android permission and prompt Grant.

### State truth, room-aware diagnosis and prompt safety (adversarial review hardening)

- **Contour truth**: the tabletop contour is computed only from mesh vertices within **±2 cm of the detected tabletop height** (`SurfaceAnchorAnalyzer.tabletopVertices`), used identically by the labeled/unlabeled mesh paths and by `TableFitPlanner`'s contour overflow refusal. Runtime log on the living-room TABLE: `tabletopVerts=404/922`, `contourBounds=(-0.661..0.899, -0.880..0.047)` in raw room terms after the SDK conversion = `1.56 × 0.93 m` matching the announced footprint and `fitWidth=1.564 fitDepth=0.927`. Every contour segment carries PICO `SortAsUIElementComponent(distanceBias=-1.0f)` behind UI; measured front/back edge errors vs the real table at two reculs are within 1.75 cm (see coordinate section).
- **No false green state**: a cold relaunch with `SPATIAL_DATA` already granted now auto-seats after the automatic scan (`FLOATING → DEVICE_SPATIAL_SURFACE`, logged); if the user deliberately floats on a detected table the badge turns amber `SURFACE · TABLE READY — NOT SEATED` and `Table Fit`/`FITS` is hidden until seated. `Reset` keeps a native seat when already seated. A real `Rescan` button always launches a new probe (never a snap of stale results), and while seated a tracking check detects scene switch/anchor removal and moves the app to `SURFACE · TABLE LOST · RESCAN` with the detected surface/candidates cleared.
- **One calculation for everything**: `EffectiveGeometry` builds the active case (variant baseline or confirmed computed case + manual AVN displacement) and `LiveClearanceEvaluator` calls the same `GeometryDiagnosisEngine.measureRule` used by computed diagnoses. R1/R2 buttons, live margins, expanded constraints, 3D pins, header audit, compliance and sign-off JSON all read that result; switching variant clears the active case and pending proposal. Manual AVN movement updates R1/R2, pins and the export together.
- **Room-dependent computed diagnosis**: when seated on a detected native TABLE, each computed proposal carries a room plan computed from the real table dimensions/contour (with 50 mm inset): it keeps the requested plan if it fits, clamps explode/scale (and adds `SET_SCALE`/updated `SET_EXPLODE` actions) if needed, or refuses the case as `ROOM OVERFLOW REFUSED` with the overrun in centimetres when even the reduced plan cannot fit. The banner leads the card with scale and explode before→after, max fitting scale/explode and overrun; on a room with no seated native table it says so. A small 0.70 × 0.40 m test table clamps the ALPHA plan; a 0.45 × 0.30 m table is refused without mutation; the clamped ALPHA confirm on 0.70×0.40 keeps its planned scale/explode with the new case active.
- **Prompt/number safety**: `not`/`no`/`n't`/`never`/`without`/`sauf` negations and unknown/unnamed diagnosis cases return `Unrecognized prompt — no changes applied` with zero actions; out-of-range or non-finite values (part centres beyond ±500 mm, thresholds outside 0–200 mm, 60-digit input) return `Values out of bounds — no changes made` without `Infinity`. Provider probes are guarded by a mutex and a newer Rescan cancels the previous `LaunchedEffect` scan; the anchor-presence check shares the same mutex.
- **Table-fit edge**: max fitting scale/explode are computed against the real contour with the current offset; recommendation never suggests an impossible maximum. Sliding the assembly outside the contour is refused (offset kept) like scale/explode changes.
- **Packaging hygiene**: `androidx.ui.tooling` is debug-only, `PreviewActivity`/profile installer are removed from the release manifest merge, app label is `SpatialSpec Copilot`, backup is disabled, debug Gemini strings live only in the debug source set, per-anchor probe logs are gated to debug, and licence notices are shipped: [`LICENSE`](LICENSE), [`THIRD-PARTY-NOTICES.md`](THIRD-PARTY-NOTICES.md), [`app/src/main/assets/models/MODELS-LICENSE-MANIFEST.md`](app/src/main/assets/models/MODELS-LICENSE-MANIFEST.md), [`app/src/main/assets/audio/AUDIO-LICENSE-MANIFEST.md`](app/src/main/assets/audio/AUDIO-LICENSE-MANIFEST.md).

### Cold install on PICO Emulator 6.3.1

Both APKs install with the same adb install flow. The debug build additionally supports ADB broadcasts and `run-as`; the signed release has no receiver and is driven from the on-screen UI:

```bash
adb devices -l
adb uninstall com.yannabadie.spatialspeccopilot || true
adb logcat -c
adb install -r app/build/outputs/apk/debug/app-debug.apk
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

Scene probes require `com.picovr.permission.SPATIAL_DATA`. The judge path starts on the Quick start card: press **`Place it on my table`**, then **Allow** in the PICO dialog (no `pm grant`); the probe runs automatically and seats on a valid native TABLE when in range (`livingroom_day`). `Grant Scene Data` remains available in the inspector/bottom bar whenever permission is missing, and Rescan/returning from a revoked state re-prompts it. If permission is revoked while running, the state becomes `SCENE PERMISSION REQUIRED` / `REFERENCE ONLY` (not `TABLE LOST`). Automated debug tests also used `adb shell pm grant com.yannabadie.spatialspeccopilot com.picovr.permission.SPATIAL_DATA` (recorded as a test fixture, not proof of a user tap). Without permission the app stays on the honest reference tabletop. After granting permission the probe runs automatically; with the emulator camera looking straight ahead at a low seated table, move back with the emulator `S` key (1.6 s) or look down to bring table, model and panels into the frame. On `bedroom_day` the default probe shows three semantic TABLE anchors downward/far and an amber guidance line (`Table 3.4 m away · left (78°) · move 1.0 m closer`); approaching auto-seats on an **unlabeled** horizontal mesh fit (`MESH_GEOMETRY_FIT_UNLABELED`, `tableY=0.743 m`) matched to the 0.318 × 0.318 m TABLE anchor, and `ALPHA` shows the red `ROOM-CONSTRAINED PLAN · REFUSED` at +42.0 cm (release re-run `15-bedroom-far.jpg`–`17-bedroom-alpha-red.jpg`, `b1-bedroom-*.log`). Known v1.0 limitation in this simulated room: no bedside table is visible under the model — it appears to float above the armchair; the +42.0 cm refusal is computed against the matched TABLE anchor. On resume after background/sleep the HMD stream is restarted; while pose is missing the 2.5 m rule and card auto-hide are disabled and the UI shows `POSE MISSING`.

### Two-minute judge route

1. **Authorize**: on the Quick start card, press the large **`Place it on my table`** button. In the PICO permission dialog tap **`Allow`** (no `pm grant`); the app scans the scene and seats the assembly on the detected TABLE automatically.
2. **Start card**: the eye-level card shows **`Seated on your table`** and **`Look down, or step back (S in the emulator)`** because the low table is below a horizontal gaze. Press **`Got it`** (or go straight to step 3).
3. **Step back**: hold the emulator `S` key for 1.6 s (or look down). The card hides once the model enters the view, and the seated model, green tabletop contour, inspector, Copilot panel and gaze bar are visible. Confirm `USDZ PBR 5/5`, the native `TABLE 1.56 × 0.93 m` readout and the compact inspector surface badge; tap **`Details`** for the full readout and **`Hide Details`** to return.
4. **ALPHA**: in the Copilot panel press **`ALPHA`** under *Computed diagnosis cases (offline rule-based)*. The **room-constrained plan** leads the card: requested→planned **scale** and **explode**, max fitting values and any overrun in centimetres; the contour turns amber if the plan was reduced (red if refused). Findings show R1 `−0.50 mm vs 30.00 mm → −30.5 mm WARN` and R2 `0.00 mm vs 25.00 mm → −25.0 mm WARN`. Press **`Apply plan`**: AVN is selected, explode ≈ 62%, X laser section depth ≈ 0.355, envelopes/pins ON, yaw −24°, and the case offsets are applied with the ALPHA case already active.
5. **BETA**: press **`BETA`** and **`Apply plan`**: distinct findings (`R1 34.5 vs 30.0 → +4.5 mm PASS`, `R2 −13.0 vs 25.0 → −38.0 mm WARN`), OPT selected, Y section depth ≈ 0.632, explode ≈ 69%, yaw −32°.
6. **Export**: press **`Export Sign-Off`** to write `files/signoff_orbital_dock_m4.json` (the exported JSON includes the room plan). On the final signed release the ALPHA→BETA replay logs `Exported Engineering Sign-Off Brief -> files/signoff_orbital_dock_m4.json (7083 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 19 DSL ops)`; on debug you can also inspect it:

```bash
adb shell run-as com.yannabadie.spatialspeccopilot cat files/signoff_orbital_dock_m4.json
```

Optional stress checks after the route: press **`+5 mm TEST`** to see the red `INFEASIBLE` card (target +5.0 mm, best achievable −18.5 mm, shortfall 23.5 mm, limiting R1, actions none, `Close` only); use the 1 mm **AVN/OPT** or **R1/R2** step buttons for a CUSTOM case; drag **M4-AVN-210** for live margins; tap **`Rescan`** to re-probe the table.

The same actions are scriptable over ADB (see [docs/JUDGE-TEST-GUIDE.md](docs/JUDGE-TEST-GUIDE.md)):

```bash
CMD="adb shell am broadcast -a com.yannabadie.spatialspeccopilot.ACTION_SPATIAL_COMMAND"
$CMD --es cmd CASE_DIAGNOSE --es case ALPHA
$CMD --es cmd DIAGNOSIS_CONFIRM
$CMD --es cmd CASE_DIAGNOSE --es case BETA
$CMD --es cmd DIAGNOSIS_CONFIRM
$CMD --es cmd CASE_DIAGNOSE --es case INFEASIBLE
$CMD --es cmd DIAGNOSIS_DISMISS
$CMD --es cmd CASE_DIAGNOSE --es case CUSTOM --es avn_dx_mm -120 --es opt_y_mm 190
$CMD --es cmd export_signoff
```

---

## Scenario: what is computed vs preset vs live Gemini

| Mode | Badge | Source of findings/actions | Network / key |
| :--- | :--- | :--- | :--- |
| **Offline computed diagnosis** | `OFFLINE · COMPUTED` | Pure Kotlin deterministic AABB engine (`GeometryDiagnosisEngine`, provider `offline-rule-diagnosis-v1`) on `GeometryCaseSpec` boxes and rules | None |
| **Offline demo presets** | `OFFLINE · PRESET` | Historical 5 deterministic demo scenarios (`OfflineDeterministicCopilotClient`, provider `offline-deterministic-v2`) | None |
| **Live Gemini (debug only)** | `LIVE · GEMINI (DEBUG RELAY)` | Debug source set only, opt-in consent + loopback relay token; fallback is `OFFLINE · COMPUTED (fallback: Gemini unavailable)` | Disabled by default; no release path |

### Computed geometries (calculated analytically, not hard-coded answers)

Base boxes (metres, full extents from the authored USDZ models): `STR (0.20×0.045×0.20) @ (0,−0.16,0)`, `CORE (0.140×0.226×0.140) @ (0,−0.01,0)`, `AVN (0.141×0.120×0.113) @ (−0.16,0.01,0.02)`, `THM (0.15×0.185×0.042) @ (0.165,0.015,−0.01)`, `OPT (0.130×0.170×0.130) @ (0,0.16,0)`. The collar foot datum is `−0.190 m` below the assembly pivot (USDZ local z min −0.0299 m + basePosition −0.16 m).

Rules: **R1** AVN↔CORE along X, required **30.0 mm** (HV harness bend-radius routing minimum); **R2** OPT↔AVN along Y, required **25.0 mm** (optical FOV-cone keep-out). Rev A nominal gaps are **19.5 mm** and **5.0 mm** (margins −10.5 / −20.0 mm); Rev B offsets (−42 mm AVN X, −18 mm AVN Y, +32 mm OPT Y) give **61.5 mm / 55.0 mm** (margins +31.5 / +30.0 mm). Formula: signed AABB gap along the rule axis → `measuredMm`, `marginMm = measuredMm − requiredMm`; PASS if margin ≥ 0, WARNING otherwise; interface coordinate and section depth derived from the AABB faces.

| Case | Inputs | R1 measured / margin | R2 measured / margin | Worst / derived actions |
| :--- | :--- | :--- | :--- | :--- |
| **ALPHA** | AVN X = −0.140 m, OPT Y = 0.155 m | −0.5 mm / **−30.5 mm** WARN | 0.0 mm / **−25.0 mm** WARN | R1 / AVN; select AVN, explode 0.6245, X section depth ≈ 0.3547, envelopes/pins ON, yaw −24° |
| **BETA** | AVN X = −0.175 m, OPT Y = 0.142 m | 34.5 mm / **+4.5 mm** PASS | −13.0 mm / **−38.0 mm** WARN | R2 / OPT; select OPT, explode 0.692, Y section depth ≈ 0.6323, envelopes/pins ON, yaw −32° |
| **CUSTOM** (runtime overrides) | e.g. `avn_dx_mm=-120 opt_y_mm=190` (absolute part-centre mm) | −20.5 mm / **−50.5 mm** WARN | 35.0 mm / **+10.0 mm** PASS | R1 / AVN; explode 0.80, X section depth 0.3755, computed from overridden boxes |
| **ALPHA target +5.0 mm** | ALPHA + bounded mitigations AVN outboard ≤ 12 mm, OPT riser ≤ 8 mm | best −18.5 mm | best −17.0 mm | **INFEASIBLE**: −30.5 + 12 = −18.5 mm best worst-case, shortfall 23.5 mm vs +5 target, limiting R1, actions **empty**, no mutation |

Computed plans always require explicit confirmation: `ProposeCopilotPlan` changes no geometry or view; `ConfirmCopilotProposal` applies actions once and records `source=RULE_BASED_OFFLINE`, `caseId`, `inputHash`, findings and `decision=APPLIED`; `DismissCopilotProposal` records `DISMISSED` or `INFEASIBLE` without mutating geometry. `ResetWorkspace` or running a historical preset clears the active computed case. The sign-off export includes computed placement provenance (`source`, `method`, `detected`, `anchorUuid`, dimensions, elevation, discovery state) and the enriched copilot intent log. 1 mm step controls (AVN X, OPT Y, R1/R2 thresholds) recompute custom cases with explicit confirmation.

---

## Limits & evidence matrix (honest boundaries)

| Topic | What is verified | What is not claimed |
| :--- | :--- | :--- |
| SDK / runtime | Compiled with PICO Spatial SDK **6.3.4**; cold install/launch on **PICO Emulator 6.3.1** (guest runtime `6.3.0-rls.20261209`, API 36); 5 USDZ parts load; 8-step choreography and sign-off JSON work | No physical PICO OS 6 headset was connected; headset-only depth/optical behaviour is unverified |
| Scene surface probes | On emulator 6.3.1 with `SPATIAL_DATA` granted, real `PlaneTrackingManager` / `MeshTrackingManager` calls execute (no short-circuit). On the final signed APK: `livingroom_day` mesh-first probe logged `observedMs=2024` at cold seat (`8255` on cold relaunch with the viewer at recul, `3315` on UI Rescan; calm 1500 / max 15000), `planes=97 meshes=69 tables=8 floors=3 other=155 tableCandidates=1 nearestTable=0.431 m discovery=TABLE_READY rootId=1048576` → selected mesh `TABLE` `topY=0.542 m`, vertex extents **1.564×0.927 m**, centre `(0.121, −0.672)` in content space (raw z `−0.416`, SDK conversion `−0.256`), 32-point vertex-hull contour; after auto-seat `pivotY=0.73235 m` (`= 0.54235 + 0.190`), no clamp. **Museum re-run on the signed APK 816cc69a… (2026-12-17/18, scene `museum_day`):** default TABLE at `14.478 m` → `TABLE_TOO_FAR`; after moving to the table (`turn left ~35°`, hold `W ~10.8 s`, headless equivalent logged in `docs/evidence/b1-museum-move.log`) the app auto-seated on the **0.995 × 0.995 m** TABLE (`PICO-MESH-…`, `tableY=1.565 m`, `nearestTable=2.379 m`); four `Scale +` taps reached **1.65×**; `ALPHA` produced the amber plan: The requested 62% would overrun by 15.7 cm; the plan drops to 18% and fits. (`docs/evidence/11-museum-far.jpg`–`14-museum-alpha-amber.jpg`, `b1-museum-*.log`). **Bedroom re-run on the signed APK 816cc69a… (scene `bedroom_day`):** default 3 TABLE anchors at `3.396 m` → `TABLE_TOO_FAR`; after moving to the pose (`A ~3.0 s`, `S ~1.2 s`, logged in `b1-bedroom-move.log`) the app auto-seated on an **unlabeled** horizontal mesh fit (`method=MESH_GEOMETRY_FIT_UNLABELED`, `tableY=0.743 m`, `nearestTable=1.200 m`) matched to the **0.318 × 0.318 m** TABLE anchor; `ALPHA` produced the red **ROOM-CONSTRAINED PLAN · REFUSED** at **+42.0 cm** (`docs/evidence/15-bedroom-far.jpg`–`17-bedroom-alpha-red.jpg`, `b1-bedroom-*.log`). **Known v1.0 limitation in the emulator bedroom scene:** no bedside table is visible under the model; in the captures it appears to float above the armchair. The refusal is computed against the 0.318 m TABLE anchor, not against a visible table. On the final APK, switching seated `livingroom_day → bedroom_day` logged `SURFACE_LOST discovery=TABLE_LOST` ([`09-table-lost.jpg`](docs/evidence/09-table-lost.jpg)). | Emulator anchors are scene-simulated data tied to the VST scene, not real-world depth sensing. The emulator `S` key updates the real HMD pose (`HMD_POSE raw=(0,1.650,z)` → content z−0.256); `ViewerPoseTracker` feeds the reducer/2.5 m rule (`nearestTable=2.245 m` at recul on the final cold relaunch vs `0.431 m` at start). If pose is missing the 2.5 m rule and auto-seat guard are disabled and `POSE MISSING` / `HEAD POSE UNAVAILABLE` is shown. The release APK has no `run-as`; the two archived probe JSONs were exported with the debug automation APK `73ee…` (same source tree) and are indexed with date/method/APK hash in `docs/evidence/README.md`; release-run captures and logs are 11–17. The background image is never used as proof of a detected surface |
| Judge permission path | On the final signed release APK (`816cc69a…`, cold `adb uninstall` + install; installed `base.apk` pulled and SHA-256 matched), with **no `pm grant`**: pressing **`Place it on my table`** on the Quick start card opened the PICO permission dialog; **Allow** granted `SPATIAL_DATA`, the probe ran automatically (`observedMs=2024`, `TABLE_READY`, `nearestTable=0.431 m`) and auto-seated (`DEVICE_SPATIAL_SURFACE pivotY=0.73235166 contourPoints=32`). Captures: [`01-onboarding.jpg`](docs/evidence/01-onboarding.jpg), [`02-permission-dialog.jpg`](docs/evidence/02-permission-dialog.jpg), [`03-start-card.jpg`](docs/evidence/03-start-card.jpg), [`04-step-back.jpg`](docs/evidence/04-step-back.jpg). Revocation check: `pm revoke` killed the process and relaunch logged `PERMISSION_REQUIRED` / `FLOATING_STAGE`, never `TABLE_LOST`; live `SurfacePermissionLost` is reducer-tested. | Runtime permission dialog interaction used emulator Test Server guest tap injection; no physical headset consent was tested. After a cold launch the eye-level card explains that the model is seated below the horizontal frame; step back with `S` (1.6 s) to see it. Signed release has no ADB receiver and `run-as` is unavailable; sign-off screen values are covered by sealed JVM export tests and the UI/log message. Full-resolution originals are retained locally outside git; versioned 1400-px captures/logs live in `docs/evidence/` |
| Native surface fallback | Semantic `TABLE` anchors are the primary gate; no minimum distance or height preference (living-room coffee table at 0.43 m / 0.54 m accepted). Tables farther than **2.5 m** are refused with `TABLE_TOO_FAR` and reference fallback `REFERENCE-CAD-TABLETOP-01`. Unlabeled horizontal mesh-top fits (centre ≤0.25 m, |ΔtopY| ≤0.20 m from a TABLE anchor, not already a TABLE mesh/duplicate) are labelled `MESH_TABLE_SURFACE`; they can feed `farTable` guidance **and can supply the seated surface when matched to a TABLE anchor** (this is how the emulator bedroom scene seated on an unlabeled mesh at 0.743 m — known v1.0 limitation, see above). FLOOR-only, other-label, no-data, permission and error states have distinct badges/messages; when capabilities are known and no horizontal table exists at all the inspector shows `No table found in this room — try the living room (livingroom_day).` The object never teleports/changes raw coordinates | No native surface is fabricated without a matched TABLE anchor; reference fallback is never labelled detected/locked-as-native. Emulator anchors are scene-simulated; not validated on hardware |
| Table candidates & pose | Valid TABLE anchors are kept as candidates, highlighted by **thin vertex-hull contour lines** (selected emerald, hovered violet, others cyan; no torus ring, no rectangular frame, table deck nearly invisible) and invisible collider boxes; gaze+hover and tap/pinch selects the table and seats the assembly there. Panels and command bar translate with the assembly anchor and switch to an outward seated layout; floating layout places the bottom bar below the model foot and the copilot bottom row, onboarding clears the copilot top, and the inspector stays clear of the avionics bay; base of collar sits on the TABLE plane (`pivotY = tableY + 0.190 m × scale`). Bedroom `TABLE_TOO_FAR` guidance shows distance, azimuth/direction and step plus an amber floor arrow pointing along the true bearing toward the far table, and auto-seats when the viewer is within 2.40 m. Final APK runtime verified real HMD pose (`nearestTable=2.245 m` at cold relaunch recul), table loss (`09-table-lost.jpg`), fresh UI Rescan/new UUID (`10-new-scan.jpg`, `observedMs=3315`, `nearestTable=0.431 m`), museum auto-seat on the 0.995 m table at 1.65× (`11`–`14`), and bedroom auto-seat on an unlabeled mesh fit matched to the 0.318 m TABLE anchor (method `MESH_GEOMETRY_FIT_UNLABELED`, `tableY=0.743 m`) with red REFUSED +42.0 cm (`15`–`17`; known v1.0 visual limitation: the model appears to float above the armchair, no bedside table visible). | Real HMD pose is used (`HMDTrackingProvider`, restarted on resume after `ON_STOP`). Reference tabletop is not governed by `TableFitPlanner`. Manual avionics drag via Test Server `inject_guest_drag` did not target a 3D part in the emulator slice; the same `ManuallyMoveAvionics` reducer path was validated by JVM tests and runtime debug `MOVE_AVN` action. Earlier bedroom floor-arrow capture is not part of the versioned final evidence |
| Mesh table analysis | Extents are computed from Stage-space vertices (not `boundingBoxSize`): living-room TABLE mesh ≈ **1.564×0.927 m** (geometry fit), top `y=0.542 m`, convex-hull contour up to **32** vertices; conservative fit rejects walls/floors/noisy meshes. Geometry fits are computed/logged (`unlabeledFit`) for all meshes in livingroom/chambre; semantic TABLE labels remain the primary surface gate, but an unlabeled horizontal mesh-top fit matched to a TABLE anchor is accepted as the seated surface with `method=MESH_GEOMETRY_FIT_UNLABELED` (this happened in the emulator bedroom scene: 0.318 m mesh fit at 0.743 m, known v1.0 visual limitation) and is also used for far-table guidance. | PICO mesh vertex extents on emulator measured 2× reported bbox; logged (`deltaBbox`) and handled via vertex extents; not validated on hardware |
| Probe timing | Mesh started before planes; bounded wait for first TABLE then **1.5 s calm**, max **15 s**; `loadAllAnchors()` only when state RUNNING; counts per label logged | Cold/scene-switch probes can still time out with no table (honest fallback, no fake surface) |
| Table fit & manual avionics | Live fit calculation (footprint vs table usable area + **four footprint corners against the real TABLE contour polygon inset 50 mm**, max fitting scale/explode, overflow refused). Runtime debug lever captures: manual AVN `+30/−20 mm` changes live R1 margin −10.5 → −40.5 mm WARN and R2 −20.0 → 0.0 mm PASS (inspector + `LEVER` log); Rev B + explode 100% + scale 1.65 is refused (`Table Fit Overrun — Refused`, inspector/gaze `TABLE FIT REFUSED · 1.34 x 0.36 m footprint corners exceed the real TABLE contour inset by 50 mm (overrun +0.01 m)`) while scale stays 1.0; JVM test confirms Rev A 1.65 fits and Rev B 1.65 is refused on the oval contour | Manual drag is bounded ±90 mm X / −70..+100 mm Y and does not change thresholds; Reset clears it. Debug lever captures used debug-only commands (`MOVE_AVN`, `SET_VARIANT`, `SET_EXPLODE`, `SET_SCALE`) to drive the same reducer actions after guest-drag injection did not hit the 3D part; the release has no such commands and uses real UI/gestures |
| Computed diagnosis | JVM tests: 93/93 debug, 81/81 release — ALPHA/BETA/custom/infeasible/confirmation/dismiss/rig offsets, clamped room plan with new case active, zero refusal lines hidden, contour tone, `roomPlan` export, pose-unavailable card/classifier, permission-lost reducer; offline default path; no network/key; debug consent-off path; release has no network permission/client. Replayed end-to-end on the final signed `816cc69a…` APK (Emulator 6.3.1, offline): ALPHA propose→Apply plan (`DIAGNOSIS ... caseId=ALPHA ... APPLIED`), BETA propose→Apply plan (`caseId=BETA ... APPLIED`), Export Sign-Off (`7083 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 19 DSL ops`); captures [`05-alpha-room-plan.jpg`](docs/evidence/05-alpha-room-plan.jpg), [`06-beta-room-plan.jpg`](docs/evidence/06-beta-room-plan.jpg), [`07-export.jpg`](docs/evidence/07-export.jpg), log [`docs/evidence/runtime-session.log`](docs/evidence/runtime-session.log). Earlier Emulator runs also covered INFEASIBLE confirm no-op + dismiss, CUSTOM recomputed, 5 presets regression, and debug consent-off provenance | Rule-based solver covers AABB clearances of the two modelled rules; it is not a generative LLM and does not claim arbitrary CAD feature recognition |
| Gemini live | Kept as debug-only, consent-off-by-default path with loopback-only relay token; historical live proof preserved separately (`docs/LIVE-COPILOT-DEMO.md`, **PICO Emulator 6.2.1 archive**) | Live Gemini was **not** re-run on the final SDK 6.3.4 / computed-diagnosis build in this pass (it requires host ADC/Vertex access and explicit consent); the film and README do not present the historical run as a final-build live test |
| Audio | PICO Spatial SDK 6.3.4 ECS audio graph attaches on emulator (`1 Ambient + 10 Object` emitters), 11 original 48 kHz WAV assets packaged | No physical-headset speaker/HRTF listening test was performed; macOS screen capture omits QEMU CoreAudio streams as documented |
| Release packaging | Signed jury release `app-release.apk`: **33,417,114 B**, SHA-256 `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`; `apksigner verify --verbose --print-certs`: v3 scheme true (v1/v2/v3.1/v4 false), one signer, RSA-3072, certificate SHA-256 `1eec1c632806221c8db273232c2e59330796c491570b47588c593d4b63dcfa13`; exact installed `base.apk` SHA-256 matched local on the final cold install; label `SpatialSpec Copilot`; manifest has no `PreviewActivity`/`ProfileInstallReceiver`, `allowBackup=false`; `aapt2 dump permissions`: `SPATIAL_DATA` + dynamic receiver permission only, **no INTERNET**; DEX scan: no `127.0.0.1:18765`, `DEBUG · GEMINI LIVE`, `GEMINI_API_KEY`, `ACTION_SPATIAL_COMMAND`, `PreviewActivity`; per-anchor logs gated to debug; licence manifests shipped (`LICENSE`, `THIRD-PARTY-NOTICES.md`, `MODELS-LICENSE-MANIFEST.md`, `AUDIO-LICENSE-MANIFEST.md`). Debug APK: **43,476,317 B**, SHA-256 `73ee527437b523af2c40a4c0770d670ba2f2b2f9ac5d1c70c326ec1861344a85`. Final tests **93/93 debug, 81/81 release**; packaging evidence [`docs/evidence/build-and-verify.log`](docs/evidence/build-and-verify.log). | Keystore is outside the repo and its password is in the macOS Keychain (not bundled, not in logs); publication/store distribution and a physical-headset/camera test still require the maintainer. Signed release has no `run-as`/receiver for automation; runtime interaction used guest input injection on the UI; `ProfileInstallReceiver` class symbol can remain in the AndroidX library DEX but its manifest receiver is removed so nothing is exported |
| Film | Film v3.1, 2:34.49, real PICO Emulator 6.3.1 captures on SDK 6.3.4 / computed diagnosis, link `[LINK]`, SHA-256 and subtitles in `docs/FILM.md` | No public video URL is published yet; the earlier 1:41 film is retired from the public repository |

Detailed dated evidence is in [`docs/evidence/README.md`](docs/evidence/README.md), [docs/agent-workflow-logs/08-sdk-634-native-surface-computed-diagnosis.md](docs/agent-workflow-logs/08-sdk-634-native-surface-computed-diagnosis.md), [docs/JUDGE-TEST-GUIDE.md](docs/JUDGE-TEST-GUIDE.md) and [docs/SCENE-UNDERSTANDING-AND-EMULATOR-MATRIX.md](docs/SCENE-UNDERSTANDING-AND-EMULATOR-MATRIX.md).

---

## AI tools & models (disclosure)

- **Orca** — orchestrated the isolated AI worker sessions and git worktrees used to plan, implement, review and test the project.
- **DeepSeek V4.1 Flash** — implemented the PICO Spatial SDK 6.3.4 migration, runtime and review fixes, evidence runs and film v3/v3.1 scripts.
- **Claude Opus 5.5** — adversarial critical review of the final dossier and submission materials.
- **Claude Fable 5.2** — wrote the 17 December recovery plan for the final submission.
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
- **Surface probing & placement** (`scene/SceneSurfacePlacement.kt`, `SurfaceAnchorAnalyzer.kt`, `HomeStage.kt`, `SpatialPanels.kt`): mesh-first calm-wait `MeshTrackingManager`/`PlaneTrackingManager` probes with runtime `SPATIAL_DATA` permission, root-entity coordinate conversion, **TABLE-gated selection** (semantic TABLE anchors ≤2.5 m, with a matched unlabeled horizontal mesh-top fit accepted as `MESH_GEOMETRY_FIT_UNLABELED` — known v1.0 bedroom emulator limitation; explicit `TABLE_TOO_FAR`/`FLOOR_ONLY`/`NO_TABLE_LABEL`/permission states), vertex-derived extents and 32-point hull contours, thin contour-line candidates with gaze/pinch selection, bedroom far-table guidance (distance/azimuth/step + auto-seat hook), compact panels with Details toggle following the seated assembly, contour-polygon `TableFitPlanner` overflow refusal (shared segment mesh to keep cold start under the ANR threshold) and adaptive tabletop rig — no display clamp/teleport.
- **Manual avionics & live margins** (`LiveClearanceEvaluator`): drag `M4-AVN-210` in 3D within bounded offsets; live AVN↔CORE and OPT↔AVN gaps/margins update from the same USDZ boxes and thresholds.
- **Audio** (`audio/SpatialAudioController.kt`): PICO ECS `AmbientAudioComponent` + 10 3D `ObjectAudioComponent` emitters with Android SoundPool/MediaPlayer fallback and lifecycle cleanup.
- **Sign-off & provenance** (`model/EngineeringSignOffBrief.kt`): atomic UTF-8 JSON with compliance, revision comparison, spatial surface provenance, DSL log and computed intent provenance.
- **Source-set isolation** (`app/src/debug`, `app/src/release`): Gemini debug client isolated from release; `CopilotPlannerFactory` per source set; release has no INTERNET permission and no HTTP transport/client classes.

---

## Build & test locally (macOS Apple Silicon)

Requires **OpenJDK 21** (e.g. Temurin 21), Android SDK API 35, and **PICO Spatial SDK 6.3.4** artifacts resolvable via the PICO Gradle repository.

```bash
export JAVA_HOME="<path-to-jdk21>"
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PICO_HOME="$HOME/Library/PICO/sdk"

./gradlew testDebugUnitTest assembleDebug --no-daemon     # 93/93 tests + debug APK
./gradlew testReleaseUnitTest assembleRelease --no-daemon  # 81/81 tests + release APK (offline only)
```

Emulator 6.3.1 on this machine was launched through the PICO Emulator app (`Pico_Emulator_6_3_1` AVD) with `-gpu angle_indirect`, `ANGLE_DEFAULT_PLATFORM=vulkan`, `-allow-host-audio`, `-writable-system`, and `AEMU_TEST_SERVER_PORT=20178` on a virtual display (no headless mode was available in that bundle). Verify release permissions with:

```bash
"$ANDROID_HOME/build-tools/36.0.0/aapt2" dump permissions app/build/outputs/apk/release/app-release.apk
# expected: SPATIAL_DATA + dynamic receiver only (no android.permission.INTERNET)
```

---

## Licenses

Apache-2.0 (see [LICENSE](LICENSE)). Third-party notices: [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md). Shipped asset licence manifests: [MODELS-LICENSE-MANIFEST.md](app/src/main/assets/models/MODELS-LICENSE-MANIFEST.md) and [AUDIO-LICENSE-MANIFEST.md](app/src/main/assets/audio/AUDIO-LICENSE-MANIFEST.md) (CC0-1.0 / Apache-2.0). PICO Spatial SDK and PICO Emulator are subject to PICO's terms and are not bundled as source in this repository. Repository publication, signing, YouTube upload and Devpost submission require explicit maintainer approval.
