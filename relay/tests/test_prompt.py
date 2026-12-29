"""Prompt, contract fingerprints and canary tests."""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

import pytest

from app import prompt


CONTRACTS_DIR = Path(__file__).resolve().parents[2] / "contracts" / "change-request-v1"

EXPECTED_HASHES = {
    "system_v1.txt": "637f4993b574c1a59e4872deecf757aaacb690583ae120252cebb7344447f370",
    "user_v1.txt": "bac29bc42d0d4fa4ac667d38751e1b0ebced974ffee356488cbfb30a1a142715",
    "response_schema_v1.json": "386bf36c235d612e04d7cfe210cb37205893e0e18cdff1cf3757d3e750723d81",
    "catalog.json": "7f86dd2626a998d65680d51b8cfe84a338e90fbfbfb455c17c913829cc8d51ae",
    "canary_v1.json": "cd992314b07d34b2d2679b0f8b282edd88c1a8cf7efb34d0f28f4b6e496d0ce2",
    "length_cases.json": "8368964ab5711efb0e30b89e04c195345f4035a64cda8d820abe32d8cf0ccd98",
    "verifier_cases.json": "e01d893f845e82ff29a9fc5c4b88e8b24b08818755251f41f642bc31f370fdda",
    "sentence_cases.json": "e81ea48ba98e25ea210569db0ef21592687e1652996a19632cd3bd888957d3b0",
    "user_example_l2.txt": "7cc104397b34347ca20a46e5a9a7889df3c1844247746aef35f53a772c52de4a",
    "user_example_l1_no_table.txt": "0eec726df174ba2f6742915f135103bbad5e2b87b554aafc1f203cefb644efbe",
}

EXPECTED_SIZES = {
    "system_v1.txt": 2673,
    "user_v1.txt": 160,
    "response_schema_v1.json": 1740,
    "catalog.json": 929,
    "canary_v1.json": 290,
    "length_cases.json": 4332,
    "verifier_cases.json": 8242,
    "sentence_cases.json": 756,
    "user_example_l2.txt": 879,
    "user_example_l1_no_table.txt": 783,
}


def test_contract_fingerprints_and_prompt_id() -> None:
    report = prompt.check_contracts()
    assert report["prompt_id"] == "eafd01b1923c39c5"
    assert prompt.PROMPT_ID == "eafd01b1923c39c5"
    assert prompt.EXPECTED_PROMPT_ID == "eafd01b1923c39c5"
    assert prompt.compute_prompt_id(
        prompt.SYSTEM_V1_BYTES, prompt.USER_V1_BYTES, prompt.SCHEMA_V1_BYTES
    ) == "eafd01b1923c39c5"
    for name, expected_hash in EXPECTED_HASHES.items():
        data = (CONTRACTS_DIR / name).read_bytes()
        assert len(data) == EXPECTED_SIZES[name], name
        assert hashlib.sha256(data).hexdigest() == expected_hash, name
        assert b"\r" not in data, name
        assert data.endswith(b"\n"), name
    # All fingerprints checked by check_contracts, not only the first five.
    assert set(report["files"]) == set(EXPECTED_HASHES)


def test_system_and_schema_come_from_contract_files() -> None:
    assert prompt.system_prompt().encode("utf-8") == (CONTRACTS_DIR / "system_v1.txt").read_bytes()
    assert prompt.response_schema() == json.loads(
        (CONTRACTS_DIR / "response_schema_v1.json").read_text(encoding="utf-8")
    )


def test_messages_match_examples_byte_for_byte() -> None:
    l2 = prompt.format_user_prompt(
        "Give the avionics bay at least 45 mm of lateral clearance from the core and at least 30 mm of vertical clearance below the LiDAR dome.",
        2,
        {"width": 1560, "depth": 930},
    )
    l2_expected = (CONTRACTS_DIR / "user_example_l2.txt").read_bytes()
    assert l2.encode("utf-8") == l2_expected
    assert hashlib.sha256(l2.encode("utf-8")).hexdigest() == EXPECTED_HASHES["user_example_l2.txt"]

    l1 = prompt.format_user_prompt(
        "Leave 1.5\" between the bay and the core \u2013 it\u2019s tight.",
        1,
        None,
    )
    l1_expected = (CONTRACTS_DIR / "user_example_l1_no_table.txt").read_bytes()
    assert l1.encode("utf-8") == l1_expected
    assert hashlib.sha256(l1.encode("utf-8")).hexdigest() == EXPECTED_HASHES["user_example_l1_no_table.txt"]


def test_number_formatting() -> None:
    assert prompt.format_number(0) == "0"
    assert prompt.format_number(-0.0) == "0"
    assert prompt.format_number(-0.0004) == "0"
    assert prompt.format_number(59.8) == "59.8"
    assert prompt.format_number(30.001) == "30.001"
    assert prompt.format_number(-12.0) == "-12"
    assert prompt.format_number(100.0) == "100"
    with pytest.raises(ValueError):
        prompt.format_number(True)
    with pytest.raises(ValueError):
        prompt.format_number(float("nan"))
    with pytest.raises(ValueError):
        prompt.format_number(float("inf"))


