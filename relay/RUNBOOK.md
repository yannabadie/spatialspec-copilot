# SpatialSpec Relay Runbook

Service: `spatialspec-relay` — project `mcp-gcp-yann` — region `us-central1` — model `gemini-4-neon` (global Vertex AI endpoint).
Production URL: `https://spatialspec-relay-cctvcfzcqq-uc.a.run.app`.
Prompt id: `eafd01b1923c39c5`. Ledger bucket/object: private bucket (`LEDGER_BUCKET`), single object `ledger-v1.json`.

Everything in this runbook is fail-closed. Do not deploy, open or change anything with `gcloud` until the exact commit has passed a security review and the project owner has approved the operation.

## Current deployment

State on 23 December 2026:

- **Live revision**: `spatialspec-relay-00002-qqt`, deployed closed, checked, then opened in a separate command on 22 December 2026. `GET /v1/health` answers `status=ok` with prompt id `eafd01b1923c39c5`.
- **Source**: the revision was built before the app and relay branches were merged. It differs from this repository in two ways. First, `contracts/change-request-v1/length_cases.json` and its pinned SHA-256 in `relay/app/prompt.py`: that file holds test sentences for the on-device length reader, and the relay hashes it at start-up and never sends it to the model. Second, the wording of some comments in `relay/app/` and of eight internal error messages in `prompt.py`, which the relay never returns to a caller. The prompt files and `prompt_id` are identical, so no redeployment is needed.
- **Request logs**: 15 entries, all from the minute after deployment (18:35:36 to 18:36:28 UTC on 22 December), and none since. See section 3.1.
- **Client address position**: `CLIENT_IP_XFF_INDEX=0`, checked live, and from another network on 26 December 2026. See section 4.

### Blind acceptance test, 22 December 2026

A set of 30 sentences was sealed before the run and checked against its recorded SHA-256. Each sentence was sent once through this relay with the team code, with no retry. The app's own parser and verifier then judged the stored answers.

| Measure | Required | Measured |
|---|---|---|
| Answers that match the schema | at least 27 of 30 | 30 of 30 |
| Truncated answers (`finish_reason` other than `STOP`) | 0 | 0 of 30 |
| Feasible requests accepted, right parts and axis | at least 15 of 24 | 23 of 24; the model declined the other one |
| Feasible requests accepted on the wrong parts or axis | 0 of 24 | 0 of 24 |
| Infeasible requests accepted | 0 of 6 | 0 of 6 |
| Latency, 95th percentile | at most 30 s | 20.88 s (median 16.46 s, maximum 24.22 s) |
| Cost of one call | at most $0.045 | $0.0445 at most, $0.0302 on average |
| Total cost | at most $1.35 | $0.904971 |

All 30 answers named the right pair of parts and the right axis. During the test the relay wrote 30 `ok` lines, no request log and no sentence.

One limit applies: zero out of six is a small sample, so the true rate could still be as high as 39% (95% upper bound). The app's length reader was corrected twice after the run. On 23 December 2026 the 30 stored answers were judged again with the corrected code, without a new model call: every verdict was the same. The sentences and raw answers are not published.

## 1. Operating gestures

| Gesture | Exact command or rule |
|---|---|
| **Cut the relay** | `gcloud run services update spatialspec-relay --project=mcp-gcp-yann --region=us-central1 --update-env-vars=DEMO_ENABLED=false`. It takes effect once the new revision serves traffic; confirm with `GET /v1/health`, which must answer `disabled`. The delay has not been measured. |
| **Cut another way if the first command fails** | `gcloud run services update spatialspec-relay --project=mcp-gcp-yann --region=us-central1 --invoker-iam-check`. Google then answers 403 to everyone and the app shows `service unreachable`. |
| **Read the spend** | `gcloud storage cat gs://<LEDGER_BUCKET>/ledger-v1.json` (prints the single ledger object; never edit it by hand). |
| **Every day** | `GET /v1/health` — free, no model call, no spending figure. Statuses: `ok`, `disabled`, `quota_day`, `quota_total`, `degraded`. |
| **Every week** | One real call with the team code on `REC-1`, read `model_version` in the log line, then read the Google Cloud credits balance. |
| **Forbidden** | Raising a cap, deleting or recreating the ledger, changing the model, redeploying another image after 1 February 2027. |
| **After the announcement** | `DEMO_ENABLED=false`, then delete the service. The app keeps its full offline mode. |

