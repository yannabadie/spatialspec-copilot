"""Persistent ledger tests: pure decisions, fail-closed storage, concurrency."""
from __future__ import annotations

import copy
import json
import random
import threading
import time

import pytest

from app import ledger as ledger_mod
from app.ledger import (
    DAY_TOTAL,
    LIMITS,
    OPEN_TTL_S,
    RESERVE,
    GcsLedger,
    LedgerCorrupt,
    LedgerError,
    LedgerMissing,
    LedgerUnavailable,
    StorageError,
    StorageMissing,
    StoragePreconditionFailed,
    StorageUnavailable,
    book,
    settle,
    new_document,
    public_status,
    utc_day,
)

DAY = "2027-02-03"
DAY2 = "2027-02-04"
NOW = 1801612803.0


class FakeBucket:
    """Thread-safe single-object store honouring generation preconditions."""

    def __init__(
        self,
        doc=None,
        *,
        enforce_precondition: bool = True,
        fail_writes: int = 0,
        offline_reads: int = 0,
        offline_writes: int = 0,
        lost_write_responses: int = 0,
        read_delay: float = 0.0,
    ):
        self._lock = threading.Lock()
        self.text = None if doc is None else json.dumps(doc, separators=(",", ":"))
        self.generation = 0 if doc is None else 1
        self.enforce_precondition = enforce_precondition
        self.fail_writes = fail_writes
        self.offline_reads = offline_reads
        self.offline_writes = offline_writes
        self.lost_write_responses = lost_write_responses
        self.read_delay = read_delay
        self.reads = 0
        self.writes = 0
        self.conflicts = 0
        self.refused_writes = 0
        self.barrier = None
        self._barrier_reads_left = 0

    def arm_barrier(self, parties: int) -> None:
        self.barrier = threading.Barrier(parties)
        self._barrier_reads_left = parties

    def read(self):
        with self._lock:
            self.reads += 1
            if self.offline_reads > 0:
                self.offline_reads -= 1
                raise StorageUnavailable()
            if self.text is None:
                raise StorageMissing()
            text, generation = self.text, self.generation
            wait = False
            if self.barrier is not None and self._barrier_reads_left > 0:
                self._barrier_reads_left -= 1
                wait = True
        if self.read_delay:
            time.sleep(self.read_delay)
        if wait:
            self.barrier.wait(timeout=5)
        return text, generation

    def write(self, text, expected_generation):
        with self._lock:
            self.writes += 1
            if self.offline_writes > 0:
                self.offline_writes -= 1
                self.refused_writes += 1
                raise StorageUnavailable()
            if self.fail_writes > 0:
                self.fail_writes -= 1
                self.refused_writes += 1
                raise StorageUnavailable()
            if self.enforce_precondition and expected_generation != self.generation:
                self.conflicts += 1
                raise StoragePreconditionFailed()
            self.text = text
            self.generation += 1
            lost = self.lost_write_responses > 0
            if lost:
                self.lost_write_responses -= 1
        if lost:
            raise StorageUnavailable()
        return None

    def peek(self):
        with self._lock:
            if self.text is None:
                raise StorageMissing()
            return json.loads(self.text)


def make_ledger(bucket: FakeBucket, **kwargs) -> GcsLedger:
    return GcsLedger(storage=bucket, sleep_fn=lambda _s: None, **kwargs)


def fresh_doc(day: str = DAY) -> dict:
    return new_document(day)


def test_new_document_shape_and_validation() -> None:
    doc = fresh_doc()
    assert doc == {
        "schema": "spatialspec.ledger/1",
        "day_utc": DAY,
        "day_calls": {"public": 0, "judge": 0, "ops": 0},
        "calls": {"public": 0, "judge": 0, "ops": 0},
        "micro_usd": {"public": 0, "judge": 0, "ops": 0},
        "open": {},
    }
    ledger_mod.validate_document(doc)
    for corrupted in (
        {},
        {**doc, "schema": "spatialspec.ledger/2"},
        {**doc, "day_utc": "not-a-day"},
        {**doc, "calls": {"public": 0, "judge": 0}},
        {**doc, "calls": {"public": True, "judge": 0, "ops": 0}},
        {**doc, "micro_usd": {"public": -1, "judge": 0, "ops": 0}},
        {**doc, "open": {"rid": {"class": "public", "micro_usd": 1}}},
        {**doc, "open": {"rid": {"class": "other", "micro_usd": 1, "at": 1}}},
        {**doc, "extra": 1},
    ):
        with pytest.raises(LedgerCorrupt):
            ledger_mod.validate_document(corrupted)


