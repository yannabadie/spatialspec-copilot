# Judge Test Guide — SpatialSpec Copilot (`ORBITAL-DOCK-M4`)

**Estimated evaluation time**: `<= 2 minutes` (100% offline, `$0` API cost, zero API keys or accounts)
**Target platform**: **PICO OS 6** — compiled with **PICO Spatial SDK 6.3.4**, `minSdk = 35`, `compileSdk = 35`, `arm64-v8a`
**Verified emulator**: **PICO Emulator 6.3.1** (`swan_oversea_arm64`, API 36, guest display id `6.3.2`, Spatial runtime `6.3.0-rls.20261209`, `angle_indirect` + Vulkan/MoltenVK)
**Minimum emulator**: **PICO Emulator 6.3+** (PICO Emulator 6.3.1 verified; the official rules say "the official PICO emulator" without a version).
**APK**: signed jury release APK `app/build/outputs/apk/release/app-release.apk` — 33,417,114 B, SHA-256 `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc` (v3 signature, one RSA-3072 signer, cert SHA-256 `1eec1c632806221c8db273232c2e59330796c491570b47588c593d4b63dcfa13`; label `SpatialSpec Copilot`; no `INTERNET` permission, no Gemini client/HTTP classes, inert debug labels/screens only, no `PreviewActivity`/`ProfileInstallReceiver` in manifest, backup disabled, no ADB command receiver/`ACTION_SPATIAL_COMMAND` in DEX). Signing uses a keystore outside the repository, supplied only through environment variables at build time (see README).

---

## 1. Build & package locally

Requires **OpenJDK 21 LTS**, Android SDK (platform-tools + API 35), and **PICO Spatial SDK 6.3.4** artifacts resolvable through the PICO Gradle repository.

```bash
export JAVA_HOME="<path-to-jdk21>"
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PICO_HOME="$HOME/Library/PICO/sdk"

./gradlew testDebugUnitTest assembleDebug --no-daemon      # 93/93 JVM tests + debug APK (debug-signed, not bit-reproducible)
./gradlew testReleaseUnitTest assembleRelease --no-daemon   # 81/81 JVM tests + release APK
./scripts/build-jury-apk.sh                                # signed jury release (signing env vars + apksigner + SHA; see README)
```

Artifacts:
- `app/build/outputs/apk/debug/app-debug.apk` — debug-signed automation target; `adb shell run-as` works for reading `files/signoff_orbital_dock_m4.json`; debug-only ADB test commands are documented in section 5.
- `app/build/outputs/apk/release/app-release.apk` — **signed jury release artifact** (when the signing environment variables are present); offline-only source set (no Gemini client/transport; no `android.permission.INTERNET`; no ADB command receiver). Without signing env vars, Gradle produces `app-release-unsigned.apk`.

Release permission check:

```bash
"$ANDROID_HOME/build-tools/36.0.0/aapt2" dump permissions app/build/outputs/apk/release/app-release.apk
# Expected: com.picovr.permission.SPATIAL_DATA + DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION only
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```

All 5 `.usdz` parts and 11 48 kHz `.wav` assets are packaged uncompressed for direct `AssetManager` / ECS `LoadType.FROM_ASSETS` use. Licence notices: [`LICENSE`](../LICENSE), [`THIRD-PARTY-NOTICES.md`](../THIRD-PARTY-NOTICES.md), [`MODELS-LICENSE-MANIFEST.md`](../app/src/main/assets/models/MODELS-LICENSE-MANIFEST.md), [`AUDIO-LICENSE-MANIFEST.md`](../app/src/main/assets/audio/AUDIO-LICENSE-MANIFEST.md).

---

## 2. Emulator startup & cold install (PICO Emulator 6.3.1)

### PICO CLI 1.0.0 (required for `pico-cli emulator config set background`)

`pico-cli emulator config set background <scene>` exists only in **PICO CLI 1.0.0**, the latest public version of the `@picoxr/pico-cli` npm package (`1.0.0`; PICO CLI 0.7.0 fails with `Error: Unknown command: emulator config set background`). Install or update it with:

```bash
npm install -g @picoxr/pico-cli@1.0.0
export PATH="$(npm prefix -g)/bin:$PATH"   # put the npm global bin directory on PATH
pico-cli --version                          # expected: pico-cli/1.0.0 ...
```

If `pico-cli` is not found or is an older version, check `npm prefix -g` and add its `bin` directory to your `PATH` (the package binary is `pico-cli`). No other scene command is available in 0.7.0.

