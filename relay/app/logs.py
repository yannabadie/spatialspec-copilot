"""One JSON log line per request with a closed field allowlist."""
from __future__ import annotations

import json
import sys
from datetime import datetime, timezone
from typing import Any, Dict, Optional, TextIO

LOG_FIELDS = (
    "ts",
    "request_id",
    "class",
    "outcome",
    "http_status",
    "latency_ms",
    "prompt_tokens",
    "output_tokens",
    "thoughts_tokens",
    "cost_micro_usd",
    "design_level",
    "sentence_len",
    "finish_reason",
    "model_version",
    "prompt_id",
    "revision",
)


def utc_timestamp(now: float) -> str:
    moment = datetime.fromtimestamp(float(now), tz=timezone.utc)
    return moment.strftime("%Y-%m-%dT%H:%M:%S.") + f"{moment.microsecond // 1000:03d}Z"


def make_entry(
    now: float,
    request_id: str,
    prompt_id: str,
    revision: Optional[str],
    **fields: Any,
) -> Dict[str, Any]:
    entry: Dict[str, Any] = {field: None for field in LOG_FIELDS}
    entry["ts"] = utc_timestamp(now)
    entry["request_id"] = request_id
    entry["prompt_id"] = prompt_id
    entry["revision"] = revision
    for key, value in fields.items():
        if key not in entry:
            raise KeyError(f"unknown log field: {key}")
        entry[key] = value
    return entry


def write_line(entry: Dict[str, Any], stream: Optional[TextIO] = None) -> None:
    ordered = {field: entry.get(field) for field in LOG_FIELDS}
    line = json.dumps(ordered, ensure_ascii=True, separators=(",", ":"))
    target = sys.stdout if stream is None else stream
    target.write(line + "\n")
    target.flush()
