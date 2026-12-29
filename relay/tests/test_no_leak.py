"""No phrase, judge code, or IP address may leak in logs or error bodies."""
from __future__ import annotations

import json
import time

import pytest

from app import model_client, prompt
from app.ledger import new_document
from relay_helpers import (
    DAY,
    EXAMPLE_BODY,
    JUDGE_CODE,
    LOG_KEYS,
    OPS_CODE,
    VALID_MODEL_OUTPUT,
    FakeModel,
    FakeStorage,
    build_harness,
    compact_body,
    headers,
    make_env,
    wsgi_call,
)

PHRASE_MARKER = "SECRET-PHRASE-7f3a"
CODE_MARKER = "ZZZZZ-7F3A9"
IP_MARKER = "203.0.113.77"
XFF_MARKED = f"198.51.100.1, {IP_MARKER}, 169.254.0.1"
MARKERS = (PHRASE_MARKER, CODE_MARKER, IP_MARKER)


def marked_body() -> dict:
    body = json.loads(compact_body())
    body["sentence"] = f"Give at least 45 mm clearance from the core {PHRASE_MARKER}"
    return body


def assert_no_leak(capsys, response=None, *, expect_error=None) -> list[dict]:
    captured = capsys.readouterr()
    for marker in MARKERS:
        assert marker not in captured.out, f"{marker} leaked to stdout"
        assert marker not in captured.err, f"{marker} leaked to stderr"
    assert captured.err == "", captured.err
    logs = []
    for line in captured.out.splitlines():
        if not line.strip():
            continue
        entry = json.loads(line)
        assert list(entry.keys()) == LOG_KEYS
        for marker in MARKERS:
            assert marker not in json.dumps(entry, ensure_ascii=False)
        logs.append(entry)
    if response is not None:
        text = response.get_data(as_text=True)
        for marker in MARKERS:
            assert marker not in text, f"{marker} leaked in response body"
        if expect_error is not None:
            assert response.status_code in (400, 403, 413, 415, 429, 500, 502, 503, 504)
            data = response.get_json()
            assert data["error"] == expect_error
            assert set(data.keys()) == {"schema", "error", "request_id", "retry_after_s"}
    return logs


def test_no_leak_success_logs_do_not_contain_request_text(capsys) -> None:
    harness = build_harness()
    response = harness.post(body=marked_body(), xff=XFF_MARKED, code=JUDGE_CODE)
    assert response.status_code == 200
    # The 200 body intentionally echoes model_input; logs and storage differ.
    logs = assert_no_leak(capsys)
    assert len(logs) == 1
    assert logs[0]["outcome"] == "ok"
    response_text = response.get_data(as_text=True)
    assert IP_MARKER not in response_text
    assert JUDGE_CODE not in response_text
    assert PHRASE_MARKER not in harness.storage.text
    assert IP_MARKER not in harness.storage.text
    assert JUDGE_CODE not in harness.storage.text


def test_no_leak_bad_sentence(capsys) -> None:
    harness = build_harness()
    body = marked_body()
    body["sentence"] = "double  space " + PHRASE_MARKER
    response = harness.post(body=body, xff=XFF_MARKED, code=CODE_MARKER)
    # The request carried a bad code but validation is after code step:
    # bad code is rejected first with 403; use no code for the bad_sentence path.
    assert response.status_code == 403
    assert response.get_json()["error"] in ("bad_judge_code", "bad_sentence")
    assert_no_leak(capsys, response, expect_error=response.get_json()["error"])

    harness2 = build_harness()
    response2 = harness2.post(body=body, xff=XFF_MARKED)
    assert response2.status_code == 400
    assert response2.get_json()["error"] == "bad_sentence"
    assert_no_leak(capsys, response2, expect_error="bad_sentence")


def test_no_leak_bad_request(capsys) -> None:
    harness = build_harness()
    raw = (
        '{"schema":"spatialspec.propose.request/1","sentence":"'
        + PHRASE_MARKER
        + '","code":"'
        + CODE_MARKER
        + '","ip":"'
        + IP_MARKER
        + '"'
    ).encode()
    response = harness.post(raw=raw, xff=XFF_MARKED)
    assert response.status_code == 400
    assert_no_leak(capsys, response, expect_error="bad_request")


