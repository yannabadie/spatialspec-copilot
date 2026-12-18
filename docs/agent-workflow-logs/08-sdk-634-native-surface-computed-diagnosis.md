# Session 08 — SDK 6.3.4 migration, native surface probes, computed offline diagnosis, debug Gemini isolation

**Date**: 2026-12-17
**Context**: implementation workstream (private development history; public repository rebuilt with a fresh history)
**Scope**: SDK 6.3.4 migration workstreams — no PR/push/publication, no GCP spend/card, no secrets. Historical local evidence is unversioned; final versioned evidence lives in `docs/evidence/`.

---

## 1. Delivered commits (local)

| Phase | Commit | Summary |
| :--- | :--- | :--- |
| **P1** | `233d058` | Migrate SpatialSpec Copilot to **PICO Spatial SDK 6.3.4** (`gradle/libs.versions.toml` BOM 6.2.8 → 6.3.4); update runtime version labels/messages in `SpatialAudioController.kt` and `SceneSurfacePlacement.kt`. No experimental manifest metadata required (debug/release OK, no crash). |
| **P2** | `8b93fcb` | Real native surface probing (`PlaneTrackingManager` / `MeshTrackingManager`) with `SPATIAL_DATA` permission, bounded windows (`planes`/`mesh`/`both`), root-entity conversion, `PROBE`/`ANCHOR`/`DECISION` evidence, conservative pure-Kotlin mesh table fit (`SurfaceAnchorAnalyzer`), semantic ranking, honest `REFERENCE_FALLBACK` UI (`SURFACE · REFERENCE ONLY (NOT DETECTED)`), display clamp provenance, adaptive tabletop rig, removal of fake `surface=native` shortcut. |
| **P3** | `6dc5565` | Pure Kotlin rule-based diagnosis engine: `GeometryCaseModels`, `GeometryDiagnosisEngine`, `OfflineGeometryCases` (ALPHA/BETA/custom overrides/infeasible target), `OfflineGeometryCopilotClient` (`offline-rule-diagnosis-v1`), two-step `ProposeCopilotPlan` → `ConfirmCopilotProposal` / `DismissCopilotProposal`, active case offsets fed to 3D rig, `OFFLINE · COMPUTED` vs `OFFLINE · PRESET` vs `LIVE · GEMINI (DEBUG RELAY)` badges, confirmation/infeasible card, ADB commands. |
| **P4** | `6815aa3` | Move Gemini client/config/transport to `app/src/debug/java`; extract `PureKotlinJson` to shared main; per-source-set `CopilotPlannerFactory` (debug consent + loopback token; release offline-only); remove `INTERNET` from main manifest and add to debug manifest; debug-only consent card (off by default); fallback label `OFFLINE · COMPUTED (fallback: Gemini unavailable)`; move Gemini tests to `testDebug`; release factory test. |
| **P5** | docs commit | README English jury rewrite, judge guide, scene/emulator matrix, live Gemini doc, demo film/recapture plan, this log. |

## 2. Test & build evidence

| Stage | Debug JVM tests | Release JVM tests | APK hashes |
| :--- | :---: | :---: | :--- |
| P1 | **41/41 PASS** | build OK | debug 41,637,108 B `6f221387448b8587227b474e7adab2f2e4dba27436cde109c636058b783b04a0`; release 34,617,957 B `a802d4d4b508d046ad771c23f74be4bb88da56edc548b5a1cd1147d775020fa8` |
| P2 | **46/46 PASS** (5 new analyzer/selection/fallback/clamp tests) | — | debug final 42,228,855 B `8f92969d12297ec8e4467265505af79f471b092ed42cce1ab02bdd710f65cd79` |
| P3 | **56/56 PASS** (10 new diagnosis/confirmation/infeasible tests) | — | debug 42,276,011 B `e73cdcab02f8ccdafa96840816e68069aa0bc2aab934ab79d91bbf702412bc47` |
| P4 | **60/60 PASS** (47 common + 13 debug-specific) | **48/48 PASS** (47 common + 1 release) | debug 42,287,667 B `86bcbb2660f009a19155aaf813a2f8ab50f1cc917f065937dab8889b389b115e`; release unsigned 34,798,145 B `e1c087d563549657651ac1327a2c4cbe4637c36ed3e595e2610a678aa35777ab` |

Release APK verification (`aapt2 dump permissions`): only `com.picovr.permission.SPATIAL_DATA` and `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` — **no `android.permission.INTERNET`**. DEX scan: `GeminiSpatialCopilotClient`, `UrlConnectionCopilotTransport`, `CopilotHttpTransport`, `GEMINI_API_KEY` **absent in release**, present in debug.

## 3. Emulator 6.3.1 evidence

Runtime environment: `vendor.qemu.version=6.3.1`, `ro.build.display.id=6.3.2`, `sys.spatial.runtime.versionname=6.3.0-rls.20261209`, API 36, `swan_oversea_arm64`. No physical headset connected.

### P1 — SDK 6.3.4 cold install & regression
- `adb uninstall` / install debug APK / cold `am start -W` `Status: ok`; `USDZ PBR 5/5`; SDK 6.3.4 ECS audio graph attached; no crash/FATAL.
- 5/5 preset scenarios executed offline: FULL_CLEARANCE_AUDIT 7 ms / 7 actions, ISOLATE_CRITICAL_GAPS 9 ms / 7, AVIONICS_THERMAL_SECTION 8 ms / 7, SIMULATE_REV_B_MITIGATION 7 ms / 7, NOMINAL_STAGE_RESET 12 ms / 1.
- 8-step choreography RC=0; sign-off JSON exported (REV B, 5/5 PASS, OFFLINE, 23 DSL ops).

