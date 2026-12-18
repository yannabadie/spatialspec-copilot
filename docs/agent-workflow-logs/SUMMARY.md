# Agentic Engineering Workflow Summary — SpatialSpec Copilot (`ORBITAL-DOCK-M4`)

> **Note:** commit identifiers cited in these workflow logs refer to the private development history; the public repository was rebuilt with a fresh history.

**Competition Track**: *Build with AI — PICO Space Program* (**Best Native Spatial SDK Track**)  
**Target Platform**: **PICO OS 6** (`PICO Spatial SDK 6.3.4`, Kotlin 2.1.20, Jetpack Compose `PicoTheme` frosted glass, OpenJDK 21 LTS, `PICO Emulator 6.3.1` API 36 `arm64-v8a`; final signed release APK SHA-256 `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`, tests **93/93 debug / 81/81 release**; sessions 01–07 below remain the historical record of the earlier 6.2.8 / 6.2.1 milestone, session 08 records the final 6.3.4 / 6.3.1 delivery).

---

## 1. Executive Architecture & Multi-Agent Division of Labor

`SpatialSpec Copilot` was engineered end-to-end through an isolated, test-gated multi-agent pipeline where specialized AI agents collaborated across strict domain boundaries:

```mermaid
flowchart LR
    A["Architecture & Spec Planner"] --> B["Spatial SDK Kotlin Developer\n(Isolated Git Worktrees)"]
    A --> C["3D CAD & DSP Assets\n(Blender USDZ + Python DSP WAV)"]
    C -->|"5 PBR .usdz (20,446 tris)\n11 PCM 48 kHz .wav"| B
    B -->|"Gradle JDK 21\n39/39 JUnit4 PASS"| D["Visual & Audio QA\n(PICO Emulator 6.2.1)"]
    D -->|"Frustum, Logcat &\nAudioFlinger Telemetry"| B
```

1. **Architecture & Spec Planner**: Decomposed the aerospace CAD inspection problem (`ORBITAL-DOCK-M4` — *Modular Orbital Berthing & Avionics Coupler*, `37.1 kg`, 5 sub-assemblies) into atomic vertical engineering milestones (Stage bootstrap, 3D vertical slice, Spatial DSL & cross-section, PBR USDZ & Gemini client, unified spatial input & surface placement, ECS spatial audio, and offline sign-off), enforcing zero `androidx.compose.material`/`material3` leakage and 100% pure-JVM testability.
2. **3D CAD & Procedural DSP Asset Generation**:
   - Authored **5 original manifold PBR `.usdz` sub-assemblies** (`20,446` total triangles, `UsdPreviewSurface` metallic/roughness shaders, `+Y` up, metric `1.0 m` scale, zero external textures).
   - Synthesized **11 original 48 kHz / 16-bit PCM `.wav` assets** (`amb_orbital_lab_loop.wav` seamless 24 s harmonic bed at `-27.0 LUFS` + 10 gesture SFX in a unified D Major / Lydian titanium-glass palette, CC0-1.0 / Apache-2.0).
3. **Spatial SDK Kotlin Implementation Agent**:
   - Operated inside isolated Git worktrees against `pico-cli 0.7.0` and unpacked `PICO Spatial SDK 6.2.8` AAR bytecode signatures (`javap`) so ECS, `SpatialUI`, `PlaneTrackingManager`, `detectSpatial*Gesture`, and `SpatialAudio` integrations compiled cleanly on the first build.
4. **Closed-Loop Emulator QA Agent (`PICO Emulator 6.2.1`)**:
   - Installed debug APKs into an isolated virtual display running `PICO Emulator 6.2.1` (`swan_oversea_arm64`, Vulkan/MoltenVK `angle_indirect`), catching monocular left-eye frustum clipping in Session 02 and validating clean cold-install execution in Session 07 (`0` crashes, `5/5` native USDZ PBR models, 8-step ADB choreography, on-device `signoff_orbital_dock_m4.json` audit, `48 kHz` `AudioFlinger` spatialized tracks with `0` underruns, and unclipped 6-panel cockpit framing).

---

