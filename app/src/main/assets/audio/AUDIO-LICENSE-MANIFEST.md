# SpatialSpec Copilot (`ORBITAL-DOCK-M4`) — Audio License & QC Manifest

- **Project**: SpatialSpec Copilot — Build with AI: PICO Space Program (Best Native Spatial SDK Track)
- **Deliverable**: Original Royalty-Free Spatial UI SFX & Ambient Bed Pack
- **Created**: 2026-12-01
- **Format**: Uncompressed WAV (`PCM 16-bit signed little-endian`, `48,000 Hz`, Stereo — mono-compatible SFX with stereo correlation `>= +0.98`, spacious gapless ambient loop with stereo correlation `+0.93`)
- **Production Cost**: `0.00 EUR` cash / `0.00 EUR` GCP credits (100% local deterministic mathematical DSP synthesis)

## Provenance & Legal Compliance (PICO Official Rules — Sections 4 & 7)

All 11 audio files in this directory are **100% original procedural DSP waveforms** synthesized mathematically from scratch in Python (`numpy` / `scipy` — additive/modal glass resonators, frequency-modulated sweeps, pitch-enveloped sine transients, periodic rFFT spectral noise, and early-reflection spatialization) exclusively for **SpatialSpec Copilot**.

- **Zero third-party audio samples**, zero stock loops, zero commercial sound libraries, zero copyrighted music, and zero AI-cloned voices.
- **Zero copyrighted or trademarked assets**; fully compliant with PICO Space Program Official Rules **Section 4 (Submission Requirements / Originality)** and **Section 7 (Intellectual Property / Third-Party Rights)**.
- **License**: Released by the author into the public domain (**CC0 1.0 Universal**) and dual-licensed under **Apache-2.0** to match the repository's root `LICENSE`, free for unrestricted use, integration, redistribution, and contest demonstration.

## Gesture-to-Audio Mapping & Measured QC Metrics

All metrics below were measured directly on the final quantized 16-bit 48 kHz `.wav` files (ITU-R BS.1770-4 K-weighted active loudness, `ffmpeg 7.1 ebur128=peak=true` Integrated LUFS & True Peak dBTP, DC offset, stereo correlation, waveform/spectrogram inspection, and direct listening audit).

| File | Spatial Gesture / App Event (`ORBITAL-DOCK-M4`) | Duration | Active K-LUFS | `ebur128` I / True Peak | RMS / Sample Peak | Stereo Corr. | Size |
| :--- | :--- | ---: | ---: | ---: | ---: | ---: | ---: |
| `sfx_part_tap.wav` | 3D part selection / spatial tap on sub-assembly | 0.240 s | -17.3 LUFS | N/A (<0.4 s) / -3.5 dBTP | -20.3 / -3.5 dBFS | +0.999 | 46.1 KB |
| `sfx_explode_toggle.wav` | Exploded view expansion / dock regrouping toggle | 0.660 s | -16.5 LUFS | -15.7 LUFS / -7.1 dBTP | -19.0 / -7.1 dBFS | +0.996 | 126.8 KB |
| `sfx_section_cut.wav` | Cross-section laser plane activation / sweep | 0.440 s | -17.0 LUFS | -16.6 LUFS / -8.6 dBTP | -20.1 / -8.6 dBFS | +0.999 | 84.5 KB |
| `sfx_measure_pin.wav` | 3D caliper measurement pin placement / inspection | 0.340 s | -17.0 LUFS | N/A (<0.4 s) / -6.2 dBTP | -20.6 / -6.2 dBFS | +0.999 | 65.3 KB |
| `sfx_rev_alert.wav` | Baseline **Rev A** view with amber clearance advisories | 0.620 s | -15.5 LUFS | -14.9 LUFS / -5.4 dBTP | -17.8 / -5.4 dBFS | +1.000 | 119.1 KB |
| `sfx_rev_pass.wav` | Mitigated **Rev B** switch — all 5/5 emerald `PASS` | 1.060 s | -15.5 LUFS | -14.9 LUFS / -3.0 dBTP | -18.2 / -3.0 dBFS | +0.981 | 203.6 KB |
| `sfx_copilot_prompt.wav` | SpatialSpec Copilot prompt dispatch (`Ask` / quick chip) | 0.400 s | -17.0 LUFS | -17.0 LUFS / -7.5 dBTP | -19.5 / -7.5 dBFS | +1.000 | 76.8 KB |
| `sfx_copilot_apply.wav` | SpatialSpec Copilot spatial action applied to 3D scene | 0.620 s | -16.0 LUFS | -16.0 LUFS / -5.4 dBTP | -18.7 / -5.4 dBFS | +0.994 | 119.1 KB |
| `sfx_hand_pinch.wav` | Gaze hover / hand pinch micro-tactile confirmation | 0.140 s | -19.5 LUFS | N/A (<0.4 s) / -5.6 dBTP | -22.4 / -5.7 dBFS | +1.000 | 26.9 KB |
| `sfx_surface_snap.wav` | Magnetic surface placement / anchoring on detected plane | 0.400 s | -16.0 LUFS | -16.0 LUFS / -3.3 dBTP | -17.7 / -3.3 dBFS | +1.000 | 76.8 KB |
| `amb_orbital_lab_loop.wav` | Seamless orbital engineering lab ambient bed (loop) | 24.000 s | -27.0 LUFS | -27.0 LUFS / -15.6 dBTP | -28.2 / -15.6 dBFS | +0.932 | 4.61 MB |