### P2 — native surface probes on emulator 6.3.1
- **Permission denied (cold, no grant)**: `PROBE config=both perm=DENIED planes=0 meshes=0 fallbackReason=PERMISSION_DENIED`; fallback `REFERENCE-CAD-TABLETOP-01`, badge `SURFACE · REFERENCE ONLY (NOT DETECTED)`.
- **Permission granted (automated test method `pm grant ... SPATIAL_DATA`; UI launcher also implemented)**:
  - `livingroom_day` `planes`-only: `planes=97`; selected `PlaneAnchor` semantic `TABLE`, `HORIZONTAL_UPWARD`, raw=stage `(0.120, 0.542, −0.414) m`, bbox `0.790×0.476 m`, `ySpread=0.000`, method `PLANE_TRANSFORM_Y`.
  - `livingroom_day` `mesh`-only: `meshes=69`; selected semantic `TABLE` `MeshAnchor`, `bboxTopY=0.448`, `geometryFitTopY=0.542`, `deltaBbox=0.094 m`, size `0.783×0.464 m`, method `MESH_GEOMETRY_FIT`.
  - `museum_day` `mesh`-only (after scene settle): `meshes=55`; selected semantic `TABLE` mesh stage `(−8.340, 1.565, −11.835) m`, size `0.498×0.498 m`, method `MESH_VERTEX_TOP`; display clamp `placementOffset=(+7.44,+9.44) m`, `displayClampApplied=true`, raw evidence preserved. `planes`-only observed `planes=0` in museum.
  - `BOTH` bounded probe observed only whichever manager delivered anchors in that window (`livingroom planes=97, meshes=0`; `museum planes=0, meshes=55`); separate configs retrieve both. Cold/right-after-scene-switch probes can return `0` (`NO_ANCHORS_FROM_RUNTIME`) and fall back honestly.
- Surface probe timings ~3.0–3.4 s per single manager; `both` ~6.0–6.8 s. Logs/screenshots were kept in the local unversioned evidence archive; final versioned proof is in `docs/evidence/`.

### P3 — computed offline diagnosis runtime proof (complete)
- Preserved P3 APK `e73cdcab…` installed on Emulator 6.3.1; **network cut**: `airplane_mode_on=1`, Wi-Fi/data off, `ping 8.8.8.8` → `Network is unreachable`, no relay token file.
- **ALPHA**: propose `OFFLINE_COMPUTED` CANDIDATE 3 ms / 6 actions, inputHash `435123bf…`; screenshot `p3-alpha-propose.png`; confirm `APPLIED activeCase=ALPHA`; signoff `OFFLINE_COMPUTED`, explode 53%, selected `M4-AVN-210`, section X depth 36% / plane −0.066 m, envelopes/pins true, yaw −24°, findings `R1 36.00/56.00 -20.00 WARNING; R2 7.50/17.50 -10.00 WARNING`.
- **BETA**: propose 2 ms / 6 actions, inputHash `02cbbf42…`; confirm `APPLIED activeCase=BETA`; signoff explode 56%, selected `M4-OPT-402`, section Y depth 67% / plane +0.08 m, yaw −32°, findings `R1 65.00/56.00 +9.00 PASS; R2 -5.50/17.50 -23.00 WARNING`.
- **INFEASIBLE**: propose `status=INFEASIBLE`, bestAchievable `-8.0`, shortfall `13.0`, limitingRule `R1`, actions `0`; `DIAGNOSIS_CONFIRM` → `decision=INFEASIBLE`, `activeCase=BETA` and pending proposal unchanged (no mutation); `DIAGNOSIS_DISMISS` → `decision=INFEASIBLE pending=false`; screenshots `p3-infeasible-propose.png` / `p3-infeasible-confirm.png`.
- **CUSTOM** (`avn_dx_mm=-120`, `opt_y_mm=180`): propose 1 ms / 6 actions, inputHash `668bd526…`, findings `R1 -46.00 WARNING; R2 +15.00 PASS`; dismissed.
- **5 historical presets** rerun offline: `OFFLINE_DETERMINISTIC` 43 / 14 / 10 / 12 / 15 ms with 7 / 7 / 7 / 7 / 1 actions.

### P4 — debug consent-off runtime / release (complete)
- Release build/unit/permission/DEX proof complete (above).
- On Emulator 6.3.1 with network cut and no token: installed debug APK `86bcbb26…`; `shared_prefs/copilot_debug_consent.xml` absent (consent OFF by default), `no_backup` empty. Screenshot `p4-debug-consent-off-computed.png` shows the debug card `DEBUG · GEMINI LIVE (HOST RELAY) / Consent OFF / Relay token: missing — offline only` alongside the computed card and `OFFLINE · COMPUTED` badge.
- `CASE_DIAGNOSE ALPHA` on this consent-off build → `Copilot computed proposal provider=offline-rule-diagnosis-v1 mode=OFFLINE_COMPUTED 2ms actions=6`; confirm `APPLIED activeCase=ALPHA`; signoff `copilot.mode=OFFLINE_COMPUTED`, explode 53, selected `M4-AVN-210`; no `LIVE_GEMINI` log.
- Emulator windows closed via `set_disposition(close)`, emulator stopped with `adb emu kill`, display ended; `adb devices` empty.

## 4. Known limits & boundaries