**Fallback — choose the scene in the PICO Emulator window (no CLI):** open the emulator window, click the landscape icon in the left sidebar (second icon, under the home icon) to open **Environment Preview**, then select **Livingroom Day**. The six tiles are Bedroom Day, Bedroom Night, Livingroom Day, Livingroom Night, **Mesume Day** (the museum tile is spelled `Mesume Day`, not Museum Day) and **Mesume Night**. Clicking a tile leaves the **Environment Preview** window open with the chosen tile highlighted in blue; close the window with the **X at the top right** to return to the scene. The emulator log confirms `setScene: requested=...` and `SWITCH_MR_SCENE sceneCode=...` (the `livingroom_day` scene was exercised this way with `sceneCode=2`, `Mesume Day` with `sceneCode=4`, and `Bedroom Day` with `sceneCode=0`). Relaunch the app after the scene change, as with the CLI command.

Start the `Pico_Emulator_6_3_1` AVD via the PICO Emulator app (`PICO Emulator.app`) or PICO Developer Center with `-gpu angle_indirect`, `ANGLE_DEFAULT_PLATFORM=vulkan`, `-allow-host-audio`, `-writable-system`, and `AEMU_TEST_SERVER_PORT=20178` (used for test-server background screenshots). The 6.3.1 bundle has no `-no-window` headless mode; run the emulator window on a desktop or virtual display. Wait for `adb devices` to list `emulator-5554 device`.

```bash
# Tested scene-selection command on PICO Emulator 6.3.1 / PICO CLI 1.0.0:
pico-cli emulator config set background livingroom_day     # also museum_day, bedroom_day
# The signed APK is not stored in the public repository: download the release asset
# SpatialSpec-Copilot-v1.0-release.apk from the GitHub release page (link below),
# verify its SHA-256, then install the downloaded file:
pico-cli app install SpatialSpec-Copilot-v1.0-release.apk --replace
pico-cli app launch com.yannabadie.spatialspeccopilot
# Equivalent ADB path (after downloading the same release asset):
adb logcat -c
adb uninstall com.yannabadie.spatialspeccopilot || true
adb install SpatialSpec-Copilot-v1.0-release.apk
adb shell am start -W -n com.yannabadie.spatialspeccopilot/.platform.LaunchActivity
adb logcat -d -s SpatialSpecStage SpatialSpecAudio SpatialSpecSurface
```

Release asset download: **[LINK]** (`SpatialSpec-Copilot-v1.0-release.apk`, 33,417,114 B, SHA-256 `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`). The repository only carries the `.sha256` file; the APK itself is attached to the release.

Dated verification of all three scenes and of `pico-cli app install` / `pico-cli app launch` on the signed APK: [`docs/evidence/b2-scene-command.log`](evidence/b2-scene-command.log).

Healthy startup markers:
- `ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5`
- `PICO Spatial SDK 6.3.4 ECS audio graph attached: 1 AmbientAudioComponent + 10 ObjectAudioComponent 3D emitters`
- no `FATAL EXCEPTION` / crash.
- The final signed jury release (`816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`, 33,417,114 B) was cold-installed on PICO Emulator 6.3.1 (`adb uninstall` + `adb install`; installed `base.apk` matched local SHA-256) and driven through the on-screen flow with versioned evidence in [`docs/evidence/`](evidence/README.md): `01-onboarding.jpg` → `Place it on my table`, `02-permission-dialog.jpg` → **Allow** (no `pm grant`, probe `observedMs=2024`, `TABLE_READY`, `nearestTable=0.431 m`) → auto-seat `DEVICE_SPATIAL_SURFACE pivotY=0.73235166 contourPoints=32` → `03-start-card.jpg` → `S` 1.6 s → `04-step-back.jpg` → `05-alpha-room-plan.jpg` + Apply plan → `06-beta-room-plan.jpg` + Apply plan → `07-export.jpg` → cold relaunch `08-cold-relaunch.jpg` (`observedMs=8255`, `nearestTable=2.245 m`, auto-seat) → bedroom switch `09-table-lost.jpg` → back to living room + UI `Rescan` `10-new-scan.jpg` (`observedMs=3315`, new UUID `PICO-MESH-941BB608`). Additional release re-runs (signed APK `816cc69a…`, 2026-12-17/18): museum table auto-seated (`11-museum-far.jpg`, `12-museum-seated.jpg`), four `Scale +` taps to 1.65× (`13-museum-scaled165.jpg`) and ALPHA amber plan (`14-museum-alpha-amber.jpg`, logs `b1-museum-*.log`); bedroom at the default forward pose auto-seated on an unlabeled horizontal mesh fit matched to the `0.318 × 0.318 m` TABLE anchor (`15-bedroom-far.jpg`, `16-bedroom-seated.jpg`) with ALPHA red refusal (`17-bedroom-alpha-red.jpg`, logs `b1-bedroom-*.log`) — at that forward view the armchair hides the small round wooden table, so the assembly appears to float above the armchair; at the visible-table pose (`18-bedroom-visible-table-clean.jpg`–`22-bedroom-visible-table-alpha-red.jpg`, logs `b1-bedroom-visible-table.log`) the round table is visible, the signed v1.0 APK seats on it (`nearestTable=1.377 m`, `tableY=0.743 m`), and ALPHA shows the same red refusal at `+42.0 cm`. Logs: [`runtime-session.log`](evidence/runtime-session.log), [`build-and-verify.log`](evidence/build-and-verify.log) and `b1-*`/`b2-scene-command.log`. Contour uses ±2 cm tabletop vertices (`tabletopVerts=404/922`, contour `1.56 × 0.93 m`), sorted behind UI via `SortAsUIElementComponent(-1.0f)`; the two-recul TV+table camera solve on final captures gives front/back edge errors **−0.83/+1.20 cm** and **−1.25/+0.58 cm** (<3 cm, [`contour-offset-table.md`](evidence/contour-offset-table.md)). `HMDTrackingProvider` real pose (`HMD_POSE`) replaced the old bogus `VIEWER_POSE` runtime pose; head tracking restarts on resume after `ON_STOP`. Release has no ADB receiver and `run-as` is unavailable, so sign-off is verified through the UI card, JVM tests and logs.