## 2. Frontier Model Contract (`SpatialCopilotClient` + Guaranteed Offline Determinism)

To ensure judges and engineers can evaluate `SpatialSpec Copilot` both with live frontier reasoning and in zero-key offline environments:
- **Typed Spatial DSL (`SpatialAction`)**: Natural-language engineering requests compile into deterministic, validated operations (`SELECT_PART`, `SET_EXPLODE`, `SET_SECTION_CUT`, `SET_PINS`, `SET_CLEARANCE_ZONES`, `SET_VARIANT`, `SNAP_TO_SURFACE`, `SET_SCALE`, `ROTATE_YAW`, `SET_PITCH`, `RESET_STAGE`) rather than mutating scene nodes arbitrarily.
- **`GeminiSpatialCopilotClient` (`copilot/GeminiSpatialCopilotClient.kt`)**: Serializes compact real-time CAD telemetry (`serializeCompactState`), enforces JSON schema output (`responseMimeType = "application/json"`, `temperature = 0.1`), parses responses via a zero-dependency RFC 8259 recursive-descent parser (`PureKotlinJson`, avoiding Android `org.json.*` unit-test stubs), validates numeric bounds and part IDs, and falls back instantaneously to `OfflineDeterministicCopilotClient` on empty API key, HTTP `429`/`500`, timeout, or invalid schema.

---

## 3. Key Structuring Prompts & Guardrails

- **SDK Signature Grounding Prompt**: *"Inspect `PICO Spatial SDK 6.2.8` AAR class tables (`core`, `sense`, `tracking`, `ui-foundation`, `ui-design`) via `javap` and cross-check official PICO OS 6 samples (`WelcomeSpace`, `SpatialUI`, `SpatialMesh`, `SpatialAudio`) before authoring Stage code; zero `androidx.compose.material` or `material3` imports."*
- **Deterministic CAD & Frontier Safety Prompt**: *"Model every 3D inspection state in an immutable Kotlin state (`SpatialSpecState`) reduced by pure `SpatialAction` operations. Gate live Gemini JSON plans behind strict range/enum validation and guarantee 100% offline parity via `OfflineDeterministicCopilotClient`."*
- **Emulator Frustum & Hardware Boundary Prompt**: *"Calibrate all `AttachmentPanel` coordinates (`x = -0.62 m .. +0.56 m`, `z = -1.48 m`, `yaw = ±18°`) for the monocular left-eye viewport of `PICO Emulator 6.2.1`, and provide a dual-path `SceneSurfacePlacementController` bridging `PlaneTrackingManager` on physical PICO OS 6 headsets with a calibrated CAD tabletop in the emulator."*

---

## 4. Dated Session Ledger & Verification Metrics

