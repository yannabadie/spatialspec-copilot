# Session 02 — Volumetric 3D Assembly (`ORBITAL-DOCK-M4`) & Synchronized `PicoTheme` Panels

- **Date**: 2026-12-01
- **Commit**: `2549bef` (Volumetric 3D assembly and synchronized `PicoTheme` panels)
- **Diff**: `6 files changed, +1583 insertions, -16 deletions`
- **Verification**: `./gradlew testDebugUnitTest assembleDebug --rerun-tasks --no-daemon` (`10 / 10` JUnit4 `PASS`)

---

## 1. Objective

Deliver a complete interactive 3D engineering inspection vertical slice in Mixed Stage: a 5-module aerospace sub-assembly (`ORBITAL-DOCK-M4` — *Modular Orbital Berthing & Avionics Coupler*, `37.1 kg`) paired with synchronized spatial `PicoTheme` inspection and copilot panels.

## 2. Engineering Design & Agent Decisions

1. **Domain Model & Pure Reducer (`model/SpatialSpecModels.kt`, `model/SpatialSpecState.kt`)**:
   - Modeled 5 aerospace sub-assemblies with realistic alloys, dry masses, load ratings, explosion vectors, and geometric clearance constraints:
     - `M4-STR-010` (*Structural Berthing Collar*, `Ti-6Al-4V`, `14.8 kg`, `PASS`),
     - `M4-FLD-104` (*Cryogenic Fluid & Power Core*, `Al-7075-T6`, `9.4 kg`, central datum `[0, 0, 0]` explosion vector, `PASS`),
     - `M4-AVN-210` (*Redundant Flight Avionics Bus*, `CFRP + Cu EMI Shield`, `5.2 kg`, `-6.0 mm` HV harness bend violation -> `WARNING`),
     - `M4-THM-305` (*Starboard Loop Heat-Pipe Fin*, `Al-6061 Optical White`, `3.6 kg`, `PASS`),
     - `M4-OPT-402` (*Optical Rendezvous Sensor Turret*, `Inconel 718 / Sapphire`, `4.1 kg`, `-4.0 mm` optical baffle FOV violation -> `WARNING`).
   - Kept `SpatialSpecState` and `SpatialSpecReducer` 100% pure Kotlin so all state transitions execute in `< 10 ms` in JVM JUnit4 tests without Robolectric.
2. **Interactive 3D ECS Rig (`content/HomeStage.kt`)**:
   - Constructed 2-point studio lighting (`DirectionalLightComponent` key + cool rim light), procedural PBR meshes (`PhysicallyBasedMaterial`), translucent keep-out envelopes (`UnlitMaterial` with `BlendingMode.TRANSPARENT`, `setDepthWrite(false)`), and ray/pinch selection (`createCollisionShapes(true)`, `InteractableComponent`, `HoverEffectComponent`, `detectSpatialTapGesture`).
3. **Pure `PicoTheme` Frosted-Glass Panels (`content/SpatialPanels.kt`)**:
   - Built `StageHeaderBanner`, `InspectorPanel`, and `CopilotPanel` exclusively with `com.pico.spatial.ui.design.PicoTheme` (`Button`, `ToggleButton`, `ToggleableChip`, `Slider`, `HorizontalDivider`, `Text`) and `backgroundMaterial(true, Material.Regular / Material.Thick)`.

## 3. Emulator Feedback Loop Discovery (Left-Eye Frustum Lesson)

- Visual inspection of the first `PICO Emulator 6.2.1` screenshot revealed that the emulator renders a **monocular left-eye camera frustum**, slightly asymmetric horizontally compared to `x = 0.0 m`. Placing the right-hand `CopilotPanel` too far to `+X` risked clipping its outer border. This insight directly informed the exact frustum recalibration (`x = -0.62 m` left, `x = +0.56 m` right, pivot `x = -0.02 m`, `yaw = ±18°`) applied in Session 03.

## 4. Verification Evidence

- `10 / 10` JUnit4 unit tests passing (`SpatialSpecStateTest` + `ExampleUnitTest`).
- `grep` check confirmed `0` occurrences of `androidx.compose.material` or `material3`.
- Verified live in `PICO Emulator 6.2.1` across both nominal docked (`0%`) and full exploded (`100%`) clearance inspection views, plus deterministic `ACTION_SPATIAL_COMMAND` ADB intents.