def test_no_leak_bad_judge_code_and_rate_limit(capsys) -> None:
    harness = build_harness()
    for _ in range(5):
        response = harness.post(
            body=marked_body(), xff=XFF_MARKED, code=CODE_MARKER
        )
        assert response.status_code == 403
    assert_no_leak(capsys, response, expect_error="bad_judge_code")

    response = harness.post(body=marked_body(), xff=XFF_MARKED, code=CODE_MARKER)
    assert response.status_code == 429
    assert response.get_json()["error"] == "rate_limited"
    assert_no_leak(capsys, response, expect_error="rate_limited")
    assert CODE_MARKER not in harness.storage.text
    assert IP_MARKER not in harness.storage.text


def test_no_leak_public_rate_limit_and_quotas(capsys) -> None:
    harness = build_harness()
    for _ in range(5):
        assert harness.post(body=marked_body(), xff=XFF_MARKED).status_code == 200
    response = harness.post(body=marked_body(), xff=XFF_MARKED)
    assert response.status_code == 429
    assert response.get_json()["error"] == "rate_limited"
    assert_no_leak(capsys, response, expect_error="rate_limited")

    for field, code in (
        ("day_calls", "quota_day"),
        ("calls", "quota_total"),
    ):
        doc = new_document(DAY)
        if field == "day_calls":
            doc["day_calls"]["public"] = 100
        else:
            doc["calls"]["public"] = 500
        h = build_harness(doc=doc)
        response = h.post(body=marked_body(), xff=XFF_MARKED)
        assert response.status_code == 429
        assert response.get_json()["error"] == code
        assert_no_leak(capsys, response, expect_error=code)


def test_no_leak_budget_store_unavailable_corrupt_document(capsys) -> None:
    storage = FakeStorage(new_document(DAY))
    storage.text = json.dumps(
        {"corrupt": PHRASE_MARKER + CODE_MARKER + IP_MARKER}
    )
    storage.generation = 4
    harness = build_harness(storage=storage)
    response = harness.post(body=marked_body(), xff=XFF_MARKED, code=CODE_MARKER)
    assert response.status_code == 403  # bad code is checked before the ledger
    assert_no_leak(capsys, response, expect_error="bad_judge_code")

    response = harness.post(body=marked_body(), xff=XFF_MARKED)
    assert response.status_code == 503
    assert response.get_json()["error"] == "budget_store_unavailable"
    assert_no_leak(capsys, response, expect_error="budget_store_unavailable")
    assert storage.writes == 0


def test_no_leak_demo_disabled_too_large_bad_type(capsys) -> None:
    env = make_env(DEMO_ENABLED="false")
    harness = build_harness(env=env)
    response = harness.post(body=marked_body(), xff=XFF_MARKED, code=CODE_MARKER)
    assert response.status_code == 503
    assert_no_leak(capsys, response, expect_error="demo_disabled")

    raw = compact_body(marked_body())
    status, _headers, payload, stream = wsgi_call(
        harness.app,
        "POST",
        "/v1/propose",
        req_headers=headers(xff=XFF_MARKED, code=CODE_MARKER),
        body=raw,
        content_length="4096",
        explode_input=True,
    )
    assert status == 413 and json.loads(payload)["error"] == "too_large"
    assert stream.read_called is False
    for marker in MARKERS:
        assert marker not in payload.decode()
    assert_no_leak(capsys)

    harness2 = build_harness()
    response2 = harness2.post(
        body=marked_body(), xff=XFF_MARKED, code=CODE_MARKER, content_type="text/plain"
    )
    assert response2.status_code == 415
    assert_no_leak(capsys, response2, expect_error="bad_type")


