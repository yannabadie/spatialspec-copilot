# Shared fail-closed emulator preconditions (G5 E13).
# Sourced by judge-walkthrough.sh and hold-bedroom-stability.sh.

resolve_pico_cli_shared() {
    if [[ -n "${PICO_CLI_BIN:-}" && -x "${PICO_CLI_BIN}" ]]; then
        printf '%s\n' "${PICO_CLI_BIN}"
    elif command -v pico-cli >/dev/null 2>&1; then
        command -v pico-cli
    elif [[ -x "${HOME}/.local/share/pico-cli/node_modules/.bin/pico-cli" ]]; then
        printf '%s\n' "${HOME}/.local/share/pico-cli/node_modules/.bin/pico-cli"
    else
        echo "ERROR: pico-cli not found. Put it on PATH or set PICO_CLI_BIN." >&2
        return 1
    fi
}

validate_pico_cli_version_shared() {
    local pico_cli="$1"
    local version major
    version="$(PICO_CLI_NO_TELEMETRY=1 "${pico_cli}" --version 2>&1 | head -n 1 || true)"
    major="$(printf '%s' "${version}" | sed -n 's/.*pico-cli\/\([0-9][0-9]*\)\..*/\1/p')"
    if [[ -z "${major}" || "${major}" -lt 1 ]]; then
        echo "ERROR: pico-cli 1.0.0+ is required (found: ${version:-unknown})." >&2
        echo "Install it into a local prefix (npm install --prefix <prefix> @picoxr/pico-cli@1.0.0)" >&2
        echo "and set PICO_CLI_BIN=<prefix>/node_modules/.bin/pico-cli." >&2
        return 1
    fi
    return 0
}

resolve_adb_shared() {
    if [[ -n "${ADB_BIN:-}" && -x "${ADB_BIN}" ]]; then
        printf '%s\n' "${ADB_BIN}"
    elif command -v adb >/dev/null 2>&1; then
        command -v adb
    elif [[ -n "${ANDROID_HOME:-}" && -x "${ANDROID_HOME}/platform-tools/adb" ]]; then
        printf '%s\n' "${ANDROID_HOME}/platform-tools/adb"
    elif [[ -n "${ANDROID_SDK_ROOT:-}" && -x "${ANDROID_SDK_ROOT}/platform-tools/adb" ]]; then
        printf '%s\n' "${ANDROID_SDK_ROOT}/platform-tools/adb"
    elif [[ -x "${HOME}/Library/Android/sdk/platform-tools/adb" ]]; then
        printf '%s\n' "${HOME}/Library/Android/sdk/platform-tools/adb"
    elif [[ -x "${HOME}/Android/Sdk/platform-tools/adb" ]]; then
        printf '%s\n' "${HOME}/Android/Sdk/platform-tools/adb"
    else
        echo "ERROR: adb not found. Add platform-tools to PATH or set ADB_BIN." >&2
        return 1
    fi
}

resolve_aapt2_shared() {
    if [[ -n "${AAPT2_BIN:-}" && -x "${AAPT2_BIN}" ]]; then
        printf '%s\n' "${AAPT2_BIN}"
    elif command -v aapt2 >/dev/null 2>&1; then
        command -v aapt2
    else
        local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
        if [[ -z "${sdk}" && -x "${HOME}/Library/Android/sdk/platform-tools/adb" ]]; then
            sdk="${HOME}/Library/Android/sdk"
        fi
        if [[ -n "${sdk}" ]]; then
            local candidate
            candidate="$(ls "${sdk}"/build-tools/*/aapt2 2>/dev/null | sort -V | tail -n 1 || true)"
            if [[ -n "${candidate}" && -x "${candidate}" ]]; then
                printf '%s\n' "${candidate}"
                return 0
            fi
        fi
    fi
    return 1
}

