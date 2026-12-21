import { useRef, useState } from 'react';
import { Clock, Download, HardDrives, Shield, ShieldCheck, TableIcon, Upload, Sparkles } from '@/components/ui/icons';
import { useApp } from '@/context/AppContext';
import { exportBackup, importBackup, inspectBackup, updateSettings, type BackupImportResult } from '@/lib/db';
import { exportBackupFile, readBackupFile, saveTextFile } from '@/lib/backup';
import { describeBackupAge } from '@/lib/backupHealth';
import { tasksToCsv, habitLogsToCsv, focusSessionsToCsv } from '@/lib/csv';
import { hasProgress } from '@/lib/chrono/persistence';
import { useFocusSessions, useHabitLogs, useHabits, useTasks } from '@/lib/queries';
import { Numeric } from '@/components/ui/Numeric';
import type { KairosBackupPayload } from '@/types/domain';
import { StorageHealthPanel } from './StorageHealthPanel';
import { SampleDataControl } from './SampleDataControl';
import { MoreInfo, SettingList, SettingRow, StatusPill, Switch, SwitchRow } from './kit';

/** Row counts of everything a backup carries (see KairosBackupPayload). */
export interface LedgerCounts {
  tasks: number;
  habits: number;
  habitLogs: number;
  focusSessions: number;
  goals: number;
  projects: number;
  projectStages: number;
  journal: number;
  knowledgeNotes: number;
  assistantHistory: number;
  privateImages: number;
}

export const EMPTY_LEDGER: LedgerCounts = {
  tasks: 0, habits: 0, habitLogs: 0, focusSessions: 0, goals: 0, projects: 0,
  projectStages: 0, journal: 0, knowledgeNotes: 0, assistantHistory: 0, privateImages: 0,
};

const LEDGER_TILES: Array<[keyof LedgerCounts, string]> = [
  ['tasks', 'وظیفه'],
  ['habits', 'عادت'],
  ['habitLogs', 'ثبت عادت'],
  ['focusSessions', 'جلسهٔ تمرکز'],
  ['goals', 'هدف'],
  ['projects', 'پروژه'],
  ['projectStages', 'مرحله'],
  ['journal', 'ژورنال'],
  ['knowledgeNotes', 'یادداشت'],
  ['assistantHistory', 'گفت‌وگو'],
];

export const ledgerTotal = (counts: LedgerCounts) => LEDGER_TILES.reduce((sum, [key]) => sum + counts[key], 0) + counts.privateImages;

const MIN_PASSWORD = 12;
const fa = (value: number) => value.toLocaleString('fa-IR');

interface BackupCenterProps {
  counts: LedgerCounts;
}

/**
 * Local data and backups: freshness of the last backup, what is stored, the
 * device's storage health, encrypted export, merge-only restore with a
 * preview, CSV for spreadsheets and the sample-data switch.
 *
 * Safety rules kept from the previous screen, unchanged: private images force
 * an encrypted file; a restore never writes before the preview is confirmed;
 * a stale file read can never overwrite a newer one (`backupReadVersion`);
 * replacing preferences is opt-in and refused while a focus session runs.
 */