- **No physical headset**: real depth-sensor room/table scan and hardware optical eye/hand tracking are not verified; only emulator scene-simulated anchors + explicit reference fallback are shown.
- **Emulator scene anchors are simulated data** tied to the VST background; the background image is never used as surface evidence. Scene switches/cold manager state can return 0 within a bounded window.
- **Mesh vertex vs bbox discrepancy**: measured vertex bounds on emulator were 2× SDK `boundingBoxSize`; logged and handled conservatively for semantic TABLE; not validated on device hardware.
- **Live Gemini**: not re-run on the final build (no ADC/Vertex credentials/explicit consent in this session); historical live proof preserved separately (`LIVE-COPILOT-DEMO.md`, Emulator 6.2.1 archive; historical scenario JSON retained outside the public repo).
- **Film**: current film v3.1 is documented in [`docs/FILM.md`](../../docs/FILM.md); the earlier 1:41 archive and its recapture plan are retired from the public repository.
- **Release APK unsigned**; signing/publication/YouTube/Devpost require maintainer approval.
- **Shared-host scheduling**: benchmark and other heavy jobs ran on the shared host during part of this pass; heavy runs were scheduled after checks, and the emulator runtime proof was deferred.

## 5. Runtime proof artifacts (local, unversioned)

Local unversioned evidence folder: `p3-alpha-propose.png`, `p3-alpha-confirmed.png`, `p3-beta-propose.png`, `p3-beta-confirmed.png`, `p3-infeasible-propose.png`, `p3-infeasible-confirm.png`, `p3-custom-propose.png`, `p3-alpha-signoff.json`, `p3-beta-signoff.json`, `p3-network-cut.txt`, `p4-debug-consent-off-computed.png`, `p4-offline-signoff.json`, `p4-network-cut.txt`, `p4-app-debug.apk`, `p4-app-release-unsigned.apk`, `p4-release-permissions.txt`, `p4-debug-permissions.txt`.

Local unversioned log folder: `p3-alpha-propose.log`, `p3-alpha-confirm.log`, `p3-beta-propose.log`, `p3-beta-confirm.log`, `p3-infeasible-propose.log`, `p3-infeasible-confirm.log`, `p3-infeasible-dismiss.log`, `p3-custom-propose.log`, `p3-presets-regression.log`, `p4-offline-alpha-propose.log`, `p4-offline-alpha-confirm.log`, plus P1/P2 logs and APK hash files.

No emulator or display remains open.

---

## 6. Review corrections — pose/probes, calculations, levers

> Historical P2/P3 numbers in sections 3–4 above (56/17.5 mm thresholds, 0.79×0.48 m table, display clamp) are superseded by the review corrections below. The old logs remain as historical evidence.

### Commits
- `3c00946` — `fix(diagnosis): align USDZ clearance boxes, reject unknown prompts, debug-only ADB receiver`: authored-model boxes (CORE 0.140×0.226×0.140, AVN 0.141×0.120×0.113, OPT 0.130×0.170×0.130), unique thresholds 30/25 mm, Rev A gaps 19.5/5.0 (margins −10.5/−20.0), Rev B +31.5/+30.0, ALPHA/BETA inputs −0.140/−0.175 and .155/.142, infeasible +5 best −18.5 / shortfall 23.5 / limiting R1; 1 mm AVN/OPT/R1/R2 step tokens; unknown/negative prompts rejected (`unrecognized`, no action); release source set has no command receiver and no `ACTION_SPATIAL_COMMAND`.
- `6cfd78a` — `fix(surface): reject non-TABLE/too-far tables, remove display clamp, follow pose with panels and candidates`: only semantic `TABLE` within 2.5 m accepted (no min distance/height; coffee table 0.43 m/0.54 m works); `TABLE_TOO_FAR`/`FLOOR_ONLY`/`OTHER_LABELS`/`NO_DATA`/`PERMISSION_REQUIRED`/`UNSUPPORTED`/`ERROR` states; `NATIVE_DISPLAY_*` clamp removed; vertex-derived extents; mesh-first calm probe; candidate rings; panels follow anchor; `SelectSurfaceCandidate`.
- `b8b5626` — `fix(surface): wait for Stage root, calm on any TABLE, thin candidate rings, follow panels in Z`: 1 s Stage-root wait (final rootId=1048576), any TABLE starts calm window (bedroom `NO_VALID_TABLE` reason distinct), cancellation rethrown not logged as probe error, thin marker ring `createTorus(0.20,0.184)`, panel/header/command bar Z follow and −4 mm deck alignment.
- `591855a` — `feat(avionics): manual 3D AVN drag with live USDZ clearance margins` (lever 2): `ManuallyMoveAvionics` bounds ±90 mm X / −70..+100 mm Y, `LiveClearanceEvaluator` recomputes AVN↔CORE and OPT↔AVN from USDZ boxes/variant/case/manual offset; inspector live rows + manual offset row.
- `f82200c` — `feat(table-fit): compute scale/explode fit on detected TABLE and refuse overflow` (lever 1): `TableFitPlanner` footprint vs detected TABLE minus 50 mm padding, max fitting scale/explode, reducer refusal `Table Fit Overrun — Refused` keeping geometry unchanged, inspector FITS/OVERFLOW readout; reference fallback not governed.