# Validates the target serial is a PICO emulator. Prints errors on stdout (captured by callers).
validate_pico_emulator_target_shared() {
    local adb_bin="$1"
    local serial="$2"
    local qemu="" boot_qemu=""
    qemu="$("${adb_bin}" -s "${serial}" shell getprop ro.kernel.qemu 2>/dev/null | tr -d '\r' | head -n 1 || true)"
    boot_qemu="$("${adb_bin}" -s "${serial}" shell getprop ro.boot.qemu 2>/dev/null | tr -d '\r' | head -n 1 || true)"
    if [[ "${qemu}" != "1" && "${boot_qemu}" != "1" ]]; then
        echo "ERROR: refusing non-emulator ADB target '${serial}' (ro.kernel.qemu=${qemu:-?}, ro.boot.qemu=${boot_qemu:-?}). This script only drives the PICO Emulator."
        return 1
    fi
    local identity="" prop value
    for prop in ro.product.brand ro.product.manufacturer ro.product.model ro.product.device ro.product.name ro.build.fingerprint ro.boot.hardware; do
        value="$("${adb_bin}" -s "${serial}" shell getprop "${prop}" 2>/dev/null | tr -d '\r' | head -n 1 || true)"
        identity="${identity} ${value}"
    done
    if ! printf '%s' "${identity}" | grep -qi 'pico'; then
        echo "ERROR: ADB target '${serial}' is a generic emulator, not a PICO device (identity:${identity:- empty})."
        return 1
    fi
    return 0
}

# Validates APK package/version/debuggable and prints the raw aapt2 badging on stdout.
validate_apk_badging_shared() {
    local aapt2="$1"
    local apk_path="$2"
    local package="$3"
    if [[ -z "${aapt2}" ]]; then
        echo "ERROR: aapt2 not found; set AAPT2_BIN or install Android SDK build-tools to validate the v1.2 APK."
        return 1
    fi
    local apk_badging=""
    if ! apk_badging="$("${aapt2}" dump badging "${apk_path}" 2>/dev/null)"; then
        echo "ERROR: cannot read APK metadata from '${apk_path}'; pass a compiled v1.2 APK."
        return 1
    fi
    local version_code version_name apk_package
    version_code="$(printf '%s\n' "${apk_badging}" | sed -n "s/^package:.*versionCode='\([^']*\)'.*/\1/p" | head -n 1)"
    version_name="$(printf '%s\n' "${apk_badging}" | sed -n "s/^package:.*versionName='\([^']*\)'.*/\1/p" | head -n 1)"
    apk_package="$(printf '%s\n' "${apk_badging}" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -n 1)"
    if [[ "${apk_package}" != "${package}" || "${version_code}" != "3" || "${version_name}" != "1.2" ]]; then
        echo "ERROR: refusing APK '${apk_path}' (package='${apk_package:-?}', versionCode='${version_code:-?}', versionName='${version_name:-?}'); this route requires package ${package}, versionCode 3, versionName 1.2."
        return 1
    fi
    if ! printf '%s\n' "${apk_badging}" | grep -q '^application-debuggable'; then
        echo "ERROR: refusing APK '${apk_path}': evidence walkthrough requires the debuggable debug variant (app-debug.apk), not a release/unsigned build."
        return 1
    fi
    printf '%s\n' "${apk_badging}"
    return 0
}