`disabled` and `degraded` map to `ServiceUnreachable`; `quota_day` maps to `QuotaDay`; `quota_total` maps to `QuotaTotal`. `budget_store_unavailable` on `POST /v1/propose` is the ledger refusing to operate (missing, corrupt or unreachable object): the relay never resets the ledger to zero.

## 2. Environment file (private, outside the repository)

The private environment file (`PRIVATE_ENV_FILE`) is passed to Cloud Run with `--env-vars-file` and is never committed. It contains exactly:

```text
DEMO_ENABLED=false
LEDGER_BUCKET=<private-bucket-name>
OFF_RELAY_SPENT_MICRO_USD=1750000
PUBLIC_CALLS_RELEASED=200
JUDGE_CODE_SHA256=<64 lowercase hex>
OPS_CODE_SHA256=<64 lowercase hex>
CLIENT_IP_XFF_INDEX=0
```

Rules:

- `DEMO_ENABLED` is closed by default; only the exact value `true` opens the relay. The first deployment requires `DEMO_ENABLED=false`; `relay/deploy.sh --apply` refuses a file that mentions `DEMO_ENABLED` more than once or not as the exact line `DEMO_ENABLED=false`.
- The file name must end in `.env` (otherwise `gcloud` parses it as YAML). Its `LEDGER_BUCKET` line must be exactly the bucket used by the deployment (`LEDGER_BUCKET` environment variable, default `spatialspec-relay-ledger`).
- `PUBLIC_CALLS_RELEASED` is `200` at opening, then `500` on 1 February 2027 before 21:00 Paris time.
- Unknown or unreadable values prevent startup. The model, project, region, budgets, timeouts and per-address limits are code constants and no environment variable can raise them.
- `CLIENT_IP_XFF_INDEX` is a zero-based offset counted from the right of `X-Forwarded-For` (`0` = rightmost entry, `1` = second from the right). On a direct `run.app` URL Cloud Run appends one entry, the last, so the value is `0`. Section 4 gives the checks and their results.

### 2.1 Judge and team code fingerprints

`JUDGE_CODE_SHA256` and `OPS_CODE_SHA256` are the SHA-256 of the normalized code: upper-case, dashes and whitespace removed. Compute each one locally (the code itself never leaves the machine). On Linux, replace `shasum -a 256` with `sha256sum`.

```bash
printf '%s' 'xxxxx-xxxxx' | tr '[:lower:]' '[:upper:]' | tr -d '[:space:]' | tr -d '-' | shasum -a 256 | cut -d' ' -f1
```

Startup refuses the SHA-256 of the empty code (`e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855`) and refuses two identical fingerprints. Recompute if the code changes; never paste a fingerprint from an empty clipboard.

## 3. Deploy closed

Dry-run first — it prints the plan and executes zero `gcloud` or `docker` commands:

```bash
relay/deploy.sh
```

Apply only on the reviewed commit (the script refuses when `HEAD` differs from the reviewed SHA, when the git tree is dirty, or when the project is not `mcp-gcp-yann`). Set `REVIEWED_SHA` to the full SHA of that commit first:

```bash
relay/deploy.sh --apply "$REVIEWED_SHA"
```

The script first runs every preflight check (reviewed SHA, clean tree, project, `.env` suffix, `DEMO_ENABLED` mentioned exactly once, bucket matching the environment file). It then:

