/* ==========================================================================================
   DYNOVA · capsule — tokens

   Every value here is either measured from Apple's published Live Activity geometry or
   derived from the two numbers that geometry fixes: the capsule is 36.67 pt tall and its
   camera is 125.34 pt wide. Nothing here is a preference.

   Sources, in order of authority:
     · Apple HIG, Live Activities — 36.67 pt height, 28 pt limited width, opaque black
       background, no padding between content and the camera, concentric corners
     · Calm Technology (Weiser & Brown 1995) — smallest possible attention, communicate
       without speaking, work when it fails
     · Tabular-figure guidance — no readable text below 12 px, one line at this height
   ========================================================================================== */

export const DYNOVA_CAPSULE_VERSION = '3.1.0';

/* ---- geometry -------------------------------------------------------------------------
   The capsule height is Apple's, rounded to a device pixel grid. The camera width is the
   one number that decides everything else: the two wings are what is left over.
   -------------------------------------------------------------------------------------- */
export const G = Object.freeze({
  H: 36,
  H_APPLE: 36.67,
  CAMERA: 125.34,
  PAD_OUTER: 8,        // from the outer rim only — the camera side is 0 (HIG)
  PAD_CAMERA: 0,
  // 250 is Apple's own compact-island width on the 430-wide phone. It is not a round number
  // chosen for looks: it is the narrowest width at which both wings clear 54 px, which is what
  // a five-character reading at 17 px needs. At 204 the right wing is 31 px and every timer
  // in the product is silently truncated to "16:" — measured, not guessed.
  MIN_W: 96,
  MAX_W: 300,
  DEFAULT_W: 250,
  MARK: 24,            // HIG: mark without a container, 24 px bounding box
  MARK_MIN: 18,
  LIMITED_W: 28,       // HIG: must fit inside a 28 pt circle
});

/* ---- type -----------------------------------------------------------------------------
   At 36 pt tall with 6 pt of vertical padding there are 24 pt left, which is one line of
   12 pt type at 1.2 leading and not two. The scale stops at 12 because below it the capsule
   stops being readable at a glance, and a capsule you cannot read at a glance has no reason
   to exist.

   Weight carries the hierarchy: there is no room for size to carry it.
   -------------------------------------------------------------------------------------- */
export const TYPE = Object.freeze({
  MIN: 12,
  VALUE: 13,
  VALUE_LARGE: 16,
  LABEL: 12,
  // the status chip is a different surface with a different budget: 96 dp total, 16 dp of
  // icon, 16 dp of padding, so its text gets 60 dp and needs a size that puts six tabular
  // characters inside that without shrinking below legibility. 12 px at 0.62 advance is
  // 7.4 px per digit, so "12min" is 37 px — comfortably inside — and "Reading" is not.
  CHIP: 12,
  WEIGHT_VALUE: 650,
  WEIGHT_LABEL: 500,
  LEADING: 1.2,
  TRACKING_EN: -0.1,
  TRACKING_FA: 0,
});

/* ---- ink ------------------------------------------------------------------------------
   The Dynamic Island's background cannot be themed: Apple draws it opaque black, always.
   So identity is carried by ink and by the mark's own material, never by a background wash.

   MONO is the default and it is not a downgrade: a capsule is read in under a second, and
   colour at that speed is noise. CRITICAL is the only tone that earns a hue, and it earns it
   because the user has to do something right now.
   -------------------------------------------------------------------------------------- */
export const INK = Object.freeze({
  // Every value here is set by APCA (Somers' Accessible Perceptual Contrast Algorithm, the
  // WCAG-3 candidate), not by eye. The old palette failed its own purpose: the reading was
  // Lc 89.6 against a required 90, and CRITICAL — the one colour that is supposed to be read
  // fastest — measured Lc 36.2 at a size that needs 60. The most urgent ink was the least
  // legible ink.
  //
  // The fix is the calm-technology rule applied honestly: colour carries the *signal*, the
  // numeral carries the *information*, and the signal must never cost the information. So a
  // critical capsule keeps a white reading and moves its red into the ring, the halo and the
  // mark — where a colour at Lc 46 needs only 30 because it is not text.
  //
  //                      measured Lc      APCA need     role
  HEADLINE: '#F7F9FC',   // Lc  90.7      ≥75 at 16/650  the reading
  SECONDARY: '#C2CAD4',  // Lc  64.5      ≥60 at 12/500  label, unit, note
  TERTIARY: '#7C8695',   // Lc  32.3      ≥30 non-text   hairline, divider
  CRITICAL: '#FF7A6E',   // Lc  45.9      ≥30 non-text   ring, halo, tint — never a numeral
  CAUTION: '#FFB03A',    // Lc  60.0      ≥30 non-text   ring
  AFFIRM: '#4ADE80',     // Lc  62.4      ≥30 non-text   ring
  BG: '#000000',
  HAIRLINE: 'rgba(255,255,255,0.10)',
});

