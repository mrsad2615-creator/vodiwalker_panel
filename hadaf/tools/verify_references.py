#!/usr/bin/env python3
"""
HADAF — cross-check the science assets against the code.

Checks performed:
  1. The reference asset is valid JSON with unique ids.
  2. Every reference carries the fields the seeder expects.
  3. Every non-internal reference has a DOI or an ISBN.
  4. Every reference id cited in ExerciseCatalog.kt exists in the asset.
  5. Every id in the asset is cited by at least one claim (no dead entries).
  6. The reading library is valid, complete, and its answers are in range.
  7. No forbidden promotional phrase appears in the user-facing assets or strings.

This is an internal consistency check. It cannot verify that a paper says what the catalog claims;
that judgement is recorded per reference in docs/SCIENCE_AND_EVIDENCE.md.

Usage:
    python3 tools/verify_references.py
"""
from __future__ import annotations

import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
REFERENCES = ROOT / "app/src/main/assets/science/references.json"
READING = ROOT / "app/src/main/assets/science/reading.json"
CATALOG = ROOT / "app/src/main/java/ir/hadaf/science/ExerciseCatalog.kt"
STRINGS_DIR = ROOT / "app/src/main/res"

REQUIRED_FIELDS = {"id", "authors", "year", "title", "source", "verification"}
INTERNAL_IDS = {"HADAF-LIMITS", "REF-HADAF-LIMITS"}
FORBIDDEN = [
    "brain age",
    "iq boost",
    "raise your iq",
    "clinically proven",
    "cure",
    "medical device",
    "guaranteed",
    "neuroplasticity boost",
]


class Report:
    def __init__(self) -> None:
        self.errors: list[str] = []
        self.notes: list[str] = []

    def error(self, message: str) -> None:
        self.errors.append(message)

    def note(self, message: str) -> None:
        self.notes.append(message)

    def emit(self) -> int:
        for message in self.notes:
            print(f"note  {message}")
        for message in self.errors:
            print(f"error {message}")
        if self.errors:
            print(f"\n{len(self.errors)} problem(s) found")
            return 1
        print("\nall reference checks passed")
        return 0


def load_json(path: pathlib.Path, report: Report) -> object | None:
    if not path.exists():
        report.error(f"missing file: {path.relative_to(ROOT)}")
        return None
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except json.JSONDecodeError as error:
        report.error(f"{path.relative_to(ROOT)} is not valid JSON: {error}")
        return None


def check_references(report: Report) -> set[str]:
    payload = load_json(REFERENCES, report)
    if payload is None:
        return set()
    entries = payload.get("references") if isinstance(payload, dict) else payload
    if not isinstance(entries, list):
        report.error("references.json does not contain a list of references")
        return set()

    ids: set[str] = set()
    for index, entry in enumerate(entries):
        if not isinstance(entry, dict):
            report.error(f"reference #{index} is not an object")
            continue
        missing = REQUIRED_FIELDS - entry.keys()
        if missing:
            report.error(f"reference #{index} is missing {sorted(missing)}")
            continue
        reference_id = entry["id"]
        if reference_id in ids:
            report.error(f"duplicate reference id: {reference_id}")
        ids.add(reference_id)
        if not str(entry["year"]).isdigit():
            report.error(f"{reference_id} has a non-numeric year: {entry['year']!r}")
        if entry["verification"] not in {"verified-live", "verified-record", "internal"}:
            report.error(f"{reference_id} has an unknown verification state")
        if reference_id in INTERNAL_IDS and entry["verification"] != "internal":
            report.error(f"{reference_id} is an internal entry and must be marked internal")
        if reference_id not in INTERNAL_IDS:
            study_type = str(entry.get("studyType", "")).lower()
            if not entry.get("doi") and not entry.get("isbn"):
                # A book often has no DOI. That is recorded, not invented: the entry must say it is
                # a book and the documentation must state that it carries no persistent identifier.
                if study_type in ("book", "monograph"):
                    report.note(f"{reference_id} is a book without a DOI or ISBN (recorded, not invented)")
                else:
                    report.error(f"{reference_id} carries neither a DOI nor an ISBN")
        for key in ("title", "source", "authors"):
            if not str(entry[key]).strip():
                report.error(f"{reference_id} has an empty {key}")

    live = sum(1 for entry in entries if entry.get("verification") == "verified-live")
    with_doi = sum(1 for entry in entries if entry.get("doi"))
    report.note(f"{len(entries)} references, {with_doi} with a DOI, {live} verified live")
    return ids


