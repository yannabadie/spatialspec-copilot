"""Configuration tests for the SpatialSpec relay."""
from __future__ import annotations

import hashlib

import pytest

from app import config


VALID_CODE_JUDGE = "ABCDE-FGHJK"
VALID_CODE_OPS = "12345-67890"


def sha256_hex(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def valid_env(**overrides: str) -> dict[str, str]:
    env = {
        "DEMO_ENABLED": "true",
        "LEDGER_BUCKET": "spatialspec-relay-ledger",
        "OFF_RELAY_SPENT_MICRO_USD": "1750000",
        "PUBLIC_CALLS_RELEASED": "200",
        "JUDGE_CODE_SHA256": sha256_hex(VALID_CODE_JUDGE),
        "OPS_CODE_SHA256": sha256_hex(VALID_CODE_OPS),
        "CLIENT_IP_XFF_INDEX": "1",
    }
    env.update(overrides)
    return env


def test_budget_sum_never_exceeds_40_dollars() -> None:
    committed = (
        config.PUBLIC_BUDGET_MICRO_USD
        + config.JUDGE_BUDGET_MICRO_USD
        + config.OPS_BUDGET_MICRO_USD
    )
    assert committed == 38_250_000
    assert config.TOTAL_BUDGET_MICRO_USD == 40_000_000
    assert committed + 1_750_000 <= config.TOTAL_BUDGET_MICRO_USD
    assert config.total_committed_micro_usd(1_750_000) <= config.TOTAL_BUDGET_MICRO_USD
    with pytest.raises(config.ConfigError):
        config.load_config(valid_env(OFF_RELAY_SPENT_MICRO_USD="1750001"))


def test_off_relay_spend_is_validated() -> None:
    settings = config.load_config(
        valid_env(OFF_RELAY_SPENT_MICRO_USD="1750000")
    )
    assert settings.off_relay_spent_micro_usd == 1_750_000
    settings0 = config.load_config(valid_env(OFF_RELAY_SPENT_MICRO_USD="0"))
    assert settings0.off_relay_spent_micro_usd == 0
    for bad in ("-1", "", "abc", "1750000.5", "999999999"):
        with pytest.raises(config.ConfigError):
            config.load_config(valid_env(OFF_RELAY_SPENT_MICRO_USD=bad))


def test_closed_by_default() -> None:
    env = valid_env()
    del env["DEMO_ENABLED"]
    assert config.load_config(env).demo_enabled is False

    for value in ("false", "False", "1", "yes", "TRUE", ""):
        assert config.load_config(valid_env(DEMO_ENABLED=value)).demo_enabled is False

    assert config.load_config(valid_env(DEMO_ENABLED="true")).demo_enabled is True


def test_prompt_id_must_match_frozen_value(monkeypatch: pytest.MonkeyPatch) -> None:
    assert config.EXPECTED_PROMPT_ID == "eafd01b1923c39c5"
    assert config.load_config(valid_env()).prompt_id == "eafd01b1923c39c5"
    with pytest.raises(config.ConfigError):
        config.load_config(valid_env(), prompt_id="0000000000000000")
    with pytest.raises(config.ConfigError):
        config.load_config(valid_env(), prompt_id="eafd01b1923c39c6")

    # A tampered prompt module also blocks startup.
    monkeypatch.setattr(config.prompt_mod, "PROMPT_ID", "deadbeefdeadbeef")
    with pytest.raises(config.ConfigError):
        config.load_config(valid_env())


def test_required_variables_are_fail_closed() -> None:
    for name in (
        "LEDGER_BUCKET",
        "OFF_RELAY_SPENT_MICRO_USD",
        "PUBLIC_CALLS_RELEASED",
        "JUDGE_CODE_SHA256",
        "OPS_CODE_SHA256",
        "CLIENT_IP_XFF_INDEX",
    ):
        env = valid_env()
        del env[name]
        with pytest.raises(config.ConfigError, match=name):
            config.load_config(env)


def test_invalid_values_are_rejected() -> None:
    bad_values = {
        "LEDGER_BUCKET": ["", "   ", "bad bucket", "bad/bucket"],
        "PUBLIC_CALLS_RELEASED": ["", "-1", "501", "abc", "200.0"],
        "JUDGE_CODE_SHA256": ["", "abc", "z" * 64, "a" * 63, "a" * 65],
        "OPS_CODE_SHA256": ["", "abc", "z" * 64, "a" * 63, "a" * 65],
        "CLIENT_IP_XFF_INDEX": ["", "-1", "abc", "1.0", " 1 "],
    }
    for name, values in bad_values.items():
        for value in values:
            with pytest.raises(config.ConfigError, match=name):
                config.load_config(valid_env(**{name: value}))


def test_valid_settings_are_parsed() -> None:
    settings = config.load_config(valid_env(CLIENT_IP_XFF_INDEX="0"))
    assert settings.ledger_bucket == "spatialspec-relay-ledger"
    assert settings.public_calls_released == 200
    assert settings.client_ip_xff_index == 0
    assert settings.judge_code_sha256 == sha256_hex(VALID_CODE_JUDGE)
    assert settings.ops_code_sha256 == sha256_hex(VALID_CODE_OPS)
    # Upper-case hex fingerprints are normalised.
    settings2 = config.load_config(
        valid_env(JUDGE_CODE_SHA256=sha256_hex(VALID_CODE_JUDGE).upper())
    )
    assert settings2.judge_code_sha256 == sha256_hex(VALID_CODE_JUDGE)


def test_public_calls_released_cannot_raise_public_cap() -> None:
    assert config.load_config(valid_env(PUBLIC_CALLS_RELEASED="0")).public_calls_released == 0
    assert config.load_config(valid_env(PUBLIC_CALLS_RELEASED="500")).public_calls_released == 500
    with pytest.raises(config.ConfigError):
        config.load_config(valid_env(PUBLIC_CALLS_RELEASED="501"))


def test_empty_code_fingerprint_and_identical_fingerprints_rejected() -> None:
    empty_hash = hashlib.sha256(b"").hexdigest()
    for name in ("JUDGE_CODE_SHA256", "OPS_CODE_SHA256"):
        with pytest.raises(config.ConfigError):
            config.load_config(valid_env(**{name: empty_hash}))
        with pytest.raises(config.ConfigError):
            config.load_config(valid_env(**{name: empty_hash.upper()}))
    with pytest.raises(config.ConfigError):
        config.load_config(valid_env(OPS_CODE_SHA256=sha256_hex(VALID_CODE_JUDGE)))
    with pytest.raises(config.ConfigError):
        config.load_config(valid_env(JUDGE_CODE_SHA256=sha256_hex(VALID_CODE_OPS)))


def test_model_constants_are_pinned_and_not_configurable() -> None:
    env = valid_env(
        MODEL="other-model",
        MAX_OUTPUT_TOKENS="9999",
        MODEL_TIMEOUT_S="120",
        PUBLIC_CALLS_MAX="9999",
        PUBLIC_BUDGET_MICRO_USD="999999999",
    )
    config.load_config(env)
    assert config.MODEL == "gemini-4-neon"
    assert config.PROJECT == "mcp-gcp-yann"
    assert config.LOCATION == "global"
    assert config.THINKING_LEVEL == "LOW"
    assert config.MAX_OUTPUT_TOKENS == 4096
    assert config.MODEL_TIMEOUT_S == 35
    assert config.MAX_REQUEST_BYTES == 2048
    assert config.MAX_OUTPUT_BYTES == 8192
    assert config.RESERVE_MICRO_USD == 70_440
    assert config.OPEN_TTL_S == 120
    assert config.DAY_TOTAL == 150
    assert config.PUBLIC_CALLS_MAX == 500
    assert config.JUDGE_CALLS_MAX == 500
    assert config.OPS_CALLS_MAX == 100
    assert config.PUBLIC_DAY_MAX == 100
    assert config.HEALTH_CACHE_S == 30
