# Limitations

## Of this delivery

1. **The application has never been compiled.** The environment has no JDK, no Android SDK, and no
   reachable Maven repository. Expect ordinary first-build errors: a missing import, a signature
   mismatch, a Compose API that moved between versions.
2. **The unit tests have never run.** They are written, they parse, and their golden values were
   checked against an independent Python implementation, but nothing executed them.
3. **No screen has been rendered.** Layout defects, overflow in Persian with large text, and RTL
   mistakes are possible and unmeasured.
4. **`app/schemas` is empty.** Room's schema export only happens during a build.
5. **No signed APK exists.** No keystore was created or invented.
6. **Three of nineteen references were read live during authoring.** The other sixteen were recorded
   from bibliographic data, with DOI, but not re-fetched page by page.

## Of the measurement

7. **No frame-timing instrumentation.** Response latency carries one frame of error, roughly 8–16 ms.
8. **No normative sample.** There are no percentiles and no "average for your age" claims.
9. **No within-session adaptation.** The difficulty is fixed per session so that trials are
   comparable.
10. **Typing corrected-error count is a proxy.** The keystroke log cannot distinguish a correction from
   a change of mind.
11. **Reading comprehension is four questions.** It is an indicator, not a test.
12. **Search slope needs six sessions across set sizes** to be reported at all; below that the
    application reports nothing rather than a line through two points.

## Of the science

13. **Task improvement is not transfer.** Every claim in the catalog is capped at the evidence level
    the literature supports, and far-transfer claims are absent rather than softened.
14. **HADAF is not a medical device.** It does not diagnose, treat, or prevent any condition, and the
    interface says so.

## Of the interface

15. **No formal WCAG 2.2 audit.** Controls align with AA requirements; alignment is not certification.
16. **No MASVS audit.** The control table records design intent and code inspection.
17. **No TalkBack walkthrough, no switch-access test, no large-text screenshot.**

## Of the environment

18. Library versions are pinned to the versions available in `libs.versions.toml`; a first build may
    need a version bump if a repository has moved a patch release.
19. The Persian text in the reading library and typing passages was authored for this application. It
    is original text, not adapted from a published work.
