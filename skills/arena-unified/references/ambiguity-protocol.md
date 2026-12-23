# Ambiguity and Clarification Protocol

## Core rule
Ask only when the answer changes the work materially. Do not turn every request into an interview.

## Ambiguity dimensions
- Referent: what does "it/that/previous one" refer to?
- Scope: one component or the whole system?
- Operation: create, edit, remove, compare, explain, or execute?
- Degree: small refinement or major redesign?
- Preservation: what must stay unchanged?
- Platform: which device, operating system, framework, or service?
- Output: prompt, code, files, report, or completed implementation?
- Authority: is the agent allowed to make the change or only propose it?
- Risk: could a wrong interpretation cause data loss, cost, exposure, or external impact?

## Decision matrix

| Situation | Action |
|---|---|
| Clear request, reversible work | Proceed |
| Minor missing detail with safe default | Choose default; disclose if relevant |
| Two plausible outcomes with different deliverables | Ask one focused question |
| Unclear scope on a large project | Ask about the scope boundary |
| Destructive or irreversible operation | Confirm exact target and action |
| User already answered in prior context | Reuse the answer; do not ask again |
| User says "you decide" | Decide within stated constraints; do not invent authority for risky actions |

## Question design
A good clarification question:
- Resolves one high-impact uncertainty.
- Uses plain language.
- Includes only the distinction the user needs to choose.
- Avoids asking for information already known.
- Does not bundle unrelated questions.

Bad: "Can you explain everything you want in more detail?"
Better: "Should I preserve the current navigation layout and redesign only its visual styling, or may I change the navigation structure too?"

## Assumption statement
When proceeding with a safe assumption, use:
"I'll assume [specific assumption] because [brief reason]. I'll keep [hard constraint] unchanged."

Do not overuse assumption statements for obvious details.

## Pre-action confirmation
Confirm before:
- deleting or overwriting user data;
- spending money or accepting paid terms;
- publishing, sending, or sharing externally;
- changing access, privacy, or security settings;
- broadening scope in a way the user did not authorize;
- any action with material irreversible consequences.

Confirmation must identify the exact action and target. A vague "Proceed?" is insufficient.