export function BackupCenter({ counts }: BackupCenterProps) {
  const { settings, pushToast, focus } = useApp();
  const tasks = useTasks();
  const habits = useHabits();
  const habitLogs = useHabitLogs();
  const focusSessions = useFocusSessions();

  const [pendingBackup, setPendingBackup] = useState<KairosBackupPayload | null>(null);
  const [backupEstimate, setBackupEstimate] = useState<BackupImportResult | null>(null);
  const [restorePreferences, setRestorePreferences] = useState(false);
  const [importing, setImporting] = useState(false);
  const [exporting, setExporting] = useState(false);
  const [csvBusy, setCsvBusy] = useState(false);
  const [encryptChoice, setEncryptChoice] = useState(false);
  const [exportPassword, setExportPassword] = useState('');
  const [exportConfirmation, setExportConfirmation] = useState('');
  const [encryptedFile, setEncryptedFile] = useState<File | null>(null);
  const [importPassword, setImportPassword] = useState('');
  const fileInputRef = useRef<HTMLInputElement>(null);
  const backupReadVersion = useRef(0);

  const total = ledgerTotal(counts);
  const age = describeBackupAge(settings.lastBackupAt, total > 0);
  const encryptionForced = counts.privateImages > 0;
  const encryptExport = encryptChoice || encryptionForced;
  const passwordLongEnough = exportPassword.length >= MIN_PASSWORD;
  const passwordsMatch = exportConfirmation.length > 0 && exportPassword === exportConfirmation;

  const handleExport = async () => {
    if (exporting) return;
    if (encryptExport && (!passwordLongEnough || !passwordsMatch)) {
      setEncryptChoice(true);
      pushToast({ title: 'گذرواژه را بررسی کنید', description: 'حداقل ۱۲ نویسه و تکرار یکسان لازم است.', tone: 'warning' });
      return;
    }
    setExporting(true);
    let result: Awaited<ReturnType<typeof exportBackupFile>>;
    try {
      const data = await exportBackup();
      if (data.companionImages?.length && !encryptExport) {
        setEncryptChoice(true);
        pushToast({ title: 'گالری خصوصی نیازمند پشتیبان رمزگذاری‌شده است', description: 'برای حفاظت از عکس‌ها، گذرواژه‌ای دست‌کم ۱۲ نویسه‌ای تعیین کن و دوباره خروجی بگیر.', tone: 'warning' });
        return;
      }
      result = await exportBackupFile(data, encryptExport ? exportPassword : undefined);
    } catch {
      pushToast({ title: 'ساخت پشتیبان انجام نشد', description: 'خواندن داده‌ها یا رمزگذاری کامل نشد؛ دوباره تلاش کنید.', tone: 'warning' });
      return;
    } finally {
      setExporting(false);
    }
    if (!result.ok) {
      pushToast({
        title: 'ذخیرهٔ پشتیبان انجام نشد',
        description: 'دسترسی به فایل‌ها ممکن نبود؛ دوباره تلاش کنید.',
        tone: 'warning',
      });
      return;
    }
    setExportPassword('');
    setExportConfirmation('');
    // Device-local record of the last export (never restored from a file).
    void updateSettings({ lastBackupAt: new Date().toISOString() }).catch(() => undefined);
    pushToast({
      title: result.via === 'share' ? 'پشتیبان آمادهٔ اشتراک‌گذاری است' : 'درخواست دانلود پشتیبان ارسال شد',
      description:
        result.via === 'share'
          ? 'فایل JSON ساخته شد؛ از پنجرهٔ باز‌شده در مقصد دلخواه ذخیره‌اش کنید.'
          : 'محل ذخیره و کامل‌شدن دانلود را در مرورگر بررسی کنید.',
      tone: 'success',
    });
  };

  /**
   * CSV export: the honest counterpart to the JSON backup. A backup is for coming
   * back; the CSV is for the spreadsheet where the user actually thinks about
   * their week. Three files, named by content, so they never overwrite each other.
   */
  const handleCsvExport = async () => {
    if (csvBusy) return;
    setCsvBusy(true);
    const stamp = new Date().toISOString().slice(0, 10);
    const files: [string, string][] = [
      [`kairos-tasks-${stamp}.csv`, tasksToCsv(tasks)],
      [`kairos-habits-${stamp}.csv`, habitLogsToCsv(habits, habitLogs)],
      [`kairos-focus-${stamp}.csv`, focusSessionsToCsv(focusSessions)],
    ];
    let saved = 0;
    try {
      for (const [name, csv] of files) {
        const result = await saveTextFile(name, csv, 'text/csv;charset=utf-8', 'خروجی CSV کایروس');
        if (result.ok) saved++;
      }
    } finally {
      setCsvBusy(false);
    }
    pushToast(
      saved === files.length
        ? { title: 'خروجی CSV آماده است', description: 'سه فایل: وظایف، عادت‌ها و جلسه‌های تمرکز — هر ردیف یک رکورد.', tone: 'success' }
        : { title: 'خروجی ناقص ماند', description: `${saved} فایل از ${files.length} ذخیره شد؛ دوباره تلاش کنید.`, tone: 'warning' }
    );
  };

  const handleImportFile = async (file: File, password?: string) => {
    const version = ++backupReadVersion.current;
    setPendingBackup(null);
    setBackupEstimate(null);
    setRestorePreferences(false);
    if (password === undefined) {
      setEncryptedFile(null);
      setImportPassword('');
    }
    try {
      const backup = await readBackupFile(file, password);
      const estimate = await inspectBackup(backup);
      if (version !== backupReadVersion.current) return;
      setEncryptedFile(null);
      setImportPassword('');
      setBackupEstimate(estimate);
      setPendingBackup(backup);
    } catch (error) {
      if (version !== backupReadVersion.current) return;
      if (error instanceof Error && error.message === 'backup-password-required') {
        setEncryptedFile(file);
        return;
      }
      pushToast({
        title: 'فایل قابل بررسی نیست',
        description: password !== undefined ? 'گذرواژه، سلامت یا نسخهٔ فایل را بررسی کنید؛ هیچ داده‌ای تغییر نکرد.' : 'ساختار یا نسخهٔ فایل یا دسترسی به پایگاه داده را بررسی کنید؛ هیچ داده‌ای تغییر نکرد.',
        tone: 'warning',
      });
    }
  };

  const confirmImport = async () => {
    if (!pendingBackup || importing) return;
    if (restorePreferences && hasProgress(focus)) {
      pushToast({ title: 'ابتدا جلسهٔ تمرکز را پایان دهید', tone: 'warning' });
      return;
    }
    setImporting(true);
    try {
      const result = await importBackup(pendingBackup, { restorePreferences });
      setPendingBackup(null);
      pushToast({
        title: 'بازیابی ادغامی انجام شد',
        description: `${result.added} رکورد اضافه شد؛ ${result.skipped} رکورد موجود دست‌نخورده ماند. ${restorePreferences ? 'ترجیحات انتخاب‌شده بازیابی شدند.' : 'تنظیمات شخصی جایگزین نشد.'}`,
        tone: 'success',
      });
    } catch {
      pushToast({ title: 'بازیابی انجام نشد', description: 'فایل، تنظیمات یا جلسهٔ تمرکز را بررسی کنید؛ تراکنش تغییرات را بازگرداند.', tone: 'warning' });
    } finally {
      setImporting(false);
    }
  };

  const previewRows: Array<[string, number]> = pendingBackup ? [
    ['وظیفه', pendingBackup.tasks.length],
    ['عادت', pendingBackup.habits.length],
    ['ثبت عادت', pendingBackup.habitLogs.length],
    ['جلسهٔ تمرکز', pendingBackup.focusSessions.length],
    ['هدف', pendingBackup.goals.length],
    ['پروژه', pendingBackup.projects?.length ?? 0],
    ['مرحله', pendingBackup.projectStages?.length ?? 0],
    ['ژورنال', pendingBackup.journal?.length ?? 0],
    ['یادداشت', pendingBackup.knowledgeNotes?.length ?? 0],
    ['گفت‌وگو', pendingBackup.assistantHistory?.length ?? 0],
  ] : [];

  return (
    <>
      {/* ---------- Backup: freshness, options, one export action ---------- */}
      <div id="setting-backup" data-setting-row="backup" className="kz-backup" data-tone={age.tone}>
        <div className="kz-backup__status">
          <span className="kz-backup__icon" aria-hidden="true"><Clock size={22} weight="duotone" /></span>
          <div className="kz-backup__copy">
            <p className="kz-backup__label">آخرین خروجی پشتیبان</p>
            <p className="kz-backup__value">{age.label}</p>
            <p className="kz-backup__advice">{age.advice}</p>
          </div>
        </div>
        <div className="kz-list">
          <SwitchRow
            anchor="encrypt"
            icon={encryptExport ? ShieldCheck : Shield}
            title="رمزگذاری فایل پشتیبان با گذرواژه"
            hint={encryptionForced
              ? `اجباری برای ${fa(counts.privateImages)} عکس خصوصی`
              : 'بدون رمزگذاری، فایل شامل اطلاعات شخصی آشکار است.'}
            checked={encryptExport}
            disabled={encryptionForced}
            onChange={(next) => {
              setEncryptChoice(next);
              setExportPassword('');
              setExportConfirmation('');
            }}
          />
          {encryptExport && (
            <div className="kz-row kz-password">
              <label className="kz-field">
                <span className="kz-field__label">گذرواژهٔ پشتیبان (حداقل ۱۲ نویسه)</span>
                <input type="password" autoComplete="new-password" maxLength={1024} value={exportPassword} onChange={(event) => setExportPassword(event.target.value)} className="luxury-input kz-field__input" />
              </label>
              <label className="kz-field">
                <span className="kz-field__label">تکرار گذرواژه</span>
                <input type="password" autoComplete="new-password" maxLength={1024} value={exportConfirmation} onChange={(event) => setExportConfirmation(event.target.value)} className="luxury-input kz-field__input" />
              </label>
              <div className="kz-password__checks" aria-live="polite">
                <StatusPill tone={passwordLongEnough ? 'ok' : 'neutral'}>
                  {passwordLongEnough ? 'طول کافی' : `${fa(exportPassword.length)} از ${fa(MIN_PASSWORD)} نویسه`}
                </StatusPill>
                {exportConfirmation.length > 0 && (
                  <StatusPill tone={passwordsMatch ? 'ok' : 'warn'}>{passwordsMatch ? 'تکرار یکسان است' : 'تکرار یکسان نیست'}</StatusPill>
                )}
              </div>
              <p className="kz-fine">گذرواژه را در جای امن نگه دار؛ در صورت فراموشی، هیچ راهی برای بازکردن فایل نیست. فایل‌های CSV رمزگذاری نمی‌شوند.</p>
            </div>
          )}
        </div>
        <button type="button" className="btn-royal flagship-btn flagship-btn--block" disabled={exporting} onClick={() => void handleExport()}>
          <Download size={16} weight="bold" aria-hidden="true" />
          {exporting ? 'در حال ساخت…' : encryptExport ? 'خروجی پشتیبان رمزگذاری‌شده' : 'خروجی پشتیبان'}
        </button>
      </div>

      {/* ---------- What lives on this device: the total stays visible, the breakdown is one tap away ---------- */}
      <details className="kz-more kz-ledger-fold">
        <summary>
          <span>
            روی این دستگاه: <Numeric value={total} /> رکورد
            {counts.privateImages > 0 && <> · <Numeric value={counts.privateImages} /> عکس خصوصی</>}
          </span>
        </summary>
        <dl className="kz-ledger">
          {LEDGER_TILES.map(([key, label]) => (
            <div key={key} data-empty={counts[key] === 0 || undefined}>
              <dt>{label}</dt>
              <dd><Numeric value={counts[key]} variant="display" /></dd>
            </div>
          ))}
        </dl>
      </details>

      <div id="setting-storage" data-setting-row="storage" className="kz-storage">
        <StorageHealthPanel />
      </div>

      <SettingList label="بازیابی و خروجی جدول">
        <SettingRow
          anchor="restore"
          icon={Upload}
          title="بازیابی پشتیبان"
          hint="ادغامی؛ پیش از هر تغییر، پیش‌نمایش می‌بینی."
          control={
            <button type="button" aria-label="انتخاب فایل پشتیبان" className="btn-ghost-luxury flagship-btn flagship-btn--tight kz-row-btn" disabled={importing} onClick={() => fileInputRef.current?.click()}>
              <Upload size={16} weight="bold" aria-hidden="true" />
              <span>انتخاب فایل</span>
            </button>
          }
        >
          <input
            ref={fileInputRef}
            type="file"
            accept="application/json"
            className="hidden"
            tabIndex={-1}
            aria-hidden="true"
            onChange={(event) => {
              const file = event.target.files?.[0];
              if (file) void handleImportFile(file);
              event.target.value = '';
            }}
          />
          {encryptedFile && (
            <div role="region" aria-label="گذرواژهٔ پشتیبان" className="kz-callout">
              <p className="kz-callout__title">این فایل رمزگذاری شده است</p>
              <label className="kz-field">
                <span className="kz-field__label">گذرواژهٔ فایل</span>
                <input type="password" autoComplete="current-password" maxLength={1024} value={importPassword} onChange={(event) => setImportPassword(event.target.value)} className="luxury-input kz-field__input" />
              </label>
              <div className="kz-actions">
                <button type="button" onClick={() => void handleImportFile(encryptedFile, importPassword)} className="btn-royal flagship-btn">بررسی فایل</button>
                <button type="button" onClick={() => { backupReadVersion.current++; setEncryptedFile(null); setImportPassword(''); }} className="btn-ghost-luxury flagship-btn">انصراف</button>
              </div>
            </div>
          )}
          {pendingBackup && (
            <div role="region" aria-label="پیش‌نمایش بازیابی" className="kz-callout">
              <p className="kz-callout__title">پیش‌نمایش بازیابی ادغامی</p>
              <dl className="kz-preview-grid">
                {previewRows.map(([label, value]) => (
                  <div key={label}><dt>{label}</dt><dd><Numeric value={value} /></dd></div>
                ))}
              </dl>
              {backupEstimate && (
                <p className="kz-callout__text">
                  {`در بررسی فعلی: ${fa(backupEstimate.added)} رکورد جدید و ${fa(backupEstimate.skipped)} شناسهٔ موجود. اگر پیش از تأیید داده‌ها تغییر کنند، نتیجه ممکن است فرق کند.`}
                </p>
              )}
              <div className="kz-callout__switch">
                <span id="restore-preferences-label" className="kz-callout__text">جایگزینی ترجیحات شخصی با تنظیمات فایل</span>
                <Switch label="جایگزینی ترجیحات شخصی با تنظیمات فایل" checked={restorePreferences} disabled={importing} onChange={setRestorePreferences} describedBy="restore-preferences-hint" />
              </div>
              <p id="restore-preferences-hint" className="kz-fine">
                ظاهر، هدف‌های روزانه، میان‌برها و تنظیمات معمول تمرکز جایگزین می‌شوند؛ مجوزها و تنظیمات حساس دستگاه منتقل نمی‌شوند. ابتدا جلسهٔ تمرکز را پایان بده.
              </p>
              <MoreInfo summary="جزئیات ادغام و امنیت فایل">
                فقط رکوردهای جدید اضافه می‌شوند؛ شناسه‌های موجود جایگزین نمی‌شوند. وضعیت دادهٔ نمونه ممکن است تغییر کند. فایل‌های قدیمی ممکن است همهٔ بخش‌ها را نداشته باشند. فایل بدون رمزگذاری تأیید صحت رمزنگاری‌شده ندارد؛ حتی رمزگذاری نیز هویت سازنده را ثابت نمی‌کند.
              </MoreInfo>
              <div className="kz-actions">
                <button type="button" disabled={importing} onClick={() => void confirmImport()} className="btn-royal flagship-btn">{importing ? 'در حال بازیابی…' : 'تأیید و افزودن'}</button>
                <button type="button" disabled={importing} onClick={() => setPendingBackup(null)} className="btn-ghost-luxury flagship-btn">انصراف</button>
              </div>
            </div>
          )}
        </SettingRow>
        <SettingRow
          anchor="csv"
          icon={TableIcon}
          title="خروجی CSV برای اکسل"
          hint="وظایف، عادت‌ها و تمرکز؛ برای تحلیل، نه بازگشت."
          control={
            <button type="button" aria-label="خروجی CSV" className="btn-ghost-luxury flagship-btn flagship-btn--tight kz-row-btn" disabled={csvBusy} onClick={() => void handleCsvExport()}>
              <TableIcon size={16} weight="bold" aria-hidden="true" />
              <span>خروجی</span>
            </button>
          }
        />
      </SettingList>

      <SettingList label="دادهٔ نمونه">
        <div id="setting-sample" data-setting-row="sample" className="kz-row">
          <SampleDataControl variant="settings" icon={Sparkles} />
        </div>
      </SettingList>

      <MoreInfo summary="چه چیزهایی در پشتیبان ذخیره می‌شود؟">
        <p>
          پشتیبان وظایف، عادت‌ها، تمرکز، هدف‌ها، ژورنال، پروژه‌ها، یادداشت‌ها، گفت‌وگوهای ذخیره‌شدهٔ دستیار و بخشی از تنظیمات را ذخیره می‌کند. عکس‌های گالری خصوصی فقط در فایل رمزگذاری‌شده با گذرواژه وارد می‌شوند.
          بازیابی ادغامی است و ترجیحات فقط با انتخاب تو جایگزین می‌شوند؛ نشست فعال و تاریخچهٔ تغییرات در فایل نیستند. نسخه‌های قدیمی برنامه ممکن است این فایل را نخوانند.
        </p>
        <p>
          <HardDrives size={14} weight="duotone" aria-hidden="true" className="kz-inline-icon" />
          در CSV برای کاهش خطر فرمول، ابتدای بعضی متن‌ها علامت افزوده می‌شود. این روش در همهٔ برنامه‌های صفحه‌گسترده تضمین‌شده نیست؛ برای بازیابی داده از پشتیبان JSON استفاده کن.
        </p>
      </MoreInfo>
    </>
  );
}
