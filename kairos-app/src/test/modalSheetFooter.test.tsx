import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { ModalSheet } from '@/components/ui/ModalSheet';

describe('shared sheet action visibility', () => {
  it('keeps the primary confirmation outside the scrolling form body', () => {
    render(
      <ModalSheet
        open
        onClose={() => undefined}
        title="فرم طولانی"
        footer={<button type="button">تأیید و ذخیره</button>}
      >
        <div>{Array.from({ length: 80 }, (_, index) => <p key={index}>فیلد {index + 1}</p>)}</div>
      </ModalSheet>
    );
    const dialog = screen.getByRole('dialog', { name: 'فرم طولانی' });
    // Portaled out of the room (R25: into the sheet host, a direct child of <body>
    // that only carries the active room's hue), so fixed positioning is relative
    // to the viewport and no room transform or scroll container can trap it.
    const host = document.getElementById('kairos-sheet-host');
    expect(dialog.parentElement).toBe(host);
    expect(host?.parentElement).toBe(document.body);
    expect(dialog).toHaveClass('z-[110]');
    const scrollBody = dialog.querySelector('.overscroll-contain');
    const footer = screen.getByRole('button', { name: 'تأیید و ذخیره' }).parentElement;
    expect(dialog.querySelector('.luxury-glass-sheet')).toHaveClass('h-[88dvh]', 'max-h-[88dvh]');
    expect(scrollBody).toHaveClass('min-h-0', 'overflow-y-auto');
    expect(footer).toHaveClass('shrink-0');
    expect(scrollBody).not.toContainElement(screen.getByRole('button', { name: 'تأیید و ذخیره' }));
  });

  it('wires close and confirm actions to explicit user choices', () => {
    const onClose = vi.fn();
    const onConfirm = vi.fn();
    render(<ModalSheet open onClose={onClose} title="تأیید فرم" footer={<button onClick={onConfirm}>ثبت نهایی</button>}>فرم</ModalSheet>);
    fireEvent.click(screen.getByRole('button', { name: 'ثبت نهایی' }));
    expect(onConfirm).toHaveBeenCalledOnce();
    fireEvent.click(screen.getByRole('button', { name: 'بستن' }));
    expect(onClose).toHaveBeenCalledOnce();
  });
});
