"""Relay configuration, validated fail-closed at startup.

Only the seven documented environment variables are read. Model, project,
region, budgets, limits and timeouts are code constants and cannot be raised
from the environment.
"""
from __future__ import annotations

import hashlib
import re
from dataclasses import dataclass
from typing import Mapping, Optional

from . import prompt as prompt_mod

EXPECTED_PROMPT_ID = "eafd01b1923c39c5"

# Model call constants
MODEL = "gemini-4-neon"
PROJECT = "mcp-gcp-yann"
LOCATION = "global"
THINKING_LEVEL = "LOW"
MAX_OUTPUT_TOKENS = 4096
MODEL_TIMEOUT_S = 35
MODEL_TIMEOUT_MS = MODEL_TIMEOUT_S * 1000
MAX_REQUEST_BYTES = 2048
MAX_OUTPUT_BYTES = 8192

# Budget envelopes in micro-dollars
RESERVE_MICRO_USD = 70_440
OPEN_TTL_S = 120
DAY_TOTAL = 150
PUBLIC_CALLS_MAX = 500
JUDGE_CALLS_MAX = 500
OPS_CALLS_MAX = 100
PUBLIC_DAY_MAX = 100
JUDGE_DAY_MAX = 150
OPS_DAY_MAX = 150
PUBLIC_BUDGET_MICRO_USD = 17_250_000
JUDGE_BUDGET_MICRO_USD = 17_250_000
OPS_BUDGET_MICRO_USD = 3_750_000
TOTAL_BUDGET_MICRO_USD = 40_000_000
PUBLIC_CALLS_RELEASED_MAX = PUBLIC_CALLS_MAX

# Ledger object name and health cache
LEDGER_OBJECT = "ledger-v1.json"
HEALTH_CACHE_S = 30

_HEX64 = re.compile(r"[0-9a-fA-F]{64}")
_DIGITS = re.compile(r"[0-9]+")
_SHA256_OF_NOTHING = hashlib.sha256(b"").hexdigest()
_BUCKET = re.compile(r"[a-z0-9][a-z0-9._-]{0,221}")


class ConfigError(Exception):
    """Raised when startup configuration is missing, malformed or unsafe."""


@dataclass(frozen=True)
class Settings:
    demo_enabled: bool
    ledger_bucket: str
    off_relay_spent_micro_usd: int
    public_calls_released: int
    judge_code_sha256: str
    ops_code_sha256: str
    client_ip_xff_index: int
    prompt_id: str


def total_committed_micro_usd(off_relay_spent_micro_usd: int) -> int:
    return (
        PUBLIC_BUDGET_MICRO_USD
        + JUDGE_BUDGET_MICRO_USD
        + OPS_BUDGET_MICRO_USD
        + off_relay_spent_micro_usd
    )


def require_prompt_id(prompt_id: Optional[str]) -> str:
    if prompt_id != EXPECTED_PROMPT_ID:
        raise ConfigError("prompt_id does not match the frozen prompt")
    return EXPECTED_PROMPT_ID


def _require(env: Mapping[str, str], name: str) -> str:
    if name not in env:
        raise ConfigError(f"{name} is missing")
    value = env[name]
    if not isinstance(value, str) or value == "":
        raise ConfigError(f"{name} is unreadable")
    return value


def _int_env(env: Mapping[str, str], name: str, minimum: int, maximum: Optional[int] = None) -> int:
    raw = _require(env, name)
    if not _DIGITS.fullmatch(raw):
        raise ConfigError(f"{name} is not an integer")
    value = int(raw)
    if value < minimum:
        raise ConfigError(f"{name} is below its minimum")
    if maximum is not None and value > maximum:
        raise ConfigError(f"{name} is above its maximum")
    return value


def load_config(env: Mapping[str, str], *, prompt_id: Optional[str] = None) -> Settings:
    """Parse and validate the relay environment.

    `DEMO_ENABLED` is closed by default: only the exact value `true` opens it.
    Effective prompt id defaults to the frozen contracts' computed prompt_id.
    """
    effective_prompt_id = prompt_mod.PROMPT_ID if prompt_id is None else prompt_id
    require_prompt_id(effective_prompt_id)
    if prompt_mod.PROMPT_ID != EXPECTED_PROMPT_ID:
        raise ConfigError("prompt_id does not match the frozen prompt")

    demo_enabled = env.get("DEMO_ENABLED") == "true"

    bucket = _require(env, "LEDGER_BUCKET")
    if not _BUCKET.fullmatch(bucket):
        raise ConfigError("LEDGER_BUCKET is unreadable")

    off_relay = _int_env(env, "OFF_RELAY_SPENT_MICRO_USD", 0)
    if total_committed_micro_usd(off_relay) > TOTAL_BUDGET_MICRO_USD:
        raise ConfigError("budget envelopes exceed 40 dollars")

    public_calls_released = _int_env(
        env, "PUBLIC_CALLS_RELEASED", 0, PUBLIC_CALLS_RELEASED_MAX
    )

    judge_raw = _require(env, "JUDGE_CODE_SHA256")
    if not _HEX64.fullmatch(judge_raw):
        raise ConfigError("JUDGE_CODE_SHA256 is unreadable")
    ops_raw = _require(env, "OPS_CODE_SHA256")
    if not _HEX64.fullmatch(ops_raw):
        raise ConfigError("OPS_CODE_SHA256 is unreadable")

    judge_sha = judge_raw.lower()
    ops_sha = ops_raw.lower()
    fingerprints = {judge_sha, ops_sha}
    if len(fingerprints) != 2 or _SHA256_OF_NOTHING in fingerprints:
        raise ConfigError("code fingerprints are identical or made from an empty code")

    xff_index = _int_env(env, "CLIENT_IP_XFF_INDEX", 0)

    return Settings(
        demo_enabled=demo_enabled,
        ledger_bucket=bucket,
        off_relay_spent_micro_usd=off_relay,
        public_calls_released=public_calls_released,
        judge_code_sha256=judge_sha,
        ops_code_sha256=ops_sha,
        client_ip_xff_index=xff_index,
        prompt_id=effective_prompt_id,
    )
