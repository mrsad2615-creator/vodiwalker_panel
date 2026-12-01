# Science and evidence

## Position

HADAF trains specific tasks. Improvement on a trained task is expected and is called task
improvement (E1). Improvement on a similar untrained task is near transfer (E2). Improvement on a
dissimilar task, on an academic outcome, or on a daily-life outcome is far transfer (E3, E4). The
published evidence is strong for E1, mixed and narrow for E2, and weak for E3 and E4.

Every exercise claim carries one of those four levels. No claim in the application exceeds the level
that the cited evidence supports.

## Evidence levels

| Level | Meaning | What the application may say |
| --- | --- | --- |
| E1 | task-specific training effect | "You will get better at this task with practice." |
| E2 | near transfer to a similar task | "This may help on closely related tasks." |
| E3 | far transfer, weak or contested | "The evidence for broader benefit is weak." |
| E4 | no demonstrated transfer | "This is not expected to transfer broadly." |

## Anchors

- **Working-memory training.** Melby-Lervåg, Redick & Hulme (2016) found short-term, task-specific
  gains and no reliable generalization to far transfer. Soveri et al. (2017) found transfer only to
  untrained variants of n-back.
- **Multiple object tracking.** Vater, Gray & Holcombe (2021) reviewed the MOT training literature
  and found no preregistered studies; evidence for improvement in working memory or sustained
  attention is weak, and two of three far-transfer studies found no effect.
- **Visual search.** Treisman & Gelade (1980) and Wolfe (2021) describe a set-size slope for
  conjunction search; Dosher & Lu (2017) describe perceptual learning as specific to the trained
  stimulus conditions. HADAF therefore reports a search slope and does not claim generalized
  attention benefit.
- **Reading.** Rayner et al. (2016) summarize eye-movement control in reading. The reading laboratory
  measures reading speed and comprehension on the texts it presents, and nothing else.

The full register, with DOI and verification state for each entry, is
`app/src/main/assets/science/references.json`.

## The internal limits entry

`HADAF-LIMITS` is an internal policy entry. It is stored so the application can quote its own
limitations in the science panel. It is marked `internal` in the asset and is **never** cited as
external evidence. The seeder refuses to store a claim that cites an id the asset does not define, so
an invented citation cannot ship.

## Verification state of the register

Of the nineteen entries, three were read live during authoring (Vater 2021, Melby-Lervåg 2016,
Soveri 2017), seventeen carry a DOI, and one (Carver 2000) is a book without a DOI. The remaining
sixteen were recorded from bibliographic data available to the author, not re-fetched page by page.
`tools/verify_references.py` cross-checks internal consistency: every id used is defined, every
defined id is used, and every non-internal entry has a DOI or an ISBN.

## Language rules applied in the interface

The interface says "this session", "your median", "your accuracy". It does not say "your IQ", "your
memory age", "brain age", "neuroplasticity boost", or "clinically proven". The results screen always
prints the unit and the sample count next to a value, and always prints the scientific note, not only
after a poor session.
