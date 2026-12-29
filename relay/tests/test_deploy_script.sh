#!/usr/bin/env bash
# Fail-closed tests for relay/deploy.sh. Runs with stubbed gcloud/docker.
set -euo pipefail

TESTS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RELAY_DIR="$(cd "${TESTS_DIR}/.." && pwd)"
DEPLOY="${RELAY_DIR}/deploy.sh"

if [ ! -f "${DEPLOY}" ]; then
  echo "FAIL: ${DEPLOY} does not exist" >&2
  exit 1
fi

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "${TMP_DIR}"' EXIT
FAKE_BIN="${TMP_DIR}/bin"
CALL_LOG="${TMP_DIR}/external-calls.log"
mkdir -p "${FAKE_BIN}"
: > "${CALL_LOG}"

cat > "${FAKE_BIN}/gcloud" <<'EOF'
#!/usr/bin/env bash
printf 'gcloud %s\n' "$*" >> "${CALL_LOG}"
echo "error: gcloud must not be executed in this test" >&2
exit 97
EOF
cat > "${FAKE_BIN}/docker" <<'EOF'
#!/usr/bin/env bash
printf 'docker %s\n' "$*" >> "${CALL_LOG}"
echo "error: docker must not be executed in this test" >&2
exit 97
EOF
chmod +x "${FAKE_BIN}/gcloud" "${FAKE_BIN}/docker"
export CALL_LOG

fail() {
  echo "FAIL: $*" >&2
  exit 1
}

# 1. Dry-run: exit 0, execute zero gcloud/docker commands, print required plan.
OUT="${TMP_DIR}/dry-run.out"
if ! PATH="${FAKE_BIN}:${PATH}" bash "${DEPLOY}" >"${OUT}" 2>&1; then
  cat "${OUT}" >&2
  fail "dry-run returned non-zero"
fi
if [ -s "${CALL_LOG}" ]; then
  cat "${CALL_LOG}" >&2
  fail "dry-run executed an external command"
fi
for needle in \
  "spatialspec-relay" \
  "--region=us-central1" \
  "DEMO_ENABLED=false" \
  'resource.labels.service_name="spatialspec-relay"' \
  'run.googleapis.com/requests' \
  "--startup-probe=httpGet.path=/startup" \
  "--no-invoker-iam-check" \
  "--max=1" \
  "--concurrency=8" \
  "--timeout=45" \
  "roles/aiplatform.user" \
  "roles/storage.objectUser" \
  "--uniform-bucket-level-access" \
  "--public-access-prevention" \
  "--if-generation-match=0" \
  "ledger-v1.json" \
  "--platform=linux/amd64" \
  "app.main:create_app()" \
  "spatialspec-relay-requests"; do
  if ! grep -Fq -- "${needle}" "${OUT}"; then
    cat "${OUT}" >&2
    fail "dry-run output missing: ${needle}"
  fi
done
EXCL_LINE="$(grep -n 'logging sinks update' "${OUT}" | head -1 | cut -d: -f1)"
DEPLOY_LINE="$(grep -n 'gcloud run deploy' "${OUT}" | head -1 | cut -d: -f1)"
if [ -z "${EXCL_LINE}" ] || [ -z "${DEPLOY_LINE}" ] || [ "${EXCL_LINE}" -ge "${DEPLOY_LINE}" ]; then
  cat "${OUT}" >&2
  fail "log sink exclusion must be printed before gcloud run deploy"
fi

# 2. --apply with a mismatched reviewed commit is refused before any command.
OUT_BAD="${TMP_DIR}/bad-commit.out"
set +e
PATH="${FAKE_BIN}:${PATH}" bash "${DEPLOY}" --apply 0000000000000000000000000000000000000000 >"${OUT_BAD}" 2>&1
BAD_STATUS=$?
set -e
if [ "${BAD_STATUS}" -eq 0 ]; then
  cat "${OUT_BAD}" >&2
  fail "--apply with a bad reviewed commit succeeded"
fi
if [ -s "${CALL_LOG}" ]; then
  cat "${CALL_LOG}" >&2
  fail "bad reviewed commit still executed an external command"
fi
if ! grep -Eiq 'reviewed|HEAD|commit' "${OUT_BAD}"; then
  cat "${OUT_BAD}" >&2
  fail "bad commit refusal message is not explicit"
fi

# 3. Same refusal through RELAY_REVIEWED_SHA env with no positional arg.
OUT_ENV="${TMP_DIR}/bad-env.out"
set +e
env -u CALL_LOG PATH="${FAKE_BIN}:${PATH}" CALL_LOG="${CALL_LOG}" RELAY_REVIEWED_SHA="deadbeef" \
  bash "${DEPLOY}" --apply >"${OUT_ENV}" 2>&1
ENV_STATUS=$?
set -e
if [ "${ENV_STATUS}" -eq 0 ]; then
  cat "${OUT_ENV}" >&2
  fail "--apply with bad RELAY_REVIEWED_SHA succeeded"
fi
if [ -s "${CALL_LOG}" ]; then
  cat "${CALL_LOG}" >&2
  fail "bad RELAY_REVIEWED_SHA executed an external command"
fi

# 4. --apply without any reviewed SHA is refused.
OUT_MISSING="${TMP_DIR}/missing-sha.out"
set +e
env -u RELAY_REVIEWED_SHA PATH="${FAKE_BIN}:${PATH}" CALL_LOG="${CALL_LOG}" \
  bash "${DEPLOY}" --apply >"${OUT_MISSING}" 2>&1
MISSING_STATUS=$?
set -e
if [ "${MISSING_STATUS}" -eq 0 ]; then
  fail "--apply without reviewed SHA succeeded"
fi
if [ -s "${CALL_LOG}" ]; then
  fail "missing reviewed SHA executed an external command"
fi

# 5. --open dry-run also never executes gcloud.
OUT_OPEN="${TMP_DIR}/open-dry.out"
if ! PATH="${FAKE_BIN}:${PATH}" bash "${DEPLOY}" --open >"${OUT_OPEN}" 2>&1; then
  cat "${OUT_OPEN}" >&2
  fail "--open dry-run returned non-zero"
fi
if [ -s "${CALL_LOG}" ]; then
  cat "${CALL_LOG}" >&2
  fail "--open dry-run executed an external command"
fi
if ! grep -Fq "DEMO_ENABLED=true" "${OUT_OPEN}"; then
  fail "--open plan does not show DEMO_ENABLED=true"
fi

echo "OK: deploy.sh dry-run and reviewed-commit checks are fail-closed"
