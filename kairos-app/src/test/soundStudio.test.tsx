import { beforeEach, describe, expect, it } from 'vitest';
import { fireEvent, render, screen, within } from '@testing-library/react';
import { SoundStudio } from '@/components/focus/SoundStudio';
import { LAYERS, normalizeMix } from '@/lib/audio/layers';

describe('Sound Studio', () => {
  beforeEach(() => {
    window.localStorage.clear();
  });

  it('lists every synthesised layer with its own slider', () => {
    render(<SoundStudio />);
    expect(screen.getByRole('heading', { name: 'فضای صوتی تمرکز (آفلاین)' })).toBeInTheDocument();
    fireEvent.click(screen.getByText(/میکسر لایه‌ها/));
    for (const layer of LAYERS) {
      expect(screen.getByLabelText(`سطح ${layer.label}`)).toBeInTheDocument();
      expect(screen.getByText(layer.label)).toBeInTheDocument();
    }
  });

  it('keeps a dense mix intact without an arbitrary layer cap', () => {
    const mix = Object.fromEntries(LAYERS.map((layer, index) => [layer.id, 0.2 + index * 0.01]));
    expect(Object.keys(normalizeMix(mix))).toHaveLength(LAYERS.length);
    render(<SoundStudio />);
    fireEvent.click(screen.getByText(/میکسر لایه‌ها/));
    expect(screen.getByLabelText('سطح فضای کیهانی')).toBeInTheDocument();
  });

  it('applies a profile to the mixer', () => {
    render(<SoundStudio />);
    fireEvent.click(screen.getByText('تمرکز عمیق'));
    fireEvent.click(screen.getByText(/میکسر لایه‌ها/));

    // deep = brown 0.55 + rain 0.3
    expect(screen.getByLabelText('نویز قهوه‌ای — روشن')).toBeInTheDocument();
    expect(screen.getByLabelText('باران — روشن')).toBeInTheDocument();
    expect(screen.getByLabelText('باد — خاموش')).toBeInTheDocument();
  });

  it('starts and stops cleanly without an audio device', () => {
    render(<SoundStudio />);
    fireEvent.click(screen.getByRole('button', { name: 'پخش ترکیب' }));
    expect(screen.getByText('توقف')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'توقف صدا' }));
    expect(screen.getByText('پخش')).toBeInTheDocument();
  });

  it('remembers the mix between mounts', () => {
    const first = render(<SoundStudio />);
    fireEvent.click(screen.getByText('آرامش'));
    first.unmount();

    render(<SoundStudio />);
    expect(screen.getByLabelText('اقیانوس — روشن')).toBeInTheDocument();
  });

  it('switches the breathing pattern and starts the pacer', () => {
    const { container } = render(<SoundStudio />);
    const pacer = screen.getByText('پیسر تنفس (خودآگاهی)').closest('div')!.parentElement!;

    fireEvent.click(within(pacer).getByText('آرام‌سازی ۴-۷-۸'));
    expect(within(pacer).getByText(/دم کوتاه/)).toBeInTheDocument();

    fireEvent.click(within(pacer).getByText('شروع'));
    expect(within(pacer).getByText('پایان')).toBeInTheDocument();
    expect(container.querySelectorAll('svg circle').length).toBeGreaterThan(0);
  });

  it('sets a sleep timer without pretending sound is playing', () => {
    render(<SoundStudio />);
    fireEvent.click(screen.getByRole('button', { name: '30 دقیقه' }));
    // A sleep timer on a loaded-but-silent mixer says «آماده», not «در حال پخش»:
    // the studio never pretends to be playing before the user presses play.
    expect(screen.getByText('آماده')).toBeInTheDocument();
  });
});
