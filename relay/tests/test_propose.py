"""End-to-end HTTP service tests for POST /v1/propose, /v1/health and /startup."""
from __future__ import annotations

import hashlib
import json
import threading
import time
from concurrent.futures import ThreadPoolExecutor

import pytest

from app import config, main, model_client, prompt
from app.ledger import LIMITS, RESERVE, new_document
from relay_helpers import (
    DAY,
    EXAMPLE_BODY,
    JUDGE_CODE,
    LOG_KEYS,
    NOW,
    OPS_CODE,
    VALID_MODEL_OUTPUT,
    XFF,
    XFF_OTHER,
    FakeClock,
    FakeModel,
    FakeStorage,
    build_harness,
    compact_body,
    headers,
    make_env,
    wsgi_call,
)

ERROR_KEYS = {"schema", "error", "request_id", "retry_after_s"}


def log_lines(capsys) -> list[dict]:
    out = capsys.readouterr()
    lines = [line for line in out.out.splitlines() if line.strip()]
    return [json.loads(line) for line in lines]


def assert_error_response(resp, status: int, code: str) -> dict:
    assert resp.status_code == status
    data = resp.get_json()
    assert set(data.keys()) == ERROR_KEYS
    assert data["schema"] == "spatialspec.error/1"
    assert data["error"] == code
    assert isinstance(data["request_id"], str) and len(data["request_id"]) == 32
    assert data["retry_after_s"] is None or isinstance(data["retry_after_s"], int)
    return data


def test_success_full_response_settlement_and_log(capsys) -> None:
    events = []
    harness = build_harness()
    original_write = harness.storage.write

    def recording_write(text, generation):
        parsed = json.loads(text)
        events.append("settle" if not parsed["open"] else "reserve")
        return original_write(text, generation)

    harness.storage.write = recording_write  # type: ignore[method-assign]

    def handler(model_input):
        events.append("model")
        return FakeModel._default(model_input)

    harness.model.handler = handler  # type: ignore[assignment]
    response = harness.post()
    assert response.status_code == 200
    data = response.get_json()
    assert set(data.keys()) == {
        "schema",
        "request_id",
        "prompt_id",
        "model",
        "latency_ms",
        "usage",
        "finish_reason",
        "model_input",
        "model_output",
    }
    assert data["schema"] == "spatialspec.propose.response/1"
    assert len(data["request_id"]) == 32
    int(data["request_id"], 16)
    assert data["prompt_id"] == "eafd01b1923c39c5"
    assert data["model"] == {
        "requested": "gemini-4-neon",
        "version": "gemini-4-neon",
        "thinking_level": "LOW",
        "location": "global",
    }
    assert isinstance(data["latency_ms"], int) and data["latency_ms"] >= 0
    assert data["usage"] == {
        "prompt_tokens": 1985,
        "output_tokens": 171,
        "thoughts_tokens": 1630,
        "cost_micro_usd": 32970,
    }
    assert data["finish_reason"] == "STOP"
    expected_input = prompt.format_user_prompt(
        EXAMPLE_BODY["sentence"], 2, {"width": 1560, "depth": 930}
    )
    assert data["model_input"] == expected_input
    assert data["model_input"] == (prompt.CONTRACTS_DIR / "user_example_l2.txt").read_text(encoding="utf-8")
    assert data["model_output"] == VALID_MODEL_OUTPUT
    assert harness.model.calls == [expected_input]
    # Order: reservation, model call, settlement.
    assert events == ["reserve", "model", "settle"]

    doc = harness.storage.peek()
    assert doc["calls"] == {"public": 1, "judge": 0, "ops": 0}
    assert doc["day_calls"] == {"public": 1, "judge": 0, "ops": 0}
    assert doc["micro_usd"] == {"public": 32970, "judge": 0, "ops": 0}
    assert doc["open"] == {}
    assert harness.storage.writes == 2
    assert harness.storage.written_docs[0]["open"][data["request_id"]] == {
        "class": "public",
        "micro_usd": RESERVE,
        "at": NOW,
    }
    assert harness.storage.written_docs[1]["open"] == {}

    logs = log_lines(capsys)
    assert len(logs) == 1
    entry = logs[0]
    assert list(entry.keys()) == LOG_KEYS
    assert entry["request_id"] == data["request_id"]
    assert entry["class"] == "public"
    assert entry["outcome"] == "ok"
    assert entry["http_status"] == 200
    assert isinstance(entry["latency_ms"], int) and entry["latency_ms"] >= 0
    assert entry["prompt_tokens"] == 1985
    assert entry["output_tokens"] == 171
    assert entry["thoughts_tokens"] == 1630
    assert entry["cost_micro_usd"] == 32970
    assert entry["design_level"] == 2
    assert entry["sentence_len"] == len(EXAMPLE_BODY["sentence"])
    assert entry["finish_reason"] == "STOP"
    assert entry["model_version"] == "gemini-4-neon"
    assert entry["prompt_id"] == "eafd01b1923c39c5"
    assert entry["revision"] == "rev-test"
    assert entry["ts"].endswith("Z")


