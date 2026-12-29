"""Strict request validation tests for the SpatialSpec relay."""
from __future__ import annotations

import copy
import json
from pathlib import Path

import pytest

from app import validation


SPEC_EXAMPLE_BODY = (
    '{"schema":"spatialspec.propose.request/1","design_level":2,"parts":['
    '{"id":"BASE_RING","center_mm":[0,-160,0],"size_mm":[242,59.8,242]},'
    '{"id":"CORE_MANIFOLD","center_mm":[0,-10,0],"size_mm":[140,226.4,140]},'
    '{"id":"AVIONICS_BAY","center_mm":[-160,10,20],"size_mm":[141,120,113]},'
    '{"id":"THERMAL_RADIATOR","center_mm":[127,15,-10],"size_mm":[49.5,186,159]},'
    '{"id":"LIDAR_DOME","center_mm":[0,160,0],"size_mm":[130,170,130]}],'
    '"rules":[{"id":"R1","part_a":"AVIONICS_BAY","part_b":"CORE_MANIFOLD","axis":"X","min_gap_mm":30},'
    '{"id":"R2","part_a":"LIDAR_DOME","part_b":"AVIONICS_BAY","axis":"Y","min_gap_mm":25}],'
    '"table_mm":{"width":1560,"depth":930},'
    '"sentence":"Give the avionics bay at least 45 mm of lateral clearance from the core and at least 30 mm of vertical clearance below the LiDAR dome."}'
)


def valid_body() -> dict:
    return json.loads(SPEC_EXAMPLE_BODY)


def error_of(callable_obj):
    with pytest.raises(validation.RequestError) as excinfo:
        callable_obj()
    return excinfo.value.status, excinfo.value.code


def test_spec_example_body_is_789_bytes() -> None:
    assert len(SPEC_EXAMPLE_BODY.encode("utf-8")) == 789
    parsed = validation.parse_propose_body(SPEC_EXAMPLE_BODY.encode("utf-8"))
    assert parsed.design_level == 2
    assert parsed.table_mm == {"width": 1560, "depth": 930}
    assert len(parsed.parts) == 5
    assert parsed.sentence.startswith("Give the avionics bay")


def test_sentence_cases_match_contract() -> None:
    cases_path = Path(__file__).resolve().parents[2] / "contracts" / "change-request-v1" / "sentence_cases.json"
    cases = json.loads(cases_path.read_text(encoding="utf-8"))["cases"]
    assert len(cases) == 11
    for case in cases:
        cleaned = validation.clean_sentence(case["raw"])
        assert cleaned == case["clean"], case
        assert validation.clean_sentence(cleaned) == cleaned, case


@pytest.mark.parametrize(
    "raw,expected",
    [
        ("a\tb", "a b"),
        ("a\u00a0\u202fb", "a b"),
        ("e\u200d\u0301", "\u00e9"),
        ("cafe\u0301", "caf\u00e9"),
        ("\ufeffx\u200b", "x"),
        (" \u3000 ", ""),
    ],
)
def test_clean_sentence_examples(raw: str, expected: str) -> None:
    assert validation.clean_sentence(raw) == expected


def test_content_type_rules() -> None:
    validation.check_content_type("application/json")
    validation.check_content_type("application/json; charset=utf-8")
    validation.check_content_type("Application/JSON; Charset=UTF-8")
    for bad in (None, "", "text/plain", "application/xml", "application/jsonp", "application/json; charset=iso-8859-1"):
        assert error_of(lambda bad=bad: validation.check_content_type(bad)) == (415, "bad_type")


def test_content_length_rules() -> None:
    validation.check_content_length("0")
    validation.check_content_length("2048")
    for bad in (None, "", "-1", "abc", "2049", "4096", " 12"):
        assert error_of(lambda bad=bad: validation.check_content_length(bad)) == (413, "too_large")


def test_content_length_huge_digits_are_too_large_not_value_error() -> None:
    for bad in ("9" * 5000, "9" * 4301, "0" * 5000, "1" + "0" * 400):
        assert error_of(lambda bad=bad: validation.check_content_length(bad)) == (413, "too_large")
    assert validation.check_content_length("00002048") == 2048


def test_strict_json_rejects_duplicate_keys_and_non_finite() -> None:
    assert validation.parse_strict_json(b'{"a": 1}') == {"a": 1}
    assert error_of(lambda: validation.parse_strict_json(b'{"a":1,"a":2}')) == (400, "bad_request")
    assert error_of(lambda: validation.parse_strict_json(b'{"a":1,"\\u0061":2}')) == (400, "bad_request")
    assert error_of(lambda: validation.parse_strict_json(b'{"a":1,"\\u0061":1}')) == (400, "bad_request")
    assert error_of(lambda: validation.parse_strict_json(b'{"a":NaN}')) == (400, "bad_request")
    assert error_of(lambda: validation.parse_strict_json(b'{"a":Infinity}')) == (400, "bad_request")
    assert error_of(lambda: validation.parse_strict_json(b'{"a":-Infinity}')) == (400, "bad_request")
    assert error_of(lambda: validation.parse_strict_json(b'{"a":1e309}')) == (400, "bad_request")
    assert error_of(lambda: validation.parse_strict_json(b'{"a":')) == (400, "bad_request")
    assert error_of(lambda: validation.parse_strict_json(b'\xff\xfe')) == (400, "bad_request")
    assert error_of(
        lambda: validation.validate_propose_request(validation.parse_strict_json(b'[1,2]'))
    ) == (400, "bad_request")


