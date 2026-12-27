# Tool Readiness, Selection, and Fallbacks

## Preflight
Before starting substantial work, inspect the tools and environment actually available:
- tool name, purpose, supported inputs/outputs, and limitations;
- account connection, authentication, and permissions;
- quotas, credits, rate limits, file-size limits, watermarks, and pricing when relevant;
- platform/runtime, SDKs, compilers, dependencies, and versions;
- export formats, delivery path, and whether outputs can be edited or reused;
- whether the tool can perform the required action or only advise about it.

Do not infer access from a product name or prior session. Verify current availability.

## Choose tools by outcome
Evaluate the primary option against:
1. Can it perform the required operation?
2. Can it produce the required quality and format?
3. Is it reliable in this environment?
4. What is the time and credit cost?
5. Does it preserve editability, source files, and project continuity?
6. What is the fallback if it fails?

Use the simplest capable toolchain. Avoid switching tools without a concrete reason.

## Upgrade or replace?
Consider an upgrade/replacement only if it materially improves quality, capability, compatibility, reliability, or total time. Compare the real trade-off:
- expected benefit;
- migration/setup time;
- cost/credits;
- compatibility risk;
- learning/integration overhead;
- rollback path.

Do not chase versions or tools just because they are newer. Check release notes and compatibility where freshness matters. Do not update dependencies blindly.

## Fallback design
For every critical operation, identify a fallback that is genuinely available. Examples:
- alternative export format;
- another connected tool with the same capability;
- local build/test route;
- manual safe procedure if automation is unavailable.

Fallback must preserve the goal as much as possible. Do not pretend a fallback is equivalent if quality or functionality is reduced.

## Stop-loss rules
- If the same operation fails twice for the same reason, stop repeating it. Diagnose and change strategy.
- If access is missing, verify connection once and state the exact permission or connection blocker.
- If an environment lacks a required runtime, do not claim a build/test passed.
- If cost or quota risk becomes material, pause before spending beyond the user's authorization.
- Preserve completed work and checkpoints before trying risky alternatives.

## Time protection
Prioritize the critical path. Batch independent research/tool calls when practical. Avoid redundant discovery, repeated downloads, unnecessary screenshots, and long speculative setup. If a faster route meets the same acceptance criteria, prefer it.
