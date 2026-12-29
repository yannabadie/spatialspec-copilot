"""Persistent budget ledger stored as one Cloud Storage object.

The decision functions are pure and never touch the storage. Storage access is
fail-closed: a missing, unreadable or unreachable object refuses the request,
and the relay never recreates the ledger at zero.
"""
from __future__ import annotations

import copy
import json
import math
import random
import re
import threading
import time
from datetime import datetime, timezone
from typing import Any, Callable, Dict, Optional, Tuple

from . import config

SCHEMA = "spatialspec.ledger/1"
RESERVE = config.RESERVE_MICRO_USD
OPEN_TTL_S = config.OPEN_TTL_S
DAY_TOTAL = config.DAY_TOTAL
LIMITS = {
    "public": (
        config.PUBLIC_CALLS_MAX,
        config.PUBLIC_BUDGET_MICRO_USD,
        config.PUBLIC_DAY_MAX,
    ),
    "judge": (
        config.JUDGE_CALLS_MAX,
        config.JUDGE_BUDGET_MICRO_USD,
        config.JUDGE_DAY_MAX,
    ),
    "ops": (
        config.OPS_CALLS_MAX,
        config.OPS_BUDGET_MICRO_USD,
        config.OPS_DAY_MAX,
    ),
}
CLASSES = ("public", "judge", "ops")
_DAY_RE = re.compile(r"[0-9]{4}-[0-9]{2}-[0-9]{2}")


class LedgerError(Exception):
    """Base class for fail-closed ledger refusals."""


class LedgerUnavailable(LedgerError):
    """Storage unreachable or retries exhausted."""


class LedgerMissing(LedgerError):
    """The ledger object does not exist; it is never recreated."""


class LedgerCorrupt(LedgerError):
    """The ledger object is not a valid v1 document."""


class StorageError(Exception):
    """Backend error raised by storage adapters."""


class StorageMissing(StorageError):
    """The backend object was not found (HTTP 404)."""


class StorageUnavailable(StorageError):
    """Transient backend error (HTTP 412, 429, 503, timeout)."""


class StoragePreconditionFailed(StorageUnavailable):
    """Generation precondition failed (HTTP 412), a retryable conflict."""


def utc_day(now: float) -> str:
    return datetime.fromtimestamp(float(now), tz=timezone.utc).strftime("%Y-%m-%d")


def new_document(day: str) -> Dict[str, Any]:
    return {
        "schema": SCHEMA,
        "day_utc": day,
        "day_calls": {cls: 0 for cls in CLASSES},
        "calls": {cls: 0 for cls in CLASSES},
        "micro_usd": {cls: 0 for cls in CLASSES},
        "open": {},
    }


def _roll(doc: Dict[str, Any], now: float, day: str) -> Dict[str, Any]:
    """Start a new day if needed and close reservations that are too old."""
    doc = copy.deepcopy(doc)
    if doc["day_utc"] < day:
        doc["day_utc"] = day
        doc["day_calls"] = dict.fromkeys(LIMITS, 0)
    for rid, hold in list(doc["open"].items()):
        if now - hold["at"] > OPEN_TTL_S:
            doc["micro_usd"][hold["class"]] += hold["micro_usd"]
            del doc["open"][rid]
    return doc


def book(
    doc: Dict[str, Any],
    rid: str,
    cls: str,
    now: float,
    day: str,
    public_released: int = 500,
) -> Tuple[Optional[Dict[str, Any]], str]:
    """Return (document to write or None, decision)."""
    if rid in doc["open"]:
        return None, "ok"  # our previous write went through
    doc = _roll(doc, now, day)
    calls, budget, per_day = LIMITS[cls]
    if cls == "public":
        calls = min(calls, public_released)
    held = sum(h["micro_usd"] for h in doc["open"].values() if h["class"] == cls)
    if doc["calls"][cls] >= calls or doc["micro_usd"][cls] + held + RESERVE > budget:
        return None, "quota_total"
    if doc["day_calls"][cls] >= per_day or sum(doc["day_calls"].values()) >= DAY_TOTAL:
        return None, "quota_day"
    doc["calls"][cls] += 1
    doc["day_calls"][cls] += 1
    doc["open"][rid] = {"class": cls, "micro_usd": RESERVE, "at": now}
    return doc, "ok"


def settle(
    doc: Dict[str, Any], rid: str, cost_micro_usd: int
) -> Tuple[Optional[Dict[str, Any]], str]:
    """Actual cost, 0 if Vertex returned an error, RESERVE if we cannot know."""
    if rid not in doc["open"]:
        return None, "ok"  # already settled, or expired and counted in full
    doc = copy.deepcopy(doc)
    hold = doc["open"].pop(rid)
    doc["micro_usd"][hold["class"]] += cost_micro_usd
    return doc, "ok"


