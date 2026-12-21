import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Check, Palette, RotateCcw, Sparkles, Waves, Lightning } from '@/components/ui/icons';
import { useApp } from '@/context/AppContext';
import { updateSettings } from '@/lib/db';
import { triggerHaptic } from '@/lib/native';
import {
  ACCENT_PRESETS,
  BACKGROUND_PRESETS,
  DEFAULT_ACCENT,
  DEFAULT_APPEARANCE,
  MOTION_LABELS,
  applyAppearance,
  cacheAppearance,
  contrastRatio,
  deriveAccent,
  isHexColor,
  normalizeAppearance,
  normalizeHex,
  readCachedAppearance,
  worstSurfaceContrast,
  type MotionLevel,
} from '@/lib/theme';
import { BATTERY_LOW_LEVEL, describeMotion, motionPreferenceOf, resolveMotion, type MotionPreference } from '@/lib/motionGovernor';
import { useBatteryStatus } from '@/lib/battery';
import { Segmented, SettingList, SettingRow, StatusPill, type SegmentOption } from './kit';

const MOTION_CHOICES: SegmentOption<MotionPreference>[] = [
  { id: 'auto', label: 'خودکار' },
  { id: 'ultra', label: MOTION_LABELS.ultra.label },
  { id: 'cinematic', label: MOTION_LABELS.cinematic.label },
  { id: 'standard', label: MOTION_LABELS.standard.label },
];

/** The chosen level's description, shown once under the row title. */
const MOTION_HINTS: Record<MotionPreference, string> = {
  auto: `بر اساس باتری؛ از ${(BATTERY_LOW_LEVEL * 100).toLocaleString('fa-IR')}٪ به پایین سبک می‌شود`,
  ultra: MOTION_LABELS.ultra.hint,
  cinematic: MOTION_LABELS.cinematic.hint,
  standard: MOTION_LABELS.standard.hint,
};

/** WCAG 2.2 AA for normal-size text. */
const AA = 4.5;

interface AppearanceStudioProps {
  /** Called after a change has reached the database. */
  onSaved?: () => void;
}

/**
 * Appearance Studio — the only place in the app that writes the accent.
 *
 * Everything here is real: a swatch recolours the whole product instantly (CSS
 * custom properties on :root); the preview is painted with the same derived
 * tokens as the live UI; both contrast figures are computed with the WCAG
 * formula against real colours (text on the accent fill, and accent text on
 * the lightest surface it can appear on); and the choice is persisted to
 * Dexie plus a synchronous cache, so the next cold start paints with it.
 */
