# Skills installed in this repository

Agent skills live in `.agents/skills/<name>/SKILL.md`. Antigravity, Claude Code and OpenCode all
pick them up from there automatically, so no global install is needed.

Downloaded 2026-12-12 from the "24-skill package" list. **Not all of that list was installed — see
[Rejected](#rejected-and-why).** The list was mostly web, Expo, iOS and video-production tooling;
this is a Kotlin/Compose Android project.

## Installed

| Skill | Use here |
|---|---|
| `ui-ux-pro-max` | Has a `jetpack-compose` table (48 rows) and an RTL mode. The one skill in the list written for this stack. |
| `frontend-design` | Design-lead judgement: palette, type, avoiding templated defaults. Stack-agnostic prose; applies to the Compose design system. |
| `motion-doctrine` | Motion law — how a multi-stage animation reads as one continuous move. Directly relevant to the island morph and edge-light shows. |
| `webapp-testing` | Browser automation approach. Applicable to the `dynova-preview.html` reference harness. |
| `skill-creator` | Authoring new skills. |
| `mcp-builder` | Building MCP servers. |
| `github-actions` | Running Actions efficiently. Relevant: this repo builds the APK in CI and publishes to `apk-latest`. |
| `reproducing-ci-locally` | Reproducing a CI failure outside CI. Relevant: no local Gradle (egress is blocked), so CI is the only compiler. |
| `release-management` | Release process. Relevant to the `apk-latest` publish and versionCode discipline. |
| `code-review` | Review discipline for incoming changes. |
| `receiving-code-review` | How to act on review feedback. |
| `git-hygiene` | Keeping the branch clean. |
| `verification-before-completion` | Do not claim done without checking. Relevant: the ۳۷/۳۷ overclaim earlier. |
| `brainstorming` | Structured ideation before building. |

## Warning about `ui-ux-pro-max` search

`scripts/search.py` matches against **guideline text**, not categories. So
`search.py "Layout" --stack jetpack-compose` returns **0 results** even though the CSV has 10 Layout
rows. Query with the guideline wording instead (`"Small composables"`), or read
`data/stacks/jetpack-compose.csv` directly — it is 48 rows and cheap to read whole.

The `jetpack-compose` rows are current-stable Compose guidance (1.11.4, verified 2026-08-13), which
is ahead of this project's Compose version. Treat them as direction, not as API that exists here.

## Rejected and why

Removed after download; they add megabytes and zero value to a Kotlin project:

- **`ui-styling`** (5.8 MB) — shadcn/ui, Radix, Tailwind. Nothing to do with Compose.
- **`design-system`** (280 KB) — CSS variables and token layers. This project already has
  `DynovaTokens.kt` as its token source of truth; a second, web-shaped token doctrine would conflict.
- **`canvas-design`** (5.6 MB) — PNG/PDF poster generation machinery.
- **Expo / React Native** (`expo/skills`, 3.4 MB) — wrong framework.
- **`ios-simulator-skill`** — wrong platform.
- **`shadcn-ui/ui`** (22 MB) — web components.
- **Remotion, HyperFrames, FFmpeg, video-use, video-editing-skill** (200+ MB combined) — video
  production. Would matter only if this project shipped marketing motion graphics. It does not
  today. Their one useful piece, `motion-doctrine`, was extracted and kept.
- **`get-shit-done`** — the GitHub repo is an **archived redirect stub**; it points at
  `open-gsd/gsd-core` and contains no skill. Nothing to install from the given URL.
- **`playwright-skill`, `web-asset-generator`, `frontend-slides`, `web-artifacts-builder`** — browser
  or slide-deck tooling. No browser exists in this sandbox (chromium/playwright are blocked), so a
  Playwright skill cannot run here.

## Not verified

No skill was executed end-to-end beyond `ui-ux-pro-max`'s search script and `webapp-testing` being
landed. Installing a `SKILL.md` makes it discoverable; it does not prove an agent will use it well.