1. builds the image for `linux/amd64` and pushes it, recording its digest;
2. creates the service account and grants `roles/aiplatform.user` on the project;
3. creates the private bucket with `--uniform-bucket-level-access --public-access-prevention` or reuses an existing bucket of the project, grants `roles/storage.objectUser` on the bucket, and creates `ledger-v1.json` once with `--if-generation-match=0` (an existing bucket whose ledger is missing is refused, never recreated at zero);
4. excludes Cloud Run request logs from the `_Default` sink BEFORE any request is sent;
5. deploys with `DEMO_ENABLED=false`, checks `/v1/health` returns `status=disabled` and `/v1/propose` returns 503, closing the service again if a post-deployment check fails;
6. reads the remaining logs.

Step 4 runs this command:

```bash
gcloud logging sinks update _Default --project=mcp-gcp-yann \
  --add-exclusion='name=spatialspec-relay-requests,filter=resource.type="cloud_run_revision" AND resource.labels.service_name="spatialspec-relay" AND log_id("run.googleapis.com/requests")'
```

`resource.labels.service_name="spatialspec-relay"` scopes the exclusion to this service only.

### 3.1 Wait for the exclusion before opening

A new or repaired exclusion does not act at once. On 22 December 2026 it was in place before the first request, and Cloud Logging still stored 15 request logs from the first minute. Request logs hold the client address, so allow 2 to 5 minutes and prove that they have stopped before running `--open`.

Send a request to the closed relay. It must answer 503; it is free and writes one line of ours:

```bash
curl -sS -o /dev/null -w '%{http_code}\n' -X POST -H 'Content-Type: application/json' --data '{}' https://spatialspec-relay-cctvcfzcqq-uc.a.run.app/v1/propose
```

Wait one minute, then read both logs over the last two minutes:

```bash
gcloud logging read 'resource.type="cloud_run_revision" AND resource.labels.service_name="spatialspec-relay" AND log_id("run.googleapis.com/stdout")' --project=mcp-gcp-yann --freshness=2m --format='value(timestamp)'
gcloud logging read 'resource.type="cloud_run_revision" AND resource.labels.service_name="spatialspec-relay" AND log_id("run.googleapis.com/requests")' --project=mcp-gcp-yann --freshness=2m --format='value(timestamp)'
```

Open only when the first command prints at least one time and the second prints nothing. An empty first command proves nothing: logging may simply be late. Repeat both steps until the result is clear.

Check too that ten test requests leave only our JSON lines in Logging, with no phrase, code, address, hashed address or `User-Agent`.

### 3.2 Repair a disabled or altered exclusion

`--open` answers `the request-log exclusion is not in place` for several causes: the exclusion is missing, disabled or has another filter, Cloud Logging returned the filter in a rewritten form, or the `gcloud` login has expired. The script hides the `gcloud` error, so read the sink yourself:

```bash
gcloud logging sinks describe _Default --project=mcp-gcp-yann --format='json(exclusions)'
```

`relay/deploy.sh --apply` does not repair an exclusion that is disabled or altered: `--add-exclusion` adds a second one with the same name and leaves the first as it is. If the relay is open, cut it first, because request logs are being stored:

```bash
gcloud run services update spatialspec-relay --project=mcp-gcp-yann --region=us-central1 --update-env-vars=DEMO_ENABLED=false
```

Then restore the filter and enable the exclusion. The empty `disabled=` is what turns it back on:

```bash
gcloud logging sinks update _Default --project=mcp-gcp-yann \
  --update-exclusion='name=spatialspec-relay-requests,filter=resource.type="cloud_run_revision" AND resource.labels.service_name="spatialspec-relay" AND log_id("run.googleapis.com/requests"),disabled='
```

Read the sink again, then follow section 3.1 before reopening. The `gcloud` argument parser reads this command as intended, but it has never been run against the live sink, because the exclusion has never needed a repair.

## 4. Open the relay (separate command)

Only after the closed deployment and the logging checks above pass, open in a separate command:

```bash
relay/deploy.sh --open --apply "$REVIEWED_SHA"
```

The script refuses to open when the `spatialspec-relay-requests` exclusion is missing or when `/v1/health` does not answer `status=disabled` with prompt id `eafd01b1923c39c5`. It then updates the service with `DEMO_ENABLED=true`. Before handing the URL to anyone, measure `CLIENT_IP_XFF_INDEX`. These requests reach neither the model nor the ledger:

