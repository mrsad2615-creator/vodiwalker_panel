# Accessibility

## What is implemented

**Contrast.** Every text and control colour is paired in `ui/theme/Color.kt` with a stated ratio. Body
text is at least 4.5:1 against its surface in both themes, and large display text at least 3:1.
`accentSoft` on `background` is 7.9:1, `textPrimary` on `background` is 15.4:1. The accent
`#7546F5` is not used as small text anywhere; it is a surface and a border colour.

**Touch targets.** Every interactive element is at least 48 × 48 dp. Answer controls in the stimulus
exercises are full-width buttons, not small hotspots.

**Text scaling.** Screens use `sp` and wrap rather than clip. The stimulus area keeps a fixed size,
because enlarging a target would change the task, and the surrounding chrome reflows instead. This is
a documented exception, not an oversight: the answer controls grow, the stimulus does not.

**Screen reader.** Each answer control has a `contentDescription` that names the choice, the stimulus
has a description of what is on screen, and the progress indicator announces "trial 7 of 24". Metric
tiles read the value, the unit, and the sample count in one utterance.

**RTL.** The whole graph is wrapped in a layout direction derived from the chosen language. Persian
text is right-aligned, numbers stay LTR inside their own run, and directional icons mirror. The
stimulus area is direction-neutral by construction.

**Reduced motion.** The setting collapses every transition to zero duration and stops the splash
animation. It does not change any response deadline: a user who prefers less motion is not given less
time.

**Colour is never the only signal.** Correct and incorrect feedback carries an icon and a word, not
just green or red. Both themes carry the same semantic pairs.

**Keyboard and switch.** Every control is focusable in a logical order and exposes a click action, so
switch access can reach all of them.

## What is not implemented, and is stated rather than implied

- No spoken stimulus for the auditory-free exercises; all four laboratories are visual by design, and
  a screen-reader user must be able to complete them through the answer controls.
- TalkBack navigation has not been walked through on a device, because no device or emulator exists in
  this environment.
- No formal WCAG 2.2 audit has been performed. The controls above are aligned with WCAG 2.2 AA (1.4.3,
  1.4.11, 2.5.8, 2.4.7, 1.4.4), but alignment is not certification, and this file does not claim one.
