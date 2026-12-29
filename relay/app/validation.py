"""Strict request validation for POST /v1/propose."""
from __future__ import annotations

import json
import math
import re
import unicodedata
from dataclasses import dataclass
from typing import Any, Dict, List, Mapping, Optional

from . import config, prompt

_UNICODE_SPACES = (
    "\u0009\u000a\u000b\u000c\u000d\u0020\u0085\u00a0\u1680"
    + "".join(chr(code) for code in range(0x2000, 0x200B))
    + "\u2028\u2029\u202f\u205f\u3000"
)
_SPACE_TRANSLATION = {ord(ch): " " for ch in _UNICODE_SPACES}
_REMOVED_CATEGORIES = frozenset(("Cc", "Cf", "Cs", "Co"))

PROPOSE_SCHEMA = "spatialspec.propose.request/1"
PART_IDS = frozenset(
    ("BASE_RING", "CORE_MANIFOLD", "AVIONICS_BAY", "THERMAL_RADIATOR", "LIDAR_DOME")
)
RULE_IDS = frozenset(("R1", "R2"))
AXES = frozenset(("X", "Y", "Z"))
ROOT_KEYS = frozenset(("schema", "design_level", "parts", "rules", "table_mm", "sentence"))
PART_KEYS = frozenset(("id", "center_mm", "size_mm"))
RULE_KEYS = frozenset(("id", "part_a", "part_b", "axis", "min_gap_mm"))
TABLE_KEYS = frozenset(("width", "depth"))
COORD_LIMIT = 10000.0
TABLE_MIN = 50.0
TABLE_MAX = 10000.0
SENTENCE_MAX = 200


class RequestError(Exception):
    """A request refusal with an HTTP status and a safe error code."""

    def __init__(self, status: int, code: str):
        super().__init__(code)
        self.status = status
        self.code = code


@dataclass(frozen=True)
class ValidatedRequest:
    design_level: int
    parts: List[Dict[str, Any]]
    rules: List[Dict[str, Any]]
    table_mm: Optional[Dict[str, float]]
    sentence: str


def clean_sentence(raw: str) -> str:
    """Clean in four ordered steps: spaces, invisible characters, trimming, NFC."""
    text = raw.translate(_SPACE_TRANSLATION)
    text = "".join(
        ch for ch in text if unicodedata.category(ch) not in _REMOVED_CATEGORIES
    )
    text = re.sub(r" +", " ", text).strip(" ")
    return unicodedata.normalize("NFC", text)


def check_content_type(value: Optional[str]) -> None:
    if not isinstance(value, str):
        raise RequestError(415, "bad_type")
    parts = [part.strip() for part in value.split(";")]
    media = parts[0].lower()
    if media != "application/json":
        raise RequestError(415, "bad_type")
    for param in parts[1:]:
        if not param:
            continue
        if "=" not in param:
            raise RequestError(415, "bad_type")
        key, val = param.split("=", 1)
        key = key.strip().lower()
        val = val.strip().strip('"').lower()
        if key == "charset" and val != "utf-8":
            raise RequestError(415, "bad_type")


def check_content_length(value: Optional[str]) -> int:
    if not isinstance(value, str) or not re.fullmatch(r"[0-9]+", value):
        raise RequestError(413, "too_large")
    # Bound the digit count before int(): Python raises ValueError above 4300 digits.
    if len(value) > 19:
        raise RequestError(413, "too_large")
    try:
        length = int(value)
    except (ValueError, OverflowError):
        raise RequestError(413, "too_large") from None
    if length > config.MAX_REQUEST_BYTES:
        raise RequestError(413, "too_large")
    return length


def _reject_constant(_value: str) -> Any:
    raise ValueError("non-finite JSON constant")


def _pairs_hook(pairs: List[Any]) -> Dict[str, Any]:
    result: Dict[str, Any] = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("duplicate key")
        result[key] = value
    return result


def _ensure_finite(value: Any) -> Any:
    if isinstance(value, float):
        if not math.isfinite(value):
            raise ValueError("non-finite number")
        return value
    if isinstance(value, list):
        return [_ensure_finite(item) for item in value]
    if isinstance(value, dict):
        return {key: _ensure_finite(item) for key, item in value.items()}
    return value


def parse_strict_json(raw: bytes) -> Any:
    try:
        text = raw.decode("utf-8")
        parsed = json.loads(
            text,
            object_pairs_hook=_pairs_hook,
            parse_constant=_reject_constant,
        )
        return _ensure_finite(parsed)
    except RequestError:
        raise
    except (UnicodeDecodeError, ValueError, TypeError, RecursionError):
        raise RequestError(400, "bad_request") from None


def _is_number(value: Any) -> bool:
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return False
    try:
        return math.isfinite(float(value))
    except OverflowError:
        return False


def _is_int_level(value: Any) -> bool:
    return type(value) is int and value in (1, 2)


def _within_tolerance(got: float, ref: float, tolerance: float) -> bool:
    return abs(got - ref) <= tolerance + 1e-9


def _validate_vec(value: Any) -> List[float]:
    if not isinstance(value, list) or len(value) != 3:
        raise RequestError(400, "bad_request")
    out: List[float] = []
    for item in value:
        if not _is_number(item):
            raise RequestError(400, "bad_request")
        number = float(item)
        if number < -COORD_LIMIT or number > COORD_LIMIT:
            raise RequestError(400, "bad_request")
        out.append(number)
    return out


