"""The static audit must stay green: this is the regression gate for the UI."""

from __future__ import annotations

import importlib.util
import sys
from pathlib import Path


def _load_audit():
    path = Path(__file__).resolve().parent.parent / "tools" / "design_audit.py"
    spec = importlib.util.spec_from_file_location("design_audit", path)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    # dataclasses resolve their module through sys.modules
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


def test_audit_has_no_errors():
    audit = _load_audit()
    report = audit.audit()
    messages = [f"[{f.code}] {f.message} ({f.where})" for f in report.errors()]
    assert messages == [], "design audit errors:\n" + "\n".join(messages)


def test_audit_parses_every_style_block():
    audit = _load_audit()
    report = audit.audit()
    assert report.blocks >= 3
    assert report.rules > 400
    assert report.var_usages > 0