def test_book_and_settle_decisions() -> None:
    doc = fresh_doc()
    original = copy.deepcopy(doc)
    nxt, decision = book(doc, "rid1", "public", NOW, DAY, public_released=500)
    assert decision == "ok" and nxt is not None
    assert doc == original  # pure function
    assert nxt["calls"]["public"] == 1
    assert nxt["day_calls"]["public"] == 1
    assert nxt["open"]["rid1"] == {"class": "public", "micro_usd": RESERVE, "at": NOW}
    assert RESERVE == 70_440

    # Idempotent reservation retry.
    again, decision2 = book(nxt, "rid1", "public", NOW, DAY, public_released=500)
    assert again is None and decision2 == "ok"
    assert nxt["calls"]["public"] == 1

    settled, decision3 = settle(nxt, "rid1", 32970)
    assert decision3 == "ok" and settled is not None
    assert "rid1" not in settled["open"]
    assert settled["micro_usd"]["public"] == 32970
    assert settled["calls"]["public"] == 1
    # Unknown/already settled rid is a no-op.
    noop, decision4 = settle(settled, "rid1", 123)
    assert noop is None and decision4 == "ok"
    noop2, decision5 = settle(settled, "unknown", 123)
    assert noop2 is None and decision5 == "ok"


def test_public_released_cap_and_total_quota_order() -> None:
    doc = fresh_doc()
    doc["calls"]["public"] = 0
    # Released cap limits public below the hard 500.
    for i in range(5):
        doc, decision = book(doc, f"r{i}", "public", NOW + i, DAY, public_released=5)
        assert decision == "ok"
    nxt, decision = book(doc, "r5", "public", NOW + 10, DAY, public_released=5)
    assert nxt is None and decision == "quota_total"

    # Calls cap.
    doc = fresh_doc()
    doc["calls"]["public"] = 500
    assert book(doc, "x", "public", NOW, DAY, public_released=500)[1] == "quota_total"

    # Money cap primes over remaining calls: one micro-dollar too far.
    doc = fresh_doc()
    doc["calls"]["public"] = 1
    doc["micro_usd"]["public"] = LIMITS["public"][1] - RESERVE
    doc["day_calls"]["public"] = 1
    doc, decision = book(doc, "fits", "public", NOW, DAY, public_released=500)
    assert decision == "ok"
    doc2 = fresh_doc()
    doc2["calls"]["public"] = 1
    doc2["day_calls"]["public"] = 1
    doc2["micro_usd"]["public"] = LIMITS["public"][1] - RESERVE + 1
    nxt, decision = book(doc2, "too-much", "public", NOW, DAY, public_released=500)
    assert nxt is None and decision == "quota_total"

    # Held reservations count against the money cap.
    doc = fresh_doc()
    doc["micro_usd"]["public"] = LIMITS["public"][1] - RESERVE * 2
    doc["open"]["held1"] = {"class": "public", "micro_usd": RESERVE, "at": NOW}
    nxt, decision = book(doc, "new", "public", NOW, DAY, public_released=500)
    assert decision == "ok"
    nxt2, decision2 = book(nxt, "new2", "public", NOW, DAY, public_released=500)
    assert nxt2 is None and decision2 == "quota_total"


def test_daily_quotas_and_public_exhaustion() -> None:
    doc = fresh_doc()
    doc["day_calls"]["public"] = 100
    assert book(doc, "x", "public", NOW, DAY, public_released=500)[1] == "quota_day"
    nxt, decision = book(doc, "j1", "judge", NOW, DAY, public_released=500)
    assert decision == "ok"
    doc2 = fresh_doc()
    doc2["day_calls"]["judge"] = 150
    assert book(doc2, "j2", "judge", NOW, DAY)[1] == "quota_day"
    doc3 = fresh_doc()
    doc3["day_calls"]["public"] = 80
    doc3["day_calls"]["judge"] = 70
    assert sum(doc3["day_calls"].values()) == DAY_TOTAL
    assert book(doc3, "x", "judge", NOW, DAY)[1] == "quota_day"
    assert book(doc3, "x", "ops", NOW, DAY)[1] == "quota_day"
    # Total quota precedes day quota in the check order.
    doc4 = fresh_doc()
    doc4["calls"]["public"] = 500
    doc4["day_calls"]["public"] = 100
    assert book(doc4, "x", "public", NOW, DAY, public_released=500)[1] == "quota_total"


