# Requirement traceability registry

Status values: NOT_STARTED, RESEARCHING, DESIGNED, IMPLEMENTING, IMPLEMENTED, TESTING, VERIFIED, BLOCKED, DEFERRED. Each entry is a separate verifiable work item. IMPLEMENTED is not VERIFIED. Unless explicitly noted, the verification column means **NOT VERIFIED**; baseline tests do not verify changes made afterwards. P0 = release-critical, P1 = high, P2 = normal.

| ID | Requirement | Priority | Module | Status | Verification / evidence / limitations |
|---|---|---|---|---|---|
| F01-01 | Inspect entire source and structure | P1 | Understand | RESEARCHING | NOT VERIFIED — Static inventory; PROJECT_AUDIT; full line-by-line not done |
| F01-02 | Understand purpose and target users | P1 | Understand | DESIGNED | NOT VERIFIED — PRODUCT_VISION; not user-tested |
| F01-03 | Inventory every screen and feature | P1 | Understand | RESEARCHING | NOT VERIFIED — MODULE_SPECIFICATIONS; incomplete |
| F01-04 | Inspect storage, architecture, dependencies, integrations | P1 | Understand | RESEARCHING | NOT VERIFIED — PROJECT_AUDIT; partial source review |
| F01-05 | Identify implemented, incomplete, broken, duplicate and simulated behavior | P1 | Understand | RESEARCHING | NOT VERIFIED — PROJECT_AUDIT and KNOWN_ISSUES; incomplete |
| F01-06 | Document prior decisions and workflows | P1 | Understand | RESEARCHING | NOT VERIFIED — PRODUCT_VISION; additional screen mapping needed |
| F01-07 | Document functional, UX, performance, security, data, dependency, accessibility and missing-capability weaknesses | P0 | Understand | RESEARCHING | NOT VERIFIED — PROJECT_AUDIT; no runtime performance measurements |
| F01-08 | Preserve working features and user data | P0 | Understand | IMPLEMENTING | NOT VERIFIED — 6.3.6 baseline and prior approved constraints; full migration tests pending |
| F02-01 | Identify leading category products using credible sources | P2 | Research | RESEARCHING | NOT VERIFIED — COMPETITIVE_BENCHMARK; official Play listings and Apple |
| F02-02 | Analyze competitor architecture, functions, navigation, workflows, UI, customization and motion | P2 | Research | RESEARCHING | NOT VERIFIED — Listing-based only; no hands-on trials |
| F02-03 | Compare performance, reliability, accessibility and user complaints | P2 | Research | RESEARCHING | NOT VERIFIED — Public reviews anecdotal; no comparable measurements |
| F02-04 | Record strengths, weaknesses, frustrations, lessons and opportunities | P2 | Research | RESEARCHING | NOT VERIFIED — COMPETITIVE_BENCHMARK; preliminary |
| F02-05 | Develop original concepts without copying | P2 | Research | DESIGNED | NOT VERIFIED — PRODUCT_VISION; no implemented redesign |
| F03-01 | Define vision and design philosophy | P2 | Identity | DESIGNED | NOT VERIFIED — PRODUCT_VISION; no field validation |
| F03-02 | Define visual personality, colors, type, icons and component language | P2 | Identity | DESIGNED | NOT VERIFIED — DESIGN_SYSTEM; new visual system not implemented |
| F03-03 | Define depth, animation, navigation and interactions | P2 | Identity | RESEARCHING | NOT VERIFIED — DESIGN_SYSTEM; audit and measurements pending |
| F03-04 | Avoid generic cards and effects; sections have distinct character | P2 | Identity | NOT_STARTED | NOT VERIFIED — visual review and designs required |
| F04-01 | Map main and detailed views for every module | P2 | Screens | RESEARCHING | NOT VERIFIED — MODULE_SPECIFICATIONS; incomplete |
| F04-02 | Design create/edit workflows and contextual advanced controls | P2 | Screens | NOT_STARTED | NOT VERIFIED — screen-specific audit pending |
| F04-03 | Design navigation and dialogs | P2 | Screens | NOT_STARTED | NOT VERIFIED — no screen-by-screen redesign |
| F04-04 | Design empty, loading, error, success and selection states | P2 | Screens | NOT_STARTED | NOT VERIFIED — no screen-by-screen state inventory |
| F04-05 | Design responsive layouts, motion and accessibility | P2 | Screens | NOT_STARTED | NOT VERIFIED — device screenshots and tests needed |
| F05-01 | For each module define purpose and research references | P2 | Features | RESEARCHING | NOT VERIFIED — MODULE_SPECIFICATIONS and COMPETITIVE_BENCHMARK incomplete |
| F05-02 | Identify practical missing capabilities and complete workflows | P2 | Features | RESEARCHING | NOT VERIFIED — PROJECT_AUDIT preliminary |
| F05-03 | Specify interfaces and data model per module | P0 | Features | RESEARCHING | NOT VERIFIED — MODULE_SPECIFICATIONS; no complete specifications |
| F05-04 | Implement real functionality and edge cases per module | P2 | Features | IMPLEMENTING | NOT VERIFIED — existing integration; simulated visualizers/demo identified |
| F05-05 | Test, compare requirements, identify weaknesses and refine each module | P2 | Features | NOT_STARTED | NOT VERIFIED — full module comparison loop needed |
| F06-01 | Theme and color customization | P2 | Customization | IMPLEMENTED | NOT VERIFIED — DynovaSettings and TitaniumSettingsScreen; device persistence verification pending |
| F06-02 | Layout and widget customization | P2 | Customization | IMPLEMENTED | NOT VERIFIED — existing geometry/activity profiles; device verification pending |
| F06-03 | Navigation and display density customization | P2 | Customization | RESEARCHING | NOT VERIFIED — inspect existing functionality before additions |
| F06-04 | Shortcuts and behavior configuration | P2 | Customization | IMPLEMENTED | NOT VERIFIED — settings and quick actions; real system capability tests pending |
| F06-05 | Saved layouts/profiles persist after restart | P2 | Customization | IMPLEMENTING | NOT VERIFIED — DataStore/preset tests baseline; full restore and device restart pending |
| F07-01 | Evaluate UI, animation and native integration tools | P2 | Tools | RESEARCHING | NOT VERIFIED — existing Compose/Android APIs; documented assessment incomplete |
| F07-02 | Evaluate data, image, charts, search and background technologies | P0 | Tools | NOT_STARTED | NOT VERIFIED — assess relevance before adopting dependencies |
| F07-03 | Evaluate accessibility, profiling, testing, monitoring, security tools | P2 | Tools | RESEARCHING | NOT VERIFIED — TEST_STRATEGY, Android Macrobenchmark research |
| F07-04 | Document official docs, compatibility, alternatives, license, maintenance and performance for each technology | P2 | Tools | NOT_STARTED | NOT VERIFIED — dependency matrix and license review pending |
| F07-05 | Avoid unnecessary dependencies | P2 | Tools | IMPLEMENTING | NOT VERIFIED — AtomicFile from already present AndroidX core; no new dependency |
| F08-01 | Maintain modularity and separation without unnecessary rewrites | P1 | Architecture | IMPLEMENTING | NOT VERIFIED — 13 modules, manual wiring; no wholesale rewrite |
| F08-02 | State management and consistent immutable models | P1 | Architecture | RESEARCHING | NOT VERIFIED — StateFlow, DataStore review incomplete |
| F08-03 | Validation, error handling, execution paths | P1 | Architecture | IMPLEMENTING | NOT VERIFIED — history errors propagate instead of silent overwrite; UI recovery missing |
| F08-04 | Safe migrations and efficient database operations | P0 | Architecture | RESEARCHING | NOT VERIFIED — DATABASE_SCHEMA; no SQL found in reviewed paths |
| F08-05 | Secure storage | P0 | Architecture | RESEARCHING | NOT VERIFIED — SECURITY_REVIEW; sensitive JSON unencrypted at application layer |
| F08-06 | Predictable maintainable architecture | P1 | Architecture | RESEARCHING | NOT VERIFIED — large source files identified; characterization needed |
| F08-07 | No unlabeled fake data/simulated production behavior | P0 | Architecture | RESEARCHING | NOT VERIFIED — explicit test mode and synthetic visualizers require full labeling audit |
| F09-01 | Measure startup time | P1 | Performance | BLOCKED | NOT VERIFIED — no device TTID/TTFD |
| F09-02 | Measure rendering and animation smoothness | P1 | Performance | BLOCKED | NOT VERIFIED — no frame metrics or visual run |
| F09-03 | Measure memory and CPU | P1 | Performance | BLOCKED | NOT VERIFIED — no runtime profile |
| F09-04 | Measure battery/background behavior | P1 | Performance | BLOCKED | NOT VERIFIED — no controlled device measurements |
| F09-05 | Measure database, network and storage | P0 | Performance | RESEARCHING | NOT VERIFIED — no SQL found, no network permission in baseline; actual resource measurement pending |
| F09-06 | Measure stability and optimize actual bottlenecks | P1 | Performance | BLOCKED | NOT VERIFIED — no field or hardware evidence |
| F10-01 | Unit tests for major features | P1 | Testing | TESTING | NOT VERIFIED — 121 baseline tests; new focused test result in TEST_RESULTS |
| F10-02 | Integration and end-to-end tests | P1 | Testing | NOT_STARTED | NOT VERIFIED — full actual-device matrix missing |
| F10-03 | UI and screenshot visual regression tests | P1 | Testing | BLOCKED | NOT VERIFIED — Robolectric UI tests exist; no device screenshots for this cycle |
| F10-04 | Performance and accessibility tests | P1 | Testing | BLOCKED | NOT VERIFIED — no connected device or measured profiling |
| F10-05 | First launch, daily use, empty/large data, invalid input | P0 | Testing | NOT_STARTED | NOT VERIFIED — scenario matrix incomplete |
| F10-06 | Interrupted operations, restart, background/foreground | P1 | Testing | TESTING | NOT VERIFIED — history corruption and initialization tests; lifecycle coverage incomplete |
| F10-07 | Permission denial, offline, export/recovery, screen sizes | P1 | Testing | NOT_STARTED | NOT VERIFIED — complete matrix pending |
| F10-08 | Report only tests actually run | P1 | Testing | IMPLEMENTING | NOT VERIFIED — TEST_RESULTS distinguishes baseline from changes |
| F11-01 | Unique requirement ID, description, priority, module and status | P2 | Registry | IMPLEMENTING | NOT VERIFIED — this file; update as work proceeds |
| F11-02 | Test status, evidence and limitations per requirement | P2 | Registry | IMPLEMENTING | NOT VERIFIED — this file; explicit unverified default and evidence links |
| F11-03 | Use required statuses and never verify merely from code | P2 | Registry | IMPLEMENTING | NOT VERIFIED — status definitions and separate verification column below |
| F11-04 | Give alternatives and explain blocked work | P2 | Registry | IMPLEMENTING | NOT VERIFIED — KNOWN_ISSUES, RELEASE_READINESS |
| F12-01 | Compare each module functionality, visual, interaction, usability and customization | P2 | Comparison | NOT_STARTED | NOT VERIFIED — no comparable hands-on testing |
| F12-02 | Compare reliability, performance, accessibility and overall experience | P2 | Comparison | BLOCKED | NOT VERIFIED — real devices and comparable measurements required |
| F12-03 | Prioritize gaps, implement highest impact, repeat | P2 | Comparison | IMPLEMENTING | NOT VERIFIED — QUALITY_IMPROVEMENT_LOG; cycle 1 limited to persistence |
| F13-01 | Review requirements and actual implementation for each cycle | P2 | Continuous loop | IMPLEMENTING | NOT VERIFIED — audit and history work logged |
| F13-02 | Test real interactions and inspect screenshots | P2 | Continuous loop | BLOCKED | NOT VERIFIED — device not connected |
| F13-03 | Compare references, identify visual/functional/technical defects | P2 | Continuous loop | RESEARCHING | NOT VERIFIED — preliminary benchmark; screenshots absent |
| F13-04 | Prioritize, fix, rerun tests and update docs | P2 | Continuous loop | IMPLEMENTING | NOT VERIFIED — history issue; test results logged |
| F13-05 | Repeat until acceptance per module | P2 | Continuous loop | NOT_STARTED | NOT VERIFIED — no module declared accepted |
| F14-01 | Maintain 16 specified project documents | P2 | Documentation | IMPLEMENTING | NOT VERIFIED — docs/flagship; documents intentionally preliminary |
| F14-02 | Document actual implementation only | P2 | Documentation | IMPLEMENTING | NOT VERIFIED — documents mark proposals, blocked and unverified items |
| F15-01 | Score all modules 100-point weighted rubric with evidence | P2 | Scoring | BLOCKED | NOT VERIFIED — RELEASE_READINESS: insufficient evidence for valid scoring |
| F15-02 | Target 90 and do not ignore critical defects | P0 | Scoring | DESIGNED | NOT VERIFIED — release gate defined; no score asserted |
| F16-01 | Make ordinary technical decisions autonomously | P2 | Decisions | IMPLEMENTING | NOT VERIFIED — AtomicFile uses existing AndroidX; no extra dependency |
| F16-02 | Ask about identity, privacy or data decisions with material impact | P0 | Decisions | IMPLEMENTED | NOT VERIFIED — user chose keep existing backup behavior |
| F16-03 | Preserve previous approvals | P2 | Decisions | IMPLEMENTING | NOT VERIFIED — PRODUCT_VISION and baseline constraints |
| F17-01 | Complete major workflows and implement distinctive interaction design | P1 | Acceptance | NOT_STARTED | NOT VERIFIED — no flagship redesign completed |
| F17-02 | Persistence, errors and customization are reliable | P0 | Acceptance | IMPLEMENTING | NOT VERIFIED — history fix; error UI and device persistence remain |
| F17-03 | Performance and accessibility review | P1 | Acceptance | BLOCKED | NOT VERIFIED — real device and benchmarks required |
| F17-04 | Comprehensive tests and competitive comparison | P1 | Acceptance | RESEARCHING | NOT VERIFIED — baseline tests and preliminary desk research only |
| F17-05 | Document improvements and limitations honestly | P1 | Acceptance | IMPLEMENTING | NOT VERIFIED — all docs; no claim of product complete |

