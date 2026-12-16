# Contributing to KAIROS

KAIROS is a local-first, RTL Persian-first productivity app. Contributions are
welcome — but the app's standard is "verified, not implied".

## Branch & commit conventions

- Work on a dedicated branch: `arena/<session-id>-vodiwalker-panel`
- One concern per commit. Commit messages: imperative English, one line; body
  explains the *why*, never the restate-the-diff.
- Merging uses `gh pr merge --merge`; main stays clean and history-preserving.

## Before you open a PR

- `npm run typecheck` — clean (0 errors)
- `npm run lint` — 0 errors; pre-existing warnings documented, not hidden
- `npm test -- --run --maxWorkers=2` — full suite green; **a test contract is
  never weakened or bypassed to make CI pass**
- `npm run build` — passes
- Update the PR body with commands you actually observed and limitations that
  remain; no claims you did not reproduce.

## Pull request standards

- The PR body follows `.github/pull_request_template.md`
- Screenshots/visual evidence if the change is visual — or state that none is
  available, honestly
- Design decisions and UX taste changes mark themselves as such in the body

## What not to do

- Do NOT weaken tests, skip CI, or disable a check to pass a PR
- Do NOT commit secrets, personal data, or invented mascots/assets
- Do NOT change repo governance (branch protection, settings, dependencies-graph
  enablement) without the owner's explicit instruction — those are owner
  decisions, not tooling to toggle silently