### Optional scene surface probes

Granting `SPATIAL_DATA` is a runtime permission. In the UI the judge path is **`Place it on my table`** on the Quick start card (inspector/bottom-bar **`Grant Scene Data`** is also available) — both launch the system permission request and prompt again after a revoked permission. For automated testing, the recorded method used:

```bash
adb shell pm grant com.yannabadie.spatialspeccopilot com.picovr.permission.SPATIAL_DATA
```

This is an automated test grant, not proof of a human consent tap. Scene probes are bounded (~3 s per manager):

```bash
CMD="adb shell am broadcast -a com.yannabadie.spatialspeccopilot.ACTION_SPATIAL_COMMAND"
$CMD --es cmd SURFACE_PROBE --es probe planes
$CMD --es cmd SURFACE_PROBE --es probe mesh
$CMD --es cmd SURFACE_PROBE --es probe both
adb logcat -d -s SpatialSpecSurface SpatialSpecStage | grep -E 'PROBE|DECISION|ANCHOR|SURFACE_STATE'
```

What to expect:
- **No permission**: fallback badge `SURFACE · SCENE PERMISSION REQUIRED · REFERENCE ONLY`, log `perm=DENIED` and `fallbackReason=PERMISSION_DENIED`. No tracking call is made. Use the visible **`Grant Scene Data`** button (inspector top or bottom bar) to launch the runtime permission dialog; after granting, the app scans and seats the assembly automatically.
- **Probe timing**: mesh is started before planes; the probe waits for the first semantic `TABLE` anchor then **1.5 s calm** (max **15 s**), calling `loadAllAnchors()` only once manager state is `RUNNING`. Logs show `calmMs`, `maxWaitMs`, `planes`, `meshes`, `tables`, `floors`, `other`, `nearestTable`, `discovery`.
- **TABLE-gated selection**: with a known head pose, semantic `TABLE` anchors within **2.5 m** are accepted with no distance-minimum/height preference (living-room coffee table at ~0.43 m / 0.54 m works). Tables beyond 2.5 m are refused (`TABLE_TOO_FAR`, object not moved, reference fallback kept); when the head pose is unavailable the 2.5 m rule is not applied (unknown distance accepted), the UI shows `POSE MISSING` / `HEAD POSE UNAVAILABLE · 2.5 m range rule off` and the seated card stays until dismissed. Unlabeled horizontal mesh-top fits matched to a TABLE anchor (`MESH_TABLE_SURFACE`, centre ≤0.25 m horizontally and |ΔtopY| ≤0.20 m) can supply the seated surface with `method=MESH_GEOMETRY_FIT_UNLABELED` — this is how the bedroom scene seats on its 0.318 × 0.318 m round wooden table (semantic TABLE anchor and mesh fit coincide within ~3 mm horizontally and 11 mm in height). FLOOR-only, other-label, no-data, permission and probe-error states have distinct badges/messages. Mesh TABLE extents come from Stage-space vertices (living-room table ≈ **1.564×0.927 m**, top `y=0.542 m`); planes use vertex extents when available.
- **Default `bedroom_day` nuance**: its probe reveals 3 semantic `TABLE` anchors but all are `HORIZONTAL_DOWNWARD` and the nearest is `3.396 m` away, so the result is `discovery=TABLE_TOO_FAR rejectedTableDistance=3.396163` with `farTable` chosen from an unlabeled horizontal mesh-top fit matched near a TABLE anchor; the assembly stays on the honest reference tabletop and the compact inspector + gaze bar show the amber guidance `Table 3.4 m away · left (78°) · move 1.0 m closer` (distance/azimuth/direction/step computed from the viewer pose). When no horizontal table exists at all after a completed probe, the message is `No table found in this room — try the living room (livingroom_day).` Auto-seat on approach (`viewer distance ≤ 2.40 m`) is covered by JVM tests (`UpdateViewerPose` reducer path) and was exercised on the signed release APK: from `bedroom_day` default, moving to the forward pose (`A ~3.0 s`, `S ~1.2 s`, logged in `b1-bedroom-move.log`) auto-seated on an **unlabeled** horizontal mesh fit (`method=MESH_GEOMETRY_FIT_UNLABELED`, `tableY=0.743 m`, `nearestTable=1.200 m`) matched to the `0.318 × 0.318 m` TABLE anchor and `ALPHA` produced the red `ROOM-CONSTRAINED PLAN · REFUSED` at `+42.0 cm` (`15-bedroom-far.jpg`–`17-bedroom-alpha-red.jpg`, `b1-bedroom-*.log`). The bedroom has a real small round wooden table 0.318 m beside the armchair (with a cup on it). From the default forward pose the armchair hides it, so no table is visible and the assembly appears to float above the armchair; to see the table, set the camera with the exact PICO CLI 1.0.0 command `pico-cli camera move --text "move left 4 meters then move backward 0.5 meters then turn right 25 degrees then look down 29 degrees"` (pose `[-4, 0, 0.5]`, rotation `[0.945198608554187, -0.24444489876526346, -0.2095459132183759, -0.05419217755677928]`) and relaunch the app: it seats on the visible round table (`nearestTable=1.377 m`, `tableY=0.743 m`) and `ALPHA` gives the same red refusal (`18-bedroom-visible-table-clean.jpg`–`22-bedroom-visible-table-alpha-red.jpg`, `b1-bedroom-visible-table.log`). Known v1.0 bedroom issue: the seat lasts about twenty seconds (23.1 s measured) then the app shows `TABLE_LOST`; launch `ALPHA` right after seating or tap `Rescan` to seat again and launch `ALPHA` immediately (the Quick start card with `Place it on my table` is hidden once seated); fixed in the next version (v1.1), see `b1-bedroom-visible-table-first-run.log`.
- **Selection & contour**: valid TABLE candidates are highlighted by **thin contour lines traced on the real vertex-hull** (selected emerald, hovered violet, others cyan; no torus ring, no rectangular frame; deck nearly invisible) plus invisible collider boxes. Hover + tap/pinch selects the table and seats the assembly there. Panels/command bar translate with the assembly anchor and use an outward seated layout. The base of the collar sits on the TABLE plane (`pivotY = tableY + 0.190 m × scale`), with no display clamp/teleport.
- **Panels & camera**: the inspector is compact by default (part title/code, `StatusPill`, R1/R2 live margins, surface/guidance/table-fit line) and **`Details`** expands the full inspector (`Hide Details` collapses). Startup layout is overlap-free in both rooms: floating layout lowers the gaze bar below the copilot bottom row and model foot, nudges copilot below onboarding, places the inspector clear of the avionics bay; seated layout keeps copilot/bar apart. On a fresh living-room launch after auto-seating, the table/model sit low in the default emulator view: move back with the emulator `S` key (1.6 s) or look down to bring table, assembly and both panels into frame. The duplicate `SURFACE · SURFACE` badge is fixed; permission state reads `SURFACE · SCENE PERMISSION REQUIRED · REFERENCE ONLY`. On emulator anchors the surface badge/row shows a separate `SIMULATED` pill and `Surface Origin = EMULATOR_SIMULATED`; the export carries `surfaceProvenance: EMULATOR_SIMULATED` and `surfaceSimulated: true`.
- **State truth / single calculation**: a successful scan (including a cold relaunch with permission already granted, or the inspector **`Rescan`** button) auto-seats on a valid TABLE; if the assembly is deliberately floating on a detected table the badge is amber `SURFACE · TABLE READY — NOT SEATED` and table-fit/FITS stays hidden. `Reset` keeps a native seat when already seated. While seated, tracking is checked periodically; if the table anchor disappears (scene switch/removal) the app switches to `SURFACE · TABLE LOST · RESCAN`, clears the detected evidence/candidates and offers `Rescan` (a real new probe, not a snap). If the Android `SPATIAL_DATA` permission is revoked (2 s check, anchor-loss check or Rescan callback), the app dispatches `SurfacePermissionLost` → floating reference tabletop with `SURFACE · SCENE PERMISSION REQUIRED · REFERENCE ONLY` / `Scene Permission Required`, never `TABLE_LOST`. Live margins, pin callouts, header audit, expanded constraints and sign-off export are all derived from the same effective geometry (`EffectiveGeometry` + `GeometryDiagnosisEngine`, including active computed case, variant and AVN displacement); changing variant clears the active case. Moving AVN by hand updates R1/R2, pins and the export together.
- **Bedroom direction cue**: in `bedroom_day` a `TABLE_TOO_FAR` state shows the amber guidance text AND an amber **floor arrow** pointing along the true bearing toward the far table; the final release re-run additionally captures the bedroom auto-seat on the 0.318 m round wooden table (`method=MESH_GEOMETRY_FIT_UNLABELED`, `tableY=0.743 m`) and red refusal at the default forward pose, where the armchair hides the table (`15-bedroom-far.jpg`–`17-bedroom-alpha-red.jpg`), and at the visible-table pose where the table and cup are visible and the signed v1.0 APK seats on it (`18-bedroom-visible-table-clean.jpg`–`22-bedroom-visible-table-alpha-red.jpg`, `b1-bedroom-visible-table.log`), alongside the `TABLE_LOST` capture (`09-table-lost.jpg`).
- **Table fit / live margins**: the inspector shows `Table Fit` (footprint vs table usable area **and all four footprint corners against the real TABLE contour polygon inset 50 mm**, contour-aware max fitting scale/explode, overflow refusal) and live `AVN↔CORE` / `OPT↔AVN` margins. Drag the `M4-AVN-210` part in 3D to move it within bounds and watch both margins update; sliding the assembly beyond the contour is refused with the previous offset kept. Refused actions keep the previous geometry and surface a **short complete** amber banner: gaze bar `TABLE FIT REFUSED · contour overrun +0.02 m`, compact/expanded inspector `REFUSED · exceeds contour by 0.02 m — reduce scale/explode` (no ellipsis). Maxima never propose impossible values; when no scale/explode fits at the current offset the message says `re-center on TABLE / enlarge table`. On `livingroom_day`, Rev B + explode 100% + scale 1.65 is refused; Rev A 1.65 fits.
- **Prompt safety**: negated requests (`not`, `no`, `n't`, `never`, `without`, `sauf`, …) and unknown/unnamed cases (e.g. `diagnose the weather`, `diagnose case GAMMA`) return `Unrecognized prompt — no changes applied` with zero actions; extreme or out-of-range numbers return `Values out of bounds — no changes made` and never show `Infinity`. Provider probes are guarded by a mutex and a newer Rescan cancels the previous `LaunchedEffect` scan; the anchor-presence check shares the same mutex.

