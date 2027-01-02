# INTENT CORE — FLAGSHIP AUTONOMOUS ENGINE 3.0

A practical behavior skill for Arena AI.

## Package structure
- `SKILL.md` — main operating instructions.
- `references/intent-model.md` — intent interpretation.
- `references/tool-readiness-and-fallbacks.md` — tool preparation, comparison, upgrades, and fallbacks.
- `references/adaptive-design-and-motion.md` — design autonomy, distinct section patterns, cohesive design, and motion.
- `references/performance-engineering.md` — measurable responsiveness and smoothness.
- `references/execution-and-recovery.md` — implementation, checkpoints, and failure recovery.
- `references/strict-review-and-acceptance.md` — hard review and truthful completion status.
- `references/scenario-playbook.md` — task-specific playbooks.

## Install
1. Locate the skill-management mechanism supported by your Arena environment.
2. Install `SKILL.md` as the primary skill definition.
3. Upload the complete `references/` directory, preserving relative paths.
4. Confirm the skill can access the supporting files.
5. Run representative tests from `references/scenario-playbook.md` and `references/strict-review-and-acceptance.md`.

If Arena accepts only one file, install `SKILL.md` alone. It contains the essential behavior; supporting references provide deeper guidance when the platform supports them.

## Important
This package does not itself grant access to external accounts, tools, repositories, devices, or runtime environments. The agent must verify actual permissions and capabilities in its own session.

## Philosophy
**Understand → Prepare → Decide → Execute → Challenge → Verify.**

Big outcomes. Simple process. No fake progress.

## Repository integration in this workspace
- Primary skill: `.agents/skills/intent-core-flagship/SKILL.md`.
- All seven supporting references are kept under the adjacent `references/` directory.
- Root `AGENTS.md` points repo-aware coding agents to this skill for non-trivial work.
- This is repository-local integration. The current session exposes no global Arena skill-registration tool, so no platform-wide installation is claimed.