def test_startup_and_health_routes(capsys) -> None:
    harness = build_harness()
    # /startup never reads the ledger and never calls the model.
    response = harness.get("/startup")
    assert response.status_code == 200
    data = response.get_json()
    assert data == {
        "schema": "spatialspec.startup/1",
        "status": "ok",
        "prompt_id": "eafd01b1923c39c5",
        "model": "gemini-4-neon",
    }
    assert harness.storage.reads == 0
    assert harness.model.calls == []
    assert harness.get("/healthz").status_code == 404

    # /v1/health reads the ledger once, then caches for 30 seconds.
    response = harness.get("/v1/health")
    assert response.status_code == 200
    health = response.get_json()
    assert health == {
        "schema": "spatialspec.health/1",
        "status": "ok",
        "prompt_id": "eafd01b1923c39c5",
        "model": "gemini-4-neon",
    }
    assert set(health.keys()) == {"schema", "status", "prompt_id", "model"}
    assert harness.storage.reads == 1
    assert harness.model.calls == []
    harness.get("/v1/health")
    assert harness.storage.reads == 1
    harness.clock.advance(29)
    harness.get("/v1/health")
    assert harness.storage.reads == 1
    harness.clock.advance(2)
    harness.get("/v1/health")
    assert harness.storage.reads == 2
    assert harness.model.calls == []

    def set_doc(mutator):
        doc = harness.storage.peek()
        mutator(doc)
        with harness.storage._lock:
            harness.storage.text = json.dumps(doc, separators=(",", ":"))
            harness.storage.generation += 1

    set_doc(lambda d: d["day_calls"].__setitem__("public", 100))
    harness.clock.advance(31)
    assert harness.get("/v1/health").get_json()["status"] == "quota_day"
    set_doc(lambda d: d["calls"].__setitem__("public", 200))
    harness.clock.advance(31)
    assert harness.get("/v1/health").get_json()["status"] == "quota_total"
    harness.clock.advance(31)
    with harness.storage._lock:
        harness.storage.text = "{broken"
    assert harness.get("/v1/health").get_json()["status"] == "degraded"
    assert harness.model.calls == []
    assert harness.storage.writes == 0
    log_lines(capsys)


def test_health_disabled_does_not_read_ledger() -> None:
    env = make_env(DEMO_ENABLED="false")
    harness = build_harness(env=env)
    assert harness.get("/startup").status_code == 200
    response = harness.get("/v1/health")
    assert response.status_code == 200
    assert response.get_json()["status"] == "disabled"
    assert harness.storage.reads == 0
    assert harness.model.calls == []

    missing = build_harness(storage=FakeStorage(None))
    assert missing.get("/v1/health").get_json()["status"] == "degraded"
    assert missing.model.calls == []


def test_too_large_is_not_read() -> None:
    harness = build_harness()
    body = compact_body()
    # Content-Length above 2048: 413 without touching the body.
    status, _hdrs, payload, stream = wsgi_call(
        harness.app,
        "POST",
        "/v1/propose",
        req_headers=headers(),
        body=body,
        content_length="2049",
        explode_input=True,
    )
    assert status == 413
    assert json.loads(payload)["error"] == "too_large"
    assert stream.read_called is False

    # Missing Content-Length: 413 without reading the body.
    status, _hdrs, payload, stream = wsgi_call(
        harness.app,
        "POST",
        "/v1/propose",
        req_headers=headers(),
        body=body,
        content_length=None,
        explode_input=True,
    )
    assert status == 413
    assert json.loads(payload)["error"] == "too_large"
    assert stream.read_called is False

    # Content-Type precedes Content-Length.
    status, _hdrs, payload, stream = wsgi_call(
        harness.app,
        "POST",
        "/v1/propose",
        req_headers=headers(content_type="text/plain"),
        body=body,
        content_length="4096",
        explode_input=True,
    )
    assert status == 415
    assert json.loads(payload)["error"] == "bad_type"
    assert stream.read_called is False
    assert harness.model.calls == []
    assert harness.storage.reads == 0
    assert harness.storage.writes == 0


