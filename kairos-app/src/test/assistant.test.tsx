import { completeFirstRun } from '@/test/helpers/firstRun';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import App from '@/App';
import { createTask, db } from '@/lib/db';
import { addDays, getTodayKey } from '@/lib/date';

const galleryTestMocks = vi.hoisted(() => ({
  encrypt: vi.fn(),
  decrypt: vi.fn(),
  persist: vi.fn(),
}));
vi.mock('@/lib/companionVault', () => ({
  encryptCompanionImage: galleryTestMocks.encrypt,
  decryptCompanionImage: galleryTestMocks.decrypt,
  decryptCompanionPreview: galleryTestMocks.decrypt,
  requestPersistentLocalStorage: galleryTestMocks.persist,
}));

/**
 * The three new surfaces, tested as a user meets them: a project you can build
 * stage by stage, an insight card that must not lie when there is no data, and a
 * command box that answers from real rows while admitting what it does not know.
 */

async function boot() {
  render(<App />);
  fireEvent.click(screen.getByRole('status', { name: /kairos/i }));
    await completeFirstRun();
  await waitFor(() => expect(screen.getByTestId('home-ready')).toBeInTheDocument(), {
    timeout: 8000,
  });
}

beforeEach(async () => {
  window.localStorage.clear();
  await db.transaction(
    'rw',
    [
      db.tasks,
      db.habits,
      db.habitLogs,
      db.focusSessions,
      db.goals,
      db.journal,
      db.projects,
      db.projectStages,
      db.settings,
      db.eventHistory,
      db.assistantHistory,
      db.companionMedia,
      db.companionVaultKeys,
    ],
    async () => {
      await Promise.all([
        db.tasks.clear(),
        db.habits.clear(),
        db.habitLogs.clear(),
        db.focusSessions.clear(),
        db.goals.clear(),
        db.journal.clear(),
        db.projects.clear(),
        db.projectStages.clear(),
        db.eventHistory.clear(),
        db.assistantHistory.clear(),
        db.companionMedia.clear(),
        db.companionVaultKeys.clear(),
      ]);
    }
  );
  galleryTestMocks.encrypt.mockReset();
  galleryTestMocks.decrypt.mockReset();
  galleryTestMocks.persist.mockReset().mockResolvedValue(true);
});

