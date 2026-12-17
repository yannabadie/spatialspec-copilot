# Review point 4 — ALPHA then BETA to Export on the final signed APK

Date: 2026-12-17. Build: `app/build/outputs/apk/release/app-release.apk`, **33,417,114 bytes**, SHA-256 `816cc69a50499ff86b19a05876e6c2d6e8e885f508103d51866fc9c11d8f57fc` (v3 RSA-3072 jury signature, offline-only, label `SpatialSpec Copilot`). Device: PICO Emulator 6.3.1, living-room seated table, camera at the post-step-back view. All UI actions were real on-screen taps via the emulator controller/guest input; release has no ADB receiver.

## Result

| Step | Guest UI action | Guest log / result | Versioned capture (`docs/evidence/`) |
|---|---|---|---|
| 1 | Press **ALPHA** | `DIAGNOSIS action=PROPOSE_DIAGNOSIS(ALPHA, status=CANDIDATE, rules=2) decision=PROPOSED source=RULE_BASED_OFFLINE caseId=ALPHA ... inputHash=44f2d381... pending=true` | [`05-alpha-room-plan.jpg`](evidence/05-alpha-room-plan.jpg) — **ROOM-CONSTRAINED PLAN** banner leads (scale 1.00x→1.00x, explode 62%→62%, max fitting 1.65x/100%), `Apply plan`/`Dismiss` directly under it, findings R1/R2 WARN; nothing applied yet |
| 2 | Press **Apply plan** | `DIAGNOSIS action=CONFIRM_DIAGNOSIS() decision=APPLIED source=RULE_BASED_OFFLINE caseId=ALPHA ... activeCase=ALPHA pending=false` | (intermediate check) header `ACTIVE CASE · ALPHA`, AVN selected, X section; panel grows when the case is applied |
| 3 | Press **BETA** | `DIAGNOSIS action=PROPOSE_DIAGNOSIS(BETA, ...) decision=PROPOSED ... caseId=BETA ... inputHash=e7b77fe4... pending=true` | [`06-beta-room-plan.jpg`](evidence/06-beta-room-plan.jpg) — distinct BETA plan/findings (OPT/LIDAR, R1 PASS / R2 WARN), room-plan banner + Apply plan/Dismiss |
| 4 | Press **Apply plan** | `DIAGNOSIS action=CONFIRM_DIAGNOSIS() decision=APPLIED ... caseId=BETA ... activeCase=BETA pending=false` | (intermediate check) header `ACTIVE CASE · BETA`, OPT/LIDAR selected, Y section, geometry updated |
| 5 | Press **Export Sign-Off** | `Exported Engineering Sign-Off Brief -> files/signoff_orbital_dock_m4.json (7083 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 19 DSL ops)` | [`07-export.jpg`](evidence/07-export.jpg) — emerald `ENGINEERING SIGN-OFF BRIEF — ORBITAL-DOCK-M4` card `REV A · 4/5 PASS (1 WARN)`, `OFFLINE_COMPUTED`, exported after BETA apply; JSON includes `roomPlan` |

Logs: [`docs/evidence/runtime-session.log`](evidence/runtime-session.log) (runtime) and [`docs/evidence/build-and-verify.log`](evidence/build-and-verify.log) (packaging/hashes/tests). The panel grows when a computed case is applied (extra section controls); button positions were re-read from the live captures before each tap, and the compact banner keeps `Apply plan`/`Dismiss` directly under it. No `+5 mm TEST` was part of this replay.

## Honest scope

- The replay ran on the exact final signed release (33,417,114 B, SHA-256 `816cc69a…`) used for the cold install, start card, step-back, cold relaunch, table lost and UI Rescan captures; no code changed afterwards.
- Runtime proof is on PICO Emulator 6.3.1; no physical headset was available.
- Release has no ADB receiver/`run-as`, so the JSON itself is not pulled from the release device sandbox; the export receipt is the release log line + visible confirmation card, while JSON contents (including `roomPlan`) are covered by sealed JVM export tests.
- Captures and logs are versioned in [`docs/evidence/`](evidence/README.md), with SHA-256 per file; full-resolution originals stay locally outside git.