def test_public_exhausted_judge_still_served() -> None:
    doc = fresh_doc()
    doc["calls"]["public"] = 500
    doc["day_calls"]["public"] = 100
    doc["micro_usd"]["public"] = LIMITS["public"][1]
    nxt, decision = book(doc, "judge-1", "judge", NOW, DAY, public_released=200)
    assert decision == "ok"
    assert nxt["calls"]["public"] == 500
    assert nxt["calls"]["judge"] == 1
    ops_doc, decision_ops = book(nxt, "ops-1", "ops", NOW, DAY, public_released=200)
    assert decision_ops == "ok"
    assert ops_doc["calls"]["ops"] == 1


def test_utc_day_change_and_expired_reservations() -> None:
    # 2027-02-03T23:59:59Z then one second later is the next UTC day.
    before = 1801699199.0
    after = 1801699200.0
    assert utc_day(before) == DAY
    assert utc_day(after) == DAY2
    assert utc_day(NOW) == "2027-02-03"

    doc = fresh_doc(DAY)
    doc["day_calls"] = {"public": 12, "judge": 3, "ops": 1}
    doc["calls"] = {"public": 140, "judge": 37, "ops": 52}
    doc["micro_usd"] = {"public": 4_788_000, "judge": 1_265_400, "ops": 1_778_400}
    doc["open"]["old"] = {"class": "ops", "micro_usd": RESERVE, "at": NOW - OPEN_TTL_S - 1}
    doc["open"]["fresh"] = {"class": "judge", "micro_usd": RESERVE, "at": NOW - OPEN_TTL_S}
    nxt, decision = book(doc, "new", "public", NOW, DAY2, public_released=500)
    assert decision == "ok"
    assert nxt["day_utc"] == DAY2
    assert nxt["day_calls"] == {"public": 1, "judge": 0, "ops": 0}
    assert nxt["calls"]["public"] == 141
    assert nxt["calls"]["ops"] == 52
    # Expired hold counted in full; a hold exactly at TTL is still open.
    assert nxt["micro_usd"]["ops"] == 1_778_400 + RESERVE
    assert "old" not in nxt["open"]
    assert "fresh" in nxt["open"]
    assert "new" in nxt["open"]
    # Original document is untouched.
    assert doc["day_utc"] == DAY
    assert "old" in doc["open"]

    # A newer timestamp on the same day does not reset day counters.
    nxt2, _ = book(nxt, "new2", "public", NOW + 10, DAY2, public_released=500)
    assert nxt2["day_calls"]["public"] == 2


def test_ledger_missing_is_closed() -> None:
    bucket = FakeBucket(None)
    ledger = make_ledger(bucket)
    with pytest.raises(LedgerMissing):
        ledger.update(lambda doc: book(doc, "rid", "public", NOW, DAY))
    assert bucket.writes == 0  # never recreated at zero
    assert bucket.reads == 1
    with pytest.raises(LedgerMissing):
        ledger.snapshot()
    assert bucket.writes == 0


@pytest.mark.parametrize(
    "corrupted",
    [
        "{not json",
        "[]",
        json.dumps({"schema": "spatialspec.ledger/2"}),
        json.dumps({"schema": "spatialspec.ledger/1", "day_utc": "2027-02-03"}),
        json.dumps(
            {
                **fresh_doc(),
                "calls": {"public": -1, "judge": 0, "ops": 0},
            }
        ),
        json.dumps({**fresh_doc(), "open": {"r": {"class": "public", "micro_usd": 1, "at": "x"}}}),
    ],
)
def test_ledger_corrupt_is_closed(corrupted: str) -> None:
    bucket = FakeBucket(fresh_doc())
    bucket.text = corrupted
    bucket.generation = 7
    ledger = make_ledger(bucket)
    with pytest.raises(LedgerCorrupt):
        ledger.update(lambda doc: book(doc, "rid", "public", NOW, DAY))
    assert bucket.writes == 0
    assert bucket.reads == 1
    with pytest.raises(LedgerCorrupt):
        ledger.snapshot()


