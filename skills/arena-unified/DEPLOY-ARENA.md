# Deploying ARENA UNIFIED in Arena.ai Agent Mode

## What deployment can and cannot mean

Arena Agent Mode reads files that exist in the session workspace and follows instructions that the system and the user give it. Uploading this package does **not** install a permanent, automatically activated skill, and no file in this package can create that capability. The honest deployment is: the package is present in the workspace, the session is told to read it, and the session confirms which files it actually opened. Anything beyond that would be a claim without evidence.

Verified facts about the environment in which this package was assembled and tested are recorded in `tests/RUN-LOG.md`. Nothing about Arena's internal skill loading is asserted there beyond what was directly observed.

## Deployment paths

### A. Project repository (this repository)

The package lives at `skills/arena-unified/` on the working branch. That is the durable copy: it is versioned, diffable, and available to any later session that works in this repository.

### B. Session workspace

A prebuilt archive can be produced at `skills/arena-unified.zip` (47 entries, about 130 KB at build time). It is a build output and is not committed, because the repository ignores archives: regenerate it with `scripts/package_skill.py` instead of editing it. If a session needs the package without the repository, upload that ZIP, or upload `SKILL.md` plus the reference files for the current task. When context is tight, upload `SKILL.md` and the two or three modules the task needs, not the whole tree.

### C. Agent Skills hosts

Hosts that implement the Agent Skills specification read `SKILL.md` from a directory whose name matches the frontmatter `name` field. The directory here is `arena-unified` and the frontmatter name is `arena-unified`, so the folder can be dropped in unchanged. The specification is at https://agentskills.io/specification; the compatibility of a given host is that host's claim, not this package's.

## Version 2.0 note

The package now carries INTENT CORE FLAGSHIP 3.0 as its behaviour layer. The bootstrap below is unchanged in shape; the agent should read `SKILL.md`, then `references/upstream-crosswalk.md`, then the two or three modules the task needs. For a design or performance task, name `references/ic3-adaptive-design-and-motion.md` or `references/ic3-performance-engineering.md` explicitly so the judgement layer is loaded rather than guessed.

## Bootstrap instruction (Persian)

Send this as the first message of a session, with the package in the workspace:

> بستهٔ `skills/arena-unified/` را به‌عنوان سیستم عملیاتی این نشست استفاده کن. اول `SKILL.md` را کامل بخوان، بعد فایل `references/upstream-crosswalk.md` را و بعد فقط ماژول‌هایی را که کار جاری لازم دارد. سیاست‌های سیستم و محدودیت‌های صریح من بر این بسته اولویت دارند. هر فایلی که واقعاً باز نکردی را ادعا نکن خوانده‌ام؛ در پایان فهرست فایل‌هایی که باز کردی را بده. قرارداد نیازمندی و دفتر تصمیم را برای کارهای پیچیده نگه دار. سؤال فقط وقتی بپرس که پاسخش نتیجه را تغییر بدهد. هر تحویل را با نردبان وضعیت و سطح شاهد گزارش کن و تا عبور از دروازه‌های کیفیت، کار را تمام‌شده اعلام نکن.

## Bootstrap instruction (English)

> Use `skills/arena-unified/` as the operating system for this session. Read `SKILL.md` completely, then `references/upstream-crosswalk.md`, then only the modules the current task needs. Platform policy and my explicit constraints outrank this package. Do not claim to have opened a file you did not open; list the files you actually read. Keep the requirement contract and decision ledger for complex work. Ask only when the answer changes the result. Report every deliverable with the status ladder and an evidence level, and do not call work finished until the quality gates pass.

## Verification of a deployment

A deployment counts as verified only when all of these are true:

1. `python3 scripts/validate_skill.py .` exits 0 in the package directory.
2. `tests/upstream-manifest.json` hashes match, so the carried modules are still the versions the package claims.
3. The session lists the files it opened, and the list matches the files named in the bootstrap instruction.
4. One real task is executed under the package and its report carries statuses and evidence levels.

Steps 1 and 2 were run when this package was built; see `tests/RUN-LOG.md`. Step 3 depends on the session and must be confirmed there. Step 4 is the evaluation described in `tests/EVALUATION.md`.

## Persistence warning

Do not assume a skill carries from one session to the next. If a later session cannot see the package, the repository copy is the source of truth: read it again rather than trusting memory. Never claim permanent learning.

## Troubleshooting

| Symptom | Action |
|---|---|
| Session ignores the package | Put the binding rules in the first message, name the files explicitly, and ask for the list of files opened |
| Context too large | Load `SKILL.md` plus two or three modules; the router in §11 tells you which |
| Validator fails on paths | Module filenames are lowercase; check the exact spelling in `SKILL.md` §16 |
| Hashes mismatch | The carried module was edited; restore it from the upstream ZIP or record the change in `CHANGELOG.md` with a version bump |
| Visual probe unavailable | No Chromium in the environment. Visual measurement is `Blocked - no runtime`, E1 evidence only; do not report contrast or frame numbers |
