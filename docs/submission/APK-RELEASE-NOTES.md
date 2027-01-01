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
- Cold install check on PICO Emulator 6.3.1; installed `base.apk` SHA-256 matched this file ([engineering notes](../ENGINEERING-NOTES.md#final-runtime-proof--v10-signed-apk-816cc69a-historical), Final runtime proof).
- Install:

```bash
adb uninstall com.yannabadie.spatialspeccopilot || true
adb install -r SpatialSpec-Copilot-v1.0-release.apk
adb shell am start -W -n com.yannabadie.spatialspeccopilot/.platform.LaunchActivity
```

## Release notes (1.0)

- Drives a 5-part `ORBITAL-DOCK-M4` USDZ assembly on a native TABLE surface with PICO scene access (`Place it on my table` → permission dialog → auto-seat).
- Offline deterministic diagnosis (`OFFLINE · COMPUTED`): ALPHA, BETA, CUSTOM, +5 mm INFEASIBLE branch. Choose Apply plan or Dismiss for a proposal, and Close for a refusal.
- Room-constrained plans: tabletop contour from mesh vertices in a ±2 cm top band (up to 32 hull points); scale/explode checked with a 50 mm inset; amber reduction / red refusal; export includes any displayed plan.
- Part Inspector, Copilot panel, 3D measure pins, cut previews, Rev A/B comparison, Engineering Sign-Off Brief (JSON) export, spatial audio graph, gesture/gaze controls.
- Release hardening: no INTERNET permission, no Gemini client or HTTP transport, backup disabled, debug-only receiver removed.

## Known limits

- Tested on PICO Emulator 6.3.1 only; no physical PICO OS 6 headset was available. Real depth sensing, optics, hand/eye hardware tracking and speaker/HRTF audio are unverified.
- The release has no `run-as`/ADB receiver; JSON inspection requires the debug APK.
- The offline solver covers the two modelled AABB rules R1/R2; it is not a generative model or arbitrary CAD feature recognizer.
- In the emulator `bedroom_day` scene, the room has a small round wooden table 0.318 × 0.318 m beside the armchair; the v1.0 release seats on it (the app matches a mesh top about 0.74 m high to a TABLE anchor). The chair partly blocks the forward view. From the initial camera pose, run `pico-cli camera move --text "move left 4 meters then move backward 0.5 meters then turn right 25 degrees then look down 29 degrees"` (pose `[-4, 0, 0.5]`, rotation `[0.945198608554187, -0.24444489876526346, -0.2095459132183759, -0.05419217755677928]`). Relaunch at this pose and allow scene access if prompted. ALPHA’s requested view exceeds the usable width by 42 cm. Known v1.0 issue in the bedroom: one run lost the table after 23.1 s and showed the table-lost state (`SURFACE · TABLE LOST · RESCAN`). Launch `ALPHA` right after seating; if the table is lost, tap `Rescan` in the inspector to seat again and launch `ALPHA` immediately (the Quick start card with `Place it on my table` is hidden once seated, so that button is not available in the table-lost state). The fix is outside this signed build.

## Release notes (1.1)

The v1.0 file and the notes above do not change.

- File: `SpatialSpec-Copilot-v1.1-release.apk`, signed on 27 December 2026. It was never released: version 1.2, signed two days later, took its place
- Size: 33,951,785 bytes
- SHA-256: `aec39bda295601db726c7bb3996aae56bcc478d1915e21ec71a699d74fc0d0ad`
- Version: `versionName 1.1`, `versionCode 2`. Package, label and SDK levels are those of 1.0
- Signature: APK Signature Scheme v3, one RSA 3072-bit signer, the certificate of 1.0 (SHA-256 `1eec1c632806221c8db273232c2e59330796c491570b47588c593d4b63dcfa13`)
- Permissions (`aapt2 dump permissions`): `com.picovr.permission.SPATIAL_DATA`, `android.permission.INTERNET` and the app's dynamic-receiver permission

**New since 1.0**

- **Optional Gemini proposals.** You describe a change, `gemini-4-neon` proposes a move, and the app recomputes every clearance on the device before you can press `Apply`. Off by default. Three recorded answers replay without a network.
- **Clearer room verdict.** A large 3D verdict above the assembly, an automatic section cut at large scale, and isolation of the parts in conflict on a small table.
- **Easier start.** No forced step back, and a `↓ Look down at your table` guide when the table in front of you is below your view.
- **Finer control.** 1 mm steps and a larger grab zone for the avionics bay; secondary controls move into an `Advanced` drawer.
- **Fix.** The app no longer loses the bedroom table after about 20 seconds.

**What changes when you install it**

- v1.1 asks for one more permission, `android.permission.INTERNET`. Only the Gemini proposals use it, over HTTPS and after your consent. Your sentence is sent only when you press `Ask Gemini`. Everything else works offline, as in 1.0.
- It installs over v1.0 and keeps the access to your room: same application ID, same signing key, `versionCode 2`. This was checked on 26 December 2026 with an earlier test build, signed with the same key, and not with this file. Going back to v1.0 needs an uninstall, which deletes the app's data.

**Checks on the source, run again on 28 December 2026**

- 682 debug tests in 110 suites, 683 release tests in 111 suites and 166 relay tests, with no failure.
- `scripts/check-release-apk.sh` (40 tests of its own) checks the release file: exact permissions, no cleartext traffic, no receiver open to other apps, exactly one relay address, and no key, prompt text, test class or debug command inside. This file passes.

**What was run, and on which build** (on PICO Emulator 6.3.1 unless the table says otherwise; the dates are in December 2026)

| What | Build | Date |
|---|---|---|
| Clean install; the installed `base.apk` has the SHA-256 above. Access to the room refused twice, then given with `adb`, as from the settings: the app finds the table by itself. The three rooms, with an approved plan, a refused one, the export and the network off, without Gemini | **This file** | 27 |
| Two live requests to Gemini: one `VERIFIED`, applied and exported, one `REJECTED` | **This file** | 27 |
| A film of 1.1, [never put online](../FILM.md#the-film-of-version-11-december-2026), except one shot | **This file** | 27, 28 |
| Installing over 1.0, with the access to the room kept | A test build signed with the same key | 26 |
| Six live requests to Gemini | Test builds signed with the same key | 25, 26 |
| The [scripted walkthrough](../evidence/judge-walkthrough/runs/20261227T132734Z/) of the three rooms | A debug build of the same source | 27 |
| `Cancel`, `HOME` while waiting, a network that comes back, and seven live requests | Debug builds | 22, 25 |
| [30 sealed sentences](../LIVE-COPILOT-DEMO.md#blind-test) | The relay and the app's own checks, without the emulator | 22 |

**Known limits of 1.1**

- Tested on PICO Emulator 6.3.1 only, never on a physical headset.
- Gemini can misunderstand a sentence in ways the app cannot see. Read `What Gemini understood` before you press `Apply`.
- Live proposals need the project's relay, which has usage limits and will be switched off after the competition.
- Tests, numbers and the full list of limits: [`docs/LIVE-COPILOT-DEMO.md`](../LIVE-COPILOT-DEMO.md).

## Release notes (1.2)

The files of 1.0 and 1.1, and the notes above, do not change.

**What is new, what changes when you install it, and the known limits**: [release notes of 1.2](../v12/RELEASE-NOTES-1.2.md). This page keeps the file, its checks, and what was run on which build.

- File: `SpatialSpec-Copilot-v1.2-release.apk`, signed on 29 December 2026 from commit `4debb56` (release asset, as for 1.0)
- Size: 34,199,722 bytes
- SHA-256: `fbf02509be61e20eff210f294a19809f33b1fa6572e5e2db0a0d7fba6c7983cd`
- Version: `versionName 1.2`, `versionCode 3`. Package, label and SDK levels are those of 1.0 and 1.1
- Signature: APK Signature Scheme v3, one RSA 3072-bit signer, the certificate of 1.0 and 1.1 (SHA-256 `1eec1c632806221c8db273232c2e59330796c491570b47588c593d4b63dcfa13`)
- Permissions (`aapt2 dump permissions`): those of 1.1

**Checks on the source, run again on 29 December 2026 on commit `4debb56`**

- 775 debug tests in 121 suites, 776 release tests in 122 suites and 166 relay tests, with no failure.
- `scripts/check-release-apk.sh`, described above, passes on this file.

**What was run, and on which build** (on PICO Emulator 6.3.1, on 29 December 2026, with the simulated hand of the emulator)

| What | Build |
|---|---|
| Installing over the published 1.0, then over the signed 1.1. The access to the room was kept both times, and after 1.1 the AI stayed on | Signed test build of commit `bf91c38`, SHA-256 `3d548634…` |
| The steps of the [guide](../JUDGE-TEST-GUIDE.md) in the three rooms: the box pulled, the module slid to the edge, `NOT HERE`, slid back, **Apply**, the report, 110 mm refused, the network off. The engineer's tools on, then off. The access to the room refused three times | The same |
| One live request to Gemini. For a gloved hand, it assumed 80 mm, and the answer worked | The same |
| Three steps again, after two corrections: the first screen, **Start again** then the slide, the details of the consent. Then the three ready sentences, each pressed by the simulated hand and answered from its recording (in the runs above, the first one was pressed by its label) | Signed test build of commit `9c0b785`, SHA-256 `7e84670e…` |
| The [scripted walkthrough](../../scripts/judge-walkthrough.sh) of the three rooms, start to end: 19 captures, all different, then 25 seconds on the small table without losing it. No request to Gemini | Debug build of commit `9c0b785`, SHA-256 `eba94ee5…`. It has no relay address, so its card has no **Ask the AI** |
| The screens of [five corrections](../v12/READING-TEST-1.2.md#the-five-corrections): the answer before **Apply**, the museum and the bedroom from far, the table too small, the network off, the written sentence. The simulated hand pressed that sentence, and 120, typed from the computer, took the place of 100. On the way, the first pull, **Start again**, the slide to the edge, `NOT HERE` and **Apply**. No request to Gemini | **This file** |
| The scripted walkthrough again, after these corrections: [19 captures, all different](../evidence/judge-walkthrough/README.md), and the 25 seconds on the small table. No request to Gemini | Debug build of commit `4debb56`, SHA-256 `76962a44…`, without a relay address |
| The [film](../FILM.md): the box pulled, the slide to the edge and back, `NOT HERE`, **Apply**, 110 mm refused, the three rooms, the engineer's tools and the report. The network was off: recorded answers only. Not filmed on this file: the two outlines of its shot 10, and [the cards of its shot 9](../FILM.md#the-cards-of-shot-9), with three captures of the walkthrough above | **This file** |

- **Not run again on this file**: the two updates, the access to the room refused, and the live request. They were run the same day, on the signed test build of `bf91c38`. From `bf91c38` to `4debb56`, only what the screen shows and says has changed, and the writing field: not the calculations, and nothing of what is sent to Gemini.
- **The pictures of the README** come from the same day. `NOT HERE` and the answer that works were taken on this file. The refusal of 110 mm was taken on the build of `bf91c38`: this screen has the same words, written by the same code, in `4debb56`.
- No headset has run 1.2.
- The screens were also read by [20 simulated readers](../v12/READING-TEST-1.2.md).
