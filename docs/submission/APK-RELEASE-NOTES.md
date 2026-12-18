# SpatialSpec Copilot — signed release APK notes

## Artifact

- File prepared for upload: `SpatialSpec-Copilot-v1.0-release.apk` (release asset; APKs are git-ignored and not committed; the repository only carries the `.sha256` file)
- Source build output: `app/build/outputs/apk/release/app-release.apk`
- Size: 33,417,114 bytes
- SHA-256: `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`
- Package: `com.yannabadie.spatialspeccopilot`
- Label: `SpatialSpec Copilot`
- Version: `versionName 1.0`, `versionCode 1`
- compileSdk / minSdk / targetSdk: 35 / 35 / 35
- Compiled with PICO Spatial SDK 6.3.4 (`spatialBom = 6.3.4`), Kotlin 2.1.20, AGP 8.13.2, OpenJDK 21
- App source: `publication` branch history (public repository rebuilt with a fresh history; the signed APK matches the v1.0 source tree)
- Verified runtime: PICO Emulator 6.3.1 (macOS arm64; guest runtime `6.3.0-rls.20261209`, API 36)

## Signature (apksigner verify --verbose --print-certs)

- Verified using v3 scheme (APK Signature Scheme v3): true; v1/v2/v3.1/v4: false
- Signers: 1
- Key algorithm: RSA 3072 bits
- Certificate SHA-256: `1eec1c632806221c8db273232c2e59330796c491570b47588c593d4b63dcfa13`
- Certificate SHA-1: `421fd4ed28ba4751784783739a564d590dcb061f`
- Public key SHA-256: `40404996523698eb126bd2e6efe2c65ad317f237aaf700139548721e1d7ffa7f`
- Keystore and Keychain password are outside the repository and not bundled.

## Permissions and packaging

- `aapt2 dump permissions`: `com.picovr.permission.SPATIAL_DATA` and the app's dynamic-receiver permission only; **no `android.permission.INTERNET`**.
- Release source set has no Gemini/HTTP client classes, no backup (`allowBackup=false`), no ADB command receiver (`ACTION_SPATIAL_COMMAND` absent from release DEX).
- 5 USDZ PBR parts approved in asset manifests; 11 original 48 kHz WAV sounds under CC0/Apache-2.0 manifests.

## Tests and install

- JVM tests: debug 93 tests, release 81 tests, 0 failures / 0 errors / 0 skipped (`docs/evidence/build-and-verify.log`).
- Cold install check on PICO Emulator 6.3.1; installed `base.apk` SHA-256 matched this file (`README.md`, Final runtime proof).
- Install:

```bash
adb uninstall com.yannabadie.spatialspeccopilot || true
adb install -r SpatialSpec-Copilot-v1.0-release.apk
adb shell am start -W -n com.yannabadie.spatialspeccopilot/.platform.LaunchActivity
```

## Release notes (1.0)

- Drives a 5-part `ORBITAL-DOCK-M4` USDZ assembly on a native TABLE surface with PICO scene access (`Place it on my table` → permission dialog → auto-seat).
- Offline deterministic diagnosis (`OFFLINE · COMPUTED`): ALPHA, BETA, CUSTOM, +5 mm INFEASIBLE branch; explicit confirmation (`Apply plan` / `Dismiss`).
- Room-constrained plans: tabletop contour from mesh vertices in a ±2 cm top band (up to 32 hull points); scale/explode checked with a 50 mm inset; amber reduction / red refusal; room plan included in sign-off export.
- Part Inspector, Copilot panel, 3D measure pins, section cuts, Rev A/B comparison, Engineering Sign-Off Brief (JSON) export, spatial audio graph, gesture/gaze controls.
- Release hardening: no INTERNET permission, no debug Gemini/HTTP code in release, backup disabled, debug-only receiver removed.

## Known limits

- Tested on PICO Emulator 6.3.1 only; no physical PICO OS 6 headset was available. Real depth sensing, optics, hand/eye hardware tracking and speaker/HRTF audio are unverified.
- The release has no `run-as`/ADB receiver; JSON inspection requires the debug APK.
- The offline solver covers the two modelled AABB rules R1/R2; it is not a generative model or arbitrary CAD feature recognizer.
- In the emulator `bedroom_day` scene, the room has a small round wooden table 0.318 × 0.318 m beside the armchair; the v1.0 release seats on it (semantic TABLE anchor and unlabeled mesh fit `method=MESH_GEOMETRY_FIT_UNLABELED`, `tableY=0.743 m`, coincide within about 3 mm horizontally and 11 mm in height). From the default forward camera pose the armchair hides the table and the assembly appears to float above the armchair; to see the table, move the camera with PICO CLI 1.0.0: `pico-cli camera move --text "move left 4 meters then move backward 0.5 meters then turn right 25 degrees then look down 29 degrees"` (pose `[-4, 0, 0.5]`, rotation `[0.945198608554187, -0.24444489876526346, -0.2095459132183759, -0.05419217755677928]`). The +42.0 cm refusal is computed against that 0.318 m TABLE anchor. Known v1.0 issue in the bedroom: the seated state lasts about twenty seconds (23.1 s measured), then the app displays its table-lost state (`SURFACE · TABLE LOST · RESCAN`). Launch `ALPHA` right after seating; if the table is lost, tap `Rescan` in the inspector to seat again and launch `ALPHA` immediately (the Quick start card with `Place it on my table` is hidden once seated, so that button is not available in the table-lost state). This defect is fixed in the next version (v1.1).
