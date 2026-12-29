#!/usr/bin/env python3
"""Frozen prompt `eafd01b1923c39c5` of SpatialSpec Copilot v1.1.

Builds the user message `user_v1.txt` from `catalog.json`, exposes the system
instruction `system_v1.txt`, the Vertex schema `response_schema_v1.json` and the
canary `canary_v1.json`, and recomputes `prompt_id`.

Standard library only. UTF-8, LF line endings.
"""
from __future__ import annotations

import hashlib
import json
import re
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

CONTRACTS_DIR = (
    Path(__file__).resolve().parents[2] / "contracts" / "change-request-v1"
)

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
EXPECTED_PROMPT_ID = "eafd01b1923c39c5"


def _read_bytes(name: str) -> bytes:
    return (CONTRACTS_DIR / name).read_bytes()


SYSTEM_V1_BYTES = _read_bytes("system_v1.txt")
USER_V1_BYTES = _read_bytes("user_v1.txt")
SCHEMA_V1_BYTES = _read_bytes("response_schema_v1.json")
CATALOG_BYTES = _read_bytes("catalog.json")
CANARY_BYTES = _read_bytes("canary_v1.json")
LENGTH_CASES_BYTES = _read_bytes("length_cases.json")
VERIFIER_CASES_BYTES = _read_bytes("verifier_cases.json")
SENTENCE_CASES_BYTES = _read_bytes("sentence_cases.json")
USER_EXAMPLE_L2_BYTES = _read_bytes("user_example_l2.txt")
USER_EXAMPLE_L1_NO_TABLE_BYTES = _read_bytes("user_example_l1_no_table.txt")

SYSTEM_V1: str = SYSTEM_V1_BYTES.decode("utf-8")
USER_V1_TEMPLATE: str = USER_V1_BYTES.decode("utf-8")
RESPONSE_SCHEMA_V1: Dict[str, Any] = json.loads(SCHEMA_V1_BYTES.decode("utf-8"))
CATALOG: Dict[str, Any] = json.loads(CATALOG_BYTES.decode("utf-8"))
CANARY: Dict[str, Any] = json.loads(CANARY_BYTES.decode("utf-8"))

CATALOG_PARTS: List[Dict[str, Any]] = CATALOG["parts"]
CATALOG_RULES: List[Dict[str, Any]] = CATALOG["rules"]
CATALOG_LEVELS: Dict[str, Any] = CATALOG["levels"]


def compute_prompt_id(system: bytes, user: bytes, schema: bytes) -> str:
    """First 16 characters of the SHA-256 of the three files joined together,
    separated by the byte 0x1E."""
    return hashlib.sha256(system + b"\x1e" + user + b"\x1e" + schema).hexdigest()[:16]


PROMPT_ID = compute_prompt_id(SYSTEM_V1_BYTES, USER_V1_BYTES, SCHEMA_V1_BYTES)
if PROMPT_ID != EXPECTED_PROMPT_ID:
    raise RuntimeError(f"unexpected prompt_id: {PROMPT_ID} (expected {EXPECTED_PROMPT_ID})")


def check_contracts() -> Dict[str, Any]:
    """Recompute sizes, SHA-256 and prompt_id; raise if a single byte differs."""
    blobs = {
        "system_v1.txt": SYSTEM_V1_BYTES,
        "user_v1.txt": USER_V1_BYTES,
        "response_schema_v1.json": SCHEMA_V1_BYTES,
        "catalog.json": CATALOG_BYTES,
        "canary_v1.json": CANARY_BYTES,
        "length_cases.json": LENGTH_CASES_BYTES,
        "verifier_cases.json": VERIFIER_CASES_BYTES,
        "sentence_cases.json": SENTENCE_CASES_BYTES,
        "user_example_l2.txt": USER_EXAMPLE_L2_BYTES,
        "user_example_l1_no_table.txt": USER_EXAMPLE_L1_NO_TABLE_BYTES,
    }
    out: Dict[str, Any] = {}
    for name, data in blobs.items():
        sha = hashlib.sha256(data).hexdigest()
        if sha != EXPECTED_HASHES[name]:
            raise RuntimeError(f"{name}: SHA-256 {sha} != {EXPECTED_HASHES[name]}")
        if b"\r" in data:
            raise RuntimeError(f"{name}: CRLF not allowed")
        out[name] = {"bytes": len(data), "sha256": sha}
    pid = compute_prompt_id(SYSTEM_V1_BYTES, USER_V1_BYTES, SCHEMA_V1_BYTES)
    if pid != EXPECTED_PROMPT_ID:
        raise RuntimeError(f"prompt_id {pid} != {EXPECTED_PROMPT_ID}")
    return {"prompt_id": pid, "files": out}


def format_number(value: Any) -> str:
    """At most three decimals, trailing zeros removed, never `-0`."""
    if isinstance(value, bool):
        raise ValueError("boolean is not allowed as a number")
    x = float(value)
    if x != x or x in (float("inf"), float("-inf")):
        raise ValueError("number must be finite")
    s = f"{x:.3f}".rstrip("0").rstrip(".")
    if s in ("", "-0", "-"):
        return "0"
    return s


def _part_line(part: Dict[str, Any]) -> str:
    cx, cy, cz = (format_number(v) for v in part["center_mm"])
    sx, sy, sz = (format_number(v) for v in part["size_mm"])
    return f"- {part['id']}: centre ({cx}, {cy}, {cz}); size ({sx}, {sy}, {sz})"


