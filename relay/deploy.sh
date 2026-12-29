#!/usr/bin/env bash
# Fail-closed deployment helper for the SpatialSpec relay.
#
# Without --apply this script only prints the planned commands; it executes
# NO gcloud, docker or curl command. With --apply it requires:
#   * the reviewed commit SHA equal to HEAD (argument or RELAY_REVIEWED_SHA),
#   * a clean git working tree,
#   * the fixed project mcp-gcp-yann,
#   * for deploy: a readable PRIVATE_ENV_FILE ending in .env, matching the
#     bucket, mentioning DEMO_ENABLED exactly once as DEMO_ENABLED=false, and
#     carrying every required setting.
set -euo pipefail

PROJECT="mcp-gcp-yann"
REGION="us-central1"
SERVICE="spatialspec-relay"
SERVICE_ACCOUNT="${SERVICE}@${PROJECT}.iam.gserviceaccount.com"
REPOSITORY="spatialspec"
IMAGE_REPO="${REGION}-docker.pkg.dev/${PROJECT}/${REPOSITORY}/relay"
BUCKET="${LEDGER_BUCKET:-spatialspec-relay-ledger}"
LEDGER_OBJECT="ledger-v1.json"
EXPECTED_EXCLUSION_FILTER='resource.type="cloud_run_revision" AND resource.labels.service_name="spatialspec-relay" AND log_id("run.googleapis.com/requests")'
LOG_EXCLUSION="name=spatialspec-relay-requests,filter=${EXPECTED_EXCLUSION_FILTER}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

APPLY=0
MODE="deploy"
REVIEWED_SHA=""

usage() {
  cat <<'EOF'
Usage: relay/deploy.sh [--apply] [--open] [REVIEWED_SHA]

  (no --apply)  print the deployment plan; execute zero external commands
  --apply       execute the plan after fail-closed preflight checks
  --open        separate opening command (DEMO_ENABLED=true); requires the
                request-log exclusion and a closed /v1/health with the right
                prompt_id

REVIEWED_SHA may also be supplied with RELAY_REVIEWED_SHA or --reviewed-sha.
EOF
}

while [ "$#" -gt 0 ]; do
  case "$1" in
    --apply)
      APPLY=1
      shift
      ;;
    --open)
      MODE="open"
      shift
      ;;
    --reviewed-sha=*)
      REVIEWED_SHA="${1#*=}"
      shift
      ;;
    --reviewed-sha)
      if [ "$#" -lt 2 ]; then
        echo "Missing value for --reviewed-sha" >&2
        exit 2
      fi
      REVIEWED_SHA="$2"
      shift 2
      ;;
    --help|-h)
      usage
      exit 0
      ;;
    --*)
      echo "Unknown option: $1" >&2
      exit 2
      ;;
    *)
      if [ -n "${REVIEWED_SHA}" ]; then
        echo "Unexpected extra argument: $1" >&2
        exit 2
      fi
      REVIEWED_SHA="$1"
      shift
      ;;
  esac
done

if [ -z "${REVIEWED_SHA}" ]; then
  REVIEWED_SHA="${RELAY_REVIEWED_SHA:-}"
fi

# run <cmd...>: prints and executes only with --apply; dry-run only prints.
run() {
  if [ "${APPLY}" -eq 1 ]; then
    printf '+ '
    printf '%s ' "$@"
    printf '\n'
    "$@"
  else
    printf '[dry-run] '
    printf '%s ' "$@"
    printf '\n'
  fi
}