> Emulator anchors are simulated scene data tied to the selected VST background (`livingroom_day`/`museum_day`). They are not real depth sensing. Scene switches or cold tracking service can return `0` anchors inside a bounded probe; the background image is never treated as a detected surface.

---

## 3. Timed `<= 2 minute` judge walkthrough

| Time | Action | What to observe |
| :--- | :--- | :--- |
| **0:00–0:20** | **Authorize** — scene, cold launch & `Place it on my table` | Select the scene with `pico-cli emulator config set background livingroom_day` (or the emulator UI), install/launch the signed APK with `pico-cli app install` / `pico-cli app launch`. `ORBITAL-DOCK-M4` renders in Mixed Stage (`USDZ PBR 5/5`, Rev A 2 warnings). On the Quick start card press **`Place it on my table`** → PICO dialog **`Allow`** (no `pm grant`). The probe runs automatically (`TABLE_READY`) and seats on the living-room TABLE (`DEVICE_SPATIAL_SURFACE`, contour 32 points). |
| **0:20–0:35** | **Start card** | The eye-level card appears (`Seated on your table` / `Look down, or step back (S in the emulator)` / `Got it`). It is readable at headset scale; press **`Got it`** or continue. |
| **0:35–0:50** | **Step back** | Hold emulator `S` 1.6 s (or look down): the card hides and the seated model, green tabletop contour, inspector, Copilot panel and gaze bar enter view. Confirm native `TABLE 1.56 × 0.93 m` in the inspector and `SIMULATED` provenance. |
| **0:50–1:15** | **ALPHA** | Press **`ALPHA`** under *Computed diagnosis cases (offline rule-based)*. The **room-constrained plan** leads the card: requested→planned scale/explode, max fitting scale/explode and any overrun in centimetres (contour amber if reduced, red if refused). Findings show R1 `−0.50 / 30.00 / −30.5 mm / WARN`, R2 `0.00 / 25.00 / −25.0 mm / WARN`; source `RULE_BASED_OFFLINE`, provider `offline-rule-diagnosis-v1`, inputs `AVN X=-140.0 mm, OPT Y=155.0 mm`. Press **`Apply plan`**: AVN selected, explode ≈ 62%, X section depth ≈ 0.355, envelopes/pins ON, yaw −24°. |
| **1:15–1:40** | **BETA** | Press **`BETA`** → distinct findings R1 `34.50 / 30.00 / +4.5 mm / PASS`, R2 `−13.00 / 25.00 / −38.0 mm / WARN`; press **`Apply plan`**: OPT selected, explode ≈ 69%, Y section depth ≈ 0.632, yaw −32°. |
| **1:40–2:00** | **Export & verify** | Press **`Export Sign-Off`**. The signed release shows the emerald Engineering Sign-Off receipt card and logs `Exported Engineering Sign-Off Brief -> files/signoff_orbital_dock_m4.json (7083 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 19 DSL ops)`. The JSON file itself is readable with the debug APK via `run-as` (`roomPlan` with requested/planned scale+explode, max fitting values and overrun; `surfacePlacement`; `copilotPlans`); the release APK has no `run-as`. |