def test_huge_content_length_is_413_too_large(capsys) -> None:
    harness = build_harness()
    huge = "9" * 5000
    status, _headers, payload, stream = wsgi_call(
        harness.app,
        "POST",
        "/v1/propose",
        req_headers=headers(),
        body=compact_body(),
        content_length=huge,
        explode_input=True,
    )
    assert status == 413
    assert json.loads(payload)["error"] == "too_large"
    assert stream.read_called is False
    assert harness.model.calls == []
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "too_large"
    assert logs[-1]["http_status"] == 413

    response = harness.client.post(
        "/v1/propose",
        data=b"{}",
        environ_overrides={"CONTENT_LENGTH": huge, "CONTENT_TYPE": "application/json"},
    )
    assert response.status_code == 413
    assert response.get_json()["error"] == "too_large"
    assert harness.model.calls == []


def test_closed_by_default(capsys) -> None:
    env = make_env()
    del env["DEMO_ENABLED"]
    harness = build_harness(env=env)
    response = harness.post()
    data = assert_error_response(response, 503, "demo_disabled")
    assert data["retry_after_s"] is None
    assert harness.model.calls == []
    assert harness.storage.reads == 0
    assert harness.storage.writes == 0
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "demo_disabled"
    assert logs[-1]["http_status"] == 503

    # Only the exact value "true" opens the relay.
    for value in ("false", "TRUE", "1", "yes"):
        env2 = make_env(DEMO_ENABLED=value)
        h2 = build_harness(env=env2)
        assert_error_response(h2.post(), 503, "demo_disabled")
        assert h2.model.calls == []
        log_lines(capsys)

    # Disabled still checks size/type before the switch; body is not read.
    status, _h, payload, stream = wsgi_call(
        harness.app,
        "POST",
        "/v1/propose",
        req_headers=headers(),
        body=compact_body(),
        content_length="2049",
        explode_input=True,
    )
    assert status == 413 and json.loads(payload)["error"] == "too_large"
    assert stream.read_called is False
    status, _h, payload, stream = wsgi_call(
        harness.app,
        "POST",
        "/v1/propose",
        req_headers=headers(),
        body=compact_body(),
        explode_input=True,
    )
    assert status == 503 and json.loads(payload)["error"] == "demo_disabled"
    assert stream.read_called is False
    log_lines(capsys)


def test_request_validation_refusals(capsys) -> None:
    cases = []
    cases.append((b"{", 400, "bad_request"))
    body = compact_body()
    cases.append((body.replace(b'"design_level":2', b'"design_level":true'), 400, "bad_request"))
    cases.append((body.replace(b'"schema":"spatialspec.propose.request/1"', b'"schema":NaN'), 400, "bad_request"))
    cases.append((b'{"a":1,"a":2}', 400, "bad_request"))
    cases.append((b'{"a":1,"\\u0061":2}', 400, "bad_request"))
    bad_geo = json.loads(body)
    bad_geo["parts"][0]["center_mm"][1] = -160.5
    cases.append((compact_body(bad_geo), 400, "bad_request"))
    bad_sentence = json.loads(body)
    bad_sentence["sentence"] = "double  space in sentence"
    cases.append((compact_body(bad_sentence), 400, "bad_sentence"))
    bad_rule = json.loads(body)
    bad_rule["rules"][0]["min_gap_mm"] = 31
    cases.append((compact_body(bad_rule), 400, "bad_request"))
    extra = json.loads(body)
    extra["extra"] = 1
    cases.append((compact_body(extra), 400, "bad_request"))
    for raw, status, code in cases:
        harness = build_harness()
        response = harness.post(raw=raw)
        assert_error_response(response, status, code)
        assert harness.model.calls == []
        assert harness.storage.reads == 0
        assert harness.storage.writes == 0
        log_lines(capsys)

    harness = build_harness()
    response = harness.post(content_type="text/plain")
    assert_error_response(response, 415, "bad_type")
    status, _h, payload, _s = wsgi_call(
        harness.app,
        "POST",
        "/v1/propose",
        req_headers={k: v for k, v in headers().items() if k != "Content-Type"},
        body=compact_body(),
    )
    assert status == 415 and json.loads(payload)["error"] == "bad_type"
    assert harness.model.calls == []
    assert harness.storage.reads == 0


