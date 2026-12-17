# Session 07 — Cold-Install Verification, Offline `Engineering Sign-Off Brief` & Packaging Hygiene

- **Date**: 2026-12-02 / 2026-12-03
- **Commits**:
  - `7b4de8c` (Prune `box.usdz`, add offline `Engineering Sign-Off Brief` export, 8-step ADB choreography & judge guide)
  - `a6a2f94` (Complete Apache-2.0 license text, Gemini 4 defaults, and documentation terminology cleanup)
- **Diff**: `7b4de8c`: `11 files changed, +1421 insertions, -20 deletions` (`box.usdz` removed, `217 KiB`); `a6a2f94`: `19 files changed, +243 insertions, -49 deletions`
- **Verification**: `JAVA_HOME="<path-to-jdk21>" ./gradlew testDebugUnitTest assembleDebug assembleRelease --rerun-tasks --no-daemon` (`39 / 39` JUnit4 `PASS`; `app-debug.apk` `41,603,909` bytes / `39.68 MiB`; `app-release-unsigned.apk` `34,601,617` bytes / `33.00 MiB`)

---

## 1. Objective

Finalize `SpatialSpec Copilot` (`ORBITAL-DOCK-M4`) for reproducible judge evaluation and verify the complete installation, rendering, spatial audio, and sign-off export workflow from a clean cold boot on **`PICO Emulator 6.2.1`** (`PicoGate0_Smoke`, API 36, `-gpu angle_indirect`):

1. Prune unused template assets (`app/src/main/assets/box.usdz`, `217 KiB`) so APK packaging ships strictly original `ORBITAL-DOCK-M4` PBR `.usdz` and 48 kHz `.wav` assets.
2. Implement a deterministic, 100% offline **`Engineering Sign-Off Brief`** exporter (`files/signoff_orbital_dock_m4.json`) with an emerald `PicoTheme` confirmation card and 3D ECS audio confirmation.
3. Provide a zero-hardcoded-path 8-step ADB demo choreography driver (`scripts/capture_demo_choreography.sh`) and a `<= 2 minute` offline judge test guide (`docs/JUDGE-TEST-GUIDE.md`).
4. Validate a clean uninstall and cold-install run in `PICO Emulator 6.2.1` on the exact APK built from `a6a2f94`, verifying `logcat`, `5/5` native USDZ loading, exported JSON integrity, `AudioFlinger` `48 kHz` telemetry, and left-eye frustum framing.

---

## 2. Engineering Deliverables

1. **Template Asset Removal (`app/src/main/assets/box.usdz`)**:
   - Deleted the unused `217,200`-byte (`217 KiB`) scaffold asset `box.usdz`. Only the 5 manifold `ORBITAL-DOCK-M4` `.usdz` assemblies (`models/m4_*.usdz`) and 11 original 48 kHz PCM `.wav` cues (`audio/*.wav`) remain under `app/src/main/assets/`, all stored uncompressed via `androidResources.noCompress`.
2. **Deterministic Offline `Engineering Sign-Off Brief` (`model/EngineeringSignOffBrief.kt`, `content/SpatialPanels.kt`, `content/HomeStage.kt`, `audio/SpatialAudioController.kt`)**:
   - Implemented pure-Kotlin `EngineeringSignOffBrief` (`schemaVersion = "1.0"`) and `EngineeringSignOffExporter`, serializing indented UTF-8 JSON with UTC ISO-8601 timestamps and atomic file writes (`*.tmp` + atomic move) to `files/signoff_orbital_dock_m4.json`.
   - Captures active revision (`REV A` vs `REV B`), honest compliance status (`3/5 PASS (2 WARN)` with `signOffReady = false` under `Rev A`; `5/5 PASS` with `signOffReady = true` under `Rev B`), margin evolution (`Rev A (-6.0 / -4.0 mm) -> Rev B (+4.5 / +4.5 mm)`), `OFFLINE`/`LIVE` copilot mode, complete spatial snapshot, and structured DSL command + intent audit log.
   - Added one-click **`Export Sign-Off`** in `CopilotPanel`, the upper-center emerald `SignOffBriefConfirmationCard` (`PicoTheme`, zero Material/Material3 dependencies), ADB broadcast commands (`cmd=export_signoff`, `signoff=export|dismiss`), and 3D ECS audio cue feedback (`sfx_rev_pass` on `5/5 PASS`, `sfx_copilot_apply` on `Rev A`).
   - Added `4` pure-JVM tests in `EngineeringSignOffBriefTest`, expanding the suite from `35 / 35` to **`39 / 39` JUnit4 `PASS`**.