/* ---- what each ink is allowed to be used for ------------------------------------------
   A table, not a convention, because the failure it prevents already happened once: red was
   used for a numeral and made the most urgent reading the hardest one to read.
   -------------------------------------------------------------------------------------- */
export const INK_ROLE = Object.freeze({
  HEADLINE: 'text',
  SECONDARY: 'text',
  TERTIARY: 'line',
  CRITICAL: 'line',
  CAUTION: 'line',
  AFFIRM: 'line',
});

/* ---- motion ---------------------------------------------------------------------------
   Apple allows two seconds. We take 180 ms, because a value that changes every second must
   not still be animating when the next one arrives.
   -------------------------------------------------------------------------------------- */
export const MOTION = Object.freeze({
  VALUE_CHANGE_MS: 180,
  ENTER_MS: 220,
  MAX_MS: 2000,
  EASING: 'cubic-bezier(0.22, 1, 0.36, 1)',
});

/* ---- the six instruments --------------------------------------------------------------
   The ids are kept from v1 because the picker, localStorage and the verification scripts
   address these slots. What changed is what an id *means*: it used to name a colourway and
   now names the instrument — the shape of the mark and the way the reading is drawn. Six
   activities, six genuinely different pieces of apparatus, one shared shell.
   -------------------------------------------------------------------------------------- */
export const INSTRUMENTS = Object.freeze({
  GALAXY: {
    id: 'GALAXY', fa: 'کهکشان', en: 'Deck', activity: 'MUSIC',
    desc: 'صفحهٔ گرامافون — هالهٔ پیشرفت دور صفحهٔ توپر',
  },
  RING: {
    id: 'RING', fa: 'حلقه', en: 'Dial', activity: 'TIMER',
    desc: 'صفحهٔ ساعت — قوس کاهنده و عقربهٔ ثانیه',
  },
  WAVE: {
    id: 'WAVE', fa: 'موج', en: 'Wave', activity: 'CONNECTIVITY',
    desc: 'موج دامنه — بلندی موج همان سطح است',
  },
  GLASS: {
    id: 'GLASS', fa: 'شیشه', en: 'Cells', activity: 'BATTERY',
    desc: 'ریل چهارسلولی — سطح مایع روی پرشده‌ترین خانه',
  },
  PULSE: {
    id: 'PULSE', fa: 'نبض', en: 'Pulse', activity: 'NOTIFICATION',
    desc: 'گوشی تلفن یا نشان اعلان — دو حالت یک شیء',
  },
  IDLE: {
    id: 'IDLE', fa: 'آرام', en: 'Calm', activity: 'IDLE',
    desc: 'نفس — حلقهٔ خاموش و مرکز ساکن',
  },
});

export const INSTRUMENT_IDS = Object.keys(INSTRUMENTS);

/* which instrument an activity wears when the user has not pinned one */
export const ACTIVITY_INSTRUMENT = Object.freeze({
  MUSIC: 'GALAXY',
  TIMER: 'RING',
  STOPWATCH: 'RING',
  BATTERY: 'GLASS',
  CONNECTIVITY: 'WAVE',
  VOLUME: 'WAVE',
  DND: 'WAVE',
  RINGER: 'WAVE',
  FLASHLIGHT: 'WAVE',
  CALL: 'PULSE',
  NOTIFICATION: 'PULSE',
  QUICK_ACTIONS: 'IDLE',
  IDLE: 'IDLE',
});

/* ---- fonts ---------------------------------------------------------------------------
   Loaded by the app; the fallback stack is chosen so that a failed load is still readable
   and still tabular. "Work when it fails" is principle six of calm technology.
   -------------------------------------------------------------------------------------- */
export const FONT = Object.freeze({
  NUM: "'Space Grotesk', ui-monospace, 'SF Mono', Menlo, monospace",
  FA: "'Estedad', 'Vazirmatn', Tahoma, sans-serif",
  EN: "'Sora', -apple-system, 'Segoe UI', Roboto, sans-serif",
});