def test_judge_codes_bad_code_flow_and_constant_time(capsys) -> None:
    harness = build_harness()
    wrong_code = "ZZZZZ-LEAK9"
    for i in range(5):
        response = harness.post(code=wrong_code, xff=f"10.0.{i}.1, 203.0.113.9, 169.254.0.1")
        assert_error_response(response, 403, "bad_judge_code")
    assert harness.model.calls == []
    assert harness.storage.reads == 0
    assert harness.storage.writes == 0
    logs = log_lines(capsys)
    assert [e["outcome"] for e in logs] == ["bad_judge_code"] * 5
    # Sixth request with any code is 429 before comparison.
    response = harness.post(code=JUDGE_CODE)
    data = assert_error_response(response, 429, "rate_limited")
    assert data["retry_after_s"] >= 1
    assert response.headers.get("Retry-After") == str(data["retry_after_s"])
    assert harness.model.calls == []
    assert harness.storage.reads == 0
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "rate_limited"
    # Public share from the same address stays open.
    response = harness.post()
    assert response.status_code == 200
    assert len(harness.model.calls) == 1
    logs = log_lines(capsys)
    assert logs[-1]["class"] == "public"
    assert logs[-1]["outcome"] == "ok"
    assert wrong_code not in json.dumps(logs)
    assert JUDGE_CODE not in json.dumps(logs)
    assert wrong_code not in harness.storage.text


def test_public_exhausted_judge_still_served(capsys) -> None:
    doc = new_document(DAY)
    doc["calls"]["public"] = 500
    doc["day_calls"]["public"] = 100
    harness = build_harness(doc=doc)
    response = harness.post(code=JUDGE_CODE)
    assert response.status_code == 200
    assert len(harness.model.calls) == 1
    final = harness.storage.peek()
    assert final["calls"]["judge"] == 1
    assert final["calls"]["public"] == 500
    logs = log_lines(capsys)
    assert logs[-1]["class"] == "judge"
    assert logs[-1]["outcome"] == "ok"
    # Public is exhausted.
    assert_error_response(harness.post(), 429, "quota_total")


def test_ops_code_has_no_address_limit(capsys) -> None:
    harness = build_harness()
    for _ in range(16):
        response = harness.post(code=OPS_CODE)
        assert response.status_code == 200
    assert len(harness.model.calls) == 16
    final = harness.storage.peek()
    assert final["calls"]["ops"] == 16
    assert final["calls"]["public"] == 0
    logs = log_lines(capsys)
    assert all(entry["class"] == "ops" and entry["outcome"] == "ok" for entry in logs)


def test_rate_limited_public_retry_after(capsys) -> None:
    harness = build_harness()
    for i in range(5):
        assert harness.post().status_code == 200
    assert len(harness.model.calls) == 5
    response = harness.post()
    data = assert_error_response(response, 429, "rate_limited")
    assert data["retry_after_s"] >= 1
    assert response.headers.get("Retry-After") == str(data["retry_after_s"])
    assert len(harness.model.calls) == 5
    assert harness.storage.peek()["calls"]["public"] == 5
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "rate_limited"
    assert logs[-1]["class"] == "public"
    harness.clock.advance(601)
    assert harness.post().status_code == 200
    assert harness.storage.peek()["calls"]["public"] == 6
    log_lines(capsys)


