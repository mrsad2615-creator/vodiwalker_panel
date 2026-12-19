import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { StorageHealthPanel } from '@/components/settings/StorageHealthPanel';
import { formatBytes, readStorageHealth, requestPersistentStorage, storageHealthSupported } from '@/lib/storageHealth';

const MB = 1024 * 1024;

function mockStorage(storage: Partial<StorageManager>) {
  Object.defineProperty(navigator, 'storage', { configurable: true, value: storage });
}

afterEach(() => {
  Reflect.deleteProperty(navigator, 'storage');
  vi.restoreAllMocks();
});

describe('storage health', () => {
  it('reports nothing where the platform has no StorageManager', async () => {
    mockStorage(undefined as unknown as StorageManager);
    expect(storageHealthSupported()).toBe(false);
    expect(await readStorageHealth()).toBeNull();
    expect(await requestPersistentStorage()).toBe(false);
  });

  it('reads usage, quota and the persistence flag the platform reports', async () => {
    mockStorage({
      estimate: vi.fn().mockResolvedValue({ usage: 5 * MB, quota: 1024 * MB }),
      persisted: vi.fn().mockResolvedValue(true),
      persist: vi.fn().mockResolvedValue(true),
    });
    expect(await readStorageHealth()).toEqual({ usage: 5 * MB, quota: 1024 * MB, persisted: true, canPersist: true });
  });

  it('never guesses: a failed estimate or zero quota becomes unknown', async () => {
    mockStorage({ estimate: vi.fn().mockRejectedValue(new Error('blocked')) });
    expect(await readStorageHealth()).toEqual({ usage: null, quota: null, persisted: null, canPersist: false });
    mockStorage({ estimate: vi.fn().mockResolvedValue({ usage: 10, quota: 0 }) });
    expect(await readStorageHealth()).toMatchObject({ usage: 10, quota: null });
  });

  it('formats sizes in Persian units', () => {
    expect(formatBytes(0)).toEqual({ value: '0', unit: 'بایت' });
    expect(formatBytes(1536)).toEqual({ value: '1.50', unit: 'کیلوبایت' });
    expect(formatBytes(5 * MB)).toEqual({ value: '5.00', unit: 'مگابایت' });
    expect(formatBytes(150 * MB)).toEqual({ value: '150', unit: 'مگابایت' });
    expect(formatBytes(2048 * MB)).toEqual({ value: '2.00', unit: 'گیگابایت' });
  });
});

describe('storage health panel', () => {
  it('stays out of the way when the platform reports nothing', async () => {
    mockStorage(undefined as unknown as StorageManager);
    const { container } = render(<StorageHealthPanel />);
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(container).toBeEmptyDOMElement();
  });

  it('asks for eviction protection and shows the granted state', async () => {
    const persisted = vi.fn().mockResolvedValueOnce(false).mockResolvedValue(true);
    const persist = vi.fn().mockResolvedValue(true);
    mockStorage({ estimate: vi.fn().mockResolvedValue({ usage: 5 * MB, quota: 1024 * MB }), persisted, persist });
    render(<StorageHealthPanel />);
    expect(await screen.findByText('سلامت ذخیره‌سازی')).toBeInTheDocument();
    expect(screen.getByText(/مگابایت/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'محافظت دائمی' }));
    expect(await screen.findByText('داده‌ها در برابر پاک‌سازی خودکار محافظت می‌شوند')).toBeInTheDocument();
    expect(persist).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole('button', { name: 'محافظت دائمی' })).toBeNull();
  });

  it('is honest when the system refuses protection', async () => {
    mockStorage({
      estimate: vi.fn().mockResolvedValue({ usage: 5 * MB, quota: 1024 * MB }),
      persisted: vi.fn().mockResolvedValue(false),
      persist: vi.fn().mockResolvedValue(false),
    });
    render(<StorageHealthPanel />);
    fireEvent.click(await screen.findByRole('button', { name: 'محافظت دائمی' }));
    await waitFor(() => expect(screen.getByText(/اجازهٔ محافظت دائمی نداد/)).toBeInTheDocument());
  });

  it('rotates only the usage ring, never the drive glyph inside it', async () => {
    mockStorage({
      estimate: vi.fn().mockResolvedValue({ usage: 5 * MB, quota: 1024 * MB }),
      persisted: vi.fn().mockResolvedValue(true),
    });
    const { container } = render(<StorageHealthPanel />);
    await screen.findByText('سلامت ذخیره‌سازی');
    const gauge = container.querySelector('.storage-health__gauge');
    const svgs = [...(gauge?.querySelectorAll(':scope > svg') ?? [])];
    expect(svgs).toHaveLength(2);
    expect(svgs.filter((svg) => svg.classList.contains('storage-health__ring'))).toHaveLength(1);
    // A descendant `svg` rule would also catch the icon (it is an <svg> too):
    // the glyph turned sideways and stretched to the ring's size.
    const css = readFileSync(join(process.cwd(), 'src/styles/room-features.css'), 'utf8');
    expect(css).not.toMatch(/\.storage-health__gauge\s+svg/);
    expect(css).toMatch(/\.storage-health__ring\s*\{[^}]*rotate\(-90deg\)/);
  });
});