## 6.3.8 iteration-specific evidence (scope-specific; broader rows above remain open)
| ID | Requirement | Priority | Module | Status | Verification / evidence / limitations |
|---|---|---|---|---|---|
| I638-01 | Persist timer across process recreation on same boot | P0 | data/app | TESTING | TimerPersistenceTests; asynchronous save; no hardware force-stop/restart verification |
| I638-02 | Safe checkpoint handling across reboot/unknown boot | P0 | data | TESTING | TimerPersistenceTests; restores paused at last checkpoint, not exact realtime |
| I638-03 | Show notification history error, retry and confirmed clear | P0 | data/notifications/presentation | TESTING | NotificationHistoryIntegrityTests covers storage error/retry/clear; UI/device path not fully verified |
| I638-04 | Switch role, state, 48dp layout target | P1 | designsystem | TESTING | SwitchAccessibilityTests Robolectric; row label provided; no actual TalkBack test |
| I638-05 | Preserve existing history backup policy | P0 | privacy | IMPLEMENTED | No manifest or backup configuration changed; device transfer not tested |
| I638-06 | New visual flagship redesign/all requested modules | P1 | cross-module | NOT_STARTED | Existing 6.3.7 visual system retained; many requested improvements remain |

## 6.3.9 iteration-specific scope
| ID | Requirement | Priority | Module | Status | Verification / limitation |
|---|---|---|---|---|---|
| I639-01 | Named island customization profiles | P1 | settings/presentation | TESTING | Up to 12; limited preset, not complete backup; unit and navigation tests |
| I639-02 | Preserve both movie deadlines while applying a profile | P0 | settings | TESTING | SavedProfilesTests; no device migration/restore test |
| I639-03 | Opt-in scheduled island notification focus | P1 | domain/settings/overlay | TESTING | Hour interval tests; no device/background/DST test; not Android DND |
| I639-04 | Accessible slider state and action | P1 | designsystem | TESTING | Compose semantics test; real TalkBack not tested |
| I639-05 | Complete flagship redesign/all modules | P0 | cross-module | NOT_STARTED | Existing design retained; no claim of completion or score |

## 6.4.0 iteration-specific scope
| ID | Requirement | Priority | Module | Status | Verification / limitation |
|---|---|---|---|---|---|
| I640-01 | Prevent settings mutation before initial disk hydration and expose IO failure | P0 | settings | TESTING | SettingsDurabilityTests; DataStore transaction, synthetic IO failure; device disk failure not tested |
| I640-02 | Independent Titanium priority and multi-activity settings | P1 | domain/settings/overlay/presentation | TESTING | TitaniumParityTests/UiTests; hardware rendering unverified |
| I640-03 | Do not overwrite individual activity style from global gates | P1 | domain/presentation | TESTING | TitaniumParityTests; shared individual profiles retained across modes |
| I640-04 | Schedule focus by selected weekdays and minute | P1 | domain/settings/presentation | TESTING | Boundary/overnight tests; no OS wake scheduling or actual DST/device tests |
| I640-05 | Preserve empty quick actions and broaden preset | P1 | settings | TESTING | SavedProfilesTests; still deliberately not a full backup |
| I640-06 | Full flagship acceptance | P0 | cross-module | NOT_STARTED | Significant redesign, real-device matrix and comprehensive parity still open |
