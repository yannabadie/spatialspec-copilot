"""Per-address limits and judge code checks without keeping addresses in clear.

The table key is HMAC-SHA256(process-random key, canonical address) truncated
to 16 bytes. IPv6 addresses are reduced to their /64 prefix. Plain addresses,
codes and hashed addresses are never logged.
"""
from __future__ import annotations

import functools
import hashlib
import hmac
import ipaddress
import math
import re
import secrets
import threading
from collections import OrderedDict
from dataclasses import dataclass, field
from datetime import datetime, time, timedelta, timezone
from typing import Dict, List, Optional


class RateLimitError(Exception):
    """Per-address rate limit reached; carries the Retry-After value in seconds."""

    def __init__(self, retry_after_s: int):
        super().__init__("rate_limited")
        self.retry_after_s = max(1, int(retry_after_s))


class BadJudgeCodeError(Exception):
    """A code header was supplied but matches neither judge nor ops fingerprint."""


def normalize_code(raw: str) -> str:
    """Uppercase, drop dashes and spaces."""
    return re.sub(r"[-\s]", "", raw).upper()


def hash_code(raw: str) -> str:
    return hashlib.sha256(normalize_code(raw).encode("utf-8")).hexdigest()


def classify_code(raw_code: str, judge_sha256: str, ops_sha256: str) -> Optional[str]:
    """Compare the code digest against BOTH fingerprints, with no early exit."""
    digest = hashlib.sha256(normalize_code(raw_code).encode("utf-8")).hexdigest()
    is_judge = hmac.compare_digest(digest, judge_sha256)
    is_ops = hmac.compare_digest(digest, ops_sha256)
    if is_judge:
        return "judge"
    if is_ops:
        return "ops"
    return None


def extract_client_ip(xff_header: Optional[str], xff_index: int) -> Optional[str]:
    """Read X-Forwarded-For at `xff_index`, counted from the right (0 = rightmost)."""
    if not isinstance(xff_header, str) or xff_header == "":
        return None
    parts = [part.strip() for part in xff_header.split(",")]
    if xff_index < 0 or xff_index >= len(parts):
        return None
    value = parts[len(parts) - 1 - xff_index]
    if value == "":
        return None
    # Tolerate quoted values produced by some proxies.
    if len(value) >= 2 and value[0] == '"' and value[-1] == '"':
        value = value[1:-1].strip()
    return value or None


def _parse_ip(value: str):
    candidate = value.strip()
    if candidate.startswith("[") and "]" in candidate:
        candidate = candidate[1 : candidate.index("]")]
    elif re.fullmatch(r"[^:]+:[0-9]+", candidate):
        candidate = candidate.rsplit(":", 1)[0]
    return ipaddress.ip_address(candidate)


def canonical_client_ip(raw: Optional[str]) -> Optional[str]:
    """Canonical address; IPv6 is reduced to its /64 prefix; invalid input -> None."""
    if not isinstance(raw, str) or raw.strip() == "":
        return None
    try:
        address = _parse_ip(raw)
    except ValueError:
        return None
    if isinstance(address, ipaddress.IPv6Address):
        if address.ipv4_mapped is not None:
            return str(address.ipv4_mapped)
        network = ipaddress.IPv6Network((address, 64), strict=False)
        return str(network.network_address)
    return str(address)


@dataclass
class _Entry:
    public_window: List[float] = field(default_factory=list)
    judge_window: List[float] = field(default_factory=list)
    wrong_window: List[float] = field(default_factory=list)
    public_day: str = ""
    public_day_count: int = 0


def _locked(method):
    """gunicorn serves eight threads: check and update must be one step."""

    @functools.wraps(method)
    def wrapper(self, *args, **kwargs):
        with self._lock:
            return method(self, *args, **kwargs)

    return wrapper