### Runtime evidence (Emulator 6.3.1, SDK 6.3.4 debug build, exclusive emulator lock held)
- **Verification at that stage**: `./gradlew testDebugUnitTest testReleaseUnitTest assembleRelease` → BUILD SUCCESSFUL; **70/70 debug**, **58/58 release** unit tests (0 failures/errors/skips; debug-only command automation tests are not in release). Debug APK `42138ee0…` (42,325,415 B), release unsigned APK `b1b4867b…` (34,880,065 B). `aapt2 dump permissions`: only `com.picovr.permission.SPATIAL_DATA` + dynamic-receiver app permission, no INTERNET; manifest has no receiver; DEX scan: no `ACTION_SPATIAL_COMMAND`, no receiver, only the harmless no-op stub symbol `SpatialCommandAutomation`.
- **livingroom_day** (historical probe before point 1 conversion; final values in section 10): `PROBE observedMs=2972–6225 calmMs=1500 maxWaitMs=15000 planes=97 meshes=69 tables=8 floors=3 other=155 tableCandidates=1 nearestTable=0.431 m discovery=TABLE_READY rootId=1048576`; `DECISION source=MESH_ANCHOR tableTopY=0.542 center=(0.121,−0.416) raw (content z −0.672) size=(1.564,0.927) method=MESH_GEOMETRY_FIT`; after snap `DEVICE_SPATIAL_SURFACE pivotY=0.73235166 assemblyScale=1.0 discovery=TABLE_READY candidates=1`. Camera moved back with emulator `S`; `evidence/relance-pose-livingroom.png` shows the seated assembly on the round coffee table (fruit bowl), cyan deck and green ring. Honest limit: the rectangular deck/border and thick ring overflowed the round table and raw-frame text was small — addressed in the next revision.
- **bedroom_day default**: `PROBE planes=57 meshes=48 tables=3 floors=2 other=100 tableCandidates=0 nearestTable=3.395 m discovery=OTHER_LABELS fallbackReason=NO_VALID_TABLE: 3 TABLE anchor(s) found but none horizontal-upward with usable size (nearest 3.39 m)`; 10/10 sequential probes completed, no `PROBE_ERROR`; the 3 TABLE anchors are `HORIZONTAL_DOWNWARD` at 3.395/5.419/5.909 m → honest reference fallback; no native bedroom seat.
- **Judge path without `pm grant`** on 3 fresh installs: bottom-bar `Grant Scene Data` tap via Test Server `inject_guest_tap` opened `PicoStageGrantPermissionsActivity`; tapping Allow granted `SPATIAL_DATA` (`granted=true flags=[USER_SET]`); auto-probe ran and auto-seated on reference fallback in bedroom (`mode=REFERENCE_FALLBACK pivotY=1.33`). No ADB permission grant used.
- **Table fit / manual avionics**: covered by JVM tests (`TableFitPlannerTest`, `LiveClearanceEvaluatorTest`) and inspector rows; not exercised with a fresh 3D drag capture in that emulator slice.
- **museum_day**: not re-probed in that slice; previous ~14.5 m location is now refused `TABLE_TOO_FAR` by rule (unit-tested with 14.47 m fixture), no clamp.

### New local evidence
Local unversioned files: `relance-pose-livingroom.png`, `relance-livingroom-moved.png`, `relance-livingroom-defaultcam.png`, `relance-fresh1-no-permission.png`, `relance-fresh1-tap2.png`, `relance-debug-sha256.txt`; logs `relance-livingroom-probe2.log`, `relance-bedroom-probe2.log`, `relance-bedroom-10scans-v3.log`, `relance-fresh-install1-after-allow.log`, `relance-fresh-install2.log`, `relance-fresh-install3.log`.

---

## 7. "What the judge sees" review

### Local commits (private development history, no push/PR)
- `f99e324` — `feat(pose): visible TABLE contour, compact panels, bedroom guidance and contour-aware table fit`: thin convex-hull XZ contour from vertices (0.5 mm dedup, max 32 points, 36 segments, shared mesh), removed ring/rails/frame, near-invisible deck + invisible colliders, larger panels and compact inspector (~5 lines, `Details`/`Hide Details`), floating/seated panels; bedroom guidance (`Table 3.4 m away · left (78°) · move 1.0 m closer`, azimuth `atan2(dx,-dz)`, step, no-table sentence, `farTable` from `MESH_TABLE_SURFACE` mesh-top), approach auto-seat when viewer ≤2.40 m (`UpdateViewerPose`), 50 mm-inset contour footprint corner refusal, `TABLE FIT REFUSED · ...` banner in compact inspector + gaze bar, `LEVER`/`VIEWER_POSE` logs and debug-only commands (`VIEWER_POSE`, `SET_VARIANT`, `SET_EXPLODE`, `SET_SCALE`, `MOVE_AVN`).
- `1857d00` — `build(jury): sign release APK with out-of-repo keystore via Keychain`: `signingConfigs.jury` enabled only by env vars (`SPATIALSPEC_KEYSTORE`, `SPATIALSPEC_KEYSTORE_PASS`, alias `spatialspec-jury`), out-of-repo keystore supplied through environment variables, password from macOS Keychain when a Keychain service is supplied through environment variables, `scripts/build-jury-apk.sh`, apksigner verify + SHA-256; no secret in repo/log.

### APKs at that stage
- **Signed jury release**: `app/build/outputs/apk/release/app-release.apk` — 34,941,505 B, SHA-256 `ce420c0e28804ee3c1c18056a637f3ae8f4e2e040b9e59fdd18738ef4b7b0c5d`. `apksigner verify`: v3 true (v1/v2/v3.1/v4 false), one RSA-3072 signer, cert SHA-256 `1eec1c632806221c8db273232c2e59330796c491570b47588c593d4b63dcfa13`. `aapt2 dump permissions`: `SPATIAL_DATA` + dynamic receiver permission only; DEX scan: no INTERNET, no `ACTION_SPATIAL_COMMAND`, no Gemini/HTTP class. *(Superseded later by `03573362…`, `342dff88…`, `5017f3a3…`, and finally `f9788f808cbfb05a6f7390b1d697f9ee19e35ffc73ea93006abb5e87b691656f`.)*
- **Debug automation**: 42,358,543 B, SHA-256 `87bb520c050078b475cc8d7f9e31c6c22f3cf75f53fd37755a193757ef0b4b01`. Lever captures used intermediate debug build `5a8bef7d…`.

