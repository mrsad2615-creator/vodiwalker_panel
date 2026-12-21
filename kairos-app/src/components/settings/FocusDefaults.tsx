import { useState } from 'react';
import { ChevronLeft, Moon, Repeat, Rows3, Timer } from '@/components/ui/icons';
import { useApp } from '@/context/AppContext';
import { hasProgress } from '@/lib/chrono/persistence';
import type { ChronoConfig } from '@/lib/chrono/plan';
import { isNativeAndroid } from '@/lib/native';
import type { UserSettings } from '@/types/domain';
import { FoldRow, NumberTile, SettingList, SettingRow, SwitchRow } from './kit';

type NumericSetting = 'pomodoroFocusMin' | 'pomodoroShortBreakMin' | 'pomodoroLongBreakMin' | 'pomodoroCyclesBeforeLong'
  | 'intervalBlocks' | 'intervalBlockMin' | 'intervalRestMin' | 'countdownMin';

interface ChronoField {
  key: keyof ChronoConfig;
  setting: NumericSetting;
  /** Visible label; contained in the accessible name (WCAG 2.5.3). */
  label: string;
  /** Full accessible name of the number field. */
  name: string;
  min: number;
  max: number;
  step: number;
  fallback: number;
  unit: string;
}

/* Ranges match the Focus room's own fields, so both editors accept the same values. */
const POMODORO: ChronoField[] = [
  { key: 'focusMinutes', setting: 'pomodoroFocusMin', label: 'تمرکز', name: 'مدت تمرکز پومودورو', min: 1, max: 180, step: 5, fallback: 25, unit: 'دقیقه' },
  { key: 'shortBreakMinutes', setting: 'pomodoroShortBreakMin', label: 'استراحت کوتاه', name: 'استراحت کوتاه پومودورو', min: 1, max: 45, step: 1, fallback: 5, unit: 'دقیقه' },
  { key: 'longBreakMinutes', setting: 'pomodoroLongBreakMin', label: 'استراحت بلند', name: 'استراحت بلند پومودورو', min: 5, max: 60, step: 5, fallback: 15, unit: 'دقیقه' },
  { key: 'cyclesBeforeLong', setting: 'pomodoroCyclesBeforeLong', label: 'دور تا استراحت بلند', name: 'دور تا استراحت بلند', min: 1, max: 12, step: 1, fallback: 4, unit: 'دور' },
];

const BLOCKS: ChronoField[] = [
  { key: 'blocks', setting: 'intervalBlocks', label: 'تعداد بلوک', name: 'تعداد بلوک‌های کار', min: 1, max: 12, step: 1, fallback: 4, unit: 'بلوک' },
  { key: 'blockMinutes', setting: 'intervalBlockMin', label: 'مدت هر بلوک', name: 'مدت هر بلوک', min: 5, max: 180, step: 5, fallback: 45, unit: 'دقیقه' },
  { key: 'restMinutes', setting: 'intervalRestMin', label: 'استراحت بین بلوک‌ها', name: 'استراحت بین بلوک‌ها', min: 1, max: 45, step: 1, fallback: 10, unit: 'دقیقه' },
  { key: 'countdownMinutes', setting: 'countdownMin', label: 'شمارش معکوس', name: 'مدت شمارش معکوس', min: 1, max: 240, step: 5, fallback: 30, unit: 'دقیقه' },
];

const fa = (value: number) => value.toLocaleString('fa-IR');

function minutesLabel(total: number): string {
  const hours = Math.floor(total / 60);
  const minutes = total % 60;
  if (!hours) return `${fa(minutes)} دقیقه`;
  return minutes ? `${fa(hours)} ساعت و ${fa(minutes)} دقیقه` : `${fa(hours)} ساعت`;
}

function readSetting(settings: UserSettings, field: ChronoField): number {
  const value = settings[field.setting];
  return typeof value === 'number' && Number.isFinite(value) ? value : field.fallback;
}

function ChronoTile({ field, value, locked, onCommit }: { field: ChronoField; value: number; locked: boolean; onCommit: (field: ChronoField, value: number) => void }) {
  return (
    <NumberTile
      title={field.label}
      label={field.name}
      unit={field.unit}
      value={value}
      min={field.min}
      max={field.max}
      step={field.step}
      fallback={field.fallback}
      disabled={locked}
      onCommit={(next) => onCommit(field, next)}
    />
  );
}

interface FocusDefaultsProps {
  onSaved: () => void;
}