1. Send six requests with a wrong judge code, each with a different forged `X-Forwarded-For`. The sixth must answer 429; otherwise the selected position is client-controlled.
2. Repeat the same request from another network. It must answer 403; otherwise the selected position is a shared Google server address.

Results for the live revision, `spatialspec-relay-00002-qqt`:

- Check 1 passed on 22 December 2026: five answers `403 bad_judge_code`, then `429 rate_limited` with `retry_after_s=600`. Index `0` cannot be forged by the client.
- Check 2 passed on 26 December 2026: while this address was refused with 429, the same request from a GitHub Actions runner answered 403 twice. Each address has its own limit.

Keep the measured index in `CLIENT_IP_XFF_INDEX` in the private environment file. If it changes, apply it to the service with the single-setting command below (no redeploy needed); `--apply` always redeploys the service closed with `DEMO_ENABLED=false` and requires a later `--open`.

### 4.1 Changing one setting without a full deploy

`relay/deploy.sh --apply` always deploys closed and therefore requires `DEMO_ENABLED=false` in the private file; reopen afterwards with `--open`. For a single setting that does not change the image, update the running service directly.

On 1 February 2027, before 21:00 Paris time, release the full public share of 500 calls:

```bash
gcloud run services update spatialspec-relay --project=mcp-gcp-yann --region=us-central1 --update-env-vars=PUBLIC_CALLS_RELEASED=500
```

If the measured address position changes, set `MEASURED_INDEX` and apply it:

```bash
gcloud run services update spatialspec-relay --project=mcp-gcp-yann --region=us-central1 --update-env-vars=CLIENT_IP_XFF_INDEX="$MEASURED_INDEX"
```

Keep the private environment file in sync with these values so a later reviewed redeploy does not revert them.

## 5. Logs and privacy

- One JSON line per `POST /v1/propose` with exactly these fields: `ts`, `request_id`, `class`, `outcome`, `http_status`, `latency_ms`, `prompt_tokens`, `output_tokens`, `thoughts_tokens`, `cost_micro_usd`, `design_level`, `sentence_len`, `finish_reason`, `model_version`, `prompt_id`, `revision`.
- Never logged: the sentence, the model answer, the judge code, the client address, its hash, or the `User-Agent`. Exceptions log only their class name, never their message.
- gunicorn access log is disabled (`--access-logfile /dev/null`), level `error`.
- The project-wide `_Default` sink exclusion `spatialspec-relay-requests` is mandatory before opening.

## 6. Quotas and failure modes

- The spending cap of $40.00 comes before the number of calls: public 500 calls / $17.25, judges 500 calls / $17.25, team 100 calls / $3.75, plus $1.75 set aside for the tests made before the relay existed. Daily cap 150 calls total, 100 public calls.
- Before each Vertex call the ledger reserves $0.07044 with `if_generation_match`; after the call it settles the actual usage cost ($0 on a Vertex API error, $0.07044 on timeout or unknown error, actual cost on a 200 response or $0.07044 when tokens are missing).
- Missing, corrupt or unreachable ledger: `503 budget_store_unavailable`; the relay never recreates the ledger. Missing or corrupt objects are reported as `degraded` by `GET /v1/health`.
- Vertex errors map to `502 upstream_error`; truncated/blocked/invalid output maps to `502 model_output_invalid`; 35 seconds exceeded maps to `504 upstream_timeout`. There is no hidden retry and no fallback to another model.
- Per-address limits are in memory only and vanish with the instance: public 5 per 10 minutes and 20 per day, judges 15 per 10 minutes, team no address limit, wrong codes 5 per 10 minutes (afterwards requests with a code are refused while the public share stays open).

## 7. Tests

```bash
python -m pytest relay/tests -q
bash relay/tests/test_deploy_script.sh
```

The first command runs 166 tests. CI job `relay-tests` in `.github/workflows/ci.yml` runs both commands on Python 3.13 next to the Android job.