describe('projects room', () => {
  it('creates a project and adds a weighted stage to it', async () => {
    await boot();

    fireEvent.click(screen.getByRole('button', { name: 'بیشتر' }));
    fireEvent.click(await screen.findByRole('button', { name: /پروژه‌ها/ }));

    await waitFor(() => expect(screen.getByTestId('projects-ready')).toBeInTheDocument());

    fireEvent.click(screen.getByRole('button', { name: 'پروژه جدید' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('نام پروژه'), { target: { value: 'کتاب' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'ساخت پروژه' }));

    await waitFor(async () => {
      expect(await db.projects.count()).toBe(1);
    });

    // Creating keeps the editor open on the new project, so the stages can be
    // written straight away instead of hunting the card again.
    expect(await screen.findByRole('heading', { name: 'ویرایش پروژه' })).toBeInTheDocument();

    const stageInput = await screen.findByPlaceholderText('مرحلهٔ تازه…');
    fireEvent.change(stageInput, { target: { value: 'فصل اول' } });
    fireEvent.click(screen.getByRole('button', { name: 'افزودن مرحله' }));

    await waitFor(async () => {
      expect(await db.projectStages.count()).toBe(1);
    });

    const stage = (await db.projectStages.toArray())[0];
    expect(stage.title).toBe('فصل اول');
    expect(stage.projectId).toBe((await db.projects.toArray())[0].id);

    // Completing the only stage must move the bar to 100.
    fireEvent.click(await screen.findByRole('button', { name: 'فصل اول باز' }));
    await waitFor(async () => {
      const updated = await db.projectStages.get(stage.id);
      expect(updated?.done).toBe(true);
    });
  });
});

afterEach(() => vi.useRealTimers());

describe('home intelligence', () => {
  it('says "not enough data" instead of inventing an insight', async () => {
    await boot();
    const card = screen.getByTestId('insight-showcase');
    expect(card).toBeInTheDocument();
    expect(card.textContent).toContain('هنوز چیزی برای گفتن ندارم');
    expect(card.textContent).toContain('جلسهٔ تمرکز');
  });

  it('shows a measured plan and applies times that can be undone', async () => {
    // Fixed morning avoids relying on the wall clock or crossing midnight.
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2026, 10, 20, 9, 0));
    // Three measured days → the planner is allowed a real capacity.
    await boot();
    const today = getTodayKey();
    const now = new Date();
    for (const offset of [1, 2, 3]) {
      await db.focusSessions.put({
        id: `foc-${offset}`,
        mode: 'pomodoro',
        durationMinutes: 60,
        durationSeconds: 3600,
        dateKey: addDays(today, -offset),
        taskId: null,
        taskTitleSnapshot: null,
        completedNaturally: true,
        startedAt: new Date(now.getTime() - offset * 86400000).toISOString(),
        endedAt: new Date(now.getTime() - offset * 86400000).toISOString(),
      });
    }
    await db.tasks.put({
      id: 'tsk-plan-1',
      title: 'گزارش هفتگی',
      description: '',
      dueDate: today,
      dueTime: null,
      priority: 'high',
      quadrant: 'q1',
      category: 'work',
      tags: [],
      status: 'todo',
      subtasks: [],
      recurrence: 'none',
      reminderEnabled: false,
      reminderOffsetMin: 0,
      archived: false,
      postponeCount: 0,
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
      completedDate: null,
      completedAt: null,
    });

    // The card is a live query, so the plan must react to rows arriving after boot.
    const plan = await screen.findByTestId('plan-showcase');
    await waitFor(() => expect(plan.textContent).toContain('گزارش هفتگی'));
    expect(plan.textContent).toContain('گزارش هفتگی');
    expect(plan.textContent).not.toContain('⚠');

    fireEvent.click(screen.getByRole('button', { name: 'پیش‌نمایش زمان‌بندی' }));
    const dialog = screen.getByRole('dialog', { name: 'زمان‌بندی برنامهٔ امروز' });
    fireEvent.change(within(dialog).getByLabelText('شروع از'), { target: { value: '10:00' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'پیش‌نمایش زمان‌ها' }));
    await within(dialog).findByRole('region', { name: 'پیش‌نمایش برنامه' });
    expect((await db.tasks.get('tsk-plan-1'))?.dueTime).toBeNull();
    expect((await db.tasks.get('tsk-plan-1'))?.plannedStartTime).toBeUndefined();
    fireEvent.click(within(dialog).getByRole('button', { name: 'تأیید و ثبت زمان‌ها' }));

    await waitFor(async () => {
      const task = await db.tasks.get('tsk-plan-1');
      expect(task?.plannedStartTime).toBe('10:00');
      expect(task?.dueTime).toBeNull();
    });

    // The change is on the ledger and has an undo entry, because the planner is
    // only allowed to write through the normal path.
    // The ledger and the undo entry are written just after the row itself, so
    // they are awaited rather than read once — a fast machine hid that race.
    await waitFor(async () => {
      const events = await db.eventHistory.toArray();
      expect(
        events.some((event) => event.kind === 'task.updated' && event.entityId === 'tsk-plan-1')
      ).toBe(true);
    });
    await waitFor(async () => {
      const undo = await db.undoHistory.toArray();
      expect(undo.some((entry) => entry.entityId === 'tsk-plan-1')).toBe(true);
    });
  });
});

describe('the manager', () => {
  it('speaks first, with a decision and its evidence', async () => {
    await db.tasks.put({
      id: 'tsk-mgr-1',
      title: 'قرارداد',
      description: '',
      dueDate: '2020-01-01',
      dueTime: null,
      priority: 'high',
      quadrant: 'q1',
      category: 'work',
      tags: [],
      status: 'todo',
      subtasks: [],
      recurrence: 'none',
      reminderEnabled: false,
      reminderOffsetMin: 0,
      archived: false,
      postponeCount: 5,
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
      completedDate: null,
      completedAt: null,
    });

    await boot();
    fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'دستیار' }));

    const brief = await screen.findByTestId('manager-brief');
    await waitFor(() => expect(brief.textContent).toContain('قرارداد'));
    // A deterministic recommendation is not presented as statistical confidence.
    expect(brief.textContent).toMatch(/قواعد محلی/);
    expect(brief.textContent).not.toMatch(/اطمینان/);
    expect(brief.textContent).not.toMatch(/high|medium|low/);
  });
});