def _validate_table(value: Any) -> Optional[Dict[str, float]]:
    if value is None:
        return None
    if not isinstance(value, dict) or set(value.keys()) != TABLE_KEYS:
        raise RequestError(400, "bad_request")
    out: Dict[str, float] = {}
    for key in ("width", "depth"):
        item = value[key]
        if not _is_number(item):
            raise RequestError(400, "bad_request")
        number = float(item)
        if number < TABLE_MIN or number > TABLE_MAX:
            raise RequestError(400, "bad_request")
        out[key] = number
    return out


def _validate_parts(
    parts: Any, catalog: Mapping[str, Any], tolerance: float
) -> List[Dict[str, Any]]:
    if not isinstance(parts, list) or len(parts) != 5:
        raise RequestError(400, "bad_request")
    expected = {part["id"]: part for part in catalog["parts"]}
    seen = set()
    out: List[Dict[str, Any]] = []
    for part in parts:
        if not isinstance(part, dict) or set(part.keys()) != PART_KEYS:
            raise RequestError(400, "bad_request")
        part_id = part["id"]
        if not isinstance(part_id, str) or part_id not in expected:
            raise RequestError(400, "bad_request")
        if part_id in seen:
            raise RequestError(400, "bad_request")
        seen.add(part_id)
        center = _validate_vec(part["center_mm"])
        size = _validate_vec(part["size_mm"])
        reference = expected[part_id]
        for got, ref in zip(center, reference["center_mm"]):
            if not _within_tolerance(got, float(ref), tolerance):
                raise RequestError(400, "bad_request")
        for got, ref in zip(size, reference["size_mm"]):
            if not _within_tolerance(got, float(ref), tolerance):
                raise RequestError(400, "bad_request")
        out.append(
            {
                "id": part_id,
                "center_mm": center,
                "size_mm": size,
            }
        )
    if seen != set(expected):
        raise RequestError(400, "bad_request")
    return out


def _validate_rules(
    rules: Any, catalog: Mapping[str, Any], tolerance: float
) -> List[Dict[str, Any]]:
    if not isinstance(rules, list) or len(rules) != 2:
        raise RequestError(400, "bad_request")
    expected = {rule["id"]: rule for rule in catalog["rules"]}
    seen = set()
    out: List[Dict[str, Any]] = []
    for rule in rules:
        if not isinstance(rule, dict) or set(rule.keys()) != RULE_KEYS:
            raise RequestError(400, "bad_request")
        rule_id = rule["id"]
        if not isinstance(rule_id, str) or rule_id not in expected:
            raise RequestError(400, "bad_request")
        if rule_id in seen:
            raise RequestError(400, "bad_request")
        seen.add(rule_id)
        part_a = rule["part_a"]
        part_b = rule["part_b"]
        axis = rule["axis"]
        if not all(isinstance(name, str) for name in (part_a, part_b, axis)):
            raise RequestError(400, "bad_request")
        if part_a not in PART_IDS or part_b not in PART_IDS:
            raise RequestError(400, "bad_request")
        if axis not in AXES:
            raise RequestError(400, "bad_request")
        min_gap = rule["min_gap_mm"]
        if not _is_number(min_gap):
            raise RequestError(400, "bad_request")
        reference = expected[rule_id]
        if (
            part_a != reference["part_a"]
            or part_b != reference["part_b"]
            or axis != reference["axis"]
            or not _within_tolerance(
                float(min_gap), float(reference["min_gap_mm"]), tolerance
            )
        ):
            raise RequestError(400, "bad_request")
        out.append(
            {
                "id": rule_id,
                "part_a": part_a,
                "part_b": part_b,
                "axis": axis,
                "min_gap_mm": float(min_gap),
            }
        )
    if seen != set(expected):
        raise RequestError(400, "bad_request")
    return out


def validate_propose_request(
    obj: Any, catalog: Optional[Mapping[str, Any]] = None
) -> ValidatedRequest:
    catalog_obj = prompt.CATALOG if catalog is None else catalog
    tolerance = float(catalog_obj.get("match_tolerance_mm", 0.001))
    if not isinstance(obj, dict) or set(obj.keys()) != ROOT_KEYS:
        raise RequestError(400, "bad_request")
    if obj["schema"] != PROPOSE_SCHEMA:
        raise RequestError(400, "bad_request")
    if not _is_int_level(obj["design_level"]):
        raise RequestError(400, "bad_request")
    parts = _validate_parts(obj["parts"], catalog_obj, tolerance)
    rules = _validate_rules(obj["rules"], catalog_obj, tolerance)
    table_mm = _validate_table(obj["table_mm"])

    sentence = obj["sentence"]
    if not isinstance(sentence, str):
        raise RequestError(400, "bad_request")
    if len(sentence) < 1 or len(sentence) > SENTENCE_MAX:
        raise RequestError(400, "bad_request")
    if clean_sentence(sentence) != sentence:
        raise RequestError(400, "bad_sentence")

    return ValidatedRequest(
        design_level=int(obj["design_level"]),
        parts=parts,
        rules=rules,
        table_mm=table_mm,
        sentence=sentence,
    )


def parse_propose_body(raw: bytes) -> ValidatedRequest:
    if len(raw) > config.MAX_REQUEST_BYTES:
        raise RequestError(413, "too_large")
    parsed = parse_strict_json(raw)
    return validate_propose_request(parsed)
