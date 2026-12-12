# JVM test harness (no Gradle)

Gradle cannot run in this environment: Maven Central, `dl.google.com` and GitHub release
assets are all unreachable, so dependency resolution fails before anything compiles. A JDK
and the Kotlin compiler *are* reachable through package mirrors, and that is enough to build
and run everything that has no Android dependency.

```bash
tools/jvm-tests/run.sh            # 6 files, 13 tests — the default suite
tools/jvm-tests/run.sh --all-pure # every test file with no android/androidx import
```

## What it actually proves

It compiles `domain/` — `SmartPriorityEngine`, `IslandModels`, `DynovaSettings`,
`PlaybackPositionCalculator`, `MultiSessionSelector`, `ActivityMotionDesign`, the contracts —
and then runs the project's own tests against it on a real JVM. A pass here is a real pass,
not an assumption.

Current: **13/13 passing.**

## Toolchain

Fetched by `bootstrap.sh` from mirrors that are reachable, never committed:

| piece | source | why |
|---|---|---|
| OpenJDK 25 runtime | `jdk4py` wheel on PyPI | no `javac`, but Kotlin compiles straight to bytecode so none is needed |
| Kotlin 2.5.0 | `kotlin-compiler` on npm | also ships `kotlinx-coroutines-core-jvm.jar`, which `domain` requires |

## The JUnit shim

The real `junit.jar` is not downloadable here either, so `src/org/junit/` provides
`@Test`, `@Before`, `@After`, `@Ignore`, `Assert.*` and a reflective `Runner`. It is test
infrastructure only — nothing in the product depends on it.

One Kotlin limitation shapes it: `import org.junit.Assert.assertEquals` resolves against
members of an object, but `import org.junit.Assert.*` cannot star-import from an object at
all. The runner therefore rewrites those star-imports in *scratch copies* under
`/tmp/jvm-tests-work/tsrc`. **No file in the repository is modified.**

## A trap worth knowing

Several tests resolve fixture paths as `File(File("..").canonicalFile, "app/src/main")`,
i.e. relative to the `testing` module. Run from the repo root and they fail with
`Missing .../app/src/main/AndroidManifest.xml` — a path error that looks exactly like a
product bug. `run.sh` changes into `DYNOVA/dynova/testing` for this reason. This is why the
first run showed 4 failures that were not real.

## What it cannot cover

Anything importing `android.*` or `androidx.*`: `overlay`, `designsystem`, `presentation`,
`notifications`, `media`, `settings`, `data`, `battery`, `core`. Roughly 25 of the 45 test
files. Those need an Android SDK and a device or emulator, which this environment does not
have. Moving logic out of those modules and into `domain` — if it has no platform
dependency — is how the coverage grows.