**Optional — museum room (1.00 × 1.00 m table, exact release re-run):**
1. `pico-cli emulator config set background museum_day`, then relaunch/install the signed APK and press **`Place it on my table` → `Allow`**. Default probe logs `TABLE_TOO_FAR` at `14.478 m`. Turn the view left about 35° with the mouse and hold **`W` for 10.8 s** (about 12.1 m at ~1.12 m/s) until the app auto-seats on the `0.995 × 0.995 m` TABLE (logs `b1-museum-probe-far.log`, `b1-museum-move.log`, `b1-museum-seated.log`).
2. Press **`Scale +`** four times until the HUD reads **`1.65x`**, then **`ALPHA`**. The amber room-constrained plan reads **The requested 62% would overrun by 15.7 cm; the plan drops to 18% and fits.** (`11-museum-far.jpg`–`14-museum-alpha-amber.jpg`, `b1-museum-alpha.log`).

**Optional — bedroom scene (round wooden table 0.318 × 0.318 m):**
1. `pico-cli emulator config set background bedroom_day`, relaunch the signed APK and press **`Place it on my table` → `Allow`**. Default probe logs `TABLE_TOO_FAR` at `3.396 m`. The room has a small round wooden table 0.318 m beside the armchair (with a cup on it); the semantic `TABLE` anchor and the unlabeled mesh fit coincide within about 3 mm horizontally and 11 mm in height.
2. **Default forward view (armchair hides the table):** facing forward, hold **`A` for about 3.0 s then `S` for about 1.2 s** (viewer pose about `(-3.3, 1.3)`, facing forward; logs `b1-bedroom-move.log`/`b1-bedroom-seated.log`) until the app auto-seats, then press **`ALPHA`**: the red room-constrained plan is **`REFUSED`** at **`+42.0 cm`** (`15-bedroom-far.jpg`–`17-bedroom-alpha-red.jpg`, `b1-bedroom-*.log`). In this view no table is visible under the model — the armchair hides it — so the assembly appears to float above the armchair.
3. **Visible-table view (recommended proof):** set the camera to the visible-table pose with PICO CLI 1.0.0, then relaunch the signed APK and press **`Place it on my table` → `Allow`** (optionally **`Got it`**), then **`ALPHA`**:

