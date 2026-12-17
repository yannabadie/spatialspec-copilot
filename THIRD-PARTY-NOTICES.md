# Third-Party Notices — SpatialSpec Copilot

SpatialSpec Copilot is licensed under Apache-2.0 (see `LICENSE`).

| Component | Use | License / distribution note |
| :--- | :--- | :--- |
| AndroidX libraries (Core, Compose UI tooling on debug only, Activity Compose, AppCompat, Annotation) | Android runtime / UI | Apache License 2.0 |
| Kotlin standard library and kotlinx.coroutines | Kotlin runtime | Apache License 2.0 |
| Jetpack Compose compiler/runtime via PICO Spatial UI foundation/design | Spatial UI | Apache License 2.0 components / PICO SDK terms |
| PICO Spatial SDK 6.3.4 | Stage, Spatial UI, Sense, Tracking, Audio APIs | Proprietary PICO SDK; not redistributed as source in this repository; subject to PICO's terms |
| PICO Emulator 6.3.1 | Development / verification environment | Proprietary PICO tooling; not bundled in the repository or APK |
| JUnit 4 | JVM unit tests only | Eclipse Public License 1.0 |
| Kokoro-82M | Narration synthesis for the archived demo film only (not bundled in the APK) | Apache License 2.0 |

Original assets:
- **Audio** — 11 procedural 48 kHz 16-bit stereo WAV files: CC0 1.0 / Apache-2.0; see `app/src/main/assets/audio/AUDIO-LICENSE-MANIFEST.md`.
- **3D models** — 5 original USDZ parts: CC0 1.0 / Apache-2.0; see `app/src/main/assets/models/MODELS-LICENSE-MANIFEST.md`.
- **Code, docs and deterministic diagnosis fixtures** — Apache-2.0; see `LICENSE`.

No AndroidX/Kotlin binaries are vendored as source; they are resolved by Gradle from their official repositories and remain under their respective licenses.