# Preflight checks: no gcloud, docker or curl command may run before all pass.
if [ "${APPLY}" -eq 1 ]; then
  if [ -z "${REVIEWED_SHA}" ]; then
    echo "Refusing: --apply requires the reviewed commit SHA (argument or RELAY_REVIEWED_SHA)" >&2
    exit 1
  fi
  HEAD_SHA="$(git -C "${REPO_ROOT}" rev-parse HEAD)"
  if [ "${HEAD_SHA}" != "${REVIEWED_SHA}" ]; then
    echo "Refusing: HEAD (${HEAD_SHA}) does not match the reviewed commit (${REVIEWED_SHA})" >&2
    exit 1
  fi
  if [ -n "$(git -C "${REPO_ROOT}" status --porcelain)" ]; then
    echo "Refusing: git working tree is not clean" >&2
    exit 1
  fi
  if [ -n "${CLOUDSDK_CORE_PROJECT:-}" ] && [ "${CLOUDSDK_CORE_PROJECT}" != "${PROJECT}" ]; then
    echo "Refusing: CLOUDSDK_CORE_PROJECT must be ${PROJECT}" >&2
    exit 1
  fi
  if [ -n "${GCLOUD_PROJECT:-}" ] && [ "${GCLOUD_PROJECT}" != "${PROJECT}" ]; then
    echo "Refusing: GCLOUD_PROJECT must be ${PROJECT}" >&2
    exit 1
  fi
  if [ "${MODE}" = "deploy" ]; then
    if [ -z "${PRIVATE_ENV_FILE:-}" ] || [ ! -r "${PRIVATE_ENV_FILE}" ]; then
      echo "Refusing: PRIVATE_ENV_FILE must point to a readable private environment file" >&2
      exit 1
    fi
    case "${PRIVATE_ENV_FILE}" in
      *.env) ;;
      *)
        echo "Refusing: PRIVATE_ENV_FILE must end in .env, or gcloud reads it as YAML" >&2
        exit 1
        ;;
    esac
    DEMO_COUNT="$(grep -c 'DEMO_ENABLED' "${PRIVATE_ENV_FILE}" || true)"
    if [ "${DEMO_COUNT}" -ne 1 ]; then
      echo "Refusing: PRIVATE_ENV_FILE must mention DEMO_ENABLED exactly once" >&2
      exit 1
    fi
    BUCKET_COUNT="$(grep -c 'LEDGER_BUCKET' "${PRIVATE_ENV_FILE}" || true)"
    if [ "${BUCKET_COUNT}" -ne 1 ]; then
      echo "Refusing: PRIVATE_ENV_FILE must define LEDGER_BUCKET exactly once" >&2
      exit 1
    fi
    if ! grep -qxF "LEDGER_BUCKET=${BUCKET}" "${PRIVATE_ENV_FILE}"; then
      echo "Refusing: LEDGER_BUCKET must be ${BUCKET} in PRIVATE_ENV_FILE too" >&2
      exit 1
    fi
    if ! grep -qE '^DEMO_ENABLED=false$' "${PRIVATE_ENV_FILE}"; then
      echo "Refusing: first deployment requires DEMO_ENABLED=false in PRIVATE_ENV_FILE" >&2
      exit 1
    fi
    for var in LEDGER_BUCKET OFF_RELAY_SPENT_MICRO_USD PUBLIC_CALLS_RELEASED \
               JUDGE_CODE_SHA256 OPS_CODE_SHA256 CLIENT_IP_XFF_INDEX; do
      if ! grep -qE "^${var}=" "${PRIVATE_ENV_FILE}"; then
        echo "Refusing: PRIVATE_ENV_FILE is missing ${var}" >&2
        exit 1
      fi
    done
  fi
else
  echo "[dry-run] No gcloud, docker or curl command is executed without --apply."
  echo "[dry-run] With --apply: reviewed SHA must equal HEAD, git tree clean, project=mcp-gcp-yann, first deployment requires PRIVATE_ENV_FILE ending in .env and containing DEMO_ENABLED=false exactly once."
fi