describe('brain switch', () => {
  it('appears only when the cloud manager is configured', async () => {
    await boot();
    fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'دستیار' }));
    await screen.findByTestId('manager-brief');
    expect(screen.queryByTestId('brain-switch')).toBeNull();
  });

  it('purges legacy AI credentials and remains fully local', async () => {
    const legacy = { ...(await db.settings.get('default'))!, aiEnabled: true, aiKey: 'sk-test', aiModel: 'test/model', aiBaseUrl: 'https://example.test/v1' } as import('@/types/domain').UserSettings;
    await db.settings.put(legacy);
    await boot();
    fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'دستیار' }));
    await screen.findByTestId('manager-brief');
    expect(screen.queryByTestId('brain-switch')).toBeNull();
    expect(screen.queryByTestId('cloud-chat')).toBeNull();
    const settings = await db.settings.get('default');
    expect(settings?.displayName).toBe('کاربر کایروس');
    expect(settings && 'aiKey' in settings).toBe(false);
    expect(settings && 'aiBaseUrl' in settings).toBe(false);
  });
});

describe('command centre', () => {
  it('answers a real question from real rows', async () => {
    await db.tasks.put({
      id: 'tsk-cmd-1',
      title: 'مالیات',
      description: '',
      dueDate: '2020-01-01',
      dueTime: null,
      priority: 'high',
      quadrant: 'q1',
      category: 'work',
      tags: [],
      status: 'todo',
      subtasks: [],
      recurrence: 'none',
      reminderEnabled: false,
      reminderOffsetMin: 0,
      archived: false,
      postponeCount: 3,
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
      completedDate: null,
      completedAt: null,
    });

    await boot();
    fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'دستیار' }));

    await waitFor(() => expect(screen.getByTestId('manager-brief')).toHaveTextContent('مالیات'));
    const input = await screen.findByLabelText('فرمان');
    fireEvent.change(input, { target: { value: 'کدام کارها عقب افتاده؟' } });
    fireEvent.click(screen.getByRole('button', { name: 'بپرس' }));

    const sheet = screen.getByRole('region', { name: 'مرکز فرمان' });
    await waitFor(() => {
      expect(within(sheet).getByText(/کار عقب‌افتاده/)).toBeInTheDocument();
    });
    expect(within(sheet).getAllByText(/مالیات/).length).toBeGreaterThan(0);
  });

  it('does not present unsupported task creation as a successful answer', async () => {
    await boot();
    fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'دستیار' }));
    const page = await screen.findByRole('region', { name: 'مرکز فرمان' });
    fireEvent.change(within(page).getByLabelText('فرمان'), { target: { value: 'برای فردا وظیفه بساز' } });
    fireEvent.click(within(page).getByRole('button', { name: 'بپرس' }));
    expect(await within(page).findByText('این تغییر هنوز پشتیبانی نمی‌شود')).toBeInTheDocument();
    fireEvent.change(within(page).getByLabelText('فرمان'), { target: { value: 'برای امروز برنامه بساز' } });
    fireEvent.click(within(page).getByRole('button', { name: 'بپرس' }));
    expect(await within(page).findByText('برنامهٔ امروز')).toBeInTheDocument();
  });

  it('admits when it does not understand, and offers what it does', async () => {
    await boot();
    fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'دستیار' }));

    const input = await screen.findByLabelText('فرمان');
    fireEvent.change(input, { target: { value: 'قیمت دلار چند است' } });
    fireEvent.click(screen.getByRole('button', { name: 'بپرس' }));

    const sheet = screen.getByRole('region', { name: 'مرکز فرمان' });
    await waitFor(() => {
      expect(within(sheet).getByText('این فرمان را نمی‌شناسم')).toBeInTheDocument();
    });
    expect(within(sheet).getByText(/این‌ها را می‌فهمم/)).toBeInTheDocument();
  });
});

