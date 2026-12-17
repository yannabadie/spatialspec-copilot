# Session 04 — 5 PBR USDZ Models, `< 10 s` Onboarding & `GeminiSpatialCopilotClient`

- **Date**: 2026-12-01
- **Commit**: `330678d` (5 PBR USDZ models, `< 10 s` spatial onboarding & Gemini/offline copilot)
- **Diff**: `19 files changed, +2087 insertions, -61 deletions`
- **Verification**: `./gradlew testDebugUnitTest assembleDebug --no-daemon` (`26 / 26` JUnit4 `PASS`)

---

## 1. Objective

1. Replace placeholder primitives with **5 original Blender-authored PBR `.usdz` sub-assemblies** (`20,446` triangles total) while keeping automatic per-part procedural fallback.
2. Add a **`< 10 s` Spatial Quick-Start Onboarding Banner** (`PicoTheme`) that dismisses automatically on first interaction.
3. Implement free-form natural-language prompting (`BasicTextField`) backed by **`GeminiSpatialCopilotClient`** with guaranteed zero-latency fallback to `OfflineDeterministicCopilotClient`.

## 2. Multi-Agent Handoff & Technical Breakthroughs

1. **Blender USDZ -> PICO Spatial SDK `6.2.8` Pipeline (`model/UsdzAssetCatalog.kt`, `content/HomeStage.kt`)**:
   - Integrated all 5 manifold `.usdz` files under `app/src/main/assets/models/` (`m4_str_010_collar.usdz`, `m4_fld_104_core.usdz`, `m4_avn_210_avionics.usdz`, `m4_thm_305_radiator.usdz`, `m4_opt_402_lidar.usdz`).
   - Added `noCompress += listOf("usdz", "usd", "usda", "usdc")` in `app/build.gradle.kts` so `Entity.loadSuspend("asset://models/...")` (with `Entity.loadSuspend(stream, ModelFormat.USD)` secondary loader) maps uncompressed ZIP-packaged USD assets directly.
   - Registered loaded USDZ child entities recursively (`registerEntityTree`) and added a 5-argument `CollisionComponent` bounding-box fallback whenever `createCollisionShapes(true)` returns `0`, ensuring 100% reliable spatial tap/ray hit-testing across imported USD hierarchies.
2. **Pure-Kotlin JSON & Offline-Safe Frontier Client (`copilot/GeminiSpatialCopilotClient.kt`)**:
   - Standard Android unit tests throw `RuntimeException: Method ... in org.json.JSONObject not mocked` unless Robolectric is added. Implementing a compact, RFC 8259-compliant recursive-descent parser (`PureKotlinJson`) kept unit tests lightning-fast (`< 60 ms`) on standard JVM.
   - `BuildConfig.GEMINI_API_KEY` defaults to `""` (`0` network calls when unset); mocked transport tests verified `HTTP 200` (including Markdown code-fenced JSON), `HTTP 429`, `HTTP 500`, `SocketTimeoutException`, out-of-range floats, and unknown `PartId` rejection.
3. **`PicoTheme` Free-Text Input Without Material3**:
   - Built the natural-language prompt bar in `CopilotPanel` using `androidx.compose.foundation.text.BasicTextField` + clickable `PicoTheme` `ToggleableChip` query starters (`Slice Y 60%`, `Explode 80%`, `Verify Rev B`), maintaining `0` Material/Material3 dependencies.

## 3. Verification Evidence

- `26 / 26` JUnit4 tests passing (`GeminiSpatialCopilotClientTest` `7`, `UsdzAssetCatalogTest` `3`, `SpatialSpecStateTest` `10`, `SpatialCopilotDslTest` `5`, `ExampleUnitTest` `1`).
- `logcat` in `PICO Emulator 6.2.1` confirmed `ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5` with `0` `FATAL EXCEPTION` across startup onboarding, free-prompt execution, section cut, and `Rev B` inspection.
