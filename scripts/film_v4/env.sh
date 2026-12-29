# Shared settings of the v4 film scripts. Source it, never run it:  . scripts/film_v4/env.sh
# Every value can be set before sourcing; the defaults are the ones used on 25 December.
export FILM_HERE="${FILM_HERE:-$(cd "$(dirname "${BASH_SOURCE[0]:-$0}")" && pwd)}"
export ANDROID_ADB_SERVER_PORT="${ANDROID_ADB_SERVER_PORT:-5040}"   # our own adb server, never 5037
export PICO_CLI_NO_TELEMETRY=1
export ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
export PICO_CLI="${PICO_CLI:-$HOME/.local/share/hackathons/pico-godot/telechargements/pico-cli-1.0.1/node_modules/.bin/pico-cli}"
export FILM_SERIAL="${FILM_SERIAL:-emulator-5554}"
export FILM_APK="${FILM_APK:-$FILM_HERE/../../app/build/outputs/apk/debug/app-debug.apk}"
export FILM_OLD_APK="${FILM_OLD_APK:-$FILM_HERE/../../../lot-film-v4-logs/earlier-build-c124756/app/build/outputs/apk/debug/app-debug.apk}"
export FILM_TAKES="${FILM_TAKES:-$FILM_HERE/../../../lot-film-v4-logs/takes}"   # one folder per take
export FILM_RELAY="${FILM_RELAY:-https://spatialspec-relay-cctvcfzcqq-uc.a.run.app}"          # woken up before a take: it sleeps, and the first check then fails
export FF="${FF:-$HOME/.local/bin/ffmpeg}"
export PYTHONDONTWRITEBYTECODE=1