### Cold-start ANR correction (found on the signed release)
- First signed release (`89a0d83…`): cold ANR `Waited 5000ms for FocusEvent(hasFocus=true)`; trace `/data/anr/anr_2026-12-17-17-31-35-580`: main thread blocked in `buildContourLineRig(HomeStage.kt:1009)` → `MeshResource.createBox` (256 native calls for 64 + 4×48 segments).
- Fix: one shared `ContourSegmentMesh` across all `ModelEntity` instances, tabletop pool 64→36 segments, candidates 48→36, convex hull max 48→32 points. Cold reinstall of final release `ce420c0e…`: no ANR, `ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5` ~1 s after launch, probe + UI OK.

### Runtime evidence (Emulator 6.3.1, SDK 6.3.4, exclusive emulator lock in slices ≤15 min)
- **Exact signed jury release `ce420c0e…`, cold install without `pm grant`**: `Grant Scene Data` → PICO dialog → `Allow` (`SPATIAL_DATA granted=true flags=[USER_SET]`, no ADB grant) → auto probe `observedMs=3724` `planes=97 meshes=69 tables=8 floors=3 other=155 tableCandidates=1 nearestTable=0.431 m discovery=TABLE_READY` → auto-seat `mode=DEVICE_SPATIAL_SURFACE pivotY=0.73235166 contourPoints=32`. Historical full UI journey on that release: ALPHA propose/`Apply plan`, BETA propose/`Apply plan`, `+5 mm TEST` → INFEASIBLE propose + `Close` (no mutation), `Export Sign-Off`. **Honest correction (adversarial review): the retained `jury-release-final-journey.log` only showed `FLOATING_STAGE pivotY=1.43 discovery=TABLE_READY` after the scan; it did not retain a `DEVICE_SPATIAL_SURFACE` line for that run, so the earlier report's claim that `ce420c0e` had a logged auto-seat at `pivotY=0.732` was not supported by the retained log. That code path also did not auto-seat after a cold relaunch with permission already granted. Section 9 fixes the code and proves auto-seat on the new signed APK.**
- **Livingroom framing** (debug, `S` 1.6 s after seat): historical local capture showed the round black coffee table, seated assembly, thin green contour on the table edge, compact inspector left (`M4-AVN-210 · Avionics`, ADVISORY, R1 −10.5 mm WARN, R2 −20.0 mm WARN, TABLE FITS) and copilot panel right. On release after snap, default camera faces straight ahead and the seated table is below frame: step back with `S` or look down. Final versioned captures: [`04-step-back.jpg`](../../docs/evidence/04-step-back.jpg) and [`10-new-scan.jpg`](../../docs/evidence/10-new-scan.jpg).
- **Bedroom `bedroom_day` (far fallback)**: historical local capture showed 3 `HORIZONTAL_DOWNWARD` TABLE anchors ≥3.396 m, unlabeled mesh fits matched to far tables, `TABLE_TOO_FAR rejectedTableDistance=3.396163 farTable=PICO-MESH-… guidance=Table 3.4 m away · left (78°) · move 1.0 m closer`; amber guidance in compact inspector and gaze bar; no native seat. `No table found in this room — try the living room (livingroom_day).` covered by JVM test. Final APK bedroom capture is the `TABLE_LOST` state [`09-table-lost.jpg`](../../docs/evidence/09-table-lost.jpg).
- **Manual avionics lever (debug)**: `lever1-before-final-1400.png` / `lever1-after-final-1400.png` + `logs/lever-final.log`: `MOVE_AVN +30/−20 mm` → AVN visibly moved, live margins R1 −10.5 → **−40.5 mm WARN**, R2 −20.0 → **0.0 mm PASS**, `LEVER action=MOVE_AVIONICS(+0.030, -0.020) …`. Limitation: Test Server `inject_guest_drag` did not target the 3D entity; same reducer path covered by debug command (absent from release) and JVM tests.
- **Table-fit refusal lever (debug)**: `lever2-before-final-1400.png` / `lever2-after-final-1400.png` + `logs/lever2-final-refusal.log`: Rev B + 100% explode + `SET_SCALE 1.65` → `Table Fit Overrun — Refused`, exploded parts unchanged (scale stayed 1.00x), amber `TABLE FIT REFUSED · …` and `REFUSED · ...` labels. JVM test: Rev A scale 1.65 fits, Rev B 1.65 refused on oval contour.
- **JVM tests at that stage**: 75/75 debug, 63/63 release (0 failures/errors/skips; 13 debug-only tests excluded from release).

### Honest limits
- No physical headset: real depth/optics untested; emulator anchors are simulated.
- Approach auto-seat: at that stage `SpatialViewContent.convertPosition` delta stayed 0 when the emulator camera moved; superseded in section 10 where `HMDTrackingProvider` real pose feeds `ViewerPoseTracker` (`S` moves viewer to `nearestTable=2.245 m` at recul). Approach auto-seat ≤2.40 m remains covered by JVM tests.
- Real 3D AVN drag via Test Server not reproduced; real pointer/gesture behavior to confirm on headset.
- Signed release has no ADB receiver/`run-as`: journey driven by Test Server UI taps and verified by logs/UI; sign-off JSON on release not read with `run-as` (size/revision/DSL ops confirmed by the export log line).
- Keystore/password outside repo (file + Keychain); publication, push/PR, film recapture and upload remain with the maintainer / asset pipeline.

---

## 8. Cold-install proof, overlaps, text and arrow

### Separate commits (no push/PR)
- `9e966db` — `fix(ui): separate startup panels, bottom bar and assembly; shorten refusal labels`: floating/seated layout (bar below model foot and copilot row, right panel below onboarding, inspector clear of avionics), short refusal helpers, duplicate `SURFACE · SURFACE` prefix removed.
- `1dd73ab` — `feat(guidance): floor arrow toward far TABLE; polish floating spacing and cold-ready marker`: 5-segment amber floor arrow (shared mesh, true bearing to far TABLE) visible in bedroom, copilot lowered slightly when floating, arrow shortened clear of panel, `STAGE_USABLE_READY` log marker.
- `94e3de5` — `fix(ui): make table-fit refusal banner short and complete`: gaze bar `TABLE FIT REFUSED · contour overrun +0.02 m`, inspector `REFUSED · exceeds contour by 0.02 m — reduce scale/explode`, no ellipsis.