def public_status(
    doc: Dict[str, Any], now: float, day: str, public_released: int = 500
) -> str:
    """Health status for the public quota; never mutates the document."""
    rolled = _roll(doc, now, day)
    calls, budget, per_day = LIMITS["public"]
    calls = min(calls, public_released)
    held = sum(
        h["micro_usd"] for h in rolled["open"].values() if h["class"] == "public"
    )
    if (
        rolled["calls"]["public"] >= calls
        or rolled["micro_usd"]["public"] + held + RESERVE > budget
    ):
        return "quota_total"
    if (
        rolled["day_calls"]["public"] >= per_day
        or sum(rolled["day_calls"].values()) >= DAY_TOTAL
    ):
        return "quota_day"
    return "ok"


def _is_nonneg_int(value: Any) -> bool:
    return type(value) is int and value >= 0


def validate_document(doc: Any) -> None:
    """Reject any document that does not match the v1 ledger contract."""
    if not isinstance(doc, dict) or set(doc.keys()) != {
        "schema",
        "day_utc",
        "day_calls",
        "calls",
        "micro_usd",
        "open",
    }:
        raise LedgerCorrupt()
    if doc["schema"] != SCHEMA:
        raise LedgerCorrupt()
    day = doc["day_utc"]
    if not isinstance(day, str) or not _DAY_RE.fullmatch(day):
        raise LedgerCorrupt()
    try:
        datetime.strptime(day, "%Y-%m-%d")
    except ValueError:
        raise LedgerCorrupt() from None
    for key in ("day_calls", "calls", "micro_usd"):
        counters = doc[key]
        if not isinstance(counters, dict) or set(counters.keys()) != set(CLASSES):
            raise LedgerCorrupt()
        for cls in CLASSES:
            if not _is_nonneg_int(counters[cls]):
                raise LedgerCorrupt()
    opens = doc["open"]
    if not isinstance(opens, dict):
        raise LedgerCorrupt()
    for rid, hold in opens.items():
        if not isinstance(rid, str) or not rid or len(rid) > 128:
            raise LedgerCorrupt()
        if not isinstance(hold, dict) or set(hold.keys()) != {"class", "micro_usd", "at"}:
            raise LedgerCorrupt()
        if hold["class"] not in CLASSES:
            raise LedgerCorrupt()
        if not _is_nonneg_int(hold["micro_usd"]):
            raise LedgerCorrupt()
        at = hold["at"]
        if (
            not isinstance(at, (int, float))
            or isinstance(at, bool)
            or not math.isfinite(float(at))
            or at < 0
        ):
            raise LedgerCorrupt()


def _reject_constant(_value: str) -> Any:
    raise ValueError("non-finite")


def _pairs_hook(pairs):
    result: Dict[str, Any] = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("duplicate key")
        result[key] = value
    return result


def _parse_document(text: str) -> Dict[str, Any]:
    try:
        parsed = json.loads(text, object_pairs_hook=_pairs_hook, parse_constant=_reject_constant)
        validate_document(parsed)
        return parsed
    except LedgerCorrupt:
        raise
    except Exception:
        raise LedgerCorrupt() from None


def _serialize_document(doc: Dict[str, Any]) -> str:
    validate_document(doc)
    return json.dumps(doc, ensure_ascii=False, separators=(",", ":"))