def test_ledger_unreachable_is_closed_after_five_attempts() -> None:
    bucket = FakeBucket(fresh_doc(), offline_reads=100)
    ledger = make_ledger(bucket, max_attempts=5)
    with pytest.raises(LedgerUnavailable):
        ledger.update(lambda doc: book(doc, "rid", "public", NOW, DAY))
    assert bucket.reads == 5
    assert bucket.writes == 0
    # A write outage is retried five times too.
    bucket2 = FakeBucket(fresh_doc(), offline_writes=100)
    ledger2 = make_ledger(bucket2, max_attempts=5)
    with pytest.raises(LedgerUnavailable):
        ledger2.update(lambda doc: book(doc, "rid", "public", NOW, DAY))
    assert bucket2.writes == 5
    assert bucket2.reads == 5
    # The object is still closed for snapshots after transient failures.
    with pytest.raises(LedgerUnavailable):
        make_ledger(FakeBucket(None, offline_reads=100), max_attempts=2).snapshot()


def test_retry_recovers_after_transient_errors_and_regeneration() -> None:
    bucket = FakeBucket(fresh_doc(), fail_writes=2)
    ledger = make_ledger(bucket, max_attempts=5)
    decision = ledger.update(lambda doc: book(doc, "rid", "public", NOW, DAY))
    assert decision == "ok"
    assert bucket.writes == 3
    assert bucket.peek()["calls"]["public"] == 1

    # Lost write response: the retry sees the written reservation and is idempotent.
    bucket2 = FakeBucket(fresh_doc(), lost_write_responses=1)
    ledger2 = make_ledger(bucket2, max_attempts=5)
    decision2 = ledger2.update(lambda doc: book(doc, "rid", "public", NOW, DAY))
    assert decision2 == "ok"
    assert bucket2.peek()["calls"]["public"] == 1
    assert bucket2.peek()["open"]["rid"]["micro_usd"] == RESERVE

    # 412 precondition conflict triggers a re-read and a clean retry.
    bucket3 = FakeBucket(fresh_doc())
    ledger3 = make_ledger(bucket3, max_attempts=5)
    original_write = bucket3.write

    def stale_once(text, expected_generation):
        if stale_once.pending:
            stale_once.pending = False
            bucket3.generation += 1
        return original_write(text, expected_generation)

    stale_once.pending = True
    bucket3.write = stale_once  # type: ignore[method-assign]
    decision3 = ledger3.update(lambda doc: book(doc, "rid", "public", NOW, DAY))
    assert decision3 == "ok"
    assert bucket3.peek()["calls"]["public"] == 1
    assert bucket3.conflicts == 1


def test_conflict_under_concurrent_writer_is_retried() -> None:
    bucket = FakeBucket(fresh_doc())
    bucket.arm_barrier(2)
    ledger_a = make_ledger(bucket)
    ledger_b = make_ledger(bucket)
    results = {}
    errors = []

    def run(name: str, ledger: GcsLedger, rid: str):
        try:
            results[name] = ledger.update(
                lambda doc: book(doc, rid, "public", NOW, DAY, public_released=500)
            )
        except Exception as exc:  # pragma: no cover - failure path
            errors.append(exc)

    t1 = threading.Thread(target=run, args=("a", ledger_a, "rid-a"))
    t2 = threading.Thread(target=run, args=("b", ledger_b, "rid-b"))
    t1.start()
    t2.start()
    t1.join(timeout=10)
    t2.join(timeout=10)
    assert not errors
    assert results == {"a": "ok", "b": "ok"}
    final = bucket.peek()
    assert final["calls"]["public"] == 2
    assert set(final["open"]) == {"rid-a", "rid-b"}
    assert bucket.conflicts >= 1


def test_counterproof_without_precondition_loses_a_call() -> None:
    bucket = FakeBucket(fresh_doc(), enforce_precondition=False)
    bucket.arm_barrier(2)
    ledger_a = make_ledger(bucket)
    ledger_b = make_ledger(bucket)
    results = {}

    def run(name: str, ledger: GcsLedger, rid: str):
        results[name] = ledger.update(
            lambda doc: book(doc, rid, "public", NOW, DAY, public_released=500)
        )

    t1 = threading.Thread(target=run, args=("a", ledger_a, "rid-a"))
    t2 = threading.Thread(target=run, args=("b", ledger_b, "rid-b"))
    t1.start()
    t2.start()
    t1.join(timeout=10)
    t2.join(timeout=10)
    assert results == {"a": "ok", "b": "ok"}
    # Real calls: 2. Without if_generation_match the second write overwrote the first.
    final = bucket.peek()
    assert final["calls"]["public"] == 1
    assert len(final["open"]) == 1
    assert bucket.conflicts == 0
    # The budget invariant is broken: only one reservation is accounted for.
    accounted = final["micro_usd"]["public"] + sum(
        h["micro_usd"] for h in final["open"].values()
    )
    assert accounted == RESERVE
    assert accounted < 2 * RESERVE


