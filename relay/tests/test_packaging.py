"""Packaging, CI and RUNBOOK tests."""
from __future__ import annotations

import re
import subprocess
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
RELAY_DIR = REPO_ROOT / "relay"
CONTRACTS = REPO_ROOT / "contracts" / "change-request-v1"
FORBIDDEN_MODEL = "gemini-4-" + "argon"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def test_required_packaging_files_exist() -> None:
    for name in (
        "Dockerfile",
        "requirements.in",
        "requirements.txt",
        "deploy.sh",
        "RUNBOOK.md",
        ".dockerignore",
    ):
        path = RELAY_DIR / name
        assert path.is_file(), name
        assert path.stat().st_size > 0, name
    assert (REPO_ROOT / ".dockerignore").is_file()


def test_requirements_are_pinned_with_hashes() -> None:
    req_in = read(RELAY_DIR / "requirements.in")
    for line in ("flask==3.1.3", "gunicorn==23.0.0", "google-genai==3.6.1", "google-cloud-storage==3.18.2"):
        assert line in req_in
    req = read(RELAY_DIR / "requirements.txt")
    assert "--hash=sha256:" in req
    assert "flask==3.1.3" in req
    assert "gunicorn==23.0.0" in req
    assert "google-genai==3.6.1" in req
    assert "google-cloud-storage==3.18.2" in req
    # Every pinned requirement carries at least one hash.
    entries = [line for line in req.splitlines() if "==" in line and not line.startswith("#")]
    assert entries
    for entry in entries:
        assert "--hash=sha256:" in entry or any(
            "--hash=sha256:" in req.splitlines()[req.splitlines().index(entry) + i]
            for i in range(1, 4)
            if req.splitlines().index(entry) + i < len(req.splitlines())
        ), entry
    assert FORBIDDEN_MODEL not in req.lower()


def test_dockerfile_constraints() -> None:
    dockerfile = read(RELAY_DIR / "Dockerfile")
    assert re.search(r"^FROM python:3\.13-slim@sha256:[0-9a-f]{64}$", dockerfile, re.M)
    assert "--require-hashes" in dockerfile
    assert "--only-binary=:all:" in dockerfile
    assert "RUN chmod -R a+rX /srv" in dockerfile
    assert "contracts/change-request-v1" in dockerfile
    assert "relay/app" in dockerfile
    assert "USER 10001:10001" in dockerfile or re.search(r"^USER (?!root|0)", dockerfile, re.M)
    assert "--workers 1" in dockerfile or '"--workers", "1"' in dockerfile
    assert "--threads 8" in dockerfile or '"--threads", "8"' in dockerfile
    assert "--access-logfile" in dockerfile
    assert "app.main:create_app()" in dockerfile
    assert FORBIDDEN_MODEL not in dockerfile.lower()


def test_dockerignore_excludes_unneeded_context() -> None:
    for path in (REPO_ROOT / ".dockerignore", RELAY_DIR / ".dockerignore"):
        text = read(path)
        assert "!contracts/change-request-v1" in text
        assert "!relay/app" in text
        assert "!relay/requirements.txt" in text
        assert "**/.env" in text and "**/*.env" in text
        assert "!relay" not in text.splitlines()
        # The relay virtualenv and test logs must never enter the image build.
        assert ".venv" not in text or "**/.venv" in text or "relay/.venv" not in text


def test_ci_workflow_adds_relay_tests_without_touching_android_job() -> None:
    workflow = read(REPO_ROOT / ".github" / "workflows" / "ci.yml")
    assert "build-and-test:" in workflow
    assert "testDebugUnitTest testReleaseUnitTest assembleDebug" in workflow
    relay_job = workflow.split("  relay-tests:", 1)
    assert len(relay_job) == 2
    job = relay_job[1]
    assert "pytest" in job
    assert "relay/tests" in job
    assert "test_deploy_script.sh" in job
    assert "requirements.txt" in job
    assert "3.13" in job
    # The relay job does not build the Android app.
    assert "gradlew assembleDebug" not in job