3. **Automated 8-Step Choreography & Judge Documentation (`scripts/capture_demo_choreography.sh`, `docs/JUDGE-TEST-GUIDE.md`)**:
   - Built `scripts/capture_demo_choreography.sh` with portable `adb` discovery (`ADB_BIN` / `PATH` / `ANDROID_HOME`), configurable `ADB_SERIAL`, `PAUSE_SCALE`, `--hold-signoff`, and `--no-launch`.
   - Published `docs/JUDGE-TEST-GUIDE.md` covering `assembleDebug` vs `assembleRelease` clean-build byte sizes, direct `PICO Emulator 6.2.1` launch on macOS Apple Silicon (`-gpu angle_indirect`), a timed `<= 2 minute` walkthrough, 5 spatial gestures, 5 zero-key offline scenarios, and emulator-vs-headset hardware boundaries.
   - Completed repository licensing and hygiene in `a6a2f94` (full Apache-2.0 `LICENSE`, Gemini 4 model defaults, and portable documentation paths).

---

## 3. Empirical Cold-Install Verification (`PICO Emulator 6.2.1`)

All runtime evidence below was captured from a clean cold install of the debug APK compiled from `a6a2f94` in **`PICO Emulator 6.2.1`** (`PicoGate0_Smoke`, API 36 `arm64-v8a`, `-gpu angle_indirect`):

### A. Clean Uninstall, Cold Install & Zero-Crash Stability
- **Package removal**: `adb uninstall com.yannabadie.spatialspeccopilot` -> package confirmed absent (`NONE`).
- **Streamed cold install**: `adb install app/build/outputs/apk/debug/app-debug.apk` (`41,603,909` bytes / `39.68 MiB`) -> `Performing Streamed Install` / `Success`.
- **Cold launch**: `am start -n com.yannabadie.spatialspeccopilot/.platform.LaunchActivity` -> Mixed Stage container rendered in foreground: `name=SpatialSpecStage, visible=true, focus=true, type=stage, spatialApp=true, size(2560, 1440, 1280)` (`frameNumber 1`).
- **`logcat` stability**: **`0` `AndroidRuntime:E`** and **`0` `FATAL EXCEPTION`** from cold launch through all 8 choreography steps and final `RESET`.

### B. Native 5/5 PBR `.usdz` Mesh Loading (`SpatialSpecStage`)
- `M4-STR-010: loaded native models/m4_str_010_collar.usdz`
- `M4-FLD-104: loaded native models/m4_fld_104_core.usdz`
- `M4-AVN-210: loaded native models/m4_avn_210_avionics.usdz`
- `M4-THM-305: loaded native models/m4_thm_305_radiator.usdz`
- `M4-OPT-402: loaded native models/m4_opt_402_lidar.usdz`
- `ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5`

