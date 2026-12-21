import { useId, useRef, useState } from 'react';
import { Check, Home, LayoutDashboard, MoreHorizontal, Sparkles } from '@/components/ui/icons';
import { DESTINATIONS } from '@/components/layout/destinations';
import { useApp } from '@/context/AppContext';
import { HOME_MODES, readStoredMode, storeMode } from '@/lib/homeMode';
import { changeShortcut, normalizeShortcuts, SHORTCUTS, type ShortcutTab } from '@/lib/navigation';
import type { HomeMode, UserSettings } from '@/types/domain';
import { Segmented, SettingList, SettingRow, type SegmentOption } from './kit';
import { useSyncedDraft } from './hooks';

const fa = (value: number) => value.toLocaleString('fa-IR');

const HOME_MODE_HINTS: Record<HomeMode, string> = {
  cinematic: 'نمایش بزرگ تمرکز، کارها و عادت‌ها',
  compact: 'فقط تمرکز و کارهای امروز',
  detailed: 'همه‌چیز، به‌علاوهٔ تقویم و کارهای مهم',
};

const HOME_MODE_OPTIONS: SegmentOption<HomeMode>[] = HOME_MODES.map((mode) => ({ id: mode.id, label: mode.label }));

const DESTINATION_OPTIONS: SegmentOption<ShortcutTab>[] = SHORTCUTS.map((id) => {
  const destination = DESTINATIONS.find((item) => item.id === id);
  return { id, label: destination?.label ?? id, icon: destination?.icon };
});

const labelOf = (id: string) => DESTINATIONS.find((item) => item.id === id)?.label ?? id;

interface NavigationPrefsProps {
  save: (patch: Partial<Omit<UserSettings, 'id'>>) => Promise<boolean>;
}

/**
 * The dock and the first screen.
 *
 * The dock holds Home, two personal shortcuts, the assistant and "more"; only
 * the two middle places are editable (the same rule as the shell's own
 * editor). Choosing a room that already has a place swaps the two, so the dock
 * can never show a duplicate. The room picker opens only while a slot is being
 * edited (each slot is a disclosure button) and closes with «تمام» or Escape,
 * which hand focus back to the slot. Picking keeps it open, because the radio
 * group selects as the arrows move. The home layout writes both stores the
 * board reads (lib/homeMode).
 */
export function NavigationPrefs({ save }: NavigationPrefsProps) {
  const { settings } = useApp();
  const slots = normalizeShortcuts(settings.navShortcuts);
  const [editing, setEditing] = useState<0 | 1 | null>(null);
  const pickerId = useId();
  const slotRefs = useRef<Array<HTMLButtonElement | null>>([]);
  const [homeMode, setHomeMode] = useSyncedDraft<HomeMode>(readStoredMode(settings.homeMode));

  const assign = (tab: ShortcutTab) => {
    if (editing === null || slots[editing] === tab) return;
    void save({ navShortcuts: changeShortcut(slots, editing, tab) });
  };

  const closePicker = () => {
    const slot = editing;
    setEditing(null);
    if (slot !== null) slotRefs.current[slot]?.focus();
  };

  const chooseHomeMode = (mode: HomeMode) => {
    setHomeMode(mode);
    storeMode(mode);
    void save({ homeMode: mode });
  };

  const fixed = (label: string, Icon: typeof Home) => (
    <span className="kz-dock__item" data-fixed="true">
      <Icon size={18} weight="duotone" aria-hidden="true" />
      <span>{label}</span>
    </span>
  );

  return (
    <SettingList>
      <SettingRow
        anchor="dock"
        icon={LayoutDashboard}
        title="میان‌برهای نوار پایین"
        hint="خانه، دستیار و «بیشتر» ثابت‌اند؛ برای تغییر، روی یکی از دو جای میانی بزن."
        layout="stack"
        control={
          <div className="kz-dock-editor">
            <div className="kz-dock" role="group" aria-label="پیش‌نمایش نوار پایین">
              {fixed('خانه', Home)}
              {([0, 1] as const).map((index) => {
                const destination = DESTINATIONS.find((item) => item.id === slots[index]);
                const Icon = destination?.icon ?? Home;
                return (
                  <button
                    key={index}
                    ref={(node) => { slotRefs.current[index] = node; }}
                    type="button"
                    className="kz-dock__item"
                    aria-expanded={editing === index}
                    aria-controls={editing === index ? pickerId : undefined}
                    aria-label={`جای ${fa(index + 1)} نوار پایین: ${labelOf(slots[index])}`}
                    onClick={() => setEditing(editing === index ? null : index)}
                  >
                    <Icon size={18} weight={editing === index ? 'fill' : 'duotone'} aria-hidden="true" />
                    <span aria-hidden="true">{labelOf(slots[index])}</span>
                  </button>
                );
              })}
              {fixed('دستیار', Sparkles)}
              {fixed('بیشتر', MoreHorizontal)}
            </div>
            {editing !== null && (
              <div id={pickerId} className="kz-dock-picker" onKeyDown={(event) => { if (event.key === 'Escape') { event.preventDefault(); closePicker(); } }}>
                <Segmented
                  label={`بخش جای ${fa(editing + 1)} نوار پایین`}
                  options={DESTINATION_OPTIONS}
                  value={slots[editing]}
                  onChange={assign}
                  columns={3}
                />
                <button type="button" className="btn-ghost-luxury flagship-btn flagship-btn--tight kz-row-btn" onClick={closePicker}>
                  <Check size={15} weight="bold" aria-hidden="true" />
                  تمام
                </button>
              </div>
            )}
          </div>
        }
      />
      <SettingRow
        anchor="home-layout"
        icon={Home}
        title="چیدمان صفحهٔ خانه"
        hint="همان انتخاب بالای صفحهٔ خانه؛ هر دو جا یکی‌اند."
        layout="stack"
        control={
          <div className="kz-motion">
            <Segmented label="چیدمان صفحهٔ خانه" options={HOME_MODE_OPTIONS} value={homeMode} onChange={chooseHomeMode} columns={3} />
            <p className="kz-fine" aria-live="polite">{HOME_MODE_HINTS[homeMode]}</p>
          </div>
        }
      />
    </SettingList>
  );
}