```bash
pico-cli camera move --text "move left 4 meters then move backward 0.5 meters then turn right 25 degrees then look down 29 degrees"
# pose: position [-4, 0, 0.5], rotation [0.945198608554187, -0.24444489876526346, -0.2095459132183759, -0.05419217755677928]
```

The round table and its cup are visible in the foreground; the app seats the assembly on it (`PROBE ... nearestTable=1.377 m`, `DECISION ... tableTopY=0.743 center=(0.106,-1.629) size=(0.318,0.318) method=MESH_GEOMETRY_FIT_UNLABELED`, `DEVICE_SPATIAL_SURFACE pivotY=0.93313736`), and `ALPHA` shows the red **`ROOM-CONSTRAINED PLAN · REFUSED`** at **`+42.0 cm`** (`18-bedroom-visible-table-clean.jpg`–`22-bedroom-visible-table-alpha-red.jpg`, `b1-bedroom-visible-table.log`).

**Known v1.0 issue (bedroom):** in the emulator bedroom the seated state lasts about twenty seconds (23.1 s measured in the v1.0 first run: seat at `18:38:12.288`, `SURFACE_LOST surfaceId=PICO-MESH-22BA0143 discovery=TABLE_LOST` at `18:38:35.414`, see [`evidence/b1-bedroom-visible-table-first-run.log`](evidence/b1-bedroom-visible-table-first-run.log)), then the app displays its table-lost state (`SURFACE · TABLE LOST · RESCAN`). Launch **`ALPHA`** right after seating (within that window). If the table is lost, tap **`Rescan`** in the inspector to probe and seat again, then launch **`ALPHA`** immediately; the Quick start card with **`Place it on my table`** is hidden once the assembly has been seated, so that button is not available in the table-lost state. This defect is fixed in the next version (v1.1).