### C. 8-Step Deterministic Choreography & On-Device `Sign-Off Brief` Audit
- Executed `scripts/capture_demo_choreography.sh` end-to-end:
  - `[1/8]` `< 10 s` onboarding card -> dismiss,
  - `[2/8]` `M4-AVN-210` / `M4-OPT-402` part inspection,
  - `[3/8]` separation stroke `0% -> 75%` + clearance envelopes + 3D caliper pins (`-6.0 / -4.0 mm` under `Rev A`),
  - `[4/8]` interactive `X`-axis laser cross-section cut,
  - `[5/8]` `Rev A -> Rev B` emerald mitigation (`+4.5 / +4.5 mm`, `5/5 PASS`),
  - `[6/8]` horizontal surface placement lock (`SURFACE · LOCKED (DEMO TABLETOP)`),
  - `[7/8]` `Engineering Sign-Off Brief` export,
  - `[8/8]` hold verification followed by `signoff=dismiss` and `cmd=RESET`.
- `SpatialSpecStage` export receipt:
  - `Exported Engineering Sign-Off Brief -> files/signoff_orbital_dock_m4.json (4137 bytes, REV B, 5/5 PASS, OFFLINE, 23 DSL ops)`
- Read back directly from device sandbox via `adb shell run-as com.yannabadie.spatialspeccopilot cat files/signoff_orbital_dock_m4.json`:
  - Valid JSON verified: `schemaVersion: "1.0"`, `assemblyId: "ORBITAL-DOCK-M4"`, `activeRevision.shortCode: "REV B"`, `compliance.status: "5/5 PASS"`, `copilot.mode: "OFFLINE"`, `marginEvolution: "Rev A (-6.0 / -4.0 mm) -> Rev B (+4.5 / +4.5 mm)"`, `meshStatus: "USDZ PBR 5/5"`, `dslLog.entryCount: 23`.

### D. ECS Spatial Audio & `AudioFlinger` 48 kHz Telemetry
- `SpatialSpecAudio`:
  - `PICO Spatial SDK 6.2.8 ECS audio graph attached: 1 AmbientAudioComponent + 10 ObjectAudioComponent 3D emitters`
  - `Ambient loop active via ECS AmbientAudioComponent (gain=0.52)`
  - On Sign-Off export: `Played 3D ECS SFX sfx_rev_pass at (+0.56, +1.43, -1.48) m (gain=0.92)`
- `dumpsys media.audio_flinger`:
  - `Standby: no`, `Sample rate: 48000 Hz`, `AudioStreamOut flags 0x40002 (AUDIO_OUTPUT_FLAG_PRIMARY|AUDIO_OUTPUT_FLAG_SPATIALIZER)`
  - `Frames written: 3,070,080`, `Underruns: 0`
  - Ambient bed `Track 58` active at `-5.7 dB` (`ReqSpatial=1, Spatial=1`), and 3D `ObjectAudioComponent` SFX tracks confirmed (`ReqSpatial=1, Spatial=1`, `0` underruns).

### E. Left-Eye Frustum Visual Framing Check
- Visual inspection of the emulator capture confirmed all 6 `AttachmentPanel` cockpit elements (`StageHeaderBanner`, `SignOffBriefConfirmationCard`, `InspectorPanel`, `CopilotPanel`, `GazeAndSurfaceControlBar`, and `SpatialOnboardingBanner` during Step `1/8`) plus both 3D caliper pin callouts render with 100% legibility and zero clipping or overlap inside the monocular left-eye frustum of `PICO Emulator 6.2.1`.

---

## 4. Automated Test & Build Gate Summary

- **JVM Unit Tests (`39 / 39 PASS`)**: `EngineeringSignOffBriefTest` (`4`), `SpatialAudioControllerTest` (`3`), `SpatialInputAndSurfaceTest` (`6`), `GeminiSpatialCopilotClientTest` (`7`), `UsdzAssetCatalogTest` (`3`), `SpatialSpecStateTest` (`10`), `SpatialCopilotDslTest` (`5`), `ExampleUnitTest` (`1`).
- **Clean APK Artifacts (`--rerun-tasks --no-daemon`)**:
  - `app/build/outputs/apk/debug/app-debug.apk`: **`41,603,909` bytes** (`39.68 MiB`)
  - `app/build/outputs/apk/release/app-release-unsigned.apk`: **`34,601,617` bytes** (`33.00 MiB`)
