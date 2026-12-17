# Session 01 — `pico-cli` Mixed Stage Bootstrap & SDK `6.2.8` Toolchain

- **Date**: 2026-12-01
- **Commit**: `edf1388` (`chore: bootstrap SpatialSpec Copilot stage scaffold (PICO Spatial SDK 6.2.8)`)
- **Diff**: `37 files changed, +776 insertions`
- **Verification**: `./gradlew testDebugUnitTest assembleDebug --no-daemon` (`1 / 1` JUnit4 `PASS`, `arm64-v8a` APK built)

---

## 1. Objective & Agentic Setup

Establish a clean, reproducible **PICO OS 6 Mixed Stage** application scaffold using the official PICO developer toolchain (`pico-cli 0.7.0`, Android Gradle Plugin `8.13.2`, Kotlin `2.1.20`, and `com.pico.spatial:bom:6.2.8`), verified end-to-end on Apple Silicon under OpenJDK 21 LTS before writing domain code.

## 2. Prompt & Constraint Framing

- Generate the native Stage project structure (`--template stage`) targeting `minSdk = 35`, `compileSdk = 35`, and `arm64-v8a`.
- Configure `AndroidManifest.xml` with `pico.spatial.stage.style = "1"` (`StageStyle.Mixed`) so virtual 3D CAD geometry coexists with passthrough room surroundings at 100% clarity.
- Enforce `resolutionStrategy` exclusions on upstream `androidx.compose.ui` / `foundation` artifacts that conflict with PICO's spatialized Compose runtime (`com.pico.spatial.ui:*`), and forbid `androidx.compose.material` / `material3` dependencies from day zero.

## 3. Technical Decisions & Discoveries

1. **Spatial Compose Dependency Resolution**:
   - `PICO Spatial SDK 6.2.8` ships its own spatialized Compose artifacts (`com.pico.spatial.ui:ui-android`, `ui-graphics-android`, `ui-text-android`, `com.pico.spatial.ui.foundation:foundation-android`). Keeping the explicit `resolutionStrategy.exclude` block in `app/build.gradle.kts` prevented duplicate class collisions during `mergeExtDexDebug`.
2. **Entry Point Pattern (`SpatialApplication` -> `DefaultStage`)**:
   - `SpatialApplication` calls `launch(::mainApp)` (`com.pico.spatial.ui.foundation.dsl.launch`), which mounts `DefaultStage { PicoTheme { HomeStage() } }` cleanly inside `SpatialLaunchActivity`.

## 4. Verification Evidence

- Gradle build and unit test gate succeeded cleanly under OpenJDK 21 LTS (`1 / 1` unit test passing).
- Smoke deployment on `PICO Emulator 6.2.1` (`swan_oversea_arm64`, API 36) confirmed Mixed Stage launch and passthrough room initialization with zero runtime exceptions.