def test_quota_total_and_quota_day(capsys) -> None:
    # Call cap.
    doc = new_document(DAY)
    doc["calls"]["public"] = 500
    harness = build_harness(doc=doc)
    response = harness.post()
    data = assert_error_response(response, 429, "quota_total")
    assert data["retry_after_s"] is None
    assert "Retry-After" not in response.headers
    assert harness.model.calls == []
    assert harness.storage.writes == 0
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "quota_total"

    # Money cap primes over remaining calls.
    doc = new_document(DAY)
    doc["calls"]["public"] = 1
    doc["day_calls"]["public"] = 1
    doc["micro_usd"]["public"] = LIMITS["public"][1] - RESERVE + 1
    harness = build_harness(doc=doc)
    assert_error_response(harness.post(), 429, "quota_total")
    assert harness.model.calls == []
    log_lines(capsys)

    # Public day cap.
    doc = new_document(DAY)
    doc["calls"]["public"] = 100
    doc["day_calls"]["public"] = 100
    harness = build_harness(doc=doc)
    assert_error_response(harness.post(), 429, "quota_day")
    assert harness.model.calls == []
    assert harness.storage.writes == 0
    log_lines(capsys)

    # Global day cap (150 across classes).
    doc = new_document(DAY)
    doc["calls"]["judge"] = 100
    doc["calls"]["public"] = 50
    doc["day_calls"]["judge"] = 100
    doc["day_calls"]["public"] = 50
    harness = build_harness(doc=doc)
    assert_error_response(harness.post(), 429, "quota_day")
    assert harness.model.calls == []
    log_lines(capsys)

    # PUBLIC_CALLS_RELEASED limits the public share.
    env = make_env(PUBLIC_CALLS_RELEASED="1")
    harness = build_harness(env=env)
    assert harness.post().status_code == 200
    assert_error_response(harness.post(), 429, "quota_total")
    assert len(harness.model.calls) == 1
    log_lines(capsys)


def test_budget_store_unavailable_paths(capsys) -> None:
    # Missing object: fail closed, never recreate at zero.
    harness = build_harness(storage=FakeStorage(None))
    assert_error_response(harness.post(), 503, "budget_store_unavailable")
    assert harness.storage.writes == 0
    assert harness.storage.reads == 1
    assert harness.model.calls == []
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "budget_store_unavailable"

    # Corrupt object: fail closed.
    harness = build_harness(storage=FakeStorage(new_document(DAY)))
    harness.storage.text = "{broken"
    harness.storage.generation = 9
    assert_error_response(harness.post(), 503, "budget_store_unavailable")
    assert harness.storage.writes == 0
    assert harness.storage.reads == 1
    assert harness.model.calls == []
    log_lines(capsys)

    # Unreachable after five attempts: fail closed.
    harness = build_harness()
    harness.storage.read_failures_remaining = 100
    assert_error_response(harness.post(), 503, "budget_store_unavailable")
    assert harness.storage.reads == 5
    assert harness.storage.writes == 0
    assert harness.model.calls == []
    log_lines(capsys)


def test_settlement_failure_still_responds(capsys) -> None:
    harness = build_harness()
    harness.storage.write_fail_after = 1  # reserve succeeds, settlement fails
    response = harness.post()
    assert response.status_code == 200
    data = response.get_json()
    assert data["usage"]["cost_micro_usd"] == 32970
    assert len(harness.model.calls) == 1
    doc = harness.storage.peek()
    assert doc["calls"]["public"] == 1
    assert doc["micro_usd"]["public"] == 0
    assert list(doc["open"].keys()) == [data["request_id"]]
    assert doc["open"][data["request_id"]]["micro_usd"] == RESERVE
    assert harness.storage.writes == 6  # 1 reservation + 5 settlement attempts
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "ok"
    assert logs[-1]["cost_micro_usd"] == 32970


def test_canary_failure_is_internal(capsys, monkeypatch: pytest.MonkeyPatch) -> None:
    harness = build_harness()
    monkeypatch.setattr(
        prompt,
        "canary_skeleton",
        lambda system_text, level: (
            "skeleton",
            [{"pattern": "CLEAR", "match": "CLEAR", "start": 0, "kind": "word"}],
        ),
    )
    response = harness.post()
    assert_error_response(response, 500, "internal")
    assert harness.model.calls == []
    assert harness.storage.reads == 0
    assert harness.storage.writes == 0
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "canary_failed"
    assert logs[-1]["http_status"] == 500


