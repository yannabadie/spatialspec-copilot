"""Test doubles and request helpers shared by the HTTP service test modules."""
from __future__ import annotations

import hashlib
import io
import json
import threading
from typing import Any, Callable, Dict, Optional

from app import config, main, model_client, prompt
from app import validation
from app.ledger import (
    GcsLedger,
    StorageMissing,
    StoragePreconditionFailed,
    StorageUnavailable,
    new_document,
    utc_day,
)

JUDGE_CODE = "ABCDE-FGHJK"
OPS_CODE = "12345-67890"
JUDGE_SHA = hashlib.sha256(
    validation.clean_sentence(JUDGE_CODE).replace("-", "").upper().encode()
).hexdigest()
OPS_SHA = hashlib.sha256(
    validation.clean_sentence(OPS_CODE).replace("-", "").upper().encode()
).hexdigest()

# X-Forwarded-For has three entries; with CLIENT_IP_XFF_INDEX=1 (0 = rightmost)
# the middle entry is the client address and cannot be changed by the leftmost.
XFF = "198.51.100.1, 203.0.113.9, 169.254.0.1"
XFF_OTHER = "198.51.100.2, 203.0.113.10, 169.254.0.1"

NOW = 1801648800.0  # 2027-02-03T10:00:00Z
DAY = "2027-02-03"

EXAMPLE_BODY = {
    "schema": "spatialspec.propose.request/1",
    "design_level": 2,
    "parts": [
        {"id": "BASE_RING", "center_mm": [0, -160, 0], "size_mm": [242, 59.8, 242]},
        {"id": "CORE_MANIFOLD", "center_mm": [0, -10, 0], "size_mm": [140, 226.4, 140]},
        {"id": "AVIONICS_BAY", "center_mm": [-160, 10, 20], "size_mm": [141, 120, 113]},
        {"id": "THERMAL_RADIATOR", "center_mm": [127, 15, -10], "size_mm": [49.5, 186, 159]},
        {"id": "LIDAR_DOME", "center_mm": [0, 160, 0], "size_mm": [130, 170, 130]},
    ],
    "rules": [
        {"id": "R1", "part_a": "AVIONICS_BAY", "part_b": "CORE_MANIFOLD", "axis": "X", "min_gap_mm": 30},
        {"id": "R2", "part_a": "LIDAR_DOME", "part_b": "AVIONICS_BAY", "axis": "Y", "min_gap_mm": 25},
    ],
    "table_mm": {"width": 1560, "depth": 930},
    "sentence": (
        "Give the avionics bay at least 45 mm of lateral clearance from the core "
        "and at least 30 mm of vertical clearance below the LiDAR dome."
    ),
}

VALID_MODEL_OUTPUT = json.dumps(
    {
        "moves": [{"part_id": "AVIONICS_BAY", "dx_mm": -26, "dy_mm": -18, "dz_mm": 0}],
        "rules": [
            {
                "part_a": "AVIONICS_BAY",
                "part_b": "CORE_MANIFOLD",
                "axis": "X",
                "min_gap_mm": 45,
                "description": "lateral clearance",
            },
            {
                "part_a": "LIDAR_DOME",
                "part_b": "AVIONICS_BAY",
                "axis": "Y",
                "min_gap_mm": 30,
                "description": "vertical clearance",
            },
        ],
        "view": "NONE",
        "assumptions": [],
        "feasible_claim": True,
        "explanation": "Move the avionics bay away from the core.",
    },
    separators=(",", ":"),
)

LOG_KEYS = [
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
]


def compact_body(body: Optional[Dict[str, Any]] = None) -> bytes:
    return json.dumps(EXAMPLE_BODY if body is None else body, separators=(",", ":")).encode("utf-8")


def make_env(**overrides: str) -> Dict[str, str]:
    env = {
        "DEMO_ENABLED": "true",
        "LEDGER_BUCKET": "spatialspec-relay-ledger",
        "OFF_RELAY_SPENT_MICRO_USD": "1750000",
        "PUBLIC_CALLS_RELEASED": "200",
        "JUDGE_CODE_SHA256": JUDGE_SHA,
        "OPS_CODE_SHA256": OPS_SHA,
        "CLIENT_IP_XFF_INDEX": "1",
    }
    env.update(overrides)
    return env


def headers(
    *,
    xff: str = XFF,
    code: Optional[str] = None,
    content_type: Optional[str] = "application/json",
) -> Dict[str, str]:
    out = {
        "Accept": "application/json",
        "User-Agent": "SpatialSpecCopilot/1.1",
        "X-Forwarded-For": xff,
    }
    if content_type is not None:
        out["Content-Type"] = content_type
    if code is not None:
        out["X-Judge-Code"] = code
    return out


class FakeClock:
    def __init__(self, now: float = NOW):
        self.now = float(now)

    def __call__(self) -> float:
        return self.now

    def advance(self, seconds: float) -> None:
        self.now += seconds


class FakeStorage:
    """In-memory generation-guarded storage for one ledger object."""

    def __init__(self, doc: Optional[Dict[str, Any]] = None):
        self._lock = threading.Lock()
        self.text: Optional[str] = (
            None if doc is None else json.dumps(doc, separators=(",", ":"))
        )
        self.generation = 0 if doc is None else 1
        self.reads = 0
        self.writes = 0
        self.read_failures_remaining = 0
        self.write_failures_remaining = 0
        self.write_fail_after: Optional[int] = None
        self.written_docs = []

    def read(self):
        with self._lock:
            self.reads += 1
            if self.read_failures_remaining > 0:
                self.read_failures_remaining -= 1
                raise StorageUnavailable()
            if self.text is None:
                raise StorageMissing()
            return self.text, self.generation

    def write(self, text: str, expected_generation: int):
        with self._lock:
            self.writes += 1
            if self.write_fail_after is not None and self.writes > self.write_fail_after:
                raise StorageUnavailable()
            if self.write_failures_remaining > 0:
                self.write_failures_remaining -= 1
                raise StorageUnavailable()
            if expected_generation != self.generation:
                raise StoragePreconditionFailed()
            self.text = text
            self.generation += 1
            self.written_docs.append(json.loads(text))

    def peek(self) -> Optional[Dict[str, Any]]:
        with self._lock:
            return None if self.text is None else json.loads(self.text)