describe('smart planner', () => {
  it('opens the weekly planner, switches days and offers a date-aware task action', async () => {
    await boot();
    fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'بیشتر' }));
    fireEvent.click(await screen.findByRole('button', { name: 'بخش برنامه‌ریز' }));
    const planner = await screen.findByTestId('planner-page');
    expect(within(planner).getByText('برنامه‌ریز هوشمند')).toBeInTheDocument();
    fireEvent.change(within(planner).getByRole('textbox', { name: 'نام روتین مطالعه' }), { target: { value: 'مرور زیست‌شناسی' } });
    fireEvent.click(within(planner).getByRole('button', { name: 'افزودن روتین تکرارشونده' }));
    await waitFor(async () => expect((await db.settings.get('default'))?.studyRoutines).toEqual(expect.arrayContaining([expect.objectContaining({ title: 'مرور زیست‌شناسی', minutes: 25, enabled: true })])));
    expect(await within(planner).findByText('مرور زیست‌شناسی')).toBeInTheDocument();
    fireEvent.click(within(planner).getByRole('button', { name: 'درس‌ها و کارت‌ها' }));
    fireEvent.change(within(planner).getByRole('textbox', { name: 'نام درس' }), { target: { value: 'زیست‌شناسی' } });
    fireEvent.click(within(planner).getByRole('button', { name: 'افزودن درس' }));
    await waitFor(async () => expect((await db.settings.get('default'))?.studyCourses).toEqual(expect.arrayContaining([expect.objectContaining({ title: 'زیست‌شناسی' })])));
    fireEvent.change(within(planner).getByRole('textbox', { name: 'پرسش کارت' }), { target: { value: 'میتوکندری چه می‌کند؟' } });
    fireEvent.change(within(planner).getByRole('textbox', { name: 'پاسخ کارت' }), { target: { value: 'در تنفس سلولی و تولید ATP نقش دارد.' } });
    const saveCard = within(planner).getByRole('button', { name: 'ذخیرهٔ کارت و رفتن به مرور' });
    expect(saveCard).not.toBeDisabled();
    fireEvent.click(saveCard);
    await waitFor(async () => expect((await db.settings.get('default'))?.studyCards).toEqual(expect.arrayContaining([expect.objectContaining({ question: 'میتوکندری چه می‌کند؟' })])));
    expect(await within(planner).findByRole('button', { name: 'نمایش پاسخ' })).toBeInTheDocument();
    fireEvent.click(within(planner).getByRole('button', { name: 'نمایش پاسخ' }));
    expect(within(planner).getByText('در تنفس سلولی و تولید ATP نقش دارد.')).toBeInTheDocument();
    fireEvent.click(within(planner).getByRole('button', { name: /بلد بودم/ }));
    await waitFor(async () => expect((await db.settings.get('default'))?.studyCards?.[0]?.dueDate).not.toBe(getTodayKey()));
    fireEvent.click(within(planner).getByRole('button', { name: 'برنامهٔ من' }));
    const nextDay = within(planner).getAllByRole('button').find((button) => button.hasAttribute('aria-pressed'));
    expect(nextDay).toBeTruthy();
    fireEvent.click(within(planner).getByRole('button', { name: 'افزودن کار به روز انتخاب‌شده' }));
    expect(await screen.findByRole('dialog')).toBeInTheDocument();
  });

  it('starts an estimated task as a linked countdown and completes it when the timer naturally ends', async () => {
    let now = 1_800_000_000_000;
    vi.spyOn(Date, 'now').mockImplementation(() => now);
    await boot();
    const task = await createTask({ title: 'خواندن فصل کوتاه', description: '', dueDate: getTodayKey(), dueTime: null, priority: 'medium', quadrant: 'q2', category: 'learning', tags: [], status: 'todo', subtasks: [], recurrence: 'none', reminderEnabled: false, reminderOffsetMin: 0, estimateMin: 1 });
    fireEvent.click(screen.getByRole('button', { name: 'بیشتر' }));
    fireEvent.click(await screen.findByRole('button', { name: 'بخش برنامه‌ریز' }));
    const planner = await screen.findByTestId('planner-page');
    fireEvent.click(await within(planner).findByRole('button', { name: new RegExp(task.title) }));

    const stage = await screen.findByRole('region', { name: 'صحنهٔ تمرکز' });
    await waitFor(() => expect(within(stage).getByRole('button', { name: 'توقف موقت' })).toBeInTheDocument());
    expect(screen.getByRole('region', { name: 'برنامهٔ جلسه' })).toHaveTextContent('1 دقیقه');
    const linkedTask = screen.getByLabelText('وظیفهٔ این جلسه');
    expect(linkedTask).toHaveValue(task.id);

    now += 60_000;
    fireEvent.focus(window);
    await waitFor(async () => expect((await db.tasks.get(task.id))?.status).toBe('completed'));
    await waitFor(async () => expect((await db.focusSessions.toArray()).some((session) => session.taskId === task.id && session.completedNaturally)).toBe(true));
  });
});

