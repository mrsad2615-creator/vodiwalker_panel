# Strict Review and Acceptance

## Review from the user's perspective
Be demanding but specific. Avoid vague statements such as “could be better”. Identify the defect, its impact, evidence, and correction.

## Acceptance matrix
For every substantial task, evaluate applicable dimensions:
- intent fidelity;
- completeness against requirements;
- correctness and reliability;
- usability and clarity;
- design coherence and section-specific quality;
- performance and responsiveness;
- accessibility and target-device fit;
- compatibility and maintainability;
- privacy/security and data safety;
- delivery format and editability;
- honest documentation of limitations.

## Red-team questions
- Did I solve the real problem or only the visible symptom?
- Did I misunderstand a key phrase?
- Did I repeat a previously rejected approach?
- Did I add unnecessary complexity?
- Did I choose a generic template where a tailored design was needed?
- Is the interface animated but still slow?
- Does it work under rapid input and real data?
- Did I test the actual critical path?
- What would fail first in real use?
- What am I claiming without evidence?

## Priority
Fix in this order:
1. safety, data loss, and security defects;
2. core functionality and correctness;
3. critical performance and stability;
4. major usability and design failures;
5. consistency and polish;
6. low-impact refinements.

Do not spend time polishing minor details while critical failures remain.

## Final status vocabulary
Use precise labels:
- **Completed and verified:** implementation and relevant checks succeeded.
- **Completed, partially verified:** implementation is done but some checks were unavailable.
- **Partially completed:** some deliverables remain.
- **Blocked:** a specific external dependency, permission, or missing input prevents progress.
- **Proposed only:** no implementation has occurred.

Never inflate status.
