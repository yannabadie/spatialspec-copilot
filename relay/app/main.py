"""HTTP relay service for POST /v1/propose, GET /v1/health and GET /startup."""
from __future__ import annotations

import concurrent.futures
import logging
import os
import secrets
import time
from typing import Any, Dict, Mapping, Optional

from flask import Flask, jsonify, request

from . import (
    config,
    ledger as ledger_mod,
    limits as limits_mod,
    logs,
    model_client as model_client_mod,
    prompt,
    validation,
)

ERROR_SCHEMA = "spatialspec.error/1"
PROPOSE_RESPONSE_SCHEMA = "spatialspec.propose.response/1"
HEALTH_SCHEMA = "spatialspec.health/1"
STARTUP_SCHEMA = "spatialspec.startup/1"

ERROR_STATUS = {
    "bad_request": 400,
    "bad_sentence": 400,
    "bad_judge_code": 403,
    "too_large": 413,
    "bad_type": 415,
    "rate_limited": 429,
    "quota_day": 429,
    "quota_total": 429,
    "internal": 500,
    "upstream_error": 502,
    "model_output_invalid": 502,
    "demo_disabled": 503,
    "budget_store_unavailable": 503,
    "upstream_timeout": 504,
}


class _ApiError(Exception):
    def __init__(
        self,
        status: int,
        code: str,
        *,
        outcome: Optional[str] = None,
        retry_after_s: Optional[int] = None,
    ):
        super().__init__(code)
        self.status = status
        self.code = code
        self.outcome = outcome
        self.retry_after_s = retry_after_s


def _error_response(status: int, code: str, request_id: str, retry_after_s: Optional[int] = None):
    payload = {
        "schema": ERROR_SCHEMA,
        "error": code,
        "request_id": request_id,
        "retry_after_s": retry_after_s,
    }
    response = jsonify(payload)
    response.status_code = status
    if code == "rate_limited" and retry_after_s is not None:
        response.headers["Retry-After"] = str(retry_after_s)
    return response