class FakeModel:
    def __init__(self, handler: Optional[Callable[[str], Any]] = None):
        self.calls = []
        self.handler = handler or self._default

    @staticmethod
    def _default(_model_input: str) -> model_client.ModelResponse:
        return model_client.ModelResponse(
            text=VALID_MODEL_OUTPUT,
            finish_reason="STOP",
            model_version="gemini-4-neon",
            prompt_tokens=1985,
            output_tokens=171,
            thoughts_tokens=1630,
        )

    def generate(self, model_input: str) -> model_client.ModelResponse:
        self.calls.append(model_input)
        result = self.handler(model_input)
        if isinstance(result, BaseException):
            raise result
        return result


class Harness:
    def __init__(self, app, storage: FakeStorage, model: FakeModel, clock: FakeClock, env, ledger):
        self.app = app
        self.client = app.test_client()
        self.storage = storage
        self.model = model
        self.clock = clock
        self.env = env
        self.ledger = ledger

    def post(self, body=None, *, headers_: Optional[Dict[str, str]] = None, raw: Optional[bytes] = None, **header_kwargs):
        hdrs = headers(**header_kwargs) if headers_ is None else dict(headers_)
        data = raw if raw is not None else compact_body(body)
        return self.client.post("/v1/propose", data=data, headers=hdrs)

    def get(self, path: str):
        return self.client.get(path)


def build_harness(
    env: Optional[Dict[str, str]] = None,
    *,
    model: Optional[FakeModel] = None,
    storage: Optional[FakeStorage] = None,
    clock: Optional[FakeClock] = None,
    doc: Optional[Dict[str, Any]] = None,
    initial_doc: bool = True,
    model_handler: Optional[Callable[[str], Any]] = None,
    model_timeout_s: float = config.MODEL_TIMEOUT_S,
    revision: Optional[str] = "rev-test",
) -> Harness:
    clock = clock or FakeClock()
    if storage is None:
        if doc is None and initial_doc:
            doc = new_document(utc_day(clock.now))
        storage = FakeStorage(doc)
    model = model or FakeModel(model_handler)
    env_dict = make_env() if env is None else dict(env)
    ledger = GcsLedger(storage=storage, sleep_fn=lambda _s: None)
    app = main.create_app(
        env_dict,
        model_client=model,
        ledger=ledger,
        clock=clock,
        revision=revision,
        model_timeout_s=model_timeout_s,
    )
    return Harness(app, storage, model, clock, env_dict, ledger)


class ExplodingStream:
    """WSGI input stream that fails the test if any byte is read."""

    def __init__(self, body: bytes = b""):
        self._stream = io.BytesIO(body)
        self.read_called = False

    def read(self, *args, **kwargs):
        self.read_called = True
        raise AssertionError("request body must not be read")

    def readline(self, *args, **kwargs):
        self.read_called = True
        raise AssertionError("request body must not be read")

    def readlines(self, *args, **kwargs):
        self.read_called = True
        raise AssertionError("request body must not be read")

    def __iter__(self):
        self.read_called = True
        raise AssertionError("request body must not be read")


def wsgi_call(
    app,
    method: str,
    path: str,
    *,
    req_headers: Optional[Dict[str, str]] = None,
    body: bytes = b"",
    content_length: Any = "auto",
    explode_input: bool = False,
):
    """Call the WSGI app directly so Content-Length can be absent or forged."""
    req_headers = req_headers or {}
    environ = {
        "REQUEST_METHOD": method,
        "SCRIPT_NAME": "",
        "PATH_INFO": path,
        "QUERY_STRING": "",
        "SERVER_NAME": "localhost",
        "SERVER_PORT": "80",
        "SERVER_PROTOCOL": "HTTP/1.1",
        "wsgi.version": (1, 0),
        "wsgi.url_scheme": "http",
        "wsgi.errors": io.StringIO(),
        "wsgi.multithread": False,
        "wsgi.multiprocess": False,
        "wsgi.run_once": False,
        "HTTP_HOST": "localhost",
    }
    for key, value in req_headers.items():
        upper = key.upper().replace("-", "_")
        if upper == "CONTENT_TYPE":
            environ["CONTENT_TYPE"] = value
        elif upper == "CONTENT_LENGTH":
            continue
        else:
            environ[f"HTTP_{upper}"] = value
    if content_length == "auto":
        if body or method in ("POST", "PUT", "PATCH"):
            environ["CONTENT_LENGTH"] = str(len(body))
    elif content_length is not None:
        environ["CONTENT_LENGTH"] = str(content_length)
    stream = ExplodingStream(body) if explode_input else io.BytesIO(body)
    environ["wsgi.input"] = stream
    captured = {}

    def start_response(status, response_headers, exc_info=None):
        captured["status"] = int(status.split()[0])
        captured["headers"] = {k.lower(): v for k, v in response_headers}

    chunks = []
    try:
        result = app(environ, start_response)
        try:
            for chunk in result:
                chunks.append(chunk)
        finally:
            close = getattr(result, "close", None)
            if close is not None:
                close()
    except AssertionError:
        raise
    return captured["status"], captured["headers"], b"".join(chunks), stream