def _rule_line(rule: Dict[str, Any]) -> str:
    return (
        f"- {rule['id']}: the gap between {rule['part_a']} and {rule['part_b']} "
        f"on {rule['axis']} is at least {format_number(rule['min_gap_mm'])}"
    )


def level_title(level: int) -> str:
    lvl = int(level)
    if lvl == 1:
        return "level 1: existing bracket travel only, no redesign"
    if lvl == 2:
        return "level 2: redesign of the avionics bracket is approved"
    raise ValueError(f"invalid design level: {level!r}")


def _axis_range(part_moves: Dict[str, Any], key: str) -> Tuple[float, float]:
    rng = part_moves.get(key)
    if rng is None:
        return (0.0, 0.0)
    lo, hi = rng
    return (float(lo), float(hi))


def _axis_text(name: str, part_moves: Dict[str, Any], key: str) -> str:
    lo, hi = _axis_range(part_moves, key)
    if lo == 0.0 and hi == 0.0:
        return f"{name} 0"
    if lo == hi:
        return f"{name} {format_number(lo)}"
    return f"{name} from {format_number(lo)} to {format_number(hi)}"


def _moves_lines(level: int) -> List[str]:
    lvl = CATALOG_LEVELS[str(int(level))]
    lines: List[str] = []
    for part_id in ("AVIONICS_BAY", "LIDAR_DOME"):
        pm = lvl.get(part_id, {})
        lines.append(
            f"- {part_id}: {_axis_text('dx', pm, 'dx_mm')}; "
            f"{_axis_text('dy', pm, 'dy_mm')}; {_axis_text('dz', pm, 'dz_mm')}"
        )
    lines.append("- every other part: no move")
    return lines


def format_table(table_mm: Optional[Dict[str, Any]]) -> str:
    """`table_mm`: None (no measured table) or {"width": .., "depth": ..} in mm."""
    if table_mm is None:
        return "- no table measured"
    if "width" not in table_mm or "depth" not in table_mm:
        raise ValueError("table_mm must contain width and depth")
    width = float(table_mm["width"])
    depth = float(table_mm["depth"])
    if not (50 <= width <= 10000 and 50 <= depth <= 10000):
        raise ValueError("table dimensions out of bounds")
    return f"- {format_number(width)} wide, {format_number(depth)} deep"


def format_user_prompt(sentence: str, level: int, table_mm: Optional[Dict[str, Any]] = None) -> str:
    """Format `user_v1.txt` byte for byte."""
    if not isinstance(sentence, str) or sentence == "":
        raise ValueError("sentence must be a non-empty string")
    boxes = "\n".join(_part_line(p) for p in CATALOG_PARTS)
    rules = "\n".join(_rule_line(r) for r in CATALOG_RULES)
    moves = "\n".join(_moves_lines(level))
    table = format_table(table_mm)
    sentence_json = json.dumps(sentence, ensure_ascii=False)
    return USER_V1_TEMPLATE.replace("{boxes}", boxes).replace("{rules}", rules).replace(
        "{level_title}", level_title(level)
    ).replace("{moves}", moves).replace("{table}", table).replace("{sentence_json}", sentence_json)


def system_prompt() -> str:
    return SYSTEM_V1


def response_schema() -> Dict[str, Any]:
    return RESPONSE_SCHEMA_V1


# ---------------------------------------------------------------------------
# Relay canary: no computed value is sent to the model
# ---------------------------------------------------------------------------

def _word_patterns(canary: Dict[str, Any]) -> List[Tuple[str, re.Pattern]]:
    # Strict ASCII alphanumeric boundaries, case-sensitive, for every word in
    # canary_v1.json. "CLEAR" never matches "clearance", while the isolated
    # token "CLEAR" is caught.
    patterns: List[Tuple[str, re.Pattern]] = []
    for w in canary["words"]:
        pat = re.compile(r"(?<![A-Za-z0-9])" + re.escape(w) + r"(?![A-Za-z0-9])")
        patterns.append((w, pat))
    return patterns


def _number_patterns(canary: Dict[str, Any]) -> List[Tuple[str, re.Pattern]]:
    return [
        (num, re.compile(r"(?<![0-9.])" + re.escape(num) + r"(?![0-9])"))
        for num in canary["numbers"]
    ]


def canary_scan_text(text: str, canary: Optional[Dict[str, Any]] = None) -> List[Dict[str, Any]]:
    canary = canary or CANARY
    hits: List[Dict[str, Any]] = []
    for word, pat in _word_patterns(canary):
        for m in pat.finditer(text):
            hits.append({"pattern": word, "match": m.group(0), "start": m.start(), "kind": "word"})
    for num, pat in _number_patterns(canary):
        for m in pat.finditer(text):
            hits.append({"pattern": num, "match": m.group(0), "start": m.start(), "kind": "number"})
    return hits


def canary_skeleton(system_text: str, level: int, canary: Optional[Dict[str, Any]] = None) -> Tuple[str, List[Dict[str, Any]]]:
    """System instruction followed by the message, with the sentence replaced by
    `x` and the table line by `- no table measured`."""
    skeleton = system_text + "\n" + format_user_prompt("x", level, None)
    return skeleton, canary_scan_text(skeleton, canary)


if __name__ == "__main__":
    print(json.dumps(check_contracts(), indent=2, ensure_ascii=False))