# Read-only checks shared by --open and a second --apply.
exclusion_present() {
  local sink_json
  if ! sink_json="$(gcloud logging sinks describe _Default --project="${PROJECT}" --format=json 2>/dev/null)"; then
    return 1
  fi
  printf '%s' "${sink_json}" | python3 -c '
import json, sys
expected_filter = sys.argv[1]
try:
    data = json.load(sys.stdin)
except Exception:
    sys.exit(1)
if not isinstance(data, dict):
    sys.exit(1)
exclusions = data.get("exclusions")
if not isinstance(exclusions, list):
    sys.exit(1)
for entry in exclusions:
    if isinstance(entry, str):
        parts = entry.split(",filter=", 1)
        if len(parts) != 2 or parts[0] != "name=spatialspec-relay-requests":
            continue
        entry = {"name": "spatialspec-relay-requests", "filter": parts[1]}
    if not isinstance(entry, dict):
        continue
    if entry.get("name") != "spatialspec-relay-requests":
        continue
    if entry.get("disabled", False):
        continue
    if entry.get("filter") != expected_filter:
        continue
    sys.exit(0)
sys.exit(1)
' "${EXPECTED_EXCLUSION_FILTER}"
}

health_is_closed() {
  local body="$1"
  printf '%s' "${body}" | python3 -c '
import json, sys
expected_prompt = "eafd01b1923c39c5"
try:
    data = json.load(sys.stdin)
except Exception:
    sys.exit(1)
if not isinstance(data, dict):
    sys.exit(1)
if data.get("status") != "disabled":
    sys.exit(1)
if data.get("prompt_id") != expected_prompt:
    sys.exit(1)
'
}

close_and_exit() {
  echo "Refusing: $1. Closing the service." >&2
  gcloud run services update "${SERVICE}" --project="${PROJECT}" --region="${REGION}" \
    --update-env-vars=DEMO_ENABLED=false >&2 || \
    echo "CLOSE FAILED: use --invoker-iam-check (relay/RUNBOOK.md, section 1)" >&2
  exit 1
}

if [ "${MODE}" = "open" ]; then
  if [ "${APPLY}" -eq 1 ]; then
    if ! exclusion_present; then
      echo "Refusing: the request-log exclusion is not in place" >&2
      exit 1
    fi
    if ! SERVICE_URL="$(gcloud run services describe "${SERVICE}" --project="${PROJECT}" --region="${REGION}" --format='value(status.url)')"; then
      echo "Refusing: cannot read the service URL" >&2
      exit 1
    fi
    if ! HEALTH_BODY="$(curl -fsS "${SERVICE_URL}/v1/health" 2>/dev/null)"; then
      echo "Refusing: /v1/health is unreachable; keeping the service closed" >&2
      exit 1
    fi
    if ! health_is_closed "${HEALTH_BODY}"; then
      echo "Refusing: the closed relay does not answer disabled with the expected prompt_id" >&2
      exit 1
    fi
  fi
  echo "[open] Run only after the closed deployment and logging checks passed."
  echo "[open] After opening, measure CLIENT_IP_XFF_INDEX before sharing the service URL."
  run gcloud run services update "${SERVICE}" \
    --project="${PROJECT}" \
    --region="${REGION}" \
    --update-env-vars=DEMO_ENABLED=true
  exit 0
fi

ENV_FILE_DISPLAY="${PRIVATE_ENV_FILE:-<PRIVATE_ENV_FILE>}"
IMAGE_TAG="${IMAGE_REPO}:${REVIEWED_SHA:-<reviewed-sha>}"
DIGEST="<digest-from-step-1>"

echo "[plan] service=${SERVICE} project=${PROJECT} region=${REGION}"
echo "[plan] container command: gunicorn --chdir /srv/relay --workers 1 --threads 8 app.main:create_app()"

# 1. Build the image for Cloud Run's architecture and record its digest.
run docker build --platform=linux/amd64 --file "${SCRIPT_DIR}/Dockerfile" --tag "${IMAGE_TAG}" "${REPO_ROOT}"
run docker push "${IMAGE_TAG}"
if [ "${APPLY}" -eq 1 ]; then
  printf '+ docker inspect --format {{index .RepoDigests 0}} %s\n' "${IMAGE_TAG}"
  DIGEST="$(docker inspect --format '{{index .RepoDigests 0}}' "${IMAGE_TAG}" | sed 's/.*@//')"
  if [ -z "${DIGEST}" ]; then
    echo "Refusing: could not read the pushed image digest" >&2
    exit 1
  fi