### 3 consecutive cold installs on the exact signed APK (at that stage)
- APK `03573362ef1c9347da37f050b821614578a1e9aae78d7fbf958b4aab0a059186` (34,941,505 B); `apksigner verify` v3 true, RSA-3072 signer. Debug clean 42,365,611 B, SHA-256 `0262b5f5…`. Tests 75/75 debug, 63/63 release; release permissions `SPATIAL_DATA` + dynamic receiver only, no INTERNET; DEX no `ACTION_SPATIAL_COMMAND`/receiver/Gemini classes.
- Each run: `adb uninstall` + `adb install` exact APK, installed `base.apk` SHA-256 matched; `livingroom_day`; T0 device clock before `am start -W` (`LaunchState: COLD`); wait `STAGE_USABLE_READY`, poll framebuffer until panels UI visible; then `Grant Scene Data` → PICO dialog → `Allow` (no `pm grant`), auto probe, auto-seat on native living-room TABLE, camera `S` 1.6 s, capture.
- Results: **run1** install 456 ms, stage 2983 ms, first usable UI **4560 ms**, probe `observedMs=2839` → `DEVICE_SPATIAL_SURFACE pivotY=0.73235166 contourPoints=32`; **run2** install 778 ms, stage 2498 ms, first UI **3795 ms**, UI grant OK, auto-seat (`sfx_surface_snap`); **run3** install 620 ms, stage 2428 ms, first UI **3984 ms**, probe `observedMs=4068` → `DEVICE_SPATIAL_SURFACE pivotY=0.73235166 contourPoints=32`. No cold-start ANR on any of 3 runs. Historical local captures from that stage were kept in the local unversioned archive; final versioned captures are in `docs/evidence/`.
- Old empty/obsolete captures from intermediate build `89a0d83…` were archived in the local unversioned archive; final versioned captures are in `docs/evidence/`.

### Overlaps, text and arrow (verified on 1400 px captures)
- Floating first screen, seated livingroom (3 cold captures) and bedroom (historical local captures at that stage; final versioned captures are in `docs/evidence/`): bottom bar below model foot and ALPHA/BETA/+5 mm TEST row, right panel starts below onboarding, inspector clear of avionics; permission sentence shown once `SURFACE · SCENE PERMISSION REQUIRED · REFERENCE ONLY`.
- Bedroom: amber floor arrow under the model pointing left (true azimuth 78° to far TABLE), full text guidance in compact inspector and gaze bar.
- Table-fit refusal: `task9-refusal-final-1400.png` shows `TABLE FIT REFUSED · contour overrun +0.02 m` in bar and `REFUSED · exceeds contour by 0.02 m — reduce scale/explode` in inspector, no ellipsis; scale stayed 1.00x.

### Honest limits
- Same runtime limits as section 7 (no physical headset; approach auto-seat remains JVM-tested; 3D drag not targeted via Test Server; release no `run-as`/receiver). "First usable UI" timing confirmed by framebuffer polling (~±0.3 s) plus stage marker; historical refusal capture was on the debug build with identical UI code (release has no ADB lever command). Real HMD pose replaced debug fixture `VIEWER_POSE` in section 10.

---

## 9. Adversarial review hardening A/B/C/D

### Commits separated by review letter (no push/PR)
- **A** — state truth: single effective-geometry calculation + auto-seat on detecting probe (including cold relaunch with permission already granted) + `NOT SEATED` amber state + Reset keeps seat + real `Rescan` + periodic anchor verification/`TABLE_LOST`; contour-aware table-fit maxima and slide refusal; live/export provenance and truthful docs. Details in README/JUDGE.
- **B** — prompt safety: digit override keys (`required_r1_mm=31`), finite/bounds validation (`Values out of bounds — no changes made`), negations (`not`/`no`/`n't`…), unknown/unnamed cases rejected, provider/controller mutex serializing probes.
- **C** — packaging/docs: debug-only `androidx.ui.tooling`, no `PreviewActivity`/`ProfileInstallReceiver` in merged manifest, backup off, label `SpatialSpec Copilot`, debug Gemini card isolated to debug source set, per-anchor logs debug-gated, model/third-party license manifests, official track label **Best Native Spatial SDK Track**, English agent log, archived-film/APK wording cleaned.
- **D** — room-dependent computed diagnosis: `RoomDiagnosisPlanner` computes table/contour fit per computed case (keep/clamp/refuse with overrun), adds `SET_SCALE`/updated `SET_EXPLODE`, `What this room changed · …` line in card, manual AVN displacement included as diagnosis input.