class SimulatedBucket(FakeBucket):
    """Bucket with random write refusals and lost responses for the stress test."""

    def __init__(self, doc, *, enforce_precondition: bool, seed: int):
        super().__init__(
            doc,
            enforce_precondition=enforce_precondition,
            read_delay=0.0002,
        )
        self._rng = random.Random(seed)
        self._rng_lock = threading.Lock()

    def write(self, text, expected_generation):
        with self._rng_lock:
            refusal = self._rng.random() < 0.03
            lost = self._rng.random() < 0.05
        if refusal:
            with self._lock:
                self.writes += 1
                self.refused_writes += 1
            raise StorageUnavailable()
        super().write(text, expected_generation)
        if lost:
            with self._lock:
                self.lost_write_responses += 1
            raise StorageUnavailable()


def run_simulation(enforce_precondition: bool, runs: int = 8, seed: int = 7):
    """Simulate two relay instances that write to the same ledger object at once."""
    violations = []
    total_conflicts = 0
    for run in range(runs):
        rng = random.Random(seed + run)
        bucket = SimulatedBucket(
            fresh_doc(DAY), enforce_precondition=enforce_precondition, seed=seed + 100 + run
        )
        instances = [make_ledger(bucket, rng=random.Random(seed + run * 10 + i)) for i in range(2)]
        counters = {
            "accepted": {"public": 0, "judge": 0, "ops": 0},
            "real": {"public": 0, "judge": 0, "ops": 0},
            "cost": {"public": 0, "judge": 0, "ops": 0},
            "day": {},
        }
        day_limits = {}
        lock = threading.Lock()
        day_base = NOW

        def worker(instance_index: int, thread_index: int, day_offset: int):
            local_rng = random.Random(seed * 31 + run * 17 + day_offset * 7 + thread_index)
            ledger = instances[instance_index % 2]
            day = utc_day(day_base + day_offset * 86400)
            for attempt in range(8):
                now = day_base + day_offset * 86400 + attempt + thread_index * 0.001
                cls = local_rng.choices(("public", "judge", "ops"), weights=(7, 2, 1))[0]
                rid = f"{run}-{day_offset}-{instance_index}-{thread_index}-{attempt}"
                try:
                    decision = ledger.update(
                        lambda doc, rid=rid, cls=cls, now=now, day=day: book(
                            doc, rid, cls, now, day, public_released=500
                        )
                    )
                except LedgerError:
                    continue
                if decision != "ok":
                    continue
                with lock:
                    counters["accepted"][cls] += 1
                    counters["day"].setdefault(day, 0)
                killed = local_rng.random() < 0.03
                if not killed:
                    # Simulate a Vertex call: some API errors cost 0, others cost up to RESERVE.
                    with lock:
                        counters["real"][cls] += 1
                    if local_rng.random() < 0.1:
                        cost = 0
                    else:
                        cost = local_rng.randint(0, RESERVE)
                    if local_rng.random() >= 0.03:
                        try:
                            ledger.update(
                                lambda doc, rid=rid, cost=cost: settle(doc, rid, cost)
                            )
                        except LedgerError:
                            pass
                    else:
                        # Instance killed before settlement: reservation stays open.
                        with lock:
                            counters["cost"][cls] += 0
                else:
                    continue
                with lock:
                    counters["cost"][cls] += 0
                # Actual cost accounting happens below from the final doc.

        for day_offset in range(3):
            threads = []
            for i in range(4):
                threads.append(threading.Thread(target=worker, args=(i, i, day_offset)))
            for t in threads:
                t.start()
            for t in threads:
                t.join(timeout=20)
                violations.append(("thread_alive", run, day_offset)) if t.is_alive() else None

        final = bucket.peek()
        total_conflicts += bucket.conflicts
        # Roll the document forward far enough to expire all remaining reservations.
        rolled = ledger_mod._roll(final, NOW + 10 * 86400, utc_day(NOW + 10 * 86400))
        ledger_mod.validate_document(rolled)
        for cls in ledger_mod.CLASSES:
            calls_cap, budget_cap, _ = LIMITS[cls]
            if rolled["calls"][cls] > calls_cap:
                violations.append(("calls_cap", run, cls, rolled["calls"][cls]))
            if rolled["micro_usd"][cls] > budget_cap:
                violations.append(("budget_cap", run, cls, rolled["micro_usd"][cls]))
            if rolled["calls"][cls] < counters["real"][cls]:
                violations.append(
                    ("forgotten_call", run, cls, rolled["calls"][cls], counters["real"][cls])
                )
        if rolled["calls"]["public"] > 500:
            violations.append(("public_released", run, rolled["calls"]["public"]))
    return violations, total_conflicts