def test_internal_exception_returns_500(capsys, monkeypatch: pytest.MonkeyPatch) -> None:
    harness = build_harness()
    monkeypatch.setattr(
        prompt, "format_user_prompt", lambda *a, **k: (_ for _ in ()).throw(RuntimeError("SECRET"))
    )
    response = harness.post()
    assert_error_response(response, 500, "internal")
    assert harness.model.calls == []
    assert harness.storage.reads == 0
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "internal"


def test_model_api_error_costs_zero_and_no_retry(capsys) -> None:
    harness = build_harness(model_handler=lambda _s: model_client.VertexApiError())
    response = harness.post()
    assert_error_response(response, 502, "upstream_error")
    assert len(harness.model.calls) == 1
    doc = harness.storage.peek()
    assert doc["calls"]["public"] == 1
    assert doc["day_calls"]["public"] == 1
    assert doc["micro_usd"]["public"] == 0
    assert doc["open"] == {}
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "upstream_error"
    assert logs[-1]["cost_micro_usd"] == 0
    assert logs[-1]["prompt_tokens"] is None


def test_model_unknown_error_costs_reserve(capsys) -> None:
    harness = build_harness(model_handler=lambda _s: RuntimeError("boom"))
    response = harness.post()
    assert_error_response(response, 502, "upstream_error")
    assert len(harness.model.calls) == 1
    doc = harness.storage.peek()
    assert doc["micro_usd"]["public"] == RESERVE
    assert doc["open"] == {}
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "upstream_error"
    assert logs[-1]["cost_micro_usd"] == RESERVE


def test_model_timeout_costs_reserve_and_returns_504(capsys) -> None:
    def slow(_model_input):
        time.sleep(0.05)
        return FakeModel._default(_model_input)

    harness = build_harness(model_handler=slow, model_timeout_s=0.01)
    response = harness.post()
    assert_error_response(response, 504, "upstream_timeout")
    assert len(harness.model.calls) == 1
    doc = harness.storage.peek()
    assert doc["calls"]["public"] == 1
    assert doc["micro_usd"]["public"] == RESERVE
    assert doc["open"] == {}
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "upstream_timeout"
    assert logs[-1]["cost_micro_usd"] == RESERVE
    assert logs[-1]["finish_reason"] is None


def test_timeout_cancels_queued_future(capsys) -> None:
    gate = threading.Event()
    blocker_started = threading.Event()
    executor = ThreadPoolExecutor(max_workers=1)

    def blocker():
        blocker_started.set()
        gate.wait(5)

    executor.submit(blocker)
    assert blocker_started.wait(2)
    model = FakeModel()
    storage = FakeStorage(new_document(DAY))
    from app.ledger import GcsLedger

    app = main.create_app(
        make_env(),
        model_client=model,
        ledger=GcsLedger(storage=storage, sleep_fn=lambda _s: None),
        clock=FakeClock(),
        executor=executor,
        model_timeout_s=0.02,
        revision="rev-test",
    )
    response = app.test_client().post(
        "/v1/propose", data=compact_body(), headers=headers()
    )
    assert response.status_code == 504
    assert response.get_json()["error"] == "upstream_timeout"
    gate.set()
    executor.shutdown(wait=True)
    # The queued call was cancelled and never sent to the model.
    assert model.calls == []
    assert storage.peek()["micro_usd"]["public"] == RESERVE
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "upstream_timeout"


def test_model_missing_tokens_falls_back_to_reserve(capsys) -> None:
    harness = build_harness(
        model_handler=lambda _s: model_client.ModelResponse(
            VALID_MODEL_OUTPUT, "STOP", "gemini-4-neon", None, None, None
        )
    )
    response = harness.post()
    assert response.status_code == 200
    data = response.get_json()
    assert data["usage"] == {
        "prompt_tokens": 0,
        "output_tokens": 0,
        "thoughts_tokens": 0,
        "cost_micro_usd": RESERVE,
    }
    assert harness.storage.peek()["micro_usd"]["public"] == RESERVE
    logs = log_lines(capsys)
    assert logs[-1]["cost_micro_usd"] == RESERVE