> **Note on `ebur128` I (<0.4 s)**: Per ITU-R BS.1770-4 / EBU R128, standard integrated gating requires a minimum `400 ms` measurement block, so `ffmpeg ebur128` outputs its `-70.0 LUFS` gate floor on ultra-short transients (`0.14–0.34 s`). The **Active K-LUFS** column reports the exact ungated ITU-R BS.1770-4 K-weighted loudness across the file duration (matching `ffmpeg ebur128` within `0.0–0.8 LU` on all files `>= 0.40 s`).

## Quality & Integration Notes (Android / PICO OS 6)

- **Harmonic Cohesion**: Unified **D Major / Lydian** aerospace glass & titanium timbre palette so rapid gestures and `amb_orbital_lab_loop.wav` always harmonize without dissonance.
- **Voice-Over Safety**: `amb_orbital_lab_loop.wav` is mastered at `-27.0 LUFS` (`-15.6 dBTP`), low-passed at `2.5 kHz`, and carved `-5 dB` around `1.35 kHz` (vocal presence band) so demo narration and UI SFX remain effortlessly intelligible.
- **Zero Clicks / Zero Saturation / Seamless Loop**:
  - Max DC offset across all 11 files: `<= 0.000016` (virtually `0.0`).
  - All 10 SFX have click-free raised-cosine fade-in/fade-out reaching exact zero (`<= 1 LSB` after TPDF dither) and True Peak headroom `<= -3.0 dBTP`.
  - `amb_orbital_lab_loop.wav` is synthesized with exact integer-cycle harmonics (`k / 24.0 Hz`) and periodic rFFT noise (loop seam amplitude delta `0.0022`, slope delta `0.00046`, verified across a concatenated 6 s wrap-around audition clip). Because it is uncompressed PCM `.wav`, Android `MediaPlayer` (`setLooping(true)`) loops it with zero encoder-padding gap.
- **Recommended Android Mix Gains**:
  - `SoundPool` (`maxStreams = 6`, `USAGE_ASSISTANCE_SONIFICATION` / `CONTENT_TYPE_SONIFICATION`): play SFX at `0.85–1.0f` (`sfx_hand_pinch.wav` is already mastered ~3 dB quieter for zero ear fatigue).
  - `MediaPlayer` (`setLooping(true)`, `USAGE_GAME` or `USAGE_MEDIA`): play `amb_orbital_lab_loop.wav` at `0.45–0.65f` during normal inspection, ducking to `0.25f` if recording live narration.
