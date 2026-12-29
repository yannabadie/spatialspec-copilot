"""IP rate-limit, judge code and privacy tests."""
from __future__ import annotations

import hashlib
import hmac
import time
from datetime import datetime, timezone

import pytest

from app import limits
from app.limits import (
    BadJudgeCodeError,
    Limits,
    RateLimitError,
    canonical_client_ip,
    classify_code,
    extract_client_ip,
    hash_code,
    normalize_code,
)

JUDGE_CODE = "ABCDE-FGHJK"
OPS_CODE = "12345-67890"
JUDGE_SHA = hashlib.sha256(normalize_code(JUDGE_CODE).encode()).hexdigest()
OPS_SHA = hashlib.sha256(normalize_code(OPS_CODE).encode()).hexdigest()
NOW = 1801648800.0  # 2027-02-03T10:00:00Z
XFF = "198.51.100.1, 203.0.113.9, 169.254.0.1"


def make_limits(**kwargs) -> Limits:
    return Limits(JUDGE_SHA, OPS_SHA, xff_index=1, **kwargs)


def test_code_normalisation_and_constant_time_comparison(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    assert normalize_code("abcde-fghjk") == "ABCDEFGHJK"
    assert normalize_code(" ABCDE FGHJK ") == "ABCDEFGHJK"
    assert hash_code(JUDGE_CODE) == JUDGE_SHA
    assert classify_code(JUDGE_CODE, JUDGE_SHA, OPS_SHA) == "judge"
    assert classify_code("abcde fghjk", JUDGE_SHA, OPS_SHA) == "judge"
    assert classify_code(OPS_CODE, JUDGE_SHA, OPS_SHA) == "ops"
    assert classify_code("12345 67890", JUDGE_SHA, OPS_SHA) == "ops"
    assert classify_code("ABCDE-FGHJL", JUDGE_SHA, OPS_SHA) is None

    calls = []
    real_compare = hmac.compare_digest

    def counting_compare(a, b):
        calls.append((a, b))
        return real_compare(a, b)

    monkeypatch.setattr(limits.hmac, "compare_digest", counting_compare)
    limiter = make_limits()
    assert limiter.resolve_class(JUDGE_CODE, XFF, NOW) == "judge"
    assert len(calls) == 2  # both fingerprints compared, no short-circuit
    calls.clear()
    assert limiter.resolve_class(OPS_CODE, XFF, NOW) == "ops"
    assert len(calls) == 2
    calls.clear()
    with pytest.raises(BadJudgeCodeError):
        limiter.resolve_class("ZZZZZ-ZZZZZ", XFF, NOW)
    assert len(calls) == 2


def test_missing_code_is_public_and_bad_code_is_403() -> None:
    limiter = make_limits()
    assert limiter.resolve_class(None, XFF, NOW) == "public"
    with pytest.raises(BadJudgeCodeError):
        limiter.resolve_class("ABCDE-FGHJL", XFF, NOW)
    with pytest.raises(BadJudgeCodeError):
        limiter.resolve_class("", XFF, NOW)


def test_spoofed_xff_left_entries_cannot_bypass_limit() -> None:
    limiter = make_limits()
    real_client = "203.0.113.9"
    for i in range(5):
        xff = f"10.0.{i}.1, 203.0.113.9, 169.254.0.1"
        assert limiter.resolve_class(None, xff, NOW + i) == "public"
        limiter.check_address_limit("public", xff, NOW + i)
    # Sixth request, spoofed left entry different again: still rate limited.
    xff6 = "192.0.2.55, 203.0.113.9, 169.254.0.1"
    with pytest.raises(RateLimitError) as excinfo:
        limiter.check_address_limit("public", xff6, NOW + 10)
    assert excinfo.value.retry_after_s >= 1
    # Another real client is unaffected.
    other = "198.18.0.2, 203.0.113.10, 169.254.0.1"
    assert limiter.resolve_class(None, other, NOW + 10) == "public"
    limiter.check_address_limit("public", other, NOW + 10)
    # The key stored is an HMAC, never the plaintext address.
    keys = list(limiter._entries.keys())
    assert all(isinstance(k, bytes) and len(k) == 16 for k in keys)
    assert all(b"203.0.113" not in k for k in keys)
    assert real_client not in repr(limiter._entries)


def test_xff_position_from_the_right_and_missing_header() -> None:
    # Index 0 is the rightmost entry, index 1 the second from the right.
    assert extract_client_ip("198.51.100.1, 203.0.113.9, 169.254.0.1", 1) == "203.0.113.9"
    assert extract_client_ip("198.51.100.1, 203.0.113.9, 169.254.0.1", 0) == "169.254.0.1"
    assert extract_client_ip("198.51.100.1, 203.0.113.9, 169.254.0.1", 2) == "198.51.100.1"
    assert extract_client_ip("1.1.1.1, 2.2.2.2, 3.3.3.3", 1) == "2.2.2.2"
    assert extract_client_ip("1.1.1.1, 2.2.2.2", 2) is None
    assert extract_client_ip(None, 1) is None
    assert extract_client_ip("", 1) is None

    limiter_missing = make_limits()
    # Missing or too-short headers share one conservative bucket.
    for i in range(5):
        assert limiter_missing.resolve_class(None, None, NOW + i) == "public"
        limiter_missing.check_address_limit("public", None, NOW + i)
    with pytest.raises(RateLimitError):
        limiter_missing.check_address_limit("public", "1.2.3.4", NOW + 10)
    # Invalid IP text also falls into the shared conservative bucket.
    with pytest.raises(RateLimitError):
        limiter_missing.check_address_limit("public", "not-an-ip, also-bad", NOW + 10)
    assert limiter_missing.client_key(None) == limiter_missing.client_key("x, not-an-ip, y")


def test_ipv6_is_reduced_to_64_prefix() -> None:
    assert canonical_client_ip("2001:db8:abcd:0012::1") == canonical_client_ip(
        "2001:db8:abcd:12:ffff::2"
    )
    assert canonical_client_ip("2001:db8:abcd:0012::1") != canonical_client_ip(
        "2001:db8:abcd:0013::1"
    )
    assert canonical_client_ip("192.0.2.1") == "192.0.2.1"
    assert canonical_client_ip("::ffff:192.0.2.1") == "192.0.2.1"
    assert canonical_client_ip("nope") is None

    limiter = make_limits()
    first = "spoof, 2001:db8:abcd:12::1, 169.254.0.1"
    second = "other-spoof, 2001:db8:abcd:0012:ffff::9, 169.254.0.1"
    third = "spoof, 2001:db8:abcd:0013::1, 169.254.0.1"
    assert limiter.client_key(first) == limiter.client_key(second)
    assert limiter.client_key(first) != limiter.client_key(third)
    for i in range(5):
        limiter.check_address_limit("public", first, NOW + i)
    with pytest.raises(RateLimitError):
        limiter.check_address_limit("public", second, NOW + 10)
    limiter.check_address_limit("public", third, NOW + 10)
    # Bracket/port forms are accepted too.
    assert extract_client_ip("spoof, [2001:db8:abcd:12::1]:443, 169.254.0.1", 1) == "[2001:db8:abcd:12::1]:443"
    assert canonical_client_ip("[2001:db8:abcd:12::1]:443") == canonical_client_ip(
        "2001:db8:abcd:12::1"
    )


def test_five_wrong_codes_do_not_close_public_share() -> None:
    limiter = make_limits()
    for i in range(5):
        with pytest.raises(BadJudgeCodeError):
            limiter.resolve_class("WRONG-CODE1", XFF, NOW + i)
    # Sixth request with any code is refused before comparison, even the right one.
    with pytest.raises(RateLimitError) as excinfo:
        limiter.resolve_class(JUDGE_CODE, XFF, NOW + 10)
    assert excinfo.value.retry_after_s >= 500
    with pytest.raises(RateLimitError):
        limiter.resolve_class("ANOTHER-BAD", XFF, NOW + 10)
    # A request without a code is still public and allowed.
    assert limiter.resolve_class(None, XFF, NOW + 10) == "public"
    limiter.check_address_limit("public", XFF, NOW + 10)
    for i in range(4):
        limiter.check_address_limit("public", XFF, NOW + 11 + i)
    # The public 5 / 10 min limit still applies on its own.
    with pytest.raises(RateLimitError):
        limiter.check_address_limit("public", XFF, NOW + 20)
    # After the 10 minute window the code works again.
    later = NOW + 700
    assert limiter.resolve_class(JUDGE_CODE, XFF, later) == "judge"


def test_public_limits_five_per_ten_minutes_and_twenty_per_day() -> None:
    limiter = make_limits()
    for i in range(5):
        limiter.check_address_limit("public", XFF, NOW + i)
    with pytest.raises(RateLimitError) as excinfo:
        limiter.check_address_limit("public", XFF, NOW + 10)
    assert 590 <= excinfo.value.retry_after_s <= 600
    # After the 10-minute window, requests resume until 20 per UTC day.
    for group in range(3):
        for i in range(5):
            limiter.check_address_limit("public", XFF, NOW + 700 * (group + 1) + i)
    # That makes 20 accepted calls today.
    with pytest.raises(RateLimitError) as day_exc:
        limiter.check_address_limit("public", XFF, NOW + 2800)
    # Retry-after points at the next UTC day boundary (00:00 UTC).
    next_day = datetime(2027, 2, 4, 0, 0, tzinfo=timezone.utc).timestamp()
    assert day_exc.value.retry_after_s == int(next_day - (NOW + 2800))
    # New UTC day resets the daily counter.
    limiter.check_address_limit("public", XFF, next_day + 1)
    # Independent IP has its own quota.
    limiter.check_address_limit("public", "x, 203.0.113.50, 169.254.0.1", NOW + 10)


def test_judge_limit_and_ops_without_ip_limit() -> None:
    limiter = make_limits()
    for i in range(15):
        assert limiter.resolve_class(JUDGE_CODE, XFF, NOW + i) == "judge"
        limiter.check_address_limit("judge", XFF, NOW + i)
    with pytest.raises(RateLimitError) as excinfo:
        limiter.check_address_limit("judge", XFF, NOW + 20)
    assert excinfo.value.retry_after_s >= 1
    # Judge traffic does not consume the public per-address quota.
    for i in range(5):
        limiter.check_address_limit("public", XFF, NOW + 30 + i)
    # Ops has no per-address limit.
    for i in range(100):
        assert limiter.resolve_class(OPS_CODE, XFF, NOW + i) == "ops"
        limiter.check_address_limit("ops", XFF, NOW + i)
    # Ops traffic consumes neither public nor judge windows.
    entry = limiter._entries[limiter.client_key(XFF)]
    assert entry.public_day_count == 5
    assert len(entry.public_window) == 5
    assert len(entry.judge_window) == 15
    limiter.check_address_limit("judge", XFF, NOW + 601)


def test_day_change_uses_utc() -> None:
    limiter = make_limits()
    before = 1801699000.0  # 2027-02-03T23:56:40Z
    after = 1801699201.0  # 2027-02-04T00:00:01Z
    for i in range(5):
        limiter.check_address_limit("public", XFF, before + i)
        # Different 10-minute window is not what we test; just create day count.
    limiter._entries[limiter.client_key(XFF)].public_window.clear()
    limiter._entries[limiter.client_key(XFF)].public_day_count = 20
    with pytest.raises(RateLimitError):
        limiter.check_address_limit("public", XFF, before + 100)
    limiter._entries[limiter.client_key(XFF)].public_window.clear()
    limiter.check_address_limit("public", XFF, after)


def test_table_is_bounded_and_oldest_is_evicted() -> None:
    assert Limits.MAX_ENTRIES == 10_000
    assert Limits.WINDOW_S == 600
    assert Limits.PUBLIC_PER_WINDOW == 5
    assert Limits.PUBLIC_PER_DAY == 20
    assert Limits.JUDGE_PER_WINDOW == 15
    assert Limits.WRONG_CODE_PER_WINDOW == 5
    limiter = make_limits(max_entries=3)
    xffs = [f"a, 203.0.113.{i}, 169.254.0.1" for i in range(1, 5)]
    keys = [limiter.client_key(x) for x in xffs]
    for i, xff in enumerate(xffs[:3]):
        limiter.check_address_limit("public", xff, NOW + i)
    assert len(limiter) == 3
    limiter.check_address_limit("public", xffs[3], NOW + 3)
    assert len(limiter) == 3
    assert keys[0] not in limiter._entries
    assert keys[1] in limiter._entries
    assert keys[3] in limiter._entries

    # Default table never exceeds 10 000 entries.
    full = make_limits()
    for i in range(10_005):
        xff = f"s, 10.{(i >> 16) & 255}.{(i >> 8) & 255}.{i & 255}, 169.254.0.1"
        full.check_address_limit("public", xff, NOW + i * 0.0001)
    assert len(full) <= 10_000
    assert len(full._entries) == 10_000


def test_no_code_or_ip_in_limiter_state() -> None:
    limiter = make_limits()
    limiter.resolve_class(JUDGE_CODE, "10.0.0.1, 203.0.113.9, 169.254.0.1", NOW)
    limiter.check_address_limit("judge", "10.0.0.1, 203.0.113.9, 169.254.0.1", NOW)
    try:
        limiter.resolve_class("ABCDE-FGHJL", "10.0.0.1, 203.0.113.9, 169.254.0.1", NOW + 1)
    except BadJudgeCodeError:
        pass
    state = repr(vars(limiter))
    assert JUDGE_CODE not in state
    assert OPS_CODE not in state
    assert "203.0.113.9" not in state
    assert "10.0.0.1" not in state
    for key in limiter._entries.keys():
        assert isinstance(key, bytes) and len(key) == 16
    for entry in limiter._entries.values():
        assert not hasattr(entry, "ip")
        assert not hasattr(entry, "code")