### Final artifacts and tests (historical at that stage; superseded by section 10)
- Historical signed jury release APK at that stage: `app/build/outputs/apk/release/app-release.apk` — **33,384,346 B**, SHA-256 `f9788f808cbfb05a6f7390b1d697f9ee19e35ffc73ea93006abb5e87b691656f` (superseded by section 10); v3 true, RSA-3072 signer (cert `1eec1c63…dcfa13`); installed `base.apk` pulled from device matched local SHA-256. Label `SpatialSpec Copilot`; permissions `SPATIAL_DATA` + dynamic receiver only (no INTERNET); merged manifest has no `PreviewActivity`/`ProfileInstallReceiver`, `allowBackup=false`; DEX scan finds no `127.0.0.1:18765`, `DEBUG · GEMINI LIVE`, `GEMINI_API_KEY`, `ACTION_SPATIAL_COMMAND`, or `PreviewActivity`.
- Tests: **87/87 debug**, **75/75 release** (0 failures/errors/skips); new regression suite covers A/B/D items (badge/reset/lost, R1/R2 digit keys, bounds/no Infinity, negations/unknown, single-source live/pins/export, variant clearing, contour maxima/slide, room plan fits/clamp/refuse, serialized probes).
- Historical runtime proof at that stage (Emulator 6.3.1; local unversioned logs `final-cold-run{1,2,3}.log`): 3 consecutive cold installs; run 1 UI `Grant Scene Data`→`Allow` (no `pm grant`) → probe `observedMs=2839`, `FLOATING → DEVICE_SPATIAL_SURFACE pivotY=0.73235166 contourPoints=32`, no false loss; run 2 UI grant path; run 3 `pm grant` fixture → auto-seat 5.87 s after launch; stage ready 3.57–3.77 s on runs 2–3. Cold relaunch with permission already granted auto-seats (`final-cold-relaunch.log`, probe `observedMs=5010`, no Snap tap). Scene switch to `bedroom_day` emits `SURFACE_LOST surfaceId=PICO-MESH-C8ACDAF6 discovery=TABLE_LOST` (`final-table-lost-1400.png`); switching back and tapping release UI `Rescan` runs a real new probe (`observedMs=7409`, new UUID `PICO-MESH-86C34532`) and auto-seats (`final-rescan.log`, `final-rescan-seated-1400.png`). Final seated capture `final-run1-seated-1400.png` shows `SIMULATED` pill, `Rescan`, `TABLE 1.56 x 0.93 m ... FITS 1.00x / 0%` and no panel overlap.
- Honest limits (historical at that stage; final signed hash is `816cc69a…` in section 10): no physical headset; emulator anchors are simulated (`SIMULATED` pill + export `surfaceProvenance=EMULATOR_SIMULATED`); release has no ADB receiver/`run-as`, so runtime was driven through guest UI taps and verified via logs/UI; ALPHA→BETA→Export was replayed end-to-end on historical signed hash `f9788f808cbfb05a6f7390b1d697f9ee19e35ffc73ea93006abb5e87b691656f`; film master remains outside git and no public video/APK has been published; keystore/password stay outside repo/Keychain; push/PR/publication remain with the maintainer.


### Contour tabletop band and UI order

- **Code**: `SurfaceAnchorAnalyzer.tabletopVertices` filters mesh vertices to ±2 cm around tabletop height before footprint/contour; `fitHorizontalTable` and the labeled TABLE fallback both use it, and `TableFitPlanner` contour overflow uses the same contour. Runtime debug log on livingroom TABLE: `tabletopVerts=404/922`, `contourBounds=(-0.661..0.899, -0.880..0.047)` = `1.56 × 0.93 m`, matching `fitWidth=1.564 fitDepth=0.927` and the announced footprint; unit test adds a low outlier vertex and verifies both contour and refusal exclude it. Every contour segment carries PICO `SortAsUIElementComponent(distanceBias=-1.0f)` so the contour and guide rings render **behind** inspector/copilot/gaze bar/buttons instead of over them.
- **Historical artifacts at that stage (superseded by section 10)**: signed jury release APK **33,384,346 B**, SHA-256 `f9788f808cbfb05a6f7390b1d697f9ee19e35ffc73ea93006abb5e87b691656f`; tests **87/87 debug**, **75/75 release**; debug APK 43,441,721 B SHA-256 `652de4c18b58822b2d94e76d9a265bce84cd2a8be1f98d4621ca32a3c3bad16a`; permissions/label/manifest/DEX checks unchanged (no INTERNET, no PreviewActivity/ProfileInstallReceiver, no debug Gemini strings).
- **One cold-install proof at the end on the `5017f3a3…` APK** (historical, superseded by later builds and by section 10 on `816cc69a…`): `adb uninstall`/install exact APK, cold launch, on-screen `Grant Scene Data` → PICO dialog → `Allow` (no `pm grant`) → probe `observedMs=6185` `TABLE_READY` → auto-seat `DEVICE_SPATIAL_SURFACE pivotY=0.73235166 contourPoints=32`; camera `S` 1.6 s; historical local capture from that stage showed contour clipped behind UI panels/gaze bar; log `contour-final-release2.log`, metrics `final-contour-results.txt`. Debug proof `debug-uifix-1400.png`; emulator/display closed and lock released.


### Review follow-up points 1–4 (historical at that stage; final in section 10)