describe('assistant workspace', () => {
  it('persists a selected photo before clearing the native file input and makes it the active default', async () => {
    await boot();
    fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'دستیار' }));
    await screen.findByTestId('assistant-page');
    const trigger = document.querySelector('.assistant-hero__secret-trigger')!;
    fireEvent.pointerDown(trigger);
    const studio = await screen.findByRole('region', { name: 'گالری شخصیت کای' }, { timeout: 4000 });
    const record = { id: 'private-test-photo', createdAt: new Date().toISOString(), mimeType: 'image/png' as const, byteLength: 4, iv: new ArrayBuffer(12), ciphertext: new ArrayBuffer(20), isHidden: false, isFeatured: true };
    galleryTestMocks.encrypt.mockResolvedValue(record);
    galleryTestMocks.decrypt.mockResolvedValue(new Blob([new Uint8Array([1, 2, 3, 4])], { type: 'image/png' }));
    galleryTestMocks.persist.mockResolvedValue(true);
    const originalCreateObjectURL = URL.createObjectURL;
    Object.defineProperty(URL, 'createObjectURL', { configurable: true, value: () => 'blob:private-test-photo' });
    const input = studio.querySelector('input[type="file"]') as HTMLInputElement;
    const file = new File([new Uint8Array([1, 2, 3, 4])], 'my-photo.png', { type: 'image/png' });
    fireEvent.change(input, { target: { files: [file] } });
    await waitFor(async () => expect(await db.companionMedia.get(record.id)).toMatchObject({ isFeatured: true }));
    expect(galleryTestMocks.encrypt).toHaveBeenCalledOnce();
    expect(galleryTestMocks.encrypt).toHaveBeenCalledWith(file);
    expect(studio.querySelector('img[src^="/companions/kai/"]')).toBeNull();
    await waitFor(() => expect(studio.querySelector('img[data-view="user-photo"]')).toHaveAttribute('src', 'blob:private-test-photo'));
    expect(within(studio).getByText(/تصاویر پیش‌فرض کنار گذاشته شده‌اند/)).toBeInTheDocument();
    if (originalCreateObjectURL) Object.defineProperty(URL, 'createObjectURL', { configurable: true, value: originalCreateObjectURL });
    else delete (URL as unknown as { createObjectURL?: unknown }).createObjectURL;
  });

  it('keeps an encrypted upload visible as saved if thumbnail decryption fails', async () => {
    await boot();
    fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'دستیار' }));
    await screen.findByTestId('assistant-page');
    fireEvent.pointerDown(document.querySelector('.assistant-hero__secret-trigger')!);
    const studio = await screen.findByRole('region', { name: 'گالری شخصیت کای' }, { timeout: 4000 });
    const record = { id: 'saved-photo-preview-failure', createdAt: new Date().toISOString(), mimeType: 'image/png' as const, byteLength: 4, iv: new ArrayBuffer(12), ciphertext: new ArrayBuffer(20), isHidden: false, isFeatured: true };
    galleryTestMocks.encrypt.mockResolvedValue(record);
    galleryTestMocks.decrypt.mockRejectedValue(new Error('decrypt-failed'));
    const input = studio.querySelector('input[type="file"]') as HTMLInputElement;
    fireEvent.change(input, { target: { files: [new File([new Uint8Array([1, 2, 3, 4])], 'my-photo.png', { type: 'image/png' })] } });
    await waitFor(async () => expect(await db.companionMedia.get(record.id)).toMatchObject({ isFeatured: true }));
    await waitFor(() => expect(within(studio).getByText(/پیش‌نمایش آن آماده نشد|رمزگشایی عکس انجام نشد|بخشی از پیش‌نمایش‌ها رمزگشایی نشد/)).toBeInTheDocument());
    expect(input.value).toBe('');
    vi.useFakeTimers();
    try {
      await act(async () => { await vi.advanceTimersByTimeAsync(61_000); });
      expect(screen.getByRole('region', { name: 'گالری شخصیت کای' })).toBeInTheDocument();
      fireEvent.click(within(studio).getByRole('button', { name: 'بستن نمایش خصوصی' }));
      expect(screen.queryByRole('region', { name: 'گالری شخصیت کای' })).not.toBeInTheDocument();
    } finally { vi.useRealTimers(); }
  });

  it('pages a large private gallery instead of loading every encrypted image into memory', async () => {
    await boot();
    const rows = Array.from({ length: 40 }, (_, index) => ({
      id: `gallery-page-${String(index).padStart(3, '0')}`,
      createdAt: new Date(Date.UTC(2026, 0, 1, 0, index)).toISOString(),
      mimeType: 'image/png' as const,
      byteLength: 4,
      iv: new ArrayBuffer(12),
      ciphertext: new ArrayBuffer(20),
      isHidden: false,
      isFeatured: index === 39,
    }));
    await db.companionMedia.bulkAdd(rows);
    galleryTestMocks.decrypt.mockResolvedValue(new Blob([new Uint8Array([1, 2, 3, 4])], { type: 'image/png' }));
    const originalCreateObjectURL = URL.createObjectURL;
    Object.defineProperty(URL, 'createObjectURL', { configurable: true, value: () => 'blob:gallery-page' });
    fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'دستیار' }));
    await screen.findByTestId('assistant-page');
    fireEvent.pointerDown(document.querySelector('.assistant-hero__secret-trigger')!);
    const studio = await screen.findByRole('region', { name: 'گالری شخصیت کای' }, { timeout: 4000 });
    expect(await within(studio).findByText(/صفحهٔ ۱ از ۲ · ۴۰ عکس/)).toBeInTheDocument();
    expect(studio.querySelectorAll('.companion-studio__user-gallery figure')).toHaveLength(36);
    fireEvent.click(within(studio).getByRole('button', { name: 'عکس‌های قدیمی‌تر' }));
    expect(await within(studio).findByText(/صفحهٔ ۲ از ۲ · ۴۰ عکس/)).toBeInTheDocument();
    await waitFor(() => expect(studio.querySelectorAll('.companion-studio__user-gallery figure')).toHaveLength(4));
    if (originalCreateObjectURL) Object.defineProperty(URL, 'createObjectURL', { configurable: true, value: originalCreateObjectURL });
    else delete (URL as unknown as { createObjectURL?: unknown }).createObjectURL;
  });

  it('keeps KAI hidden until X is held for two seconds, then reveals one short cinematic pass', async () => {
    await boot();
    fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'دستیار' }));
    await screen.findByTestId('assistant-page');
    expect(screen.queryByRole('region', { name: 'گالری شخصیت کای' })).not.toBeInTheDocument();
    const holdButton = document.querySelector('.assistant-hero__secret-trigger')!;
    expect(holdButton).toHaveAttribute('aria-describedby', 'assistant-secret-help');
    expect(holdButton).toHaveAttribute('aria-pressed', 'false');
    fireEvent.pointerDown(holdButton);
    await waitFor(() => expect(within(screen.getByTestId('assistant-page')).getByText('برای نمایش خصوصی نگه دارید؛ با رها کردن لغو می‌شود.')).toBeInTheDocument());
    expect(screen.queryByRole('region', { name: 'گالری شخصیت کای' })).not.toBeInTheDocument();
    fireEvent.pointerUp(holdButton);
    await new Promise((resolve) => window.setTimeout(resolve, 50));
    expect(screen.queryByRole('region', { name: 'گالری شخصیت کای' })).not.toBeInTheDocument();
    fireEvent.pointerDown(holdButton);
    await new Promise((resolve) => window.setTimeout(resolve, 2100));
    const studio = await screen.findByRole('region', { name: 'گالری شخصیت کای' });
    expect(studio).toHaveAttribute('data-cinematic', 'true');
    expect(screen.getByText('نمایش مخفی شخصیت برای یک دور فعال شد.')).toBeInTheDocument();
    expect(within(studio).getByRole('button', { name: 'توقف حرکت سینمایی قاب‌ها' })).toHaveAttribute('aria-pressed', 'true');
    expect(studio.querySelector('img')).toHaveAttribute('src', '/companions/kai/full.webp');
    expect(within(studio).getByText(/تصویر ثابت است و ریگ یا انیمیشن/)).toBeInTheDocument();
    fireEvent.click(within(studio).getByRole('button', { name: 'چهره' }));
    expect(studio.querySelector('img')).toHaveAttribute('src', '/companions/kai/portrait.webp');
    expect(within(studio).getByRole('button', { name: 'چهره' })).toHaveAttribute('aria-pressed', 'true');
    fireEvent.click(within(studio).getByRole('button', { name: 'نمای پشت' }));
    expect(studio.querySelector('img')).toHaveAttribute('src', '/companions/kai/back.webp');
    fireEvent.click(within(studio).getByRole('button', { name: 'نمای کناری' }));
    expect(studio.querySelector('img')).toHaveAttribute('src', '/companions/kai/profile.webp');
    fireEvent.click(within(studio).getByRole('button', { name: 'نمای نزدیک آویز' }));
    expect(studio.querySelector('img')).toHaveAttribute('src', '/companions/kai/heart-detail.webp');
    fireEvent.click(within(studio).getByRole('button', { name: 'برش چهره · چشم‌های بسته' }));
    expect(studio.querySelector('img')).toHaveAttribute('src', '/companions/kai/face-soft.webp');
    expect(within(studio).getByText(/حرکت نرم در حال نمایش‌اند/)).toBeInTheDocument();
    const expandStudio = within(studio).getByRole('button', { name: 'نمای بزرگ' });
    fireEvent.click(expandStudio);
    expect(expandStudio).toHaveAttribute('aria-expanded', 'true');
    fireEvent.click(within(studio).getByRole('button', { name: 'نمای عادی' }));
    fireEvent.click(within(studio).getByRole('button', { name: /شروع با یک پرسش/ }));
    expect(within(screen.getByRole('region', { name: 'پرسش از داده‌های کایروس' })).getByRole('textbox', { name: 'فرمان' })).toHaveFocus();
  });

  it('keeps common commands accessible and makes changes opt-in', async () => {
    await boot();
    fireEvent.click(within(screen.getByRole('navigation', { name: 'ناوبری اصلی' })).getByRole('button', { name: 'دستیار' }));
    const centre = await screen.findByRole('region', { name: 'مرکز فرمان' });
    expect(within(centre).getByRole('button', { name: 'بپرس' })).toBeDisabled();
    const more = within(centre).getByText('فرمان‌های بیشتر');
    expect(more.closest('details')).not.toHaveAttribute('open');
    fireEvent.click(more);
    fireEvent.click(within(centre).getByRole('button', { name: 'وظیفه را تکمیل کن' }));
    expect(await within(centre).findByRole('region', { name: 'تغییر پیشنهادی دستیار' })).toHaveTextContent('قبل از ثبت');
    expect(await db.tasks.count()).toBe(0);
  });
});
