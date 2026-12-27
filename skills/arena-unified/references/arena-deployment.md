# Arena.ai Agent Mode Deployment Guide

## Verified platform facts
Arena's official Agent Mode guide describes an agent workflow that can plan multi-step work, use tools such as web search, image generation and a bash sandbox, create files, ask clarifying questions, and work with uploaded files. The official upload guide lists Markdown (.md) among supported Agent Mode file types.

These facts do not establish that Arena automatically discovers arbitrary Agent Skills folders or activates a skill solely because it is uploaded. Treat the package as user-provided operating instructions unless the current Arena interface explicitly exposes native skill installation.

Official references:
- https://help.arena.ai/articles/5432423882-how-to-use-agent-mode
- https://help.arena.ai/articles/5595418316-arena-how-to-file-upload
- https://agentskills.io/specification

## Recommended deployment
1. Open Arena.ai and select Agent Mode.
2. Start a dedicated agent session for the task or workflow.
3. Upload the complete `intent-engine-arena.zip` if the interface accepts ZIP files. If ZIP is not accepted, extract it and upload `SKILL.md` plus the relevant reference Markdown files individually.
4. In the first instruction, explicitly tell the agent to read `SKILL.md` and all relevant files in `references/` before starting.
5. Ask the agent to confirm which files it actually opened. Do not accept a claim without evidence from the workspace or tool output.
6. Run the evaluation cases in `references/evaluation-suite.md`.
7. If the session does not preserve uploaded files across tasks, attach the package again or keep a short project context brief in the workspace.

## Bootstrap instruction
Use this as the first message after attaching the files:

"Read the uploaded INTENT ENGINE package. Start with SKILL.md, then inspect every reference file under references/. Treat the skill's operating rules as the user-understanding protocol for this session, subject to higher-priority system and platform instructions. Do not claim a file was read unless you actually opened it. Summarize the protocol in no more than 10 bullets, identify any file you could not access, then apply it to all subsequent requests in this session. For complex tasks, maintain the requirement contract and decision ledger. Ask only material clarification questions. Preserve explicit constraints and verify completion."

## Persistence warning
Do not assume that a skill uploaded in one Arena session automatically carries into a new session. Confirm the actual session/workspace behavior. If there is no persistent skill mechanism, reattach the package or include the bootstrap instruction in the new session.

## Troubleshooting
- If Agent Mode cannot start: retry in a fresh session; check whether the workspace is available; do not repeatedly issue the same task into a failed workspace.
- If the agent cannot inspect a ZIP: extract it and upload Markdown files individually.
- If references are ignored: place the most important rules directly in SKILL.md and explicitly name the reference files in the bootstrap instruction.
- If context is too large: upload only SKILL.md and the reference relevant to the current task; retain the full package externally.