- **Point 1 — conversions and real viewer pose (`4ed3f29`)**: `PicoSdkSpatialSurfaceProvider` now converts anchor transforms through `content.localSpatialCoordinateSpace.origin.convertTransformFrom(transform, null)` on the main thread (the previous identity child returned raw=input); log `COORD_CONVERSION rootId=1048576 rawOriginContent=(0.000,0.000,-0.256)`, table raw z centre −0.416 → displayed −0.672; model, contour, arrow, panels, refusal and table search all consume converted coordinates. Replaced bogus `VIEWER_POSE` (view corner) with `HMDTrackingProvider` real pose converted to content (`HMD_POSE raw=(0,1.650,z) content=(0,1.650,z-0.256)`), stored in `ViewerPoseTracker` so 2.5 m rule/table distances use the real viewer (`nearestTable=0.431 m` at start, `2.229 m` at recul). Two-recul TV+table camera solve (script [`measure_contour.py`](../../docs/evidence/measure_contour.py)): historical run front −1.08/+0.39 cm and −1.75/−1.41 cm; final captures measured in section 10 (<3 cm); table [`contour-offset-table.md`](../../docs/evidence/contour-offset-table.md).
- **Point 2 — eye-level card (`1200456`)**: `SeatedViewHintPolicy` (32° threshold) + `SeatedHintCard` with drawn down arrow and `Seated on your table / Look down, or step back (S in the emulator) / Got it`; hides on Got it, first model/tabletop tap/drag/scale, or auto when stepping back shows the model; resets on new seat; debug verified initial card, Got it dismissal, S 1.0 s at 42.5° keeps card, S 1.4 s hides it and shows model; unit tests 68.6°/26.6°/42.5°.
- **Point 3 — honest cold-install captures**: old `cold-install-3x-final` run2/run3/rescan 1400 captures (`c0a813fb…`) and four raw seated + `debug-default-seated.png` + `final-cold-raw-seated.png` (`b6893c24…`) were byte-identical empty room and moved to the local unversioned quarantine archive; README/JUDGE/SCENE claims were corrected to remove them. Historical signed APK `f9788f808cbfb05a6f7390b1d697f9ee19e35ffc73ea93006abb5e87b691656f` (33,384,346 B, debug `652de4c18b58822b2d94e76d9a265bce84cd2a8be1f98d4621ca32a3c3bad16a`, 43,441,721 B) was cold-installed 3× with UI `Grant→Allow` (no `pm grant`), each run start card + after-recul captured, plus Rescan (`observedMs=6357`), all inspected; historical local evidence archive (superseded by section 10).
- **Point 4 — ALPHA then BETA to export on final signed APK**: ALPHA propose (`inputHash=44f2d381…`) → Apply plan (`APPLIED activeCase=ALPHA`), BETA propose (`inputHash=e7b77fe4…`) → Apply plan (`APPLIED activeCase=BETA`), Historical export at that stage logged `6996 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 30 DSL ops`; historical local captures/logs from that stage (superseded by section 10). Historical tests **87/87 debug, 75/75 release**. Kernel/keystore etc unchanged; emulator/display closed, lock released.


### Review follow-up points 1–6 — final signed build (current HEAD before docs commit)

- **Final signed APK**: `app/build/outputs/apk/release/app-release.apk` — **33,417,114 B**, SHA-256 `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc`; v3 RSA-3072 signer, cert SHA-256 `1eec1c632806221c8db273232c2e59330796c491570b47588c593d4b63dcfa13`; label `SpatialSpec Copilot`; permissions `SPATIAL_DATA` + dynamic receiver only (no INTERNET); DEX scan absent `127.0.0.1:18765`, `DEBUG · GEMINI LIVE`, `ACTION_SPATIAL_COMMAND`, `PreviewActivity`, `GEMINI_API_KEY`; backup disabled. Debug APK **43,476,317 B**, SHA-256 `73ee527437b523af2c40a4c0770d670ba2f2b2f9ac5d1c70c326ec1861344a85`. Tests **93/93 debug**, **81/81 release**.
- **Commits (one per point)**: `fe193d5` point 1 room-plan confirm with new case active + zero refusal lines; `60dd4ca` point 2 authorization first (`Place it on my table`); `2ab5835` point 3 readable enlarged start card; `3d46472` point 4 room-plan banner/amber-red contour/`roomPlan` export; `485d3d9` point 5 HMD resume restart, pose-unavailable 2.5 m/card fallback, `SurfacePermissionLost` permission required; point 6 docs/evidence commit adds versioned `docs/evidence/`.
- **Runtime proof on exact final signed APK** (Emulator 6.3.1, livingroom_day, UI taps only): cold install + on-screen `Place it on my table` → PICO dialog → `Allow` (no `pm grant`) → probe `observedMs=2024`, `tableCandidates=1 nearestTable=0.431 m`, `rootId=1048576` → auto-seat `DEVICE_SPATIAL_SURFACE pivotY=0.73235166 contourPoints=32`, displayed centre `(0.121,−0.672)` (raw z −0.416 + SDK conversion −0.256). Start card capture, `S` 1.6 s → ALPHA propose + Apply plan (`APPLIED activeCase=ALPHA`), BETA propose + Apply plan (`APPLIED activeCase=BETA`), Export `7083 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 19 DSL ops`; cold relaunch auto-seat (`observedMs=8255`, `nearestTable=2.245 m`); bedroom switch `SURFACE_LOST ... discovery=TABLE_LOST`; back to livingroom + UI Rescan `observedMs=3315`, new UUID `PICO-MESH-941BB608`. `pm revoke` killed the app and relaunch logged `PERMISSION_REQUIRED`/`FLOATING_STAGE` (never `TABLE_LOST`); live revocation is reducer-tested. All 10 captures inspected and versioned in [`docs/evidence/`](../../docs/evidence/README.md); logs [`runtime-session.log`](../../docs/evidence/runtime-session.log) and [`build-and-verify.log`](../../docs/evidence/build-and-verify.log).
- **Contour check on final captures**: two-recul TV+table camera solve gives front/back errors **−0.83/+1.20 cm** (`04-step-back.jpg`) and **−1.25/+0.58 cm** (`10-new-scan.jpg`), max 1.25 cm < 3 cm ([`docs/evidence/contour-offset-table.md`](../../docs/evidence/contour-offset-table.md)).
- **Empty-capture history kept only here**: old `342dff88…` run2/run3/rescan/raw captures and `cold-install-3x-final` duplicates were empty room and are quarantined in the local unversioned archive; they were removed from README/JUDGE/SCENE and are not cited as proof. Historical local note retained only in this internal log.
- **Honest limits**: no physical headset; emulator anchors are simulated (`SIMULATED` pill, export `surfaceProvenance=EMULATOR_SIMULATED`); signed release has no ADB receiver/`run-as`, so runtime was driven via guest UI taps and verified by UI/logs; approach auto-seat ≤2.40 m and live permission-lost transition remain JVM-tested; keystore/password stay outside repo/Keychain; no push/PR/publication; emulator/display closed and shared lock released.
