"""Shared pytest configuration for the relay test suite."""
from __future__ import annotations

import sys
from pathlib import Path

RELAY_DIR = Path(__file__).resolve().parents[1]
TESTS_DIR = Path(__file__).resolve().parent
CONTRACTS_DIR = RELAY_DIR.parent / "contracts" / "change-request-v1"

if str(RELAY_DIR) not in sys.path:
    sys.path.insert(0, str(RELAY_DIR))
if str(TESTS_DIR) not in sys.path:
    sys.path.insert(0, str(TESTS_DIR))

import pytest  # noqa: E402


@pytest.fixture(scope="session")
def contracts_dir() -> Path:
    return CONTRACTS_DIR