| Session Log | Milestone | Commit | Files Changed | JUnit4 Tests | Key Engineering Outcome |
| :--- | :--- | :--- | :---: | :---: | :--- |
| [Session 01](01-pico-cli-bootstrap.md) | `pico-cli` Mixed Stage Bootstrap | `edf1388` | `37` (`+776`) | `1 / 1 PASS` | `pico-cli 0.7.0` `--template stage`, `spatialBom = 6.2.8`, Mixed Stage (`style="1"`), OpenJDK 21 toolchain. |
| [Session 02](02-mixed-stage-vertical-slice.md) | 3D Vertical Slice & `PicoTheme` Panels | `2549bef` | `6` (`+1583/-16`) | `10 / 10 PASS` | 5-part `ORBITAL-DOCK-M4` (`37.1 kg`), exploded view, clearance shells, synchronized `Inspector` & `Copilot` panels (`0` Material3). |
| [Session 03](03-dsl-cross-section-clearances.md) | Spatial DSL, Laser Cut, 3D Pins & Rev A/B | `addcfd9` | `8` (`+2127/-231`) | `15 / 15 PASS` | Left-eye frustum recalibration, `X/Y/Z` section plane, 3D caliper pins (`-6.0 mm` / `-4.0 mm`), `Rev A` vs `Rev B` (`+4.5 mm`), 5 NL scenarios. |
| [Session 04](04-onboarding-pbr-usdz-copilot.md) | 5 PBR USDZ, `<10s` Onboarding & Gemini Client | `330678d` | `19` (`+2087/-61`) | `26 / 26 PASS` | 5 Blender `.usdz` assets (`20,446` tris) via `Entity.loadSuspend` + per-part fallback, `<10s` quick-start card, `GeminiSpatialCopilotClient` + `PureKotlinJson`. |
| [Session 05](05-spatial-input-surface-placement.md) | Unified Hands/Gaze Input & Surface Placement | `41aa872` | `12` (`+2010/-47`) | `32 / 32 PASS` | `detectSpatialPointerEvent`/`Tap`/`Drag`/`Scale`, 3D gaze focus halo, `GazeAndSurfaceControlBar`, `PlaneTrackingManager` + CAD tabletop snap. |
| [Session 06](06-ecs-spatial-audio.md) | ECS `SpatialAudio` & 11 Original WAV Assets | `c03b5da` | `20` (`+1391/-13`) | `35 / 35 PASS` | `AmbientAudioComponent` + 10 3D `ObjectAudioComponent` emitters, 11 48 kHz PCM `.wav` files, `Amb`/`SFX` `PicoTheme` chips, pause/resume lifecycle. |
| [Session 07](07-cold-install-signoff-verification.md) | Offline Sign-Off Brief, Packaging & Cold-Install QA | `7b4de8c` / `a6a2f94` | `11` (`+1421/-20`) / `19` (`+243/-49`) | **`39 / 39 PASS`** | Unused `box.usdz` (`217 KiB`) pruned, atomic `signoff_orbital_dock_m4.json` (`4,137 B`, `5/5 PASS`, `23` DSL ops), 8-step ADB choreography, `JUDGE-TEST-GUIDE.md`, and clean cold-install verified (`0` crashes, `USDZ PBR 5/5`, `48 kHz` `0` underruns). |
| [Session 08](08-sdk-634-native-surface-computed-diagnosis.md) | SDK 6.3.4, native surface probes, computed offline diagnosis, debug Gemini isolation | `233d058` / `8b93fcb` / `6dc5565` / `6815aa3` / `f99e324` / `1857d00` / `9e966db` / `1dd73ab` / `94e3de5` / `57639ae` / `6b5e053` / `e50fa18` / C docs+packaging / contour `c124756` / point1 `fe193d5` / point2 `60dd4ca` / point3 `2ab5835` / point4 `3d46472` / point5 `485d3d9` / point6 docs+evidence | see log | **Final: 93/93 debug, 81/81 release** | Migrated to PICO Spatial SDK 6.3.4; real `PlaneTrackingManager`/`MeshTrackingManager` probes on Emulator 6.3.1 with honest reference fallback; pure Kotlin computed diagnosis ALPHA/BETA/custom/infeasible with two-step confirmation; Gemini isolated to consented debug source set, release offline-only with **no INTERNET permission**; later revisions added thin vertex-hull contours, readable compact panels + Details, bedroom far-table guidance + floor arrow, non-overlapping startup layout, short complete refusal labels, contour-aware table-fit refusal and slide guard, cold-start ANR fix, auto-seat on cold relaunch/Rescan, `TABLE_LOST`, single effective-geometry calculation, prompt bounds/negations, room-dependent plan/clamp/refusal, debug-only tooling, signed jury release `816cc69a…` (SDK anchor conversion + real HMD pose, authorization-first `Place it on my table`, enlarged readable start card, room-plan banner/amber-red contour/`roomPlan` export, HMD resume restart + missing-pose 2.5 m/card fallback, `SurfacePermissionLost` permission required) verified on final signed APK with cold install, start card, step back, ALPHA/BETA/Export (`7083 bytes, REV A, 4/5 PASS (1 WARN), 19 DSL ops`), cold relaunch, table lost, UI Rescan, two-recul <3 cm contour table and versioned `docs/evidence/` captures + runtime/build logs. Earlier sessions 01–07 remain the historical record of the 6.2.8/6.2.1 submission; see Session 08 and updated README/docs for current boundaries. |