def create_app(
    env: Optional[Mapping[str, str]] = None,
    *,
    model_client: Optional[Any] = None,
    ledger: Optional[Any] = None,
    limits: Optional[Any] = None,
    clock: Optional[Any] = None,
    monotonic: Optional[Any] = None,
    executor: Optional[concurrent.futures.Executor] = None,
    model_timeout_s: Optional[float] = None,
    revision: Optional[str] = None,
) -> Flask:
    env_map: Mapping[str, str] = os.environ if env is None else env
    settings = config.load_config(env_map)
    startup_report = prompt.check_contracts()
    if startup_report.get("prompt_id") != config.EXPECTED_PROMPT_ID:
        raise config.ConfigError("prompt_id does not match the frozen prompt")

    if ledger is None:
        ledger = ledger_mod.GcsLedger(settings.ledger_bucket)
    if model_client is None:
        model_client = model_client_mod.VertexModelClient()
    if limits is None:
        limits = limits_mod.Limits(
            settings.judge_code_sha256,
            settings.ops_code_sha256,
            settings.client_ip_xff_index,
        )
    clock_fn = time.time if clock is None else clock
    monotonic_fn = time.monotonic if monotonic is None else monotonic
    timeout_s = config.MODEL_TIMEOUT_S if model_timeout_s is None else float(model_timeout_s)
    revision_value = revision if revision is not None else env_map.get("K_REVISION")
    model_executor = (
        executor
        if executor is not None
        else concurrent.futures.ThreadPoolExecutor(max_workers=8)
    )
    health_cache: Dict[str, Any] = {"at": None, "status": None}

    app = Flask(__name__)
    app.logger.disabled = True
    app.config["PROPAGATE_EXCEPTIONS"] = False
    logging.getLogger("werkzeug").disabled = True

    def _log_request(
        request_id: str,
        ctx: Dict[str, Any],
        started_monotonic: float,
    ) -> None:
        latency_ms = max(0, int(round((monotonic_fn() - started_monotonic) * 1000)))
        entry = logs.make_entry(
            clock_fn(),
            request_id,
            settings.prompt_id,
            revision_value,
            latency_ms=latency_ms,
            **ctx,
        )
        logs.write_line(entry)

    def _handle_propose(request_id: str, ctx: Dict[str, Any]):
        # Step 1: method/path handled by routing; Content-Type then Content-Length.
        try:
            validation.check_content_type(request.headers.get("Content-Type"))
            validation.check_content_length(request.headers.get("Content-Length"))
        except validation.RequestError as exc:
            raise _ApiError(exc.status, exc.code) from None

        # Step 2: DEMO_ENABLED must be exactly true.
        if not settings.demo_enabled:
            raise _ApiError(503, "demo_disabled")

        # Step 3: judge/ops code classification, wrong-code block first.
        xff = request.headers.get("X-Forwarded-For")
        code_header = request.headers.get("X-Judge-Code")
        now = clock_fn()
        try:
            cls = limits.resolve_class(code_header, xff, now)
        except limits_mod.BadJudgeCodeError:
            raise _ApiError(403, "bad_judge_code") from None
        except limits_mod.RateLimitError as exc:
            raise _ApiError(429, "rate_limited", retry_after_s=exc.retry_after_s) from None
        ctx["class"] = cls

        # Step 4: per-address limits by class.
        try:
            limits.check_address_limit(cls, xff, now)
        except limits_mod.RateLimitError as exc:
            raise _ApiError(429, "rate_limited", retry_after_s=exc.retry_after_s) from None

        # Step 5: bounded body read, strict JSON, schema, geometry, clean sentence.
        try:
            raw = request.stream.read(config.MAX_REQUEST_BYTES + 1)
        except Exception:
            raise _ApiError(400, "bad_request") from None
        if len(raw) > config.MAX_REQUEST_BYTES:
            raise _ApiError(413, "too_large")
        try:
            validated = validation.parse_propose_body(raw)
        except validation.RequestError as exc:
            raise _ApiError(exc.status, exc.code) from None
        ctx["design_level"] = validated.design_level
        ctx["sentence_len"] = len(validated.sentence)

        # Step 6: build the frozen user message, then run the canary.
        model_input = prompt.format_user_prompt(
            validated.sentence, validated.design_level, validated.table_mm
        )
        _skeleton, hits = prompt.canary_skeleton(prompt.SYSTEM_V1, validated.design_level)
        if hits:
            raise _ApiError(500, "internal", outcome="canary_failed")

        # Step 7: pessimistic reservation in the persistent ledger.
        reserve_now = clock_fn()
        day = ledger_mod.utc_day(reserve_now)
        try:
            decision = ledger.update(
                lambda doc: ledger_mod.book(
                    doc,
                    request_id,
                    cls,
                    reserve_now,
                    day,
                    settings.public_calls_released,
                )
            )
        except ledger_mod.LedgerError:
            raise _ApiError(503, "budget_store_unavailable") from None
        if decision == "quota_total":
            raise _ApiError(429, "quota_total")
        if decision == "quota_day":
            raise _ApiError(429, "quota_day")
        if decision != "ok":
            raise _ApiError(503, "budget_store_unavailable")

        def settle_cost(cost_micro_usd: int) -> None:
            try:
                ledger.update(
                    lambda doc: ledger_mod.settle(doc, request_id, cost_micro_usd)
                )
            except ledger_mod.LedgerError:
                # The response still goes out; _roll later charges the full reserve.
                pass

        # Steps 8-9: one Vertex call bounded by the total timeout, then settlement.
        call_started = monotonic_fn()
        future = model_executor.submit(model_client.generate, model_input)
        try:
            result = future.result(timeout=timeout_s)
        except concurrent.futures.TimeoutError:
            future.cancel()  # still queued: never send a call nobody waits for
            ctx["cost_micro_usd"] = config.RESERVE_MICRO_USD
            settle_cost(config.RESERVE_MICRO_USD)
            raise _ApiError(504, "upstream_timeout") from None
        except model_client_mod.VertexApiError:
            ctx["cost_micro_usd"] = 0
            settle_cost(0)
            raise _ApiError(502, "upstream_error") from None
        except Exception:
            ctx["cost_micro_usd"] = config.RESERVE_MICRO_USD
            settle_cost(config.RESERVE_MICRO_USD)
            raise _ApiError(502, "upstream_error") from None

        model_latency_ms = max(
            0, int(round((monotonic_fn() - call_started) * 1000))
        )
        usage = model_client_mod.compute_usage(result)
        ctx["prompt_tokens"] = usage["prompt_tokens"]
        ctx["output_tokens"] = usage["output_tokens"]
        ctx["thoughts_tokens"] = usage["thoughts_tokens"]
        ctx["cost_micro_usd"] = usage["cost_micro_usd"]
        ctx["finish_reason"] = result.finish_reason
        ctx["model_version"] = result.model_version
        settle_cost(usage["cost_micro_usd"])

        # Step 10: light output check, then response.
        if not model_client_mod.validate_model_output(result):
            raise _ApiError(502, "model_output_invalid")

        payload = {
            "schema": PROPOSE_RESPONSE_SCHEMA,
            "request_id": request_id,
            "prompt_id": settings.prompt_id,
            "model": {
                "requested": config.MODEL,
                "version": result.model_version,
                "thinking_level": config.THINKING_LEVEL,
                "location": config.LOCATION,
            },
            "latency_ms": model_latency_ms,
            "usage": usage,
            "finish_reason": result.finish_reason,
            "model_input": model_input,
            "model_output": result.text,
        }
        return jsonify(payload)

    @app.route("/v1/propose", methods=["POST"])
    def propose():
        request_id = secrets.token_hex(16)
        started = monotonic_fn()
        ctx: Dict[str, Any] = {
            "class": None,
            "outcome": "internal",
            "http_status": 500,
            "prompt_tokens": None,
            "output_tokens": None,
            "thoughts_tokens": None,
            "cost_micro_usd": None,
            "design_level": None,
            "sentence_len": None,
            "finish_reason": None,
            "model_version": None,
        }
        try:
            response = _handle_propose(request_id, ctx)
            ctx["outcome"] = "ok"
            ctx["http_status"] = response.status_code
            return response
        except _ApiError as exc:
            ctx["outcome"] = exc.outcome or exc.code
            ctx["http_status"] = exc.status
            return _error_response(exc.status, exc.code, request_id, exc.retry_after_s)
        except Exception:
            # Never log an exception message: it may contain request data.
            ctx["outcome"] = "internal"
            ctx["http_status"] = 500
            return _error_response(500, "internal", request_id)
        finally:
            _log_request(request_id, ctx, started)

    @app.route("/v1/health", methods=["GET"])
    def health():
        if not settings.demo_enabled:
            status = "disabled"
        else:
            now = clock_fn()
            cached_at = health_cache["at"]
            if cached_at is not None and 0 <= now - cached_at < config.HEALTH_CACHE_S:
                status = health_cache["status"]
            else:
                try:
                    doc = ledger.snapshot()
                    day = ledger_mod.utc_day(now)
                    status = ledger_mod.public_status(
                        doc, now, day, settings.public_calls_released
                    )
                except Exception:
                    status = "degraded"
                health_cache["at"] = now
                health_cache["status"] = status
        return jsonify(
            {
                "schema": HEALTH_SCHEMA,
                "status": status,
                "prompt_id": settings.prompt_id,
                "model": config.MODEL,
            }
        )

    @app.route("/startup", methods=["GET"])
    def startup():
        return jsonify(
            {
                "schema": STARTUP_SCHEMA,
                "status": "ok",
                "prompt_id": settings.prompt_id,
                "model": config.MODEL,
            }
        )

    @app.errorhandler(404)
    def not_found(_error):
        return _error_response(404, "bad_request", secrets.token_hex(16))

    @app.errorhandler(405)
    def method_not_allowed(_error):
        return _error_response(405, "bad_request", secrets.token_hex(16))

    @app.errorhandler(Exception)
    def unhandled(_error):
        return _error_response(500, "internal", secrets.token_hex(16))

    return app