Optional stress checks after the route: press **`+5 mm TEST`** for the red INFEASIBLE card (target +5.0 mm, best achievable −18.5 mm, shortfall 23.5 mm, limiting R1, actions none, `Close` only); use **AVN/OPT** or **R1/R2** step buttons for a CUSTOM case; toggle **Envelopes**, **3D Pins (2)**, **Section Cut**, **Rev B · 0 Adv**; measure a far table on `bedroom_day`; tap **`Rescan`**. Out-of-range inputs return `Values out of bounds — no changes made`. Dragging `M4-AVN-210` in 3D was not verified on the signed release: guest drag injection did not hit a 3D part; the same reducer path is covered by JVM tests and the debug-only `MOVE_AVN` command.

---

## 4. Five historical offline presets (still available)

The 5 original demo scenarios remain available and delegate to `OfflineDeterministicCopilotClient` (`offline-deterministic-v2`, badge `OFFLINE · PRESET`); they are **not** computed diagnosis and are labelled as presets:

1. **Full Clearance Audit** (`INT-AUDIT-01`) — Rev A, 45% explode, envelopes + both pins ON.
2. **Isolate Critical Gaps** (`INT-ISO-02`) — Rev A, 75% explode, −28° yaw, focus AVN margin −10.5 mm / OPT margin −20.0 mm.
3. **Thermal/Avionics Cut** (`INT-SEC-03`) — X section at 0.00 m, THM masked, FLD sliced, pins ON.
4. **Simulate Rev B Fix** (`INT-REVB-04`) — Rev B offsets, 5/5 PASS, +31.5/+30.0 mm pins.
5. **Reset Nominal Stage** (`INT-RST-05`) — Rev A, 0% docked, DSL log retained.

These presets and the computed engine use separate evidence sets; the UI/export always labels which source produced the findings (`OFFLINE · PRESET` vs `OFFLINE · COMPUTED`).

---

## 5. Spatial gestures & ADB reference

- **Tap**: select 3D part or snap/center the tabletop.
- **Drag**: orbit yaw/pitch in `Orbit 3D`; slide X/Z on tabletop (bounded ±0.24 m X / ±0.16 m Z, 32 mm magnetic snap).
- **Pinch / Scale buttons**: `0.65x..1.65x`, collar clearance adjusted when surface-locked.
- **Amb / SFX**: toggle ambient bed / mute spatial cues.

```bash
CMD="adb shell am broadcast -a com.yannabadie.spatialspeccopilot.ACTION_SPATIAL_COMMAND"

# Computed diagnosis (two-step confirmation)
$CMD --es cmd CASE_DIAGNOSE --es case ALPHA
$CMD --es cmd DIAGNOSIS_CONFIRM
$CMD --es cmd CASE_DIAGNOSE --es case BETA
$CMD --es cmd DIAGNOSIS_CONFIRM
$CMD --es cmd CASE_DIAGNOSE --es case INFEASIBLE
$CMD --es cmd DIAGNOSIS_CONFIRM   # no-op, state unchanged
$CMD --es cmd DIAGNOSIS_DISMISS
$CMD --es cmd CASE_DIAGNOSE --es case CUSTOM --es avn_dx_mm -120 --es opt_y_mm 180
$CMD --es cmd CASE_OVERRIDE --es avn_dx_mm -120 --es opt_y_mm 180

# Surface probes
$CMD --es cmd SURFACE_PROBE --es probe planes
$CMD --es cmd SURFACE_PROBE --es probe mesh
$CMD --es cmd SURFACE_PROBE --es probe both
$CMD --es cmd SURFACE_SCAN
$CMD --es surface snap

# Historical presets / direct controls
$CMD --es cmd SCENARIO --es scenario FULL_CLEARANCE_AUDIT
$CMD --es cmd SELECT_PART --es part M4-OPT-402
$CMD --es cmd SET_VARIANT --es value REV_B
$CMD --es cmd SET_EXPLODE --es value 1.0
$CMD --es cmd SET_SCALE --es value 1.65
$CMD --es cmd MOVE_AVN --es dx_mm 30 --es dy_mm -20
# debug-only reducer fixture (not the runtime pose source):
$CMD --es cmd VIEWER_POSE --es x -2.05 --es z -0.45
$CMD --es cmd export_signoff
$CMD --es cmd RESET
```

