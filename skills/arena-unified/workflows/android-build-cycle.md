# Workflow - Android Build Cycle

Used by: `build` and `fix` tasks that produce an Android artifact. Adds product and release stages to the L-cycle in `SKILL.md` §6.

## Inputs

- Requirement contract (`templates/requirement-contract.md`) with the task mode set.
- Repository, or an explicit decision to start a new project.
- Available tools, verified by inspection: JDK, Gradle or wrapper, Android SDK, emulator or device, connected CI, signing material (never copied into the repo).
- Target devices or the declared proxy (emulator is E2, not E3).

## Steps

1. **S2 inspection.** Read the build files, manifest, source layout, data layer, tests, git state and current version code/name. Record pre-existing failures.
2. **S3 baseline.** Run the existing build and tests unchanged. Capture a baseline APK size, startup path, and screenshots of the screens that will be touched. Label service-unavailable steps as NOT TESTED rather than failed.
3. **S5 product scope.** Name the workflows in scope, the states each needs (empty, loading, error, permission-denied, offline, recovery), and what is explicitly out of scope (`references/omni-product-intelligence.md`).
4. **S6 plan.** Split into reversible increments: data, domain, UI, integration, packaging. Flag approval-class work (signing, publishing, permission changes).
5. **S7 implementation.** Follow `references/omni-android-engineering.md`: architecture fit, lifecycle and process death, configuration changes, persistence, background limits, permission rationale, no main-thread I/O.
6. **S8 testing.** Build (`assembleDebug` or equivalent), unit tests, lint, and any instrumented or navigation test the environment supports. Record exact commands and results.
7. **S9 visual inspection.** Compare against the reference screens and the design tokens. Check RTL, text scaling, dark/light themes, and every state list from step 3.
8. **S10 correction.** Fix defects at the root cause, then rerun only the affected checks plus a regression pass over the touched screens.
9. **S11 validation.** Run `workflows/final-validation.md`. Apply QG10 (product completeness) and, for Persian products, QG11.
10. **S12 delivery.** Produce the artifact that actually exists: source, built APK, or both. State the app id, version code/name, minSdk/targetSdk rationale, permissions and their purpose, and the exact build command. Never call a debug build a release.

## Exit gates

- Build succeeds with the recorded command and output.
- Every in-scope workflow has its states handled, or the missing state is disclosed with a status.
- No open Critical/High defect.
- Identity, permissions and versioning described accurately.
- Delivery report complete, with artifact paths verified by inspection.

## Outputs

- Working increment committed to the current branch, with a message that names the user-visible change.
- Build and test log excerpts, baseline-versus-after comparison.
- Install/run steps that match the artifact (debug APK install vs release signing).
- Updated limitation list.

## Failure handling

- **Toolchain missing:** state the exact missing component, deliver source plus a reproducible build instruction, and cap the status at Implemented. Do not claim Executed.
- **Emulator or device unavailable:** E1 evidence only; visual and performance gates become `Blocked - no runtime`.
- **Test flakiness:** rerun once, record both outcomes, and treat a flaky test as an open defect rather than a pass.
- **Data migration risk:** stop, request approval, and propose a reversible plan with a backup step.
- **CI-only failure:** read the failing step name and annotation; do not guess from a red badge, and do not silence a check to make the run green.