/**
 * Focus defaults: the timer lengths every new session starts from, plus the two
 * session behaviours. Writes go through `setChronoConfig`, the same path the
 * Focus room uses; that call rebuilds the idle clock, so every field is locked
 * while a session has progress (the room never discards a running session).
 */
export function FocusDefaults({ onSaved }: FocusDefaultsProps) {
  const { settings, focus, setChronoConfig, setAutoAdvance, setDndInFocus, setActiveTab } = useApp();
  const locked = hasProgress(focus);
  const native = isNativeAndroid();
  const [dndBusy, setDndBusy] = useState(false);

  const commit = (field: ChronoField, value: number) => {
    if (hasProgress(focus) || readSetting(settings, field) === value) return;
    setChronoConfig({ [field.key]: value } as Partial<ChronoConfig>);
    onSaved();
  };

  const pomodoro = {
    focus: readSetting(settings, POMODORO[0]),
    short: readSetting(settings, POMODORO[1]),
    long: readSetting(settings, POMODORO[2]),
    cycles: readSetting(settings, POMODORO[3]),
  };
  const roundMinutes = pomodoro.cycles * pomodoro.focus + (pomodoro.cycles - 1) * pomodoro.short + pomodoro.long;
  const blocks = readSetting(settings, BLOCKS[0]);
  const blockMinutes = readSetting(settings, BLOCKS[1]);
  const countdown = readSetting(settings, BLOCKS[3]);

  return (
    <>
      {locked && (
        <div className="kz-lock">
          <p>یک جلسهٔ تمرکز در جریان است؛ برای تغییر زمان‌ها ابتدا آن را ثبت یا بازنشانی کن.</p>
          <button type="button" className="btn-ghost-luxury flagship-btn flagship-btn--tight" onClick={() => setActiveTab('focus')}>
            باز کردن صفحهٔ تمرکز
            <ChevronLeft size={15} weight="bold" aria-hidden="true" />
          </button>
        </div>
      )}

      <SettingList>
        <SettingRow
          anchor="pomodoro"
          icon={Timer}
          title="پومودورو"
          hint={`یک چرخهٔ کامل تا استراحت بلند: ${minutesLabel(roundMinutes)}`}
          layout="stack"
          control={
            <div className="kz-tiles">
              {POMODORO.map((field) => (
                <ChronoTile key={field.key} field={field} value={readSetting(settings, field)} locked={locked} onCommit={commit} />
              ))}
            </div>
          }
        />
        {/* Used far less than pomodoro: folded, with the current values in the summary. */}
        <FoldRow
          anchor="focus-modes"
          icon={Rows3}
          title="حالت بلوکی و شمارش معکوس"
          summary={
            /* Atomic parts: a narrow row breaks between them, never between a label and its value. */
            <>
              <span className="inline-block">{`بلوک: ${fa(blocks)} × ${minutesLabel(blockMinutes)}`}</span>
              {' · '}
              <span className="inline-block">{`شمارش معکوس: ${minutesLabel(countdown)}`}</span>
            </>
          }
        >
          <div className="kz-tiles">
            {BLOCKS.map((field) => (
              <ChronoTile key={field.key} field={field} value={readSetting(settings, field)} locked={locked} onCommit={commit} />
            ))}
          </div>
        </FoldRow>
      </SettingList>

      <SettingList>
        <SwitchRow
          anchor="auto-advance"
          icon={Repeat}
          title="رفتن خودکار به مرحلهٔ بعد"
          hint={focus.autoAdvance ? 'بدون توقف از تمرکز به استراحت و برعکس می‌رود.' : 'در پایان هر مرحله می‌ایستد تا خودت شروع کنی.'}
          checked={focus.autoAdvance === true}
          onChange={(next) => {
            setAutoAdvance(next);
            onSaved();
          }}
        />
        <SwitchRow
          anchor="dnd"
          icon={Moon}
          title="بدون مزاحمت هنگام تمرکز"
          hint={native ? 'در طول جلسه، اعلان‌های دیگر برنامه‌ها بی‌صدا می‌شوند.' : 'فقط در نسخهٔ اندروید؛ مرورگر به حالت «مزاحم نشوید» دسترسی ندارد.'}
          checked={native && settings.dndInFocus === true}
          disabled={!native}
          busy={dndBusy}
          onChange={async (next) => {
            setDndBusy(true);
            try {
              await setDndInFocus(next);
              onSaved();
            } finally {
              setDndBusy(false);
            }
          }}
        />
      </SettingList>
    </>
  );
}