Log markers:
- `Copilot computed proposal provider=offline-rule-diagnosis-v1 mode=OFFLINE_COMPUTED case=ALPHA status=CANDIDATE ...`
- `DIAGNOSIS action=... decision=APPLIED|DISMISSED|INFEASIBLE source=RULE_BASED_OFFLINE caseId=... bestAchievable=... shortfall=... limitingRule=R1`
- `SpatialSpecSurface: PROBE ...`, `ANCHOR ...`, `DECISION ...`
- `SpatialSpecStage: SURFACE_STATE ...`
- `SpatialSpecStage: LEVER action=... manualAvn=... scale=... explode=... variant=... liveAvnCoreMargin=... liveOptAvnMargin=... fit=... contourOverflow=... headline=... advisory=...`
- `SpatialSpecStage: HMD_PROVIDER started=... restartNonce=...`, `HMD_POSE raw=... content=... poseAvailable=true`, `HMD_POSE unavailable poseAvailable=false ...`
- `SpatialSpecSurface: COORD_CONVERSION rootId=... rawOriginContent=... viewer=(...) viewerPoseAvailable=true`
- `SpatialSpecStage: PERMISSION_REVOKED ... -> SurfacePermissionLost`

Debug-only test commands (`VIEWER_POSE` as a reducer fixture, `SET_VARIANT`, `SET_EXPLODE`, `SET_SCALE`, `MOVE_AVN`) exist only in the debug source set; runtime viewer pose comes from `HMDTrackingProvider`. The signed release has no receiver and no `ACTION_SPATIAL_COMMAND` string.

---

## 6. Honest runtime boundary: emulator 6.3.1 vs physical PICO OS 6 headset

See [SCENE-UNDERSTANDING-AND-EMULATOR-MATRIX.md](SCENE-UNDERSTANDING-AND-EMULATOR-MATRIX.md) for the full matrix.

- **Verified on emulator**: SDK 6.3.4 build, cold install/launch, 5 USDZ parts, ECS audio attach, scene probe APIs, thin contour + compact panels, permission-revoked relaunch, computed diagnosis flows, room-plan foreground/amber-red tones, sign-off export with `roomPlan`, signed release packaging and on-screen signed-release journey. On final `816cc69a…` (tests 93/93 debug, 81/81 release): `Place it on my table` → `Allow` → auto-seat, step back, ALPHA propose→Apply plan, BETA propose→Apply plan, Export (`7083 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 19 DSL ops`), cold relaunch auto-seat, table lost, UI Rescan new scan, museum table auto-seat + 1.65× + ALPHA amber plan, and bedroom auto-seat on the 0.318 m round wooden table + ALPHA red refusal at both the forward pose (armchair hides the table; assembly appears to float above it) and the visible-table pose (`18`–`22`, `b1-bedroom-visible-table.log`); captures `docs/evidence/01…22*.jpg`, logs `docs/evidence/runtime-session.log`, `build-and-verify.log` and `b1-*`/`b2-scene-command.log`.
- **Not verified**: physical PICO OS 6 headset optical/depth sensors, real-room table measurement with a tape, hardware binaural HRTF listening, real 3D pointer drag via Test Server guest drag (guest drag did not hit a 3D part; same reducer action validated by tests/debug `MOVE_AVN`), and store-ready publication. No physical headset was connected in this pass. The museum and bedroom release re-runs used PICO CLI camera-pose tracks at the same viewer positions/orientations as the documented `W`/`A`/`S` keyboard walks (keyboard speed measured at 1.12 m/s); physical headset approach remains untested. The bedroom table is hidden by the armchair from the default forward view and visible at the documented PICO CLI 1.0.0 pose.
- **VST background vs surface**: the emulator scene background is a backdrop; surface claims come only from granted Sense API anchors or the explicitly labelled reference tabletop.
- **Gemini**: historical live proof is separate (`docs/LIVE-COPILOT-DEMO.md`, Emulator 6.2.1 archive). Current debug build keeps live Gemini 4 behind explicit consent (off by default) plus loopback relay token; release has no network permission and no Gemini/HTTP classes.
- **Film**: the current film is v3.1 (2:34.49), see [`docs/FILM.md`](FILM.md) for the link, duration, SHA-256, APK hash and subtitles; the earlier 1:41 film and its recapture plan are retired from the public repository.