def test_level_titles_and_bounds() -> None:
    assert prompt.level_title(1) == "level 1: existing bracket travel only, no redesign"
    assert prompt.level_title(2) == "level 2: redesign of the avionics bracket is approved"
    with pytest.raises(ValueError):
        prompt.level_title(3)
    l1 = prompt.format_user_prompt("x", 1, None)
    l2 = prompt.format_user_prompt("x", 2, None)
    assert "- AVIONICS_BAY: dx from -12 to 0; dy 0; dz 0" in l1
    assert "- AVIONICS_BAY: dx from -90 to 90; dy from -70 to 100; dz 0" in l2
    assert "- LIDAR_DOME: dx 0; dy from 0 to 8; dz 0" in l1
    assert "- every other part: no move" in l1
    assert "- no table measured" in l1
    assert "- 1560 wide, 930 deep" in prompt.format_user_prompt("x", 2, {"width": 1560, "depth": 930})


def test_canary_skeleton_is_clean_for_both_levels() -> None:
    for level in (1, 2):
        skeleton, hits = prompt.canary_skeleton(prompt.SYSTEM_V1, level)
        expected = prompt.SYSTEM_V1 + "\n" + prompt.format_user_prompt("x", level, None)
        assert skeleton == expected
        assert hits == [], (level, hits)
    assert "x" in prompt.format_user_prompt("x", 1, None)
    assert "- no table measured" in prompt.format_user_prompt("x", 1, None)


def test_b4_clear_matches_only_whole_token_case_sensitively() -> None:
    # "CLEAR" must never fire on "clearance" (would break every request with 500).
    hits = prompt.canary_scan_text("Give the avionics bay lateral clearance from the core.")
    assert [h for h in hits if h["pattern"] == "CLEAR"] == []

    hits = prompt.canary_scan_text("CLEAR")
    clear_hits = [h for h in hits if h["pattern"] == "CLEAR"]
    assert len(clear_hits) == 1
    assert clear_hits[0]["match"] == "CLEAR"
    assert clear_hits[0]["kind"] == "word"

    # Strict ASCII alphanumeric boundaries, case-sensitive.
    for text, expected in (
        ("CLEAR,", 1),
        ("(CLEAR)", 1),
        ("CLEAR_X", 1),
        ("xCLEAR", 0),
        ("CLEARANCE", 0),
        ("clear", 0),
        ("clearance", 0),
        ("PASS", 1),
        ("passes", 0),
        ("PASSES", 0),
    ):
        hits = prompt.canary_scan_text(text)
        got = sum(1 for h in hits if h["pattern"] in ("CLEAR", "PASS"))
        assert got == expected, (text, hits)


def test_all_canary_words_use_strict_boundaries() -> None:
    canary = json.loads((CONTRACTS_DIR / "canary_v1.json").read_text(encoding="utf-8"))
    assert canary["words"] == [
        "Preset target",
        "expectedOutcome",
        "Rev B",
        "REV_B",
        "margin",
        "shortfall",
        "BLOCKED",
        "CLEAR",
        "PASS",
        "WARNING",
        "SET_VARIANT",
    ]
    # Every word triggers when isolated.
    for word in canary["words"]:
        hits = prompt.canary_scan_text(f"prefix {word} suffix", canary)
        assert any(h["pattern"] == word for h in hits), word
    # No word triggers inside an alphanumeric run.
    for word in canary["words"]:
        if word.isalpha():
            hits = prompt.canary_scan_text(f"x{word}x", canary)
            assert not any(h["pattern"] == word for h in hits), word
    # Margin and shortfall are case-sensitive, like every canary word.
    hits = prompt.canary_scan_text("a large margin and a shortfall", canary)
    patterns = [h["pattern"] for h in hits]
    assert "margin" in patterns and "shortfall" in patterns


def test_number_canary_matches_complete_numbers_only() -> None:
    hits = prompt.canary_scan_text("margin 31.5 mm", prompt.CANARY)
    assert any(h["pattern"] == "31.5" and h["kind"] == "number" for h in hits)
    assert not any(h["pattern"] == "31.5" for h in prompt.canary_scan_text("31.55 mm"))
    assert not any(h["pattern"] == "31.5" for h in prompt.canary_scan_text("131.5 mm"))
    assert not any(h["pattern"] == "-12.0" for h in prompt.canary_scan_text("dx from -12 to 0"))
    assert any(h["pattern"] == "-12.0" for h in prompt.canary_scan_text("margin -12.0 mm"))
    assert not any(h["pattern"] == "5.0" for h in prompt.canary_scan_text("0 to 5 short strings"))