export function AppearanceStudio({ onSaved }: AppearanceStudioProps) {
  const { settings, pushToast } = useApp();
  const persisted = useMemo(
    () =>
      normalizeAppearance({
        accent: settings.accentColor,
        backgroundId: settings.backgroundId,
        motionLevel: settings.motionLevel,
      }),
    [settings.accentColor, settings.backgroundId, settings.motionLevel]
  );

  const [accent, setAccent] = useState(persisted.accent);
  const [hexDraft, setHexDraft] = useState(persisted.accent);
  const persistedPreference = motionPreferenceOf({ motionLevel: settings.motionLevel, motionAuto: settings.motionAuto });
  const [motion, setMotion] = useState<MotionPreference>(persistedPreference);
  const battery = useBatteryStatus();
  const effective = useMemo(() => resolveMotion(motion, battery), [motion, battery]);
  const [backgroundId, setBackgroundId] = useState(persisted.backgroundId);
  const saveTimer = useRef<number | null>(null);
  const onSavedRef = useRef(onSaved);
  useEffect(() => {
    onSavedRef.current = onSaved;
  }, [onSaved]);

  // Keep local controls in sync when the DB row changes (other device/tab, restore).
  useEffect(() => {
    setAccent(persisted.accent);
    setHexDraft(persisted.accent);
    setMotion(persistedPreference);
    setBackgroundId(persisted.backgroundId);
  }, [persisted.accent, persistedPreference, persisted.backgroundId]);

  const derived = useMemo(() => deriveAccent(accent), [accent]);
  const onFill = contrastRatio(derived.on, derived.accent);
  const onSurfaces = worstSurfaceContrast(derived.fg);
  const preset = ACCENT_PRESETS.find((item) => item.hex.toUpperCase() === accent.toUpperCase());
  const isBrand = accent.toUpperCase() === DEFAULT_ACCENT.toUpperCase();

  const persist = useCallback(
    (next: { accent: string; backgroundId: typeof backgroundId; motion: MotionPreference }) => {
      const auto = next.motion === 'auto';
      const stored: MotionLevel = auto ? 'cinematic' : next.motion as MotionLevel;
      // Paint with the level the governor would pick right now; store the preference.
      const appearance = normalizeAppearance({ accent: next.accent, backgroundId: next.backgroundId, motionLevel: resolveMotion(next.motion, battery).level });
      applyAppearance(appearance);
      cacheAppearance(appearance);
      if (saveTimer.current) window.clearTimeout(saveTimer.current);
      saveTimer.current = window.setTimeout(() => {
        updateSettings({
          accentColor: appearance.accent,
          backgroundId: appearance.backgroundId,
          motionLevel: stored,
          motionAuto: auto,
        }).then(
          () => onSavedRef.current?.(),
          () => pushToast({ title: 'ظاهر ذخیره نشد', description: 'روی همین صفحه اعمال شد، اما ممکن است پس از بستن برنامه برگردد.', tone: 'warning' }),
        );
      }, 240);
    },
    [battery, pushToast]
  );

  useEffect(() => {
    return () => {
      if (saveTimer.current) window.clearTimeout(saveTimer.current);
    };
  }, []);

  const chooseAccent = (hex: string, silent = false) => {
    const normalized = normalizeHex(hex);
    if (!normalized) return;
    setAccent(normalized);
    setHexDraft(normalized);
    persist({ accent: normalized, backgroundId, motion });
    if (!silent) void triggerHaptic('light', settings.hapticsEnabled);
  };

  const chooseBackground = (id: typeof backgroundId) => {
    setBackgroundId(id);
    persist({ accent, backgroundId: id, motion });
    void triggerHaptic('light', settings.hapticsEnabled);
  };

  const chooseMotion = (level: MotionPreference) => {
    setMotion(level);
    persist({ accent, backgroundId, motion: level });
    void triggerHaptic('light', settings.hapticsEnabled);
  };

  const resetAll = () => {
    setAccent(DEFAULT_APPEARANCE.accent);
    setHexDraft(DEFAULT_APPEARANCE.accent);
    setBackgroundId(DEFAULT_APPEARANCE.backgroundId);
    setMotion('auto');
    persist({ accent: DEFAULT_APPEARANCE.accent, backgroundId: DEFAULT_APPEARANCE.backgroundId, motion: 'auto' });
    void triggerHaptic('success', settings.hapticsEnabled);
    pushToast({ title: 'ظاهر به برند اصلی کایروس برگشت', tone: 'default' });
  };

  // If the cache disagrees with the DB (fresh install), trust the DB row.
  const persistedLevel = resolveMotion(persistedPreference, battery).level;
  useEffect(() => {
    const cached = readCachedAppearance();
    if (cached.accent !== persisted.accent || cached.backgroundId !== persisted.backgroundId) {
      const appearance = { ...persisted, motionLevel: persistedLevel };
      applyAppearance(appearance);
      cacheAppearance(appearance);
    }
  }, [persisted, persistedLevel]);

  const activeBackground = BACKGROUND_PRESETS.find((bg) => bg.id === backgroundId) ?? BACKGROUND_PRESETS[0];

  return (
    <div className="kz-studio">
      {/* ---------- Live preview: the same derived tokens as the product ---------- */}
      <div className="kz-preview" data-bg={backgroundId} aria-label="پیش‌نمایش ظاهر" role="group">
        <span className="kz-preview__atmo" aria-hidden="true" />
        <div className="kz-preview__top">
          <div className="min-w-0">
            <p className="kz-preview__eyebrow">پیش‌نمایش زنده · {activeBackground.label}</p>
            <p className="kz-preview__name" dir="ltr">{isBrand ? 'KAIROS' : derived.accent}</p>
          </div>
          <span className="kz-preview__orb" style={{ background: derived.accent, color: derived.on }} aria-hidden="true">
            <Sparkles size={18} weight="fill" />
          </span>
        </div>
        <div className="kz-preview__foot">
          <span className="kz-preview__cta" style={{ background: derived.accent, color: derived.on }} aria-hidden="true">شروع تمرکز</span>
          <span className="kz-preview__accent-text" style={{ color: derived.fg }} aria-hidden="true">متن رنگی</span>
        </div>
        <div className="kz-preview__checks">
          <StatusPill tone={onFill >= AA ? 'ok' : 'danger'}>
            {onFill >= AA ? <Check size={12} weight="bold" aria-hidden="true" /> : null}
            متن روی دکمه <span className="num-geo" dir="ltr">{onFill.toFixed(1)}:1</span>
          </StatusPill>
          <StatusPill tone={onSurfaces >= AA ? 'ok' : 'danger'}>
            {onSurfaces >= AA ? <Check size={12} weight="bold" aria-hidden="true" /> : null}
            متن رنگی روی زمینه <span className="num-geo" dir="ltr">{onSurfaces.toFixed(1)}:1</span>
          </StatusPill>
        </div>
        {/* The ticks already say "passes"; the sentence is only shown when it asks for action. */}
        <p className={onFill >= AA && onSurfaces >= AA ? 'sr-only' : 'kz-preview__note'}>
          {onFill >= AA && onSurfaces >= AA
            ? <>هر دو بالاتر از حد <span className="num-geo" dir="ltr">4.5:1</span> استاندارد WCAG برای متن معمولی‌اند.</>
            : <>یکی از ترکیب‌ها زیر حد <span className="num-geo" dir="ltr">4.5:1</span> است؛ رنگ روشن‌تر یا تیره‌تری امتحان کن.</>}
        </p>
      </div>

      <SettingList>
        {/* ---------- Accent ---------- */}
        <SettingRow
          anchor="accent"
          icon={Palette}
          title="رنگ اصلی"
          hint={preset ? preset.label : 'رنگ سفارشی'}
          layout="stack"
          control={
            <div className="kz-accent">
              <div className="kz-swatches" role="group" aria-label="رنگ‌های آماده">
                {ACCENT_PRESETS.map((item) => {
                  const active = item.hex.toUpperCase() === accent.toUpperCase();
                  return (
                    <button
                      key={item.id}
                      type="button"
                      onClick={() => chooseAccent(item.hex)}
                      aria-label={item.label}
                      aria-pressed={active}
                      className="kz-swatch"
                      style={{ background: item.hex }}
                    >
                      {active && <Check size={14} weight="bold" aria-hidden="true" style={{ color: deriveAccent(item.hex).on }} />}
                    </button>
                  );
                })}
              </div>
              <div className="kz-custom">
                <label className="kz-custom__picker" style={{ background: derived.accent }}>
                  <input
                    type="color"
                    value={accent}
                    onChange={(event) => chooseAccent(event.target.value, true)}
                    aria-label="انتخاب رنگ سفارشی"
                  />
                </label>
                <input
                  type="text"
                  value={hexDraft}
                  onChange={(event) => {
                    const next = event.target.value.toUpperCase();
                    setHexDraft(next);
                    if (isHexColor(next)) chooseAccent(next, true);
                  }}
                  onBlur={() => setHexDraft(accent)}
                  dir="ltr"
                  spellCheck={false}
                  autoComplete="off"
                  aria-label="کد رنگ"
                  className="kz-custom__hex num-geo"
                />
                <button type="button" onClick={resetAll} className="kz-custom__reset">
                  <RotateCcw size={14} weight="bold" aria-hidden="true" />
                  رنگ برند
                </button>
              </div>
            </div>
          }
        />

        {/* ---------- Environment ---------- */}
        <SettingRow
          anchor="background"
          icon={Waves}
          title="محیط پس‌زمینه"
          hint={activeBackground.hint}
          layout="stack"
          control={
            <div className="kz-envs" role="group" aria-label="محیط‌های پس‌زمینه">
              {BACKGROUND_PRESETS.map((bg) => {
                const active = bg.id === backgroundId;
                return (
                  <button key={bg.id} type="button" onClick={() => chooseBackground(bg.id)} aria-pressed={active} className="kz-env">
                    <span className="kz-env__preview" data-bg={bg.id} aria-hidden="true">
                      <span className="kz-env__atmo" />
                      <span className="kz-env__ui"><i /><i /><i style={{ background: derived.accent }} /></span>
                      {active && <span className="kz-env__check"><Check size={12} weight="bold" /></span>}
                    </span>
                    <span className="kz-env__label">{bg.label}</span>
                  </button>
                );
              })}
            </div>
          }
        />

        {/* ---------- Motion ---------- */}
        <SettingRow
          anchor="motion"
          icon={Lightning}
          title="سطح موشن"
          hint={MOTION_HINTS[motion]}
          layout="stack"
          control={
            <div className="kz-motion">
              <Segmented label="سطح موشن" options={MOTION_CHOICES} value={motion} onChange={chooseMotion} columns={4} dataKey="motion-choice" />
              <p className="motion-governor-line" data-reason={effective.reason} data-level={effective.level}>
                <span className="motion-governor-line__dot" aria-hidden="true" />
                <span>{describeMotion(effective)}</span>
              </p>
            </div>
          }
        />
      </SettingList>
    </div>
  );
}