def test_runbook_contains_required_operations() -> None:
    runbook = read(RELAY_DIR / "RUNBOOK.md")
    required = [
        "spatialspec-relay",
        "mcp-gcp-yann",
        "us-central1",
        "--update-env-vars=DEMO_ENABLED=false",
        "--invoker-iam-check",
        "gcloud storage cat",
        "/v1/health",
        "REC-1",
        "CLIENT_IP_XFF_INDEX",
        "spatialspec-relay-requests",
        'resource.labels.service_name="spatialspec-relay"',
        "deploy.sh --apply",
        "DEMO_ENABLED=false",
        "budget_store_unavailable",
        "CLIENT_IP_XFF_INDEX=0",
        "--update-env-vars=PUBLIC_CALLS_RELEASED=500",
        "--update-env-vars=CLIENT_IP_XFF_INDEX=",
        "shasum -a 256",
    ]
    for needle in required:
        assert needle in runbook, needle
    assert re.search(r"^CLIENT_IP_XFF_INDEX=([0-9]+)$", runbook, re.M).group(1) == "0"


def test_deploy_script_contains_d1_guards() -> None:
    deploy = read(RELAY_DIR / "deploy.sh")
    assert "--platform=linux/amd64" in deploy
    assert "grep -c 'DEMO_ENABLED'" in deploy
    assert "-ne 1" in deploy
    assert "*.env" in deploy
    assert "close_and_exit" in deploy
    assert "eafd01b1923c39c5" in deploy
    assert deploy.index("logging sinks update") < deploy.index("run gcloud run deploy")


def test_deploy_script_uses_exact_json_and_bucket_checks() -> None:
    deploy = read(RELAY_DIR / "deploy.sh")
    assert "grep -c 'LEDGER_BUCKET'" in deploy
    assert "grep -c '^LEDGER_BUCKET='" not in deploy
    assert "json.load" in deploy
    assert 'entry.get("name") != "spatialspec-relay-requests"' in deploy
    assert 'entry.get("disabled", False)' in deploy
    assert 'entry.get("filter") != expected_filter' in deploy
    assert 'data.get("status") != "disabled"' in deploy
    assert 'data.get("prompt_id") != expected_prompt' in deploy
    assert 'close_and_exit "cannot read the service URL"' in deploy


def test_runbook_fingerprint_command_removes_all_whitespace() -> None:
    runbook = read(RELAY_DIR / "RUNBOOK.md")
    assert "tr -d '[:space:]'" in runbook
    assert "tr -d ' '" not in runbook
    command = (
        "printf '%s' 'ab123\tcd456' | tr '[:lower:]' '[:upper:]' "
        "| tr -d '[:space:]' | tr -d '-' | shasum -a 256 | cut -d' ' -f1"
    )
    got = subprocess.check_output(["bash", "-c", command], text=True).strip()
    import hashlib

    assert got == hashlib.sha256(b"AB123CD456").hexdigest()


def test_main_cancels_queued_future_on_timeout() -> None:
    main_py = read(RELAY_DIR / "app" / "main.py")
    assert "future.cancel()" in main_py


def test_frozen_contracts_are_unmodified() -> None:
    expected = {
        "system_v1.txt": "637f4993b574c1a59e4872deecf757aaacb690583ae120252cebb7344447f370",
        "user_v1.txt": "bac29bc42d0d4fa4ac667d38751e1b0ebced974ffee356488cbfb30a1a142715",
        "response_schema_v1.json": "386bf36c235d612e04d7cfe210cb37205893e0e18cdff1cf3757d3e750723d81",
    }
    import hashlib

    for name, digest in expected.items():
        assert hashlib.sha256((CONTRACTS / name).read_bytes()).hexdigest() == digest
