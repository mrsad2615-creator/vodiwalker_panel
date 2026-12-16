"""Shared pytest fixtures.

The panel has no test suite yet; these tests are the beginning of one.  They are
deliberately *offline*: no sockets are opened, no tunnel is started, the
FastAPI app is exercised through ``httpx.ASGITransport``.

Run with::

    pytest -q
"""

from __future__ import annotations

import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))


@pytest.fixture(scope="session")
def root() -> Path:
    return ROOT


@pytest.fixture(scope="session")
def pages_module():
    import pages

    return pages


@pytest.fixture(scope="session")
def theme_module():
    import theme

    return theme