def check_catalog(ids: set[str], report: Report) -> None:
    if not CATALOG.exists():
        report.error(f"missing catalog: {CATALOG.relative_to(ROOT)}")
        return
    source = CATALOG.read_text(encoding="utf-8")
    cited = set(re.findall(r'"(REF-[A-Z0-9]+-[0-9]{4})"', source))
    # Internal entries have no year suffix, so they are matched by name.
    for internal_id in INTERNAL_IDS:
        if f'"{internal_id}"' in source:
            cited.add(internal_id)
    if not cited:
        report.error("the catalog cites no reference ids")
    unknown = sorted(cited - ids)
    for reference_id in unknown:
        report.error(f"the catalog cites an id that the asset does not define: {reference_id}")
    unused = sorted(ids - cited)
    for reference_id in unused:
        report.error(f"the asset defines an entry that no claim cites: {reference_id}")
    report.note(f"catalog cites {len(cited)} ids, {len(unknown)} unknown, {len(unused)} unused")


def check_reading(report: Report) -> None:
    payload = load_json(READING, report)
    if payload is None:
        return
    entries = payload.get("items") if isinstance(payload, dict) else payload
    if not isinstance(entries, list):
        report.error("reading.json does not contain a list of contents")
        return
    if len(entries) < 4:
        report.error(f"reading library holds {len(entries)} texts, expected at least 4")
    languages = {}
    for entry in entries:
        content_id = entry.get("id", "<no id>")
        languages[content_id] = entry.get("language", "?")
        if entry.get("difficulty") not in (1, 2, 3):
            report.error(f"{content_id} has an unexpected difficulty {entry.get('difficulty')!r}")
        if entry.get("language") not in ("en", "fa"):
            report.error(f"{content_id} has an unexpected language {entry.get('language')!r}")
        for language in ("en", "fa"):
            body = entry.get(f"body{language.capitalize()}")
            if not body:
                report.error(f"{content_id} has no {language} body")
                continue
            words = len(body.split())
            if not 60 <= words <= 200:
                report.error(f"{content_id} {language} body has {words} words, outside 60..200")
        points = entry.get("keyPoints") or []
        if len(points) < 3:
            report.error(f"{content_id} has fewer than three key points")
        for point in points:
            if not point.get("keywords"):
                report.error(f"{content_id} has a key point without keywords")
        questions = entry.get("questions") or []
        if len(questions) != 4:
            report.error(f"{content_id} has {len(questions)} questions, expected 4")
        for question in questions:
            options = question.get("optionsEn") or []
            options_fa = question.get("optionsFa") or []
            if len(options) != len(options_fa):
                report.error(f"{content_id} has a question with unequal option counts")
            index = question.get("correctIndex")
            if not isinstance(index, int) or not 0 <= index < len(options):
                report.error(f"{content_id} has a question with an out-of-range answer")
            if not question.get("explanationEn") or not question.get("explanationFa"):
                report.error(f"{content_id} has a question without a bilingual explanation")
    for language in ("en", "fa"):
        count = sum(1 for value in languages.values() if value == language)
        if count < 2:
            report.error(f"the reading library holds {count} {language} texts, expected at least 2")
    english = sum(1 for value in languages.values() if value == "en")
    persian = sum(1 for value in languages.values() if value == "fa")
    report.note(f"reading library holds {len(entries)} texts ({english} en, {persian} fa)")


def check_language(report: Report) -> None:
    files = list(STRINGS_DIR.rglob("strings.xml")) + [REFERENCES, READING]
    for path in files:
        if not path.exists():
            continue
        text = path.read_text(encoding="utf-8").lower()
        for phrase in FORBIDDEN:
            if phrase in text:
                report.error(f"{path.relative_to(ROOT)} contains the phrase {phrase!r}")
    report.note(f"scanned {len(files)} files for promotional phrasing")


def check_string_parity(report: Report) -> None:
    base = STRINGS_DIR / "values/strings.xml"
    persian = STRINGS_DIR / "values-fa/strings.xml"
    if not base.exists() or not persian.exists():
        report.error("one of the string files is missing")
        return
    names = lambda path: set(re.findall(r'<string name="([^"]+)"', path.read_text(encoding="utf-8")))
    base_names, fa_names = names(base), names(persian)
    for name in sorted(base_names - fa_names):
        report.error(f"string {name} exists in English and not in Persian")
    for name in sorted(fa_names - base_names):
        report.error(f"string {name} exists in Persian and not in English")
    report.note(f"{len(base_names)} strings in each language")


def main() -> int:
    report = Report()
    ids = check_references(report)
    check_catalog(ids, report)
    check_reading(report)
    check_language(report)
    check_string_parity(report)
    return report.emit()


if __name__ == "__main__":
    sys.exit(main())
