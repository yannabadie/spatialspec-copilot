"""Vertex model client contract tests."""
from __future__ import annotations

import json
from pathlib import Path

import pytest
from google import genai
from google.genai import types

from app import config, model_client, prompt
from app.model_client import (
    ModelResponse,
    ModelUnavailableError,
    VertexApiError,
    VertexModelClient,
    compute_cost_micro_usd,
    compute_usage,
    validate_model_output,
)

FORBIDDEN_MODEL = "gemini-4-" + "argon"
FORBIDDEN_SAMPLING = "temper" + "ature"
FORBIDDEN_BUDGET = "thinking_" + "budget"
FORBIDDEN_VARIANT = "SET_" + "VARIANT"


class FakeUsage:
    def __init__(self, prompt_tokens=1985, output_tokens=171, thoughts_tokens=1630):
        self.prompt_token_count = prompt_tokens
        self.candidates_token_count = output_tokens
        self.thoughts_token_count = thoughts_tokens


class FakeCandidate:
    def __init__(self, finish_reason):
        self.finish_reason = finish_reason


VALID_TEXT = '{"moves":[],"rules":[],"view":"NONE","assumptions":[],"feasible_claim":true,"explanation":"ok"}'


class FakeResponse:
    def __init__(
        self,
        text=None,
        *,
        finish_reason="STOP",
        model_version="gemini-4-neon",
        usage=None,
    ):
        self._text = VALID_TEXT if text is None else text
        self.candidates = [FakeCandidate(finish_reason)]
        self.model_version = model_version
        self.usage_metadata = FakeUsage() if usage is None else usage

    @property
    def text(self):
        return self._text


class FakeModels:
    def __init__(self, response=None, error=None):
        self.response = response if response is not None else FakeResponse(VALID_TEXT)
        self.error = error
        self.calls = []

    def generate_content(self, *, model, contents, config):
        self.calls.append({"model": model, "contents": contents, "config": config})
        if self.error is not None:
            raise self.error
        return self.response


class FakeSdkClient:
    def __init__(self, response=None, error=None):
        self.models = FakeModels(response, error)


def test_generate_pins_model_and_config() -> None:
    sdk = FakeSdkClient()
    client = VertexModelClient(sdk_client=sdk)
    result = client.generate("the exact user turn")
    assert len(sdk.models.calls) == 1
    call = sdk.models.calls[0]
    assert call["model"] == "gemini-4-neon"
    assert call["contents"] == "the exact user turn"
    cfg = call["config"]
    assert isinstance(cfg, types.GenerateContentConfig)
    assert cfg.system_instruction == prompt.SYSTEM_V1
    assert cfg.response_mime_type == "application/json"
    assert cfg.response_schema == prompt.RESPONSE_SCHEMA_V1
    assert cfg.max_output_tokens == 4096
    assert cfg.candidate_count == 1
    assert cfg.thinking_config.thinking_level == types.ThinkingLevel.LOW
    dumped = cfg.model_dump(exclude_none=True)
    assert FORBIDDEN_SAMPLING not in dumped
    assert FORBIDDEN_BUDGET not in dumped
    assert "temperature" not in dumped
    assert "max_output_tokens" in dumped and dumped["max_output_tokens"] == 4096
    assert result == ModelResponse(
        text=VALID_TEXT,
        finish_reason="STOP",
        model_version="gemini-4-neon",
        prompt_tokens=1985,
        output_tokens=171,
        thoughts_tokens=1630,
    )