@pytest.mark.parametrize(
    "text,finish,version",
    [
        (VALID_MODEL_OUTPUT, "MAX_TOKENS", "gemini-4-neon"),
        (VALID_MODEL_OUTPUT, "SAFETY", "gemini-4-neon"),
        (VALID_MODEL_OUTPUT, "STOP", "gemini-4-other"),
        (VALID_MODEL_OUTPUT, "STOP", ""),
        ("not json", "STOP", "gemini-4-neon"),
        ("[]", "STOP", "gemini-4-neon"),
        ('{"a":NaN}', "STOP", "gemini-4-neon"),
        ('{"a":"' + "x" * 9000 + '"}', "STOP", "gemini-4-neon"),
    ],
)
def test_model_output_invalid_still_settles_actual_cost(
    capsys, text: str, finish: str, version: str
) -> None:
    harness = build_harness(
        model_handler=lambda _s: model_client.ModelResponse(
            text, finish, version, 1985, 171, 1630
        )
    )
    response = harness.post()
    assert_error_response(response, 502, "model_output_invalid")
    assert len(harness.model.calls) == 1
    doc = harness.storage.peek()
    assert doc["calls"]["public"] == 1
    assert doc["micro_usd"]["public"] == 32970
    assert doc["open"] == {}
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "model_output_invalid"
    assert logs[-1]["cost_micro_usd"] == 32970
    assert logs[-1]["finish_reason"] == finish


def test_order_of_checks(capsys, monkeypatch: pytest.MonkeyPatch) -> None:
    # Step 1 before step 2: bad content type with demo disabled -> 415.
    env = make_env(DEMO_ENABLED="false")
    harness = build_harness(env=env)
    response = harness.post(content_type="text/plain")
    assert_error_response(response, 415, "bad_type")
    # Step 2 before step 3: demo disabled with a bad judge code -> 503.
    response = harness.post(code="WRONG-CODE1")
    assert_error_response(response, 503, "demo_disabled")
    assert harness.storage.reads == 0
    log_lines(capsys)

    # Step 3 before step 5: bad code with malformed JSON -> 403.
    harness = build_harness()
    response = harness.post(code="WRONG-CODE1", raw=b"{")
    assert_error_response(response, 403, "bad_judge_code")
    assert harness.storage.reads == 0
    log_lines(capsys)

    # Step 4 before step 5: rate limited address with malformed JSON -> 429.
    harness = build_harness()
    for _ in range(5):
        assert harness.post().status_code == 200
    response = harness.post(raw=b"{")
    assert_error_response(response, 429, "rate_limited")
    assert len(harness.model.calls) == 5
    assert harness.storage.peek()["calls"]["public"] == 5
    log_lines(capsys)

    # Step 5 before step 7: invalid body while quota is exhausted -> 400.
    doc = new_document(DAY)
    doc["calls"]["public"] = 500
    harness = build_harness(doc=doc)
    response = harness.post(raw=b"{")
    assert_error_response(response, 400, "bad_request")
    assert harness.storage.reads == 0
    assert harness.model.calls == []
    log_lines(capsys)

    # Step 6 before step 7: canary failure while quota is exhausted -> 500.
    harness = build_harness(doc=json.loads(json.dumps(doc)))
    monkeypatch.setattr(
        prompt,
        "canary_skeleton",
        lambda system_text, level: ("s", [{"pattern": "CLEAR"}]),
    )
    response = harness.post()
    assert_error_response(response, 500, "internal")
    assert harness.storage.reads == 0
    assert harness.model.calls == []
    logs = log_lines(capsys)
    assert logs[-1]["outcome"] == "canary_failed"
    monkeypatch.undo()

    # Step 7 before step 8: quota refusal never calls the model.
    doc = new_document(DAY)
    doc["calls"]["public"] = 500
    harness = build_harness(doc=doc, model_handler=lambda _s: RuntimeError("should not run"))
    response = harness.post()
    assert_error_response(response, 429, "quota_total")
    assert harness.model.calls == []
    assert harness.storage.reads == 1
    assert harness.storage.writes == 0
    log_lines(capsys)


def test_startup_refuses_other_prompt(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setattr(prompt, "PROMPT_ID", "deadbeefdeadbeef")
    with pytest.raises(config.ConfigError):
        main.create_app(make_env(), model_client=FakeModel(), ledger=None)
    monkeypatch.undo()

    monkeypatch.setattr(
        prompt, "check_contracts", lambda: {"prompt_id": "deadbeefdeadbeef"}
    )
    with pytest.raises(config.ConfigError):
        main.create_app(make_env(), model_client=FakeModel(), ledger=None)
