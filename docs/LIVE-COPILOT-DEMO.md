# Live Copilot (debug-only, consented) — historical proof & current isolation

## Current build (SDK 6.3.4): debug-only, opt-in, offline by default

Gemini live planning is isolated in the **debug source set** (`app/src/debug/java/.../copilot/GeminiSpatialCopilotClient.kt`):

- **Release build**: no Gemini client, no HTTP transport, no `android.permission.INTERNET`; `CopilotPlannerFactory` always returns `OfflineGeometryCopilotClient` (rule-based computed planner).
- **Debug build**: live Gemini is constructed **only** when both conditions are true:
  1. the user explicitly enables the `DEBUG · GEMINI LIVE (HOST RELAY)` consent toggle in the Copilot panel (SharedPreferences, **OFF by default**, revocable at any time), and
  2. a loopback demo relay token exists in `no_backup/copilot-relay-token` (written by `scripts/serve_gemini_demo.py`; `127.0.0.1` cleartext only in the debug network-security config).
- With consent off or token missing (the default judge path): `OfflineGeometryCopilotClient` only; **zero transport calls**, badge `OFFLINE · COMPUTED`.
- During/after a consented live call: badge `LIVE · GEMINI (DEBUG RELAY)`. If the relay is unavailable, times out, returns HTTP error, or returns invalid JSON, the client falls back to the computed planner with label **`OFFLINE · COMPUTED (fallback: Gemini unavailable)`** in the rationale.
- The historical 5 demo presets still delegate to `OfflineDeterministicCopilotClient` (`OFFLINE · PRESET`); computed diagnosis prompts (`diagnose`, `case ALPHA/BETA`, `target +5 mm`, etc.) use the deterministic rule engine (`offline-rule-diagnosis-v1`, `OFFLINE · COMPUTED`).

### Replay the live verification (requires host ADC + explicit consent)

On the host, use Python with `google-auth` and `requests`, Application Default Credentials for an approved Vertex AI project, and the `global` location. Only the host contacts Google. The relay binds to loopback, pairs with the debug app through ADB, and removes its pairing on shutdown. The APK contains no cloud credential.

```bash
./gradlew testDebugUnitTest assembleDebug --no-daemon
adb -s "$PICO_SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
python3 scripts/verify_gemini_demo.py --serial "$PICO_SERIAL" --output ./offline-verification --offline
python3 scripts/serve_gemini_demo.py --serial "$PICO_SERIAL" --calls 5
```

For the historical preset verification, the existing `verify_gemini_demo.py` script still checks the five preset outcomes and execution modes. With the current build, a live run also requires enabling the debug consent toggle in the Copilot panel after the relay reports readiness; the script does not toggle consent automatically. Stop the relay with Ctrl+C and toggle consent off to return to zero-network operation.

**Not re-run on the final build**: live Gemini was not re-executed on the final SDK 6.3.4 / computed-diagnosis build because the test environment had no approved ADC/Vertex credentials or explicit live consent. The live proof below remains the separate historical record and is not presented as a final-build test.

## Historical proof (archived: PICO Emulator 6.2.1, private development history)

Gemini 4 Neon planned typed spatial actions; the app validated plans before applying them to the same reducer used by the offline Copilot. The recorded session used PICO Emulator 6.2.1, the debug APK, and Google's first-party Gemini 4 Neon endpoint on Vertex AI. The five plans and resulting spatial states were recorded on `2026-12-17T09:31:52Z` (Emulator 6.2.1, `USDZ PBR 5/5`, Vertex AI / `gemini-4-neon`); this historical record is kept in the archive, not in the current release flow. [Gemini 4 Neon reference](https://docs.cloud.google.com/gemini/platform/models/gemini/4-neon)

| Historical scenario | Verified result | In-app time |
|---|---|---:|
| Full clearance audit | Rev A, 45% separation, envelopes and both advisory pins | 8,032 ms |
| Isolate critical gaps | Avionics selected, 75% separation, −28° yaw | 8,171 ms |
| Thermal/avionics cut | X cut at 0 m datum with measurement pins | 11,077 ms |
| Simulate Rev B fix | All five parts pass, both critical margins +4.5 mm | 6,398 ms |
| Reset nominal stage | Rev A docked, section and overlays cleared | 9,911 ms |

The historical operating path was checked with the bridge stopped and with no bridge on cold launch. For the jury zero-key evaluation, use the [offline judge guide](JUDGE-TEST-GUIDE.md) and the computed diagnosis route (`ALPHA`, `BETA`, `+5 mm TEST`).
