import { fireEvent, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { installPressFeedback } from '@/lib/pressFeedback';
import { DISMISS_PX, ModalSheet } from '@/components/ui/ModalSheet';
import { SHEET_HOST_ID } from '@/lib/sheetHost';

/**
 * R25 interaction feedback: presses answer in the same frame, and a sheet
 * follows the finger — it closes from where it is, or springs back.
 */

describe('same-frame press feedback', () => {
  let uninstall: (() => void) | null = null;
  afterEach(() => {
    uninstall?.();
    uninstall = null;
    document.body.innerHTML = '';
  });

  it('marks the pressed control on pointerdown and clears it on release or cancel', () => {
    uninstall = installPressFeedback();
    document.body.innerHTML = '<button type="button" id="b"><svg><path id="icon"/></svg></button><div id="plain"></div><button id="off" disabled>x</button>';
    const button = document.getElementById('b')!;
    fireEvent.pointerDown(document.getElementById('icon')!, { pointerType: 'touch', button: 0 });
    expect(button).toHaveAttribute('data-pressed');
    fireEvent.pointerUp(button, { pointerType: 'touch' });
    expect(button).not.toHaveAttribute('data-pressed');

    // The touch turned into a scroll: the browser cancels the pointer.
    fireEvent.pointerDown(button, { pointerType: 'touch', button: 0 });
    fireEvent.pointerCancel(button, { pointerType: 'touch' });
    expect(button).not.toHaveAttribute('data-pressed');

    // Not a control, a disabled control, or a secondary mouse button: nothing.
    fireEvent.pointerDown(document.getElementById('plain')!, { pointerType: 'touch', button: 0 });
    fireEvent.pointerDown(document.getElementById('off')!, { pointerType: 'touch', button: 0 });
    fireEvent.pointerDown(button, { pointerType: 'mouse', button: 2 });
    expect(document.querySelectorAll('[data-pressed]')).toHaveLength(0);
  });

  it('installs once however many shells ask, and removes itself with the last', () => {
    const add = vi.spyOn(window, 'addEventListener');
    const first = installPressFeedback();
    const second = installPressFeedback();
    expect(add.mock.calls.filter(([type]) => type === 'pointerdown')).toHaveLength(1);
    first();
    document.body.innerHTML = '<button type="button" id="b">x</button>';
    fireEvent.pointerDown(document.getElementById('b')!, { pointerType: 'touch', button: 0 });
    expect(document.getElementById('b')).toHaveAttribute('data-pressed');
    second();
    fireEvent.pointerDown(document.getElementById('b')!, { pointerType: 'touch', button: 0 });
    // Released with the last owner: the old mark is cleared and no new one appears.
    expect(document.getElementById('b')).not.toHaveAttribute('data-pressed');
    add.mockRestore();
  });
});

describe('sheet gestures', () => {
  afterEach(() => vi.restoreAllMocks());

  function renderSheet() {
    const onClose = vi.fn();
    render(
      <ModalSheet open onClose={onClose} title="ویرایش">
        <p>محتوا</p>
      </ModalSheet>
    );
    const grab = document.querySelector<HTMLElement>('[data-sheet-grab]')!;
    return { onClose, grab };
  }

  /** Pointer events whose clock advances `stepMs` per event (velocity is computed from it). */
  function drag(target: HTMLElement, from: number, to: number, stepMs: number, end: 'up' | 'cancel' = 'up') {
    let now = 1000;
    vi.spyOn(Event.prototype, 'timeStamp', 'get').mockImplementation(() => now);
    fireEvent.pointerDown(target, { pointerId: 7, pointerType: 'touch', button: 0, clientY: from });
    const steps = 4;
    for (let i = 1; i <= steps; i += 1) {
      now += stepMs;
      fireEvent.pointerMove(target, { pointerId: 7, pointerType: 'touch', clientY: from + ((to - from) * i) / steps });
    }
    now += stepMs;
    if (end === 'up') fireEvent.pointerUp(target, { pointerId: 7, pointerType: 'touch', clientY: to });
    else fireEvent.pointerCancel(target, { pointerId: 7, pointerType: 'touch', clientY: to });
  }

  it('renders into the sheet host, which carries the room hue', () => {
    renderSheet();
    const dialog = screen.getByRole('dialog', { name: 'ویرایش' });
    expect(dialog.closest(`#${SHEET_HOST_ID}`)).not.toBeNull();
  });

  it('closes when dragged down past the threshold', () => {
    const { onClose, grab } = renderSheet();
    drag(grab, 100, 100 + DISMISS_PX + 30, 120);
    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it('closes on a quick flick even when short', () => {
    const { onClose, grab } = renderSheet();
    drag(grab, 100, 160, 8);
    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it('springs back from a short, slow drag, and never closes on a cancelled pointer', () => {
    const { onClose, grab } = renderSheet();
    drag(grab, 100, 150, 120);
    expect(onClose).not.toHaveBeenCalled();
    drag(grab, 100, 100 + DISMISS_PX + 80, 120, 'cancel');
    expect(onClose).not.toHaveBeenCalled();
  });

  it('leaves the close button a button: a press there never starts a drag', () => {
    const { onClose, grab } = renderSheet();
    const close = grab.querySelector('button')!;
    drag(close, 100, 100 + DISMISS_PX + 80, 120);
    expect(onClose).not.toHaveBeenCalled();
  });
});
