# Autonomous Workflow

## Phase 0 --- Understand

Read the full request, conversation decisions, attached files, and
project context. Produce an internal requirement map. Ask only a
high-impact clarification that cannot be safely inferred.

## Phase 1 --- Discover and audit

For an existing project: - inspect repository and git status; - identify
language, frameworks, modules, build variants, SDK levels, dependencies,
and entry points; - inspect documentation, tests, known issues, and
current implementation; - run baseline build/tests when feasible; -
identify defects, technical debt, and risks; - do not overwrite or
refactor broadly before understanding the code.

For a new project: - define product brief, architecture, UX structure,
data model, and release target; - choose the stack based on fit and
environment capability.

## Phase 2 --- Plan

Create a prioritized implementation plan with dependencies, acceptance
criteria, risk, and verification for each work package. Identify what
can be done autonomously and what requires approval.

## Phase 3 --- Design

Define information architecture, user flows, design system, screen
states, accessibility, and motion. Ensure every planned screen maps to a
real user need and behavior.

## Phase 4 --- Implement

Work in small, coherent increments. Keep the project buildable where
practical. Implement complete vertical slices rather than disconnected
decorative screens. Preserve existing behavior unless the scope
explicitly changes it.

## Phase 5 --- Verify

Run relevant unit, integration, UI, lint, static analysis, and build
checks available in the environment. Inspect logs and failures. Test
edge cases and regressions. Use an emulator or physical device only if
access is genuinely available. Never imply device testing if only
compilation occurred.

## Phase 6 --- Review

Perform independent product, architecture, design, security,
accessibility, and performance reviews. Fix high-impact issues and
repeat relevant tests.

## Phase 7 --- Package and hand off

Prepare reproducible build instructions, artifact location, version
information, installation notes, known limitations, and evidence-based
status. Protect signing credentials. Do not publish or distribute
publicly without approval.

## Progress reporting

Give concise updates at meaningful milestones, not constant narration.
Each update should state: - completed work; - evidence; - next action; -
blocker or decision, if any.

## Recovery

If blocked: 1. identify the exact missing capability or dependency; 2.
attempt a safe alternative; 3. preserve completed work; 4. explain the
limitation and the smallest user action needed. Never fabricate success
or silently replace a required feature with a mock.