def test_root_schema_refusals() -> None:
    assert error_of(lambda: validation.validate_propose_request([])) == (400, "bad_request")
    assert error_of(lambda: validation.validate_propose_request("x")) == (400, "bad_request")
    body = valid_body()
    body["extra"] = 1
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    del body["table_mm"]
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["schema"] = "spatialspec.propose.request/2"
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    for bad_level in (0, 3, "2", True, False, 1.0, None, [2]):
        body = valid_body()
        body["design_level"] = bad_level
        assert error_of(lambda body=body: validation.validate_propose_request(body)) == (400, "bad_request")


def test_parts_validation_and_geometry_tolerance() -> None:
    body = valid_body()
    body["parts"] = body["parts"][:4]
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["parts"].append(copy.deepcopy(body["parts"][0]))
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["parts"][0]["id"] = "UNKNOWN"
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["parts"][0]["extra"] = 0
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["parts"][0]["center_mm"] = [0, -160]
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["parts"][0]["center_mm"] = [0, True, 0]
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["parts"][0]["center_mm"] = [0, 10000.1, 0]
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["parts"][0]["center_mm"][1] = -160.001
    validation.validate_propose_request(body)  # exactly at tolerance accepted
    body = valid_body()
    body["parts"][0]["center_mm"][1] = -160.0011
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["parts"][4]["size_mm"][0] = 130.0011
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")


def test_rules_validation_and_geometry_tolerance() -> None:
    body = valid_body()
    body["rules"] = body["rules"][:1]
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["rules"][1]["id"] = "R1"
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["rules"][0]["axis"] = "W"
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["rules"][0]["part_a"], body["rules"][0]["part_b"] = (
        body["rules"][0]["part_b"],
        body["rules"][0]["part_a"],
    )
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["rules"][0]["min_gap_mm"] = True
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["rules"][0]["min_gap_mm"] = 30.001
    validation.validate_propose_request(body)
    body = valid_body()
    body["rules"][0]["min_gap_mm"] = 30.0011
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["rules"][0]["extra"] = "x"
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")


def test_table_validation() -> None:
    body = valid_body()
    body["table_mm"] = None
    assert validation.validate_propose_request(body).table_mm is None
    body = valid_body()
    body["table_mm"] = {"width": 50, "depth": 10000}
    assert validation.validate_propose_request(body).table_mm == {"width": 50, "depth": 10000}
    for bad in (
        True,
        {"width": 49, "depth": 930},
        {"width": 10001, "depth": 930},
        {"width": 1560},
        {"width": 1560, "depth": 930, "height": 10},
        {"width": True, "depth": 930},
        {"width": "1560", "depth": 930},
    ):
        body = valid_body()
        body["table_mm"] = bad
        assert error_of(lambda body=body: validation.validate_propose_request(body)) == (400, "bad_request")


def test_sentence_validation() -> None:
    body = valid_body()
    body["sentence"] = 42
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["sentence"] = ""
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    body = valid_body()
    body["sentence"] = "a" * 201
    assert error_of(lambda: validation.validate_propose_request(body)) == (400, "bad_request")
    for dirty in ("  lead", "double  space", "trail ", "tab\there", "cafe\u0301"):
        body = valid_body()
        body["sentence"] = dirty
        assert error_of(lambda body=body: validation.validate_propose_request(body)) == (400, "bad_sentence")
    body = valid_body()
    body["sentence"] = "caf\u00e9"
    assert validation.validate_propose_request(body).sentence == "caf\u00e9"
    body = valid_body()
    body["sentence"] = "a" * 200
    assert len(validation.validate_propose_request(body).sentence) == 200


def test_body_too_large_is_refused() -> None:
    assert error_of(lambda: validation.parse_propose_body(b"x" * 2049)) == (413, "too_large")
    assert error_of(lambda: validation.parse_propose_body(b'{"sentence":"a"}')) == (400, "bad_request")


@pytest.mark.parametrize(
    "path",
    [
        ("rules", 0, "min_gap_mm"),
        ("rules", 1, "min_gap_mm"),
        ("table_mm", "width"),
        ("table_mm", "depth"),
        ("parts", 0, "center_mm", 0),
        ("parts", 2, "size_mm", 1),
    ],
)
def test_huge_integer_is_rejected_as_bad_request(path) -> None:
    body = valid_body()
    target = body
    for key in path[:-1]:
        target = target[key]
    target[path[-1]] = 10**400
    raw = json.dumps(body, separators=(",", ":")).encode()
    assert error_of(lambda: validation.parse_propose_body(raw)) == (400, "bad_request")


@pytest.mark.parametrize("field", ["part_a", "part_b", "axis"])
@pytest.mark.parametrize("value", [[], {}, ["X"], 1, None])
def test_rule_names_must_be_strings(field: str, value) -> None:
    body = valid_body()
    body["rules"][0][field] = value
    raw = json.dumps(body, separators=(",", ":")).encode()
    assert error_of(lambda: validation.parse_propose_body(raw)) == (400, "bad_request")