def test_client_factory_uses_enterprise_global_and_no_retry(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    captured = {}
    sdk = FakeSdkClient()

    class FakeClient:
        def __init__(self, **kwargs):
            captured.update(kwargs)
            self.models = sdk.models

    monkeypatch.setattr(genai, "Client", FakeClient)
    client = VertexModelClient()
    client.generate("turn")
    assert captured["enterprise"] is True
    assert captured["project"] == "mcp-gcp-yann"
    assert captured["location"] == "global"
    assert "api_key" not in captured
    http_options = captured["http_options"]
    assert isinstance(http_options, types.HttpOptions)
    assert http_options.timeout == 35_000
    assert http_options.retry_options is not None
    assert http_options.retry_options.attempts == 1
    assert sdk.models.calls[0]["model"] == "gemini-4-neon"


def test_api_error_becomes_vertex_api_error_without_message() -> None:
    error = genai.errors.APIError(429, {"error": {"message": "SECRET-UPSTREAM"}})
    client = VertexModelClient(sdk_client=FakeSdkClient(error=error))
    with pytest.raises(VertexApiError) as excinfo:
        client.generate("turn")
    assert str(excinfo.value) == ""
    assert "SECRET-UPSTREAM" not in str(excinfo.value)


def test_transport_error_becomes_model_unavailable_without_message() -> None:
    client = VertexModelClient(sdk_client=FakeSdkClient(error=ConnectionError("SECRET-CONN")))
    with pytest.raises(ModelUnavailableError) as excinfo:
        client.generate("turn")
    assert str(excinfo.value) == ""
    client2 = VertexModelClient(sdk_client=FakeSdkClient(error=ValueError("SECRET-VALUE")))
    with pytest.raises(ModelUnavailableError):
        client2.generate("turn")


def test_blocked_response_without_text_is_returned_as_empty() -> None:
    class BlockedResponse(FakeResponse):
        @property
        def text(self):
            raise ValueError("no text")

    sdk = FakeSdkClient(BlockedResponse(finish_reason="SAFETY"))
    result = VertexModelClient(sdk_client=sdk).generate("turn")
    assert result.text == ""
    assert result.finish_reason == "SAFETY"
    assert validate_model_output(result) is False


def test_output_validation_rules() -> None:
    def resp(text, finish="STOP", version="gemini-4-neon"):
        return ModelResponse(text, finish, version, 1, 1, 0)

    assert validate_model_output(resp(VALID_TEXT)) is True
    assert validate_model_output(resp(VALID_TEXT, finish="MAX_TOKENS")) is False
    assert validate_model_output(resp(VALID_TEXT, finish="SAFETY")) is False
    assert validate_model_output(resp(VALID_TEXT, version="gemini-4-other")) is False
    assert validate_model_output(resp(VALID_TEXT, version="")) is False
    assert validate_model_output(resp(VALID_TEXT, version="gemini-4-neon-001")) is True
    for bad in ("not json", "[]", "null", "42", '"text"', '{"a":1,}', '{"a":NaN}', ""):
        assert validate_model_output(resp(bad)) is False, bad
    # 8192 UTF-8 bytes max for the raw model text.
    prefix = '{"a":"'
    suffix = '"}'
    exact = prefix + "x" * (8192 - len(prefix) - len(suffix)) + suffix
    assert len(exact.encode("utf-8")) == 8192
    assert validate_model_output(resp(exact)) is True
    too_big = prefix + "x" * (8193 - len(prefix) - len(suffix)) + suffix
    assert len(too_big.encode("utf-8")) == 8193
    assert validate_model_output(resp(too_big)) is False
    # UTF-8 byte count, not character count.
    multibyte = '{"a":"' + "\U0001f600" * 3000 + '"}'
    assert len(multibyte) < 8192 <= len(multibyte.encode("utf-8"))
    assert validate_model_output(resp(multibyte)) is False


def test_usage_and_cost_computation() -> None:
    assert config.RESERVE_MICRO_USD == 70_440
    assert compute_cost_micro_usd(1985, 171, 1630) == 32_970
    assert compute_cost_micro_usd(None, 171, 1630) == 70_440
    assert compute_cost_micro_usd(1985, None, None) == 70_440
    # Any missing or negative token count falls back to the full reserve.
    assert compute_cost_micro_usd(100, 10, None) == 70_440
    assert compute_cost_micro_usd(100, None, 5) == 70_440
    assert compute_cost_micro_usd(100, None, None) == 70_440
    assert compute_cost_micro_usd(-1, 10, 10) == 70_440
    assert compute_cost_micro_usd(100, -10, 10) == 70_440
    assert compute_cost_micro_usd(100, 10, -10) == 70_440

    response = ModelResponse(VALID_TEXT, "STOP", "gemini-4-neon", 1985, 171, 1630)
    usage = compute_usage(response)
    assert usage == {
        "prompt_tokens": 1985,
        "output_tokens": 171,
        "thoughts_tokens": 1630,
        "cost_micro_usd": 32_970,
    }
    missing = ModelResponse(VALID_TEXT, "STOP", "gemini-4-neon", None, None, None)
    assert compute_usage(missing) == {
        "prompt_tokens": 0,
        "output_tokens": 0,
        "thoughts_tokens": 0,
        "cost_micro_usd": 70_440,
    }


@pytest.mark.parametrize(
    "field,bad_value",
    [
        ("prompt_tokens", True),
        ("prompt_tokens", False),
        ("prompt_tokens", -5),
        ("prompt_tokens", "12"),
        ("prompt_tokens", 1.5),
        ("output_tokens", True),
        ("output_tokens", -1),
        ("output_tokens", "5"),
        ("output_tokens", 2.0),
        ("thoughts_tokens", False),
        ("thoughts_tokens", -1),
        ("thoughts_tokens", "5"),
        ("thoughts_tokens", 3.0),
    ],
)
def test_compute_usage_invalid_journal_tokens_become_zero(field: str, bad_value) -> None:
    values = {"prompt_tokens": 10, "output_tokens": 10, "thoughts_tokens": 10}
    values[field] = bad_value
    response = ModelResponse(
        VALID_TEXT,
        "STOP",
        "gemini-4-neon",
        values["prompt_tokens"],
        values["output_tokens"],
        values["thoughts_tokens"],
    )
    usage = compute_usage(response)
    assert usage[field] == 0
    assert usage["cost_micro_usd"] == 70_440


def test_foreign_exception_named_client_error_is_not_api_error() -> None:
    class ClientError(Exception):
        pass

    client = VertexModelClient(sdk_client=FakeSdkClient(error=ClientError("boom")))
    with pytest.raises(ModelUnavailableError):
        client.generate("turn")


def test_source_has_no_forbidden_model_or_parameters() -> None:
    app_dir = Path(__file__).resolve().parents[1] / "app"
    sources = {path.name: path.read_text(encoding="utf-8") for path in app_dir.glob("*.py")}
    joined = "\n".join(sources.values())
    assert FORBIDDEN_MODEL not in joined.lower()
    assert FORBIDDEN_SAMPLING not in joined.lower()
    assert FORBIDDEN_BUDGET not in joined.lower()
    assert FORBIDDEN_VARIANT not in joined
    assert "gemini-4-neon" in sources["config.py"]
    assert "config.MODEL" in sources["model_client.py"]
    models = set()
    for text in sources.values():
        index = 0
        while True:
            index = text.find("gemini-", index)
            if index < 0:
                break
            models.add(text[index : index + len("gemini-4-neon")])
            index += 1
    assert models <= {"gemini-4-neon"}
