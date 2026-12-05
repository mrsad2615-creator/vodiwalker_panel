# Local tooling

Two scripts that catch, before a push, the two things that cost the most time in this
project. Both are self-testing, both run in CI, and neither replaces the compiler.

## Why the sandbox has no JDK, and what that costs

The development environment for this repository cannot install a JDK: the archive is served
from a CDN that the sandbox's egress allowlist does not include, so `curl` and `urllib` both
fail at the TLS handshake and `npm install tree-sitter` fails at `node-gyp` for the same
reason. The Android build therefore runs on CI only.

The cost is measured rather than estimated. The video-player work in this branch spent eight
CI round trips on compile errors, at about eleven minutes each, and every error was one of
four shapes (see `tools/kotlin_check.py`). That is the justification for the first tool.

## `tools/kotlin_check.py`

    python3 tools/kotlin_check.py --self-test
    python3 tools/kotlin_check.py app/src/main core/src app/src/androidTest

Checks four shapes, each traceable to a real compile error on this branch:

| check | the mistake | what CI said |
|---|---|---|
| `member-access` | `x.ids` where `x` is a `List<MediaItem>` | `Unresolved reference 'ids'` (×9) |
| `val-setter` | `val w: Window?` followed by `private set` | `A 'val' property cannot have a setter` |
| `jvm-clash` | `var isHolding` beside `fun setHolding(...)` | `Platform declaration clash ... setHolding(Z)V` |

It is deliberately narrow. A version that did scope analysis reported 1891 findings on this
tree, every one a `package` or `import` line; a version that guessed constructor parameters
reported 278, all of them fields of `data class` declarations. Both were removed rather than
tuned: a gate that cries wolf is a gate people turn off, and a clean run from this tool means
*these four shapes are absent*, which it prints every time it runs.

It only speaks about a receiver whose type is written down **exactly once** in its file. Where
a name has two types in one file -- `AlbumsScreen.kt` has `album: Album` and `album:
CustomAlbum` -- it stays silent rather than guess. That limit is the honest boundary of a
checker without a symbol table.

The `--self-test` injects one snippet per check and asserts each fires, plus two snippets that
must stay quiet (a clean file, and a multi-line constructor with a qualified type). A gate
nobody has watched fail is indistinguishable from a broken one: the `jvm-clash` rule was
wrong the first time it was written, looking for `setIsHolding` when the compiler's complaint
was about `setHolding`.

## `tools/inspect_shot.py`

    python3 tools/inspect_shot.py --self-test
    python3 tools/inspect_shot.py hgallery/evidence/15-video-player-ended.png

Reads a screenshot and reports what is in it, because reviewing the evidence by eye is how a
transport row clipped off the right edge survived review and was caught by a test assertion
instead.

It issues exactly one verdict: whether anything is drawn in the rightmost column of the bottom
of the frame, which is where the system navigation bar sits on a 320 dp phone in landscape.
That is the defect fixed in `796b111`, and it is the only one pixels can settle.

Everything else it reports is a *measurement*:

- non-black fraction, and the width the picture fills;
- letterbox sizes, top and bottom;
- the mean luma of the status-bar strip.

The first version called large letterbox bars and a black status strip "findings", and did so
on every screenshot it was given: a 16:9 clip in a 9:16 window is letterboxed by design, and a
dark scrim over black video reads as black. No threshold separates correct from broken there,
so those two stayed as numbers.

Useful readings already taken from the committed evidence:

| shot | reading |
|---|---|
| `15-video-player-ended.png` | 0.0% of the right column drawn; picture fills 100% of the width |
| `16-video-landscape.png` | 0.2% of the right column drawn, 34.7 status-strip luma: insets correct |
| `13-video-player.png` | **26.1% non-black, 0.0 status-strip luma** — the black-screen-with-audio bug, captured |

`13-video-player.png` is the one worth keeping in mind: it is a still of a player that is
playing, and 74% of it is black. It was in the repository while the bug was reported.