# Strict STREAM_MUSIC block reader: prints OK:... or ERROR:... on exit 0/1.
verify_audio_mute_report_shared() {
    local vol_out="$1"
    local dumps_out="$2"
    local audio_report=""
    audio_report="$(python3 - "$vol_out" "$dumps_out" <<'PYAUDIO'
import re
import sys

vol_text, dump = sys.argv[1], sys.argv[2]
lines = dump.splitlines()
blocks = []
i = 0
while i < len(lines):
    if lines[i].strip() == "- STREAM_MUSIC:":
        j = i + 1
        block = []
        while j < len(lines) and not lines[j].startswith("-") and lines[j].strip() != "--":
            block.append(lines[j])
            j += 1
        blocks.append(block)
        i = j
    else:
        i += 1

def fail(message):
    print("ERROR:" + message)
    raise SystemExit(1)

if len(blocks) != 1:
    fail("dumpsys audio has no unique STREAM_MUSIC block")
block = [line.strip() for line in blocks[0]]
muted = [line for line in block if re.match(r"^Muted:", line)]
if len(muted) != 1:
    fail("STREAM_MUSIC Muted field missing or contradictory")
if muted[0] != "Muted: true":
    fail("STREAM_MUSIC Muted is not true (%s)" % muted[0])
internal = [line for line in block if re.match(r"^Muted Internally:", line)]
internal_value = "unavailable"
if len(internal) > 1:
    fail("STREAM_MUSIC Muted Internally is contradictory")
if internal:
    match = re.match(r"^Muted Internally:\s*(true|false)$", internal[0])
    if not match:
        fail("STREAM_MUSIC Muted Internally is unreadable")
    internal_value = match.group(1)
    if internal_value == "true":
        fail("STREAM_MUSIC reports Muted Internally true (contradiction)")
vols = []
for line in block:
    match = re.match(r"^streamVolume:\s*(\d+)$", line)
    if match:
        vols.append(int(match.group(1)))
if len(set(vols)) > 1:
    fail("STREAM_MUSIC streamVolume is contradictory")
get_volume = None
match = re.search(r"(?:->|:)\s*(\d+)\b", vol_text.strip())
if match:
    get_volume = int(match.group(1))
    if get_volume != 0:
        fail("get-stream-volume 3 returned %d" % get_volume)
if vols and vols[0] != 0:
    fail("STREAM_MUSIC streamVolume is %d" % vols[0])
if get_volume is not None and vols and get_volume != vols[0]:
    fail("volume readings contradict")
if get_volume is None and not vols:
    volume_state = "unavailable"
elif get_volume is not None:
    volume_state = str(get_volume)
else:
    volume_state = str(vols[0])
print("OK:STREAM_MUSIC Muted: true; Muted Internally: %s; volume: %s; get-stream-volume 3: %s" % (
    internal_value, volume_state, "unavailable" if get_volume is None else str(get_volume)
))
PYAUDIO
)" || {
        printf '%s\n' "${audio_report:-ERROR:audio verification failed}"
        return 1
    }
    printf '%s\n' "${audio_report}"
    return 0
}

# Mutes stream 3 and verifies it strictly. Prints OK:... or ERROR:... .
mute_and_verify_audio_shared() {
    local adb_bin="$1"
    local serial="$2"
    if ! "${adb_bin}" -s "${serial}" shell cmd audio adj-mute 3 >/dev/null 2>&1; then
        echo "ERROR:failed to mute emulator audio (cmd audio adj-mute 3 returned an error)"
        return 1
    fi
    local vol_out="" dumps_out=""
    vol_out="$("${adb_bin}" -s "${serial}" shell cmd audio get-stream-volume 3 2>/dev/null | tr -d '\r' || true)"
    dumps_out="$("${adb_bin}" -s "${serial}" shell dumpsys audio 2>/dev/null | tr -d '\r' || true)"
    verify_audio_mute_report_shared "${vol_out}" "${dumps_out}"
}

validate_installed_package_identity_shared() {
    local adb_bin="$1"
    local serial="$2"
    local package="$3"
    local installed_path installed_meta
    installed_path="$("${adb_bin}" -s "${serial}" shell pm path "${package}" 2>/dev/null | tr -d '\r' || true)"
    if ! printf '%s\n' "${installed_path}" | grep -q "package:"; then
        echo "ERROR: ${package} is not installed after app install"
        return 1
    fi
    installed_meta="$("${adb_bin}" -s "${serial}" shell dumpsys package "${package}" 2>/dev/null || true)"
    if ! printf '%s\n' "${installed_meta}" | grep -q 'versionCode=3' ||
       ! printf '%s\n' "${installed_meta}" | grep -q 'versionName=1.2' ||
       ! printf '%s\n' "${installed_meta}" | grep -q 'DEBUGGABLE'; then
        echo "ERROR: installed package identity/version check failed for ${package} (expected versionCode=3, versionName=1.2, DEBUGGABLE)"
        return 1
    fi
    return 0
}

install_apk_checked_shared() {
    local pico_cli="$1"
    local apk_arg="$2"
    local serial="$3"
    local package="$4"
    local adb_bin="$5"
    local install_out=""
    if ! install_out="$(PICO_CLI_NO_TELEMETRY=1 "${pico_cli}" app install "${apk_arg}" --replace -d "${serial}" 2>&1)"; then
        echo "ERROR: app install failed for ${apk_arg}"
        printf '%s\n' "${install_out}"
        return 1
    fi
    validate_installed_package_identity_shared "${adb_bin}" "${serial}" "${package}" || return 1
    return 0
}