else
  echo "[dry-run] docker inspect --format '{{index .RepoDigests 0}}' ${IMAGE_TAG}"
  DIGEST="<digest-from-step-1>"
fi

# 2. Service account and project role.
if [ "${APPLY}" -eq 1 ]; then
  if ! gcloud iam service-accounts describe "${SERVICE_ACCOUNT}" --project="${PROJECT}" >/dev/null 2>&1; then
    run gcloud iam service-accounts create "${SERVICE}" \
      --project="${PROJECT}" \
      --display-name="SpatialSpec relay"
  fi
else
  echo "[dry-run] gcloud iam service-accounts describe ${SERVICE_ACCOUNT} --project=${PROJECT} || gcloud iam service-accounts create ${SERVICE} --project=${PROJECT} --display-name=SpatialSpec relay"
fi
run gcloud projects add-iam-policy-binding "${PROJECT}" \
  --member="serviceAccount:${SERVICE_ACCOUNT}" \
  --role="roles/aiplatform.user" \
  --condition=None

# 3. Private bucket, bucket role and the single initial ledger object.
# An existing bucket must belong to this project and keeps its ledger untouched.
if [ "${APPLY}" -eq 1 ]; then
  OWNED_BUCKET="$(gcloud storage buckets list --project="${PROJECT}" --filter="name=${BUCKET}" --format='value(name)' 2>/dev/null | head -n 1 || true)"
  if [ "${OWNED_BUCKET}" = "${BUCKET}" ]; then
    if ! gcloud storage objects describe "gs://${BUCKET}/${LEDGER_OBJECT}" >/dev/null 2>&1; then
      echo "Refusing: bucket ${BUCKET} exists without its ledger; never recreate it at zero" >&2
      exit 1
    fi
    run gcloud storage buckets add-iam-policy-binding "gs://${BUCKET}" \
      --member="serviceAccount:${SERVICE_ACCOUNT}" \
      --role="roles/storage.objectUser"
    echo "[plan] bucket and ledger already exist: kept as they are"
  else
    run gcloud storage buckets create "gs://${BUCKET}" \
      --project="${PROJECT}" \
      --location="${REGION}" \
      --uniform-bucket-level-access \
      --public-access-prevention
    run gcloud storage buckets add-iam-policy-binding "gs://${BUCKET}" \
      --member="serviceAccount:${SERVICE_ACCOUNT}" \
      --role="roles/storage.objectUser"
    LEDGER_INIT="$(mktemp)"
    trap 'rm -f "${LEDGER_INIT}"' EXIT
    printf '{"schema":"spatialspec.ledger/1","day_utc":"%s","day_calls":{"public":0,"judge":0,"ops":0},"calls":{"public":0,"judge":0,"ops":0},"micro_usd":{"public":0,"judge":0,"ops":0},"open":{}}\n' \
      "$(date -u +%Y-%m-%d)" > "${LEDGER_INIT}"
    run gcloud storage cp "${LEDGER_INIT}" "gs://${BUCKET}/${LEDGER_OBJECT}" \
      --if-generation-match=0 \
      --project="${PROJECT}"
  fi
else
  run gcloud storage buckets create "gs://${BUCKET}" \
    --project="${PROJECT}" \
    --location="${REGION}" \
    --uniform-bucket-level-access \
    --public-access-prevention
  run gcloud storage buckets add-iam-policy-binding "gs://${BUCKET}" \
    --member="serviceAccount:${SERVICE_ACCOUNT}" \
    --role="roles/storage.objectUser"
  echo "[dry-run] create initial ledger JSON with the current UTC day"
  echo "[dry-run] gcloud storage cp <initial-ledger.json> gs://${BUCKET}/${LEDGER_OBJECT} --if-generation-match=0 --project=${PROJECT}"
