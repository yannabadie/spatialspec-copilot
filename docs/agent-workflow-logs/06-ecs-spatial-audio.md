# Session 06 — ECS `SpatialAudio` Integration & 11 Original 48 kHz WAV Cues

- **Date**: 2026-12-01
- **Commit**: `c03b5da` (ECS `SpatialAudio` integration, 11 original 48 kHz WAV cues & lifecycle controls)
- **Diff**: `20 files changed, +1391 insertions, -13 deletions`
- **Verification**: `./gradlew testDebugUnitTest assembleDebug --no-daemon` (`35 / 35` JUnit4 `PASS`)

---

## 1. Objective

Integrate spatialized audio feedback and a subtle ambient orbital laboratory bed into `SpatialSpec Copilot` using **PICO Spatial SDK `6.2.8` ECS Audio** (`AudioResource`, `AmbientAudioComponent`, `ObjectAudioComponent`), mapping every gesture to an original, royalty-free 48 kHz 16-bit PCM `.wav` pack (`AUDIO-LICENSE-MANIFEST.md`).

## 2. Engineering Design & Asset Mapping

1. **1-to-1 Gesture-to-Audio Mapping (11 Original DSP WAV Files, Zero Orphans)**:
   - Configured `noCompress += listOf("usdz", "usd", "usda", "usdc", "wav", "ogg", "mp3")` in `app/build.gradle.kts`.
   - Mapped `amb_orbital_lab_loop.wav` (`24.0 s` seamless integer-harmonic loop at `-27.0 LUFS`, carved `-5 dB` around `1.35 kHz` for voice-over intelligibility) to `AmbientAudioComponent`.
   - Mapped all 10 gesture SFX (`sfx_part_tap.wav`, `sfx_explode_toggle.wav`, `sfx_section_cut.wav`, `sfx_measure_pin.wav`, `sfx_rev_alert.wav`, `sfx_rev_pass.wav`, `sfx_copilot_prompt.wav`, `sfx_copilot_apply.wav`, `sfx_hand_pinch.wav`, `sfx_surface_snap.wav`) to 10 dedicated 3D `ObjectAudioComponent` emitters (`DistanceAttenuationMode.INVERSE_SQUARED`, `Directivity(0.45f, 1.6f)`) dynamically positioned at the world coordinates of the active 3D sub-assembly, section laser plane, caliper pin, Copilot panel, or horizontal surface anchor.
2. **Resilient Hybrid Backend & Strict Lifecycle (`audio/SpatialAudioController.kt`)**:
   - Separated pure-Kotlin `SpatialAudioController` (100% JVM-testable via `SpatialSoundEngine` + `180 ms` micro-tactile cooldown on `sfx_hand_pinch`) from `AndroidPicoSpatialSoundEngine`.
   - Paired PICO ECS `AudioResource.load(..., LoadType.FROM_ASSETS)` + `entity.prepareAudio(res)` with a stereo-panned Android `SoundPool`/`MediaPlayer` fallback so cues play cleanly even during initial async ECS pre-warm or across virtualized emulator audio HALs.
   - Wired `LifecycleEventObserver` (`ON_PAUSE` / `ON_STOP` immediately pauses the ambient loop and halts active SFX; `ON_RESUME` restores ambient playback only when `!isMuted && isAmbientEnabled`; `onDispose` closes all `AudioPlayerController`, `AudioResource`, `MediaPlayer`, and `SoundPool` handles).
   - Added compact `Amb ON/OFF` and `SFX ON/MUTED` `PicoTheme` chips in `StageHeaderBanner` plus ADB controls (`audio=mute|unmute`, `ambient=on|off`, `sfx_test=<cue>`).

## 3. Verification Evidence

- `35 / 35` JUnit4 tests passing (`SpatialAudioControllerTest` validates binary RIFF `WAVE` `48,000 Hz` `16-bit` stereo PCM headers across all 11 `.wav` files, `AUDIO-LICENSE-MANIFEST.md` completeness, zero orphan `.wav` assets, all 10 3D SFX mappings, cooldown throttling, mute/ambient state transitions, and pause/resume/release lifecycle).
- Live `PICO Emulator 6.2.1` verification (`dumpsys media.audio_flinger` + `logcat SpatialSpecAudio` + QEMU `CoreAudio` ring-buffer telemetry) confirmed native attachment of `1 AmbientAudioComponent + 10 ObjectAudioComponent 3D emitters`, active `48,000 Hz` `AUDIO_OUTPUT_FLAG_SPATIALIZER` mixer tracks (`ReqSpatial=1, Spatial=1`, `-5.7 dB` ambient loop gain, `0` underruns across `16.5M+` frames), and spatialized 3D playback across all 10 gesture cues.
