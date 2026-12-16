# Automation engine

## Current state: PARTIALLY IMPLEMENTED

KAIROS has deterministic local planning, rule-based insights and a command center with preview/confirmation for supported actions. These services do not use AI or a remote endpoint.

The requested visual workflow engine is NOT IMPLEMENTED. Current source has no persistent user-defined trigger/condition/action rules, execution-run table, simulation mode, retry policy or workflow loop guard.

## Safety requirements for future implementation

1. Evaluate explicit, versioned rules against local events only.
2. Persist the exact input snapshot and each action result.
3. Preview writes before execution; require confirmation for destructive or sensitive actions.
4. Use a unique event/rule idempotency key to prevent duplicate runs.
5. Bound runs and prevent a rule from recursively triggering itself.
6. Record failures honestly; never show success after a failed write.
7. Provide pause, dry-run and undo controls.
8. Test schedule boundaries, duplicate delivery, partial failure, restore and app restart.

Do not label a planner suggestion or deterministic summary as AI.