def test_simulation_never_exceeds_limits_or_forgets_calls() -> None:
    violations, conflicts = run_simulation(True, runs=8, seed=7)
    assert violations == []
    assert conflicts > 0, "the stress test must actually exercise write conflicts"


def test_simulation_without_precondition_fails() -> None:
    violations, _conflicts = run_simulation(False, runs=3, seed=7)
    assert violations, "without if_generation_match the invariants must break"


def test_health_public_status_and_snapshot() -> None:
    doc = fresh_doc()
    assert public_status(doc, NOW, DAY, 500) == "ok"
    doc["calls"]["public"] = 500
    assert public_status(doc, NOW, DAY, 500) == "quota_total"
    assert public_status(doc, NOW, DAY, 200) == "quota_total"
    doc = fresh_doc()
    doc["day_calls"]["public"] = 100
    assert public_status(doc, NOW, DAY, 200) == "quota_day"
    doc = fresh_doc()
    doc["day_calls"]["judge"] = 150
    assert public_status(doc, NOW, DAY, 200) == "quota_day"
    doc = fresh_doc()
    doc["micro_usd"]["public"] = LIMITS["public"][1] - RESERVE + 1
    assert public_status(doc, NOW, DAY, 200) == "quota_total"
    doc = fresh_doc()
    doc["calls"]["public"] = 200
    assert public_status(doc, NOW + 86400, DAY2, 500) == "ok"
    assert public_status(doc, NOW + 86400, DAY2, 200) == "quota_total"

    bucket = FakeBucket(fresh_doc())
    ledger = make_ledger(bucket)
    snap = ledger.snapshot()
    assert snap["schema"] == "spatialspec.ledger/1"
    assert bucket.writes == 0
    snap["calls"]["public"] = 999  # copy is not shared
    assert bucket.peek()["calls"]["public"] == 0


def test_gcs_storage_uses_fresh_blob_timeouts_and_maps_request_errors(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    import requests
    from google.cloud import storage as gcs_storage

    calls = {"blobs": [], "reload": [], "download": [], "upload": []}
    stored_doc = json.dumps(fresh_doc(), separators=(",", ":")).encode()

    class FakeBlob:
        def __init__(self, name):
            self.name = name
            self.generation = None

        def reload(self, retry=None, timeout=None):
            calls["reload"].append((retry, timeout))
            self.generation = 7

        def download_as_bytes(self, if_generation_match=None, retry=None, timeout=None):
            calls["download"].append((if_generation_match, retry, timeout))
            return stored_doc

        def upload_from_string(
            self, data, content_type=None, if_generation_match=None, retry=None, timeout=None
        ):
            calls["upload"].append((content_type, if_generation_match, retry, timeout))

    class FakeBucket:
        def blob(self, name):
            blob = FakeBlob(name)
            calls["blobs"].append(blob)
            return blob

    class FakeClient:
        def bucket(self, name):
            calls["bucket"] = name
            return FakeBucket()

    monkeypatch.setattr(gcs_storage, "Client", lambda: FakeClient())
    storage = ledger_mod.GcsStorage("test-bucket")
    text, generation = storage.read()
    assert generation == 7 and "spatialspec.ledger/1" in text
    storage.write(text, 7)
    # A fresh Blob object for each read/write operation, never a frozen one.
    assert len(calls["blobs"]) == 2
    assert calls["blobs"][0] is not calls["blobs"][1]
    assert calls["reload"] == [(None, (3, 5))]
    assert calls["download"] == [(7, None, (3, 5))]
    assert calls["upload"] == [("application/json", 7, None, (3, 5))]
    # A Client construction failure is a storage error, not a raw 500.
    assert isinstance(
        ledger_mod.GcsStorage._map_error(requests.exceptions.ConnectionError()),
        StorageUnavailable,
    )

    def boom():
        raise RuntimeError("identity unavailable")

    monkeypatch.setattr(gcs_storage, "Client", boom)
    storage2 = ledger_mod.GcsStorage("test-bucket")
    with pytest.raises(StorageError):
        storage2.read()
    with pytest.raises(StorageError):
        storage2.write("{}", 7)
