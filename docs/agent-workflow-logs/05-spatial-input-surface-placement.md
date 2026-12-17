# Session 05 — Unified Hands & Gaze Spatial Input + Horizontal Surface Placement

- **Date**: 2026-12-01
- **Commit**: `41aa872` (Unified hands/gaze input, horizontal surface placement & emulator matrix)
- **Diff**: `12 files changed, +2010 insertions, -47 deletions`
- **Verification**: `./gradlew testDebugUnitTest assembleDebug --no-daemon` (`32 / 32` JUnit4 `PASS`)

---

## 1. Objective

Implement PICO OS 6's unified **Hands & Gaze Spatial Input** paradigm and **Scene Understanding / Horizontal Surface Placement** on `SpatialSpec Copilot`, grounded in official `PICO-Spatial-SDK-Samples` (`WelcomeSpace`, `SpatialUI`, `SpatialMesh`) and verified `6.2.8` AAR bytecode signatures.

## 2. SDK Bytecode Grounding & Architectural Choices

1. **Unified Spatial Gesture Pipeline (`content/HomeStage.kt`)**:
   - Inspected `com.pico.spatial.ui.foundation.gesture` in `ui/foundation-6.2.8.aar` via `javap -v` to confirm exact Kotlin signatures for `detectSpatialPointerEvent`, `detectSpatialTapGesture`, `detectSpatialDragGesture`, and `detectSpatialScaleGesture`.
   - Attached passive `detectSpatialPointerEvent` (`return false`) to track gaze/pointer hover targets (`SpatialPointerInfo.targetedEntity`) and `InteractionKind` (`GazePinch`, `DirectPinch`, `RayBasedPinch`, `Poke`, `Pointer`) without consuming downstream tap/drag/scale gestures, illuminating a 3D violet **Gaze Focus Halo** (`gaze_focus_halo`) and updating `GazeAndSurfaceControlBar` (`PicoTheme` + `Modifier.spatialHoverEffect()`).
   - Added `SpatialGestureMapper` to normalize both meter-scale 3D pointer deltas and pixel-scale Compose deltas into smooth 3D orbital rotation (`yaw` `-180°..+180°`, `pitch` `-26°..+36°`), horizontal tabletop translation (`±0.24 m X`, `±0.16 m Z`), and continuous pinch scaling (`0.65x..1.65x`).
2. **Dual-Path `SceneSurfacePlacementController` (`scene/SceneSurfacePlacement.kt`)**:
   - Added `com.picovr.permission.SPATIAL_DATA` and `com.pico.spatial.foundation:foundation` (`SpatialBuild.isSpatialPlatform()`).
   - On physical PICO OS 6 headsets (`!isSpatialEmulator && hasSpatialDataPermission`), queries `PlaneTrackingManager.loadAllAnchors()` (`PlaneOrientation.HORIZONTAL_UPWARD`, prioritizing `SemanticLabelType.TABLE` ahead of `FLOOR`) with `MeshTrackingManager` fallback (`SURFACE · NATIVE SDK`).
   - On `PICO Emulator 6.2.1` (where physical depth-sensor mesh/plane anchors are not synthesized), switches automatically to a calibrated horizontal CAD workbench (`0.66 m × 0.46 m` at `y = +1.14 m`) with perimeter rails, orthogonal grid lines, and a **`32 mm` magnetic datum snap reticle** (`SURFACE · LOCKED (DEMO TABLETOP)`).
   - Documented the exact emulator-vs-device boundary in `docs/SCENE-UNDERSTANDING-AND-EMULATOR-MATRIX.md`.

## 3. Verification Evidence

- `32 / 32` JUnit4 tests passing (`6` new tests in `SpatialInputAndSurfaceTest` covering hover focus without onboarding dismissal, orbit/scale clamping, native `TABLE` vs `FLOOR` vs `WALL` plane ranking, emulator/error fallback, flush tabletop elevation scaling, `32 mm` magnetic snap, and Gemini/offline NL + ADB surface commands).
