# Security policy

KAIROS is a **local-first** app: all user data lives in the browser's IndexedDB
(and, on Android, the app's local storage). There is no server-side data
collection, and no analytics endpoint ships in the default build.

## Reporting a vulnerability

Please report security issues privately to the owner — do not open a public
issue for an exploitable finding. Include:

- the affected file(s) or surface
- the reproduction steps or proof of concept
- the impact you see (data exposure, integrity, availability)

## Scope

In scope: source code, dependencies, CI/CD configuration, PWA service worker,
backup/restore paths, and the Android app surface (capacitor build).
Out of scope: third-party services KAIROS consumes, and hardware/OS issues.

## What the app handles sensitively

- IndexedDB rows (tasks, habits, focus, journal, knowledge, projects, goals)
- Routes through native Android bridge where present (notifications, focus,
  widget snapshots) — reviewed like any other code, not "the native side"

## Governance

Dependency graph and vulnerability alerts for this repository are owner-
controlled security settings; do not flip them without explicit instruction.
