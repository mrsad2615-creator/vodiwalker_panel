# Release readiness: NOT READY for flagship release
Numerical module scores: **not scored**, because measured evidence is insufficient for reliability, accessibility, performance and device interactions. Assigning numbers would be misleading; 90/100 target is a release gate after evidence exists, not a substitute for P0 resolution.

Blockers: physical-device tests including POCO/MIUI; first-run and recovery; timer/movie lifecycle; notification privacy and I/O recovery; restore/migration; secure signing plan; accessibility and screenshot audit; real performance; end-to-end workflows and full competitive comparison. Also run fresh release/lint/tests after changes. Alpha deliverables must be labelled as such.

6.3.7-alpha.1 alpha build has passed full JVM/Robolectric tests, lint and release compilation; that is not evidence that flagship release criteria are met.

### 6.3.8-alpha.1 disposition
Buildable alpha iteration; not a flagship acceptance or production release recommendation. Full tests 137/0/0/0; lint and minified release succeeded. Real-device validation, OEM compatibility, accessibility and performance measurements, full workflows and visual redesign remain outstanding. Existing signing identity reused; protect the private key, assess previously exposed local fallback credentials, and plan signing-key remediation carefully to avoid breaking upgrades.

### 6.3.9-alpha.1
Buildable alpha; not the requested completed flagship, not production-ready. Full JVM suite/lint/release build passed. Functionality and appearance on real Android hardware, OEM restrictions, force-stop/reboot and accessibility/performance still require actual tests. Major redesign and cross-module feature completion remain outstanding.

### 6.4.0-alpha.1
Buildable alpha, not a completed flagship or production-ready release. DataStore, Titanium mode controls, profiles and schedule were improved; full JVM tests/lint/release build passed. Hardware, full redesign, real-device measurements, timer delivery while process absent and comprehensive feature acceptance remain open.