fi

# 4. Exclude request logs BEFORE the first request can be logged (operator included).
if [ "${APPLY}" -eq 1 ] && exclusion_present; then
  echo "[plan] request-log exclusion already in place"
else
  run gcloud logging sinks update _Default \
    --project="${PROJECT}" \
    "--add-exclusion=${LOG_EXCLUSION}"
fi

# 5. Deploy closed (DEMO_ENABLED=false comes from the private env file).
run gcloud run deploy "${SERVICE}" \
  --project="${PROJECT}" \
  --region="${REGION}" \
  --image="${IMAGE_REPO}@${DIGEST}" \
  --service-account="${SERVICE_ACCOUNT}" \
  --no-invoker-iam-check \
  --ingress=all \
  --min=0 \
  --max=1 \
  --concurrency=8 \
  --cpu=1 \
  --memory=512Mi \
  --cpu-boost \
  --timeout=45 \
  --startup-probe=httpGet.path=/startup \
  --env-vars-file="${ENV_FILE_DISPLAY}"

if [ "${APPLY}" -eq 1 ]; then
  printf '+ gcloud run services describe %s --project=%s --region=%s --format=value(status.url)\n' "${SERVICE}" "${PROJECT}" "${REGION}"
  if ! SERVICE_URL="$(gcloud run services describe "${SERVICE}" --project="${PROJECT}" --region="${REGION}" --format='value(status.url)' 2>/dev/null)"; then
    close_and_exit "cannot read the service URL"
  fi
  printf '+ curl -fsS %s/v1/health\n' "${SERVICE_URL}"
  if ! HEALTH_BODY="$(curl -fsS "${SERVICE_URL}/v1/health" 2>/dev/null)"; then
    close_and_exit "/v1/health is unreachable"
  fi
  if ! health_is_closed "${HEALTH_BODY}"; then
    close_and_exit "/v1/health does not report disabled with the expected prompt_id: ${HEALTH_BODY}"
  fi
  printf '+ curl -sS -o /dev/null -w %%{http_code} -X POST %s/v1/propose\n' "${SERVICE_URL}"
  if ! PROPOSE_STATUS="$(curl -sS -o /dev/null -w '%{http_code}' \
    -X POST -H 'Content-Type: application/json' -H 'Content-Length: 2' \
    --data '{}' "${SERVICE_URL}/v1/propose" 2>/dev/null)"; then
    close_and_exit "/v1/propose probe failed"
  fi
  if [ "${PROPOSE_STATUS}" != "503" ]; then
    close_and_exit "closed relay did not answer 503 on /v1/propose (got ${PROPOSE_STATUS})"
  fi
else
  echo "[dry-run] curl -fsS <service-url>/v1/health  # expect status=disabled"
  echo "[dry-run] curl -sS -o /dev/null -w '%{http_code}' -X POST <service-url>/v1/propose  # expect 503"
fi

# 6. Inspect what remains in the logs after the exclusion.
if [ "${APPLY}" -eq 1 ]; then
  if ! run gcloud logging read \
    'resource.type="cloud_run_revision" AND resource.labels.service_name="spatialspec-relay"' \
    --project="${PROJECT}" \
    --limit=20 \
    --freshness=10m; then
    close_and_exit "reading the logs failed"
  fi
else
  run gcloud logging read \
    'resource.type="cloud_run_revision" AND resource.labels.service_name="spatialspec-relay"' \
    --project="${PROJECT}" \
    --limit=20 \
    --freshness=10m
fi

echo "[plan] Closed deployment complete. Open separately with:"
echo "[plan]   relay/deploy.sh --open --apply ${REVIEWED_SHA:-<reviewed-sha>}"
echo "[plan] Then measure CLIENT_IP_XFF_INDEX (zero-based from the right: 0 = rightmost) per RUNBOOK.md before sharing the URL."
