"""Vertex AI client for the pinned model and cost/settlement helpers."""
from __future__ import annotations

import json
import math
from dataclasses import dataclass
from typing import Any, Dict, Optional

from . import config, prompt

MODEL = config.MODEL
PROJECT = config.PROJECT
LOCATION = config.LOCATION
MAX_OUTPUT_TOKENS = config.MAX_OUTPUT_TOKENS
TIMEOUT_MS = config.MODEL_TIMEOUT_MS


class VertexApiError(Exception):
    """Vertex returned an API error (including its 429); the call costs 0."""


class ModelUnavailableError(Exception):
    """Connection cut, SDK failure or unknown error; settled at RESERVE."""


@dataclass(frozen=True)
class ModelResponse:
    text: str
    finish_reason: str
    model_version: str
    prompt_tokens: Optional[int]
    output_tokens: Optional[int]
    thoughts_tokens: Optional[int]


def _reject_constant(_value: str) -> Any:
    raise ValueError("non-finite JSON constant")


def _ensure_finite(value: Any) -> None:
    if isinstance(value, float) and not math.isfinite(value):
        raise ValueError("non-finite number")
    if isinstance(value, list):
        for item in value:
            _ensure_finite(item)
    elif isinstance(value, dict):
        for item in value.values():
            _ensure_finite(item)


def compute_cost_micro_usd(
    prompt_tokens: Optional[int],
    output_tokens: Optional[int],
    thoughts_tokens: Optional[int],
) -> int:
    """$3/M input and $15/M output+thoughts, in micro-dollars; RESERVE if missing."""
    counts = (prompt_tokens, output_tokens, thoughts_tokens)
    if any(
        count is None or isinstance(count, bool) or not isinstance(count, int) or count < 0
        for count in counts
    ):
        return config.RESERVE_MICRO_USD
    return prompt_tokens * 3 + (output_tokens + thoughts_tokens) * 15


def compute_usage(response: ModelResponse) -> Dict[str, int]:
    cost = compute_cost_micro_usd(
        response.prompt_tokens, response.output_tokens, response.thoughts_tokens
    )
    return {
        "prompt_tokens": _journal_token_count(response.prompt_tokens),
        "output_tokens": _journal_token_count(response.output_tokens),
        "thoughts_tokens": _journal_token_count(response.thoughts_tokens),
        "cost_micro_usd": cost,
    }


def _journal_token_count(value: Any) -> int:
    """Only non-negative integers reach the usage/journal fields; otherwise 0."""
    if isinstance(value, bool) or not isinstance(value, int) or value < 0:
        return 0
    return value


def validate_model_output(response: Any) -> bool:
    """Light relay check before replying."""
    if response is None:
        return False
    if getattr(response, "finish_reason", None) != "STOP":
        return False
    version = getattr(response, "model_version", None)
    if not isinstance(version, str) or not version.startswith(config.MODEL):
        return False
    text = getattr(response, "text", None)
    if not isinstance(text, str):
        return False
    try:
        encoded = text.encode("utf-8")
    except UnicodeEncodeError:
        return False
    if len(encoded) > config.MAX_OUTPUT_BYTES:
        return False
    try:
        parsed = json.loads(text, parse_constant=_reject_constant)
        _ensure_finite(parsed)
    except Exception:
        return False
    return isinstance(parsed, dict)


def _token_value(usage: Any, name: str) -> Optional[int]:
    if usage is None:
        return None
    if isinstance(usage, dict):
        value = usage.get(name)
    else:
        value = getattr(usage, name, None)
    if isinstance(value, bool):
        return None
    if isinstance(value, int):
        return value
    if isinstance(value, float) and value.is_integer():
        return int(value)
    return None


def _extract_response(response: Any) -> ModelResponse:
    candidates = getattr(response, "candidates", None) or []
    finish_reason = ""
    if candidates:
        raw_reason = getattr(candidates[0], "finish_reason", None)
        finish_reason = getattr(raw_reason, "name", None) or (
            str(raw_reason) if raw_reason is not None else ""
        )
    try:
        text = response.text
    except Exception:
        text = ""
    if text is None:
        text = ""
    if not isinstance(text, str):
        text = str(text)
    model_version = getattr(response, "model_version", None)
    if model_version is None:
        model_version = getattr(response, "model", None)
    model_version = "" if model_version is None else str(model_version)
    usage = getattr(response, "usage_metadata", None)
    return ModelResponse(
        text=text,
        finish_reason=finish_reason,
        model_version=model_version,
        prompt_tokens=_token_value(usage, "prompt_token_count"),
        output_tokens=_token_value(usage, "candidates_token_count"),
        thoughts_tokens=_token_value(usage, "thoughts_token_count"),
    )


class VertexModelClient:
    """Thin wrapper over google-genai for the one pinned model."""

    def __init__(self, sdk_client: Any = None):
        self._client = sdk_client

    def _ensure_client(self):
        if self._client is None:
            from google import genai
            from google.genai import types

            self._client = genai.Client(
                enterprise=True,
                project=config.PROJECT,
                location=config.LOCATION,
                http_options=types.HttpOptions(
                    timeout=config.MODEL_TIMEOUT_MS,
                    retry_options=types.HttpRetryOptions(attempts=1),
                ),
            )
        return self._client

    def generate(self, model_input: str) -> ModelResponse:
        from google import genai
        from google.genai import types

        try:
            client = self._ensure_client()
        except Exception:
            raise ModelUnavailableError() from None

        gen_config = types.GenerateContentConfig(
            system_instruction=prompt.SYSTEM_V1,
            response_mime_type="application/json",
            response_schema=prompt.RESPONSE_SCHEMA_V1,
            max_output_tokens=config.MAX_OUTPUT_TOKENS,
            candidate_count=1,
            thinking_config=types.ThinkingConfig(
                thinking_level=types.ThinkingLevel.LOW
            ),
        )
        api_error_cls = getattr(getattr(genai, "errors", None), "APIError", None)
        try:
            response = client.models.generate_content(
                model=config.MODEL,
                contents=model_input,
                config=gen_config,
            )
        except Exception as exc:
            if api_error_cls is not None and isinstance(exc, api_error_cls):
                raise VertexApiError() from None
            raise ModelUnavailableError() from None
        return _extract_response(response)