def test_no_leak_canary_failed_and_internal_exception(
    capsys, monkeypatch: pytest.MonkeyPatch
) -> None:
    harness = build_harness()
    monkeypatch.setattr(
        prompt,
        "canary_skeleton",
        lambda system_text, level: ("s", [{"pattern": "CLEAR"}]),
    )
    response = harness.post(body=marked_body(), xff=XFF_MARKED, code=CODE_MARKER)
    # Valid public request (no judge code here), canary hits before ledger.
    response = harness.post(body=marked_body(), xff=XFF_MARKED)
    assert response.status_code == 500
    assert response.get_json()["error"] == "internal"
    assert_no_leak(capsys, response, expect_error="internal")
    monkeypatch.undo()

    monkeypatch.setattr(
        prompt,
        "format_user_prompt",
        lambda *a, **k: (_ for _ in ()).throw(
            RuntimeError(PHRASE_MARKER + CODE_MARKER + IP_MARKER)
        ),
    )
    harness2 = build_harness()
    response2 = harness2.post(body=marked_body(), xff=XFF_MARKED)
    assert response2.status_code == 500
    assert response2.get_json()["error"] == "internal"
    assert_no_leak(capsys, response2, expect_error="internal")


def test_no_leak_upstream_errors_and_timeout(capsys) -> None:
    secret = PHRASE_MARKER + CODE_MARKER + IP_MARKER
    harness = build_harness(
        model_handler=lambda _s: model_client.VertexApiError(secret)
    )
    response = harness.post(body=marked_body(), xff=XFF_MARKED, code=CODE_MARKER)
    assert response.status_code == 403  # wrong code marker is rejected first
    assert_no_leak(capsys, response, expect_error="bad_judge_code")

    response = harness.post(body=marked_body(), xff=XFF_MARKED, code=JUDGE_CODE)
    assert response.status_code == 502
    assert response.get_json()["error"] == "upstream_error"
    assert_no_leak(capsys, response, expect_error="upstream_error")

    harness_unknown = build_harness(
        model_handler=lambda _s: RuntimeError(secret)
    )
    response_unknown = harness_unknown.post(
        body=marked_body(), xff=XFF_MARKED, code=JUDGE_CODE
    )
    assert response_unknown.status_code == 502
    assert response_unknown.get_json()["error"] == "upstream_error"
    assert_no_leak(capsys, response_unknown, expect_error="upstream_error")

    def slow(_model_input):
        time.sleep(0.05)
        return FakeModel._default(_model_input)

    harness_timeout = build_harness(model_handler=slow, model_timeout_s=0.01)
    response_timeout = harness_timeout.post(
        body=marked_body(), xff=XFF_MARKED, code=JUDGE_CODE
    )
    assert response_timeout.status_code == 504
    assert response_timeout.get_json()["error"] == "upstream_timeout"
    assert_no_leak(capsys, response_timeout, expect_error="upstream_timeout")


def test_no_leak_model_output_invalid(capsys) -> None:
    leaked_output = (
        PHRASE_MARKER + CODE_MARKER + IP_MARKER + " not json"
    )
    harness = build_harness(
        model_handler=lambda _s: model_client.ModelResponse(
            leaked_output, "STOP", "gemini-4-neon", 1985, 171, 1630
        )
    )
    response = harness.post(body=marked_body(), xff=XFF_MARKED, code=JUDGE_CODE)
    assert response.status_code == 502
    assert response.get_json()["error"] == "model_output_invalid"
    assert_no_leak(capsys, response, expect_error="model_output_invalid")


def test_no_leak_uses_ops_code_without_leaking_it(capsys) -> None:
    harness = build_harness()
    response = harness.post(body=marked_body(), xff=XFF_MARKED, code=OPS_CODE)
    assert response.status_code == 200
    logs = assert_no_leak(capsys)
    assert logs[-1]["class"] == "ops"
    assert OPS_CODE not in harness.storage.text
    assert PHRASE_MARKER not in harness.storage.text
    assert IP_MARKER not in harness.storage.text


def test_logs_only_contain_allowed_fields_on_every_error_path(capsys) -> None:
    # A compact tour across error families verifying one well-formed line each.
    harness = build_harness()
    checks = [
        (harness.post(raw=b"{", xff=XFF_MARKED), "bad_request"),
        (harness.post(content_type="text/plain", xff=XFF_MARKED), "bad_type"),
        (harness.post(code=CODE_MARKER, xff=XFF_MARKED), "bad_judge_code"),
    ]
    for response, code in checks:
        assert response.status_code in (400, 403, 415)
        assert response.get_json()["error"] == code
    logs = assert_no_leak(capsys)
    assert [log["outcome"] for log in logs] == ["bad_request", "bad_type", "bad_judge_code"]