class Limits:
    WINDOW_S = 600
    PUBLIC_PER_WINDOW = 5
    PUBLIC_PER_DAY = 20
    JUDGE_PER_WINDOW = 15
    WRONG_CODE_PER_WINDOW = 5
    MAX_ENTRIES = 10_000

    def __init__(
        self,
        judge_code_sha256: str,
        ops_code_sha256: str,
        xff_index: int,
        *,
        key: Optional[bytes] = None,
        max_entries: int = MAX_ENTRIES,
    ):
        self._judge_sha = judge_code_sha256.lower()
        self._ops_sha = ops_code_sha256.lower()
        self._xff_index = int(xff_index)
        self._key = secrets.token_bytes(32) if key is None else bytes(key)
        self._max_entries = int(max_entries)
        self._lock = threading.Lock()
        self._entries: "OrderedDict[bytes, _Entry]" = OrderedDict()

    def __len__(self) -> int:
        return len(self._entries)

    def client_key(self, xff_header: Optional[str]) -> bytes:
        raw = extract_client_ip(xff_header, self._xff_index)
        canonical = canonical_client_ip(raw)
        address = canonical if canonical is not None else "unknown"
        return hmac.new(self._key, address.encode("utf-8"), hashlib.sha256).digest()[:16]

    def _prune_window(self, hits: List[float], now: float) -> None:
        cutoff = now - self.WINDOW_S
        index = 0
        while index < len(hits) and hits[index] <= cutoff:
            index += 1
        if index:
            del hits[:index]

    def _prune_entry(self, entry: _Entry, now: float) -> None:
        self._prune_window(entry.public_window, now)
        self._prune_window(entry.judge_window, now)
        self._prune_window(entry.wrong_window, now)
        today = _utc_day(now)
        if entry.public_day != today:
            entry.public_day = today
            entry.public_day_count = 0

    def _ensure_entry(self, key: bytes, now: float) -> _Entry:
        entry = self._entries.get(key)
        if entry is not None:
            self._entries.move_to_end(key)
            self._prune_entry(entry, now)
            return entry
        while len(self._entries) >= self._max_entries:
            self._entries.popitem(last=False)
        entry = _Entry(public_day=_utc_day(now))
        self._entries[key] = entry
        return entry

    def _retry_after(self, oldest: float, now: float) -> int:
        return max(1, int(math.ceil(oldest + self.WINDOW_S - now)))

    @_locked
    def resolve_class(
        self, code_header: Optional[str], xff_header: Optional[str], now: float
    ) -> str:
        """Step 3 of a request: public / judge / ops / 403, with prior wrong-code block."""
        if code_header is None:
            return "public"
        key = self.client_key(xff_header)
        entry = self._entries.get(key)
        if entry is not None:
            self._entries.move_to_end(key)
            self._prune_entry(entry, now)
            if len(entry.wrong_window) >= self.WRONG_CODE_PER_WINDOW:
                raise RateLimitError(self._retry_after(entry.wrong_window[0], now))
        classification = classify_code(code_header, self._judge_sha, self._ops_sha)
        if classification is None:
            entry = self._ensure_entry(key, now)
            entry.wrong_window.append(now)
            raise BadJudgeCodeError()
        return classification

    @_locked
    def check_address_limit(self, cls: str, xff_header: Optional[str], now: float) -> None:
        """Step 4 of a request: per-address limits; ops has none."""
        if cls == "ops":
            return
        key = self.client_key(xff_header)
        entry = self._ensure_entry(key, now)
        if cls == "judge":
            if len(entry.judge_window) >= self.JUDGE_PER_WINDOW:
                raise RateLimitError(self._retry_after(entry.judge_window[0], now))
            entry.judge_window.append(now)
            return
        if cls != "public":
            raise ValueError("unknown class")
        waits: List[int] = []
        if len(entry.public_window) >= self.PUBLIC_PER_WINDOW:
            waits.append(self._retry_after(entry.public_window[0], now))
        if entry.public_day_count >= self.PUBLIC_PER_DAY:
            waits.append(_seconds_until_utc_midnight(now))
        if waits:
            raise RateLimitError(max(waits))
        entry.public_window.append(now)
        entry.public_day_count += 1


def _utc_day(now: float) -> str:
    return datetime.fromtimestamp(float(now), tz=timezone.utc).strftime("%Y-%m-%d")


def _seconds_until_utc_midnight(now: float) -> int:
    current = datetime.fromtimestamp(float(now), tz=timezone.utc)
    next_day = (current + timedelta(days=1)).date()
    midnight = datetime.combine(next_day, time(0, 0), tzinfo=timezone.utc).timestamp()
    return max(1, int(math.ceil(midnight - float(now))))
