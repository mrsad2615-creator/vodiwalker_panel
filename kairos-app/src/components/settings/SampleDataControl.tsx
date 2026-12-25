import { useState } from 'react';
import { useAppActions } from '@/context/AppContext';
import { useSettings } from '@/lib/queries';
import { chooseSampleVisibility } from '@/lib/sampleVisibility';
import type { PhosphorIcon } from '@/components/ui/icons';
import { ChevronLeft } from '@/components/ui/icons';
import { Switch } from './Switch';

interface SampleDataControlProps {
  /** `settings` renders the settings-room row (kit controls); the default is Home's compact card. */
  variant?: 'card' | 'settings';
  icon?: PhosphorIcon;
}

/** Sample rows are never erased by this control. */
export function SampleDataControl({ variant = 'card', icon: Icon }: SampleDataControlProps = {}) {
  const { pushToast } = useAppActions();
  const settings = useSettings();
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState(false);
  const visible = settings.sampleVisible !== false;

  const setVisible = async (next: boolean) => {
    if (busy) return;
    setBusy(true);
    try {
      await chooseSampleVisibility(next);
      setConfirm(false);
      pushToast({ title: next ? 'نمونه‌ها نمایش داده می‌شوند' : 'نمونه‌ها پنهان شدند', description: next ? 'آمار می‌تواند ترکیبی باشد.' : 'داده‌ها و تغییراتتان حذف نشده‌اند.', tone: 'success' });
    } catch {
      pushToast({ title: 'تغییر انجام نشد', description: 'هیچ داده‌ای جایگزین نشد. دوباره تلاش کنید.', tone: 'warning' });
    } finally { setBusy(false); }
  };

  if (variant === 'settings') {
    if (settings.hasSampleData) return (
      <div className="kz-sample">
        <div className="kz-row__line">
          {Icon && <span className="kz-row__icon" aria-hidden="true"><Icon size={17} weight="duotone" /></span>}
          <div className="kz-row__copy">
            <span className="kz-row__title">نمایش داده‌های نمونه</span>
            <span className="kz-row__hint">{visible ? 'آمار می‌تواند ترکیبی از دادهٔ واقعی و ساختگی باشد.' : 'نمونه‌های نشان‌دار پنهان‌اند؛ داده‌ها و تغییراتتان حفظ شده‌اند.'}</span>
          </div>
          <div className="kz-row__control">
            <Switch label="نمایش داده‌های نمونه" checked={visible} busy={busy} onChange={(next) => void setVisible(next)} />
          </div>
        </div>
        {/* Same markup as the kit's MoreInfo, inlined: this file must not import the kit (Home loads it). */}
        <details className="kz-more">
          <summary>پنهان‌کردن نمونه‌ها دقیقاً چه می‌کند؟</summary>
          <div className="kz-more__body">
            <p>ثبت‌های عادت و مراحلِ متعلق به نمونه نیز پنهان می‌شوند. نمونه‌های قدیمیِ بدون نشان ممکن است باقی بمانند. پشتیبان همهٔ رکوردها را نگه می‌دارد.</p>
          </div>
        </details>
      </div>
    );
    return (
      <div className="kz-sample">
        <div className="kz-row__line">
          {Icon && <span className="kz-row__icon" aria-hidden="true"><Icon size={17} weight="duotone" /></span>}
          <div className="kz-row__copy">
            <span className="kz-row__title">داده‌های نمونه</span>
            <span className="kz-row__hint">برای دیدن برنامه با داده‌های واقعی‌نما، بدون دست زدن به داده‌های خودت.</span>
          </div>
          {!confirm && (
            <div className="kz-row__control">
              <button type="button" onClick={() => setConfirm(true)} className="btn-ghost-luxury flagship-btn flagship-btn--tight kz-row-btn">افزودن داده‌های نمونه</button>
            </div>
          )}
        </div>
        {confirm && (
          <div role="region" aria-label="تأیید داده‌های نمونه" className="kz-callout">
            <p className="kz-callout__text">وظیفه، عادت، هدف، پروژه با مرحله و کار، و سابقهٔ تمرکز نمونه کنار داده‌های شما اضافه می‌شوند؛ آمار ترکیبی خواهد شد. داده‌های فعلی پاک یا جایگزین نمی‌شوند.</p>
            <div className="kz-actions">
              <button type="button" disabled={busy} onClick={() => void setVisible(true)} className="btn-royal flagship-btn">{busy ? 'در حال افزودن…' : 'تأیید و افزودن نمونه'}</button>
              <button type="button" disabled={busy} onClick={() => setConfirm(false)} className="btn-ghost-luxury flagship-btn">انصراف</button>
            </div>
          </div>
        )}
      </div>
    );
  }

  if (settings.hasSampleData) return (
    <div className="space-y-2 rounded-xl border border-[var(--accent-fg)]/20 bg-[var(--surface-1)] p-3 text-[11px] leading-6 text-[var(--text-2)]">
      <div className="flex items-center justify-between gap-3">
        <span className="font-semibold text-[var(--text)]">نمایش داده‌های نمونه</span>
        <button type="button" role="switch" aria-label="نمایش داده‌های نمونه" aria-checked={visible} disabled={busy} onClick={() => void setVisible(!visible)} className={`touch-switch relative h-11 w-11 shrink-0 rounded-full border ${visible ? 'border-[var(--accent)] bg-[var(--accent)]' : 'border-[var(--border)] bg-[var(--surface-2)]'} disabled:opacity-50`}>
          <span aria-hidden="true" className={`absolute top-1 h-4.5 w-4.5 rounded-full bg-white transition-all ${visible ? 'left-1' : 'left-6'}`} />
        </button>
      </div>
      <p>{visible ? 'آمار می‌تواند ترکیبی از دادهٔ واقعی و ساختگی باشد.' : 'نمونه‌های نشان‌دار پنهان‌اند؛ داده‌ها و تغییراتتان حفظ شده‌اند.'}</p>
      <p>ثبت‌های عادت و مراحلِ متعلق به نمونه نیز پنهان می‌شوند. نمونه‌های قدیمیِ بدون نشان ممکن است باقی بمانند. پشتیبان همهٔ رکوردها را نگه می‌دارد.</p>
    </div>
  );
  if (!confirm) return (
    <button type="button" onClick={() => setConfirm(true)} className="btn-ghost-luxury min-h-11 w-full rounded-xl px-3 py-2.5 text-start text-[12px] font-semibold text-[var(--accent-fg)]"><span className="inline-flex items-center gap-1">افزودن داده‌های نمونه<ChevronLeft aria-hidden="true" className="h-3.5 w-3.5" weight="bold" /></span></button>
  );
  return (
    <div role="region" aria-label="تأیید داده‌های نمونه" className="space-y-2 rounded-xl border border-[var(--accent-fg)]/25 bg-[var(--surface-1)] p-3 text-[11px] leading-6 text-[var(--text)]">
      <p>وظیفه، عادت، هدف، پروژه با مرحله و کار، و سابقهٔ تمرکز نمونه کنار داده‌های شما اضافه می‌شوند؛ آمار ترکیبی خواهد شد. داده‌های فعلی پاک یا جایگزین نمی‌شوند.</p>
      <div className="flex gap-2">
        <button type="button" disabled={busy} onClick={() => void setVisible(true)} className="btn-royal min-h-11 rounded-xl px-3 py-2 disabled:opacity-50">{busy ? 'در حال افزودن…' : 'تأیید و افزودن نمونه'}</button>
        <button type="button" disabled={busy} onClick={() => setConfirm(false)} className="btn-ghost-luxury min-h-11 rounded-xl px-3 py-2">انصراف</button>
      </div>
    </div>
  );
}