class GcsStorage:
    """Adapter over google-cloud-storage for one ledger object."""

    TIMEOUT_S = (3, 5)  # connect, read; the library default is 60 s

    def __init__(self, bucket_name: str, object_name: str = config.LEDGER_OBJECT):
        self._bucket_name = bucket_name
        self._object_name = object_name
        self._bucket = None

    def _get_blob(self):
        if self._bucket is None:
            from google.cloud import storage

            self._bucket = storage.Client().bucket(self._bucket_name)
        # A fresh Blob each time: a cached one keeps asking for its old generation.
        return self._bucket.blob(self._object_name)

    @staticmethod
    def _map_error(exc: Exception) -> StorageError:
        try:
            import requests
            from google.api_core import exceptions as api_exceptions
        except Exception:  # pragma: no cover - import guard
            return StorageError()
        if isinstance(exc, api_exceptions.NotFound):
            return StorageMissing()
        if isinstance(exc, api_exceptions.PreconditionFailed):
            return StoragePreconditionFailed()
        if isinstance(
            exc,
            (
                api_exceptions.TooManyRequests,
                api_exceptions.ServiceUnavailable,
                api_exceptions.DeadlineExceeded,
                api_exceptions.GatewayTimeout,
                api_exceptions.InternalServerError,
                requests.exceptions.RequestException,
                TimeoutError,
                ConnectionError,
            ),
        ):
            return StorageUnavailable()
        code = getattr(exc, "code", None)
        if code == 404:
            return StorageMissing()
        if code == 412:
            return StoragePreconditionFailed()
        if code in (408, 429, 500, 502, 503, 504):
            return StorageUnavailable()
        return StorageError()

    def read(self) -> Tuple[str, int]:
        try:
            blob = self._get_blob()
            blob.reload(retry=None, timeout=self.TIMEOUT_S)
            generation = blob.generation
            if generation is None:
                raise StorageError()
            data = blob.download_as_bytes(
                if_generation_match=generation, retry=None, timeout=self.TIMEOUT_S
            )
            return data.decode("utf-8"), int(generation)
        except StorageError:
            raise
        except Exception as exc:
            raise self._map_error(exc) from None

    def write(self, text: str, expected_generation: int) -> None:
        try:
            blob = self._get_blob()
            payload = text.encode("utf-8")
            blob.upload_from_string(
                payload,
                content_type="application/json",
                if_generation_match=expected_generation,
                retry=None,
                timeout=self.TIMEOUT_S,
            )
        except StorageError:
            raise
        except Exception as exc:
            raise self._map_error(exc) from None


class GcsLedger:
    """Read-modify-write ledger under a local lock and a generation precondition."""

    def __init__(
        self,
        bucket_name: Optional[str] = None,
        *,
        storage: Optional[Any] = None,
        max_attempts: int = 5,
        sleep_fn: Optional[Callable[[float], None]] = None,
        rng: Optional[random.Random] = None,
    ):
        if storage is None:
            if bucket_name is None:
                raise ValueError("bucket_name or storage is required")
            storage = GcsStorage(bucket_name)
        self._storage = storage
        self._max_attempts = max_attempts
        self._sleep = time.sleep if sleep_fn is None else sleep_fn
        self._rng = random.Random() if rng is None else rng
        self._lock = threading.Lock()

    def _backoff(self, attempt: int) -> None:
        self._sleep(self._rng.uniform(0.005, 0.05) * (attempt + 1))

    def _read_document(self) -> Tuple[Dict[str, Any], int]:
        for attempt in range(self._max_attempts):
            try:
                text, generation = self._storage.read()
                return _parse_document(text), generation
            except StorageMissing:
                raise LedgerMissing() from None
            except StoragePreconditionFailed:
                # A read with generation precondition is not used, but treat
                # any precondition error as a retryable conflict.
                if attempt == self._max_attempts - 1:
                    raise LedgerUnavailable() from None
                self._backoff(attempt)
            except StorageUnavailable:
                if attempt == self._max_attempts - 1:
                    raise LedgerUnavailable() from None
                self._backoff(attempt)
            except StorageError:
                raise LedgerUnavailable() from None
            except LedgerCorrupt:
                raise
        raise LedgerUnavailable()

    def snapshot(self) -> Dict[str, Any]:
        """Read a validated copy of the ledger without writing anything."""
        with self._lock:
            doc, _generation = self._read_document()
            return copy.deepcopy(doc)

    def update(self, fn: Callable[[Dict[str, Any]], Tuple[Optional[Dict[str, Any]], str]]) -> str:
        """Apply `fn(doc) -> (new_doc_or_None, decision)` with if_generation_match."""
        with self._lock:
            for attempt in range(self._max_attempts):
                try:
                    text, generation = self._storage.read()
                except StorageMissing:
                    raise LedgerMissing() from None
                except StorageUnavailable:
                    if attempt == self._max_attempts - 1:
                        raise LedgerUnavailable() from None
                    self._backoff(attempt)
                    continue
                except StorageError:
                    raise LedgerUnavailable() from None

                doc = _parse_document(text)
                new_doc, decision = fn(copy.deepcopy(doc))
                if new_doc is None:
                    return decision
                payload = _serialize_document(new_doc)
                try:
                    self._storage.write(payload, generation)
                    return decision
                except StorageUnavailable:
                    if attempt == self._max_attempts - 1:
                        raise LedgerUnavailable() from None
                    self._backoff(attempt)
                except StorageError:
                    raise LedgerUnavailable() from None
            raise LedgerUnavailable()
