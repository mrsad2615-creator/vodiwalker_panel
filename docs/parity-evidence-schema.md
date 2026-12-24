# Parity evidence matrix schema (version 2)

`docs/android-parity-status.json` is an acceptance record, not an implementation checklist. Every expected route, panel, and cross-cutting record must contain `implementation`, `interaction`, and `visual` objects. Bare strings and empty objects are invalid.

Allowed statuses are exactly `PASS`, `FAIL`, `BLOCKED`, and `JUSTIFIED DIFFERENCE`.

## Field shape

All three categories contain:

```json
{
  "status": "BLOCKED",
  "evidence": {
    "observation": "A specific observation from the cited artifact or executable behavior, including the state/route and what was actually observed.",
    "sourceRefs": [{"path": "repository/relative/source.kt", "symbol": "ComponentOrFunctionName"}]
  },
  "blockers": ["A concrete unmet check; remove only after new evidence demonstrates resolution."]
}
```

Additional evidence is category-specific:

- **all categories:** `evidence.sourceRefs` is a non-empty array of `{ "path": "...", "symbol": "ComponentOrFunctionName" }`. The gate checks that each path exists and the named component/function is literally present in that file. The observation must describe what that symbol does for this record; symbol presence alone is not a parity claim.
- **implementation:** `evidence.testRefs` is a non-empty array of `{ "path": "...", "identifier": "..." }`. The gate checks the test path exists and the exact identifier occurs in the referenced test. The observation must distinguish what is implemented from what is missing.
- **interaction:** also requires `evidence.testRefs` and a reproducible `evidence.reproduction` action sequence. Tests should assert the outcome/state change and negative/error behavior relevant to the record, not only that a screen can open.
- **visual:** requires `evidence.captures` entries with an actual Actions `runId`, image-bearing `checkRunId`, exact source `commitSha`, image `file`, 64-character SHA-256, and capture `geometry` including `widthPx`, `heightPx`, density, font scale, theme, and state fingerprint. `evidence.visualReview` must record reviewer, inspection method, and concrete finding. A metric is not a visual verdict; dynamic regions and capture-scope limitations must be disclosed. For accepted visual fields, the CI gate fetches the referenced Actions run and check-run annotations, verifies both belong to the stated source commit, reassembles the exact attached image bytes, and checks the SHA-256 against that artifact. Missing/inaccessible attachments fail closed.

## Status semantics

- `PASS` requires complete category-specific evidence and no unresolved blockers.
- `FAIL` records a demonstrated defect; it is never accepted by the build gate.
- `BLOCKED` records an unverified or externally blocked check and must include concrete blockers; it is never accepted by the build gate.
- `JUSTIFIED DIFFERENCE` is accepted only with a 40+ character technical justification and `equivalenceTestRefs` whose paths and test identifiers exist. Platform convention alone is not a justification; equivalent task completion/usability must be tested.

A field is accepted by the build gate only when it has valid evidence and status `PASS` or `JUSTIFIED DIFFERENCE`. The gate checks inventory completeness against the Web route registry, required panel matrix and cross-cutting policy inventory, source paths and source symbols, test identifiers, positive visual geometry, visual artifact structure, and blocker/status consistency. The unit tests use synthetic records solely to test the validator; those examples are not product acceptance evidence.
