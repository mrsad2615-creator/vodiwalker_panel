import { act, cleanup, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it } from 'vitest';
import { getBatterySnapshot, resetBatteryForTests, subscribeBattery, useBatteryStatus } from '@/lib/battery';
import { useEffectiveMotion } from '@/lib/useEffectiveMotion';

/**
 * jsdom has no Battery Status API, so these tests install a fake
 * `navigator.getBattery` (the same shape the Android WebView exposes) and drive
 * its level and charging events by hand.
 */

class FakeBattery extends EventTarget {
  constructor(public level: number, public charging: boolean) {
    super();
  }
  set(level: number, charging = this.charging) {
    const levelChanged = level !== this.level;
    const chargingChanged = charging !== this.charging;
    this.level = level;
    this.charging = charging;
    if (levelChanged) this.dispatchEvent(new Event('levelchange'));
    if (chargingChanged) this.dispatchEvent(new Event('chargingchange'));
  }
}

function installBattery(getBattery: (() => Promise<unknown>) | undefined) {
  if (getBattery) Object.defineProperty(navigator, 'getBattery', { configurable: true, value: getBattery });
  else Reflect.deleteProperty(navigator, 'getBattery');
  resetBatteryForTests();
}

afterEach(() => {
  cleanup(); // unmount first, so forgetting the fake battery re-renders nothing
  installBattery(undefined);
});

/** Lets the mocked getBattery() promise settle inside act(). */
async function settle() {
  await act(async () => {
    for (let tick = 0; tick < 5; tick += 1) await Promise.resolve();
  });
}

function Probe({ motionAuto, motionLevel = 'cinematic' }: { motionAuto?: boolean; motionLevel?: 'standard' | 'cinematic' | 'ultra' }) {
  const battery = useBatteryStatus();
  const motion = useEffectiveMotion({ motionLevel, motionAuto });
  return (
    <output data-testid="probe" data-level={motion.level} data-reason={motion.reason}>
      {battery.supported ? `${battery.level}|${battery.charging}` : 'unknown'}
    </output>
  );
}

describe('battery status', () => {
  it('stays unknown where the platform has no battery API (Firefox, Safari, tests)', () => {
    installBattery(undefined);
    render(<Probe />);
    expect(screen.getByTestId('probe')).toHaveTextContent('unknown');
    expect(screen.getByTestId('probe')).toHaveAttribute('data-level', 'ultra');
    expect(screen.getByTestId('probe')).toHaveAttribute('data-reason', 'unknown');
  });

  it('stays unknown when the API refuses (permissions policy, insecure origin)', async () => {
    installBattery(() => Promise.reject(new DOMException('blocked', 'NotAllowedError')));
    render(<Probe />);
    await settle();
    expect(screen.getByTestId('probe')).toHaveTextContent('unknown');
    expect(getBatterySnapshot().supported).toBe(false);
  });

  it('follows level and charging events live: reduces at 30 %, returns above it or on the charger', async () => {
    const fake = new FakeBattery(0.64, false);
    installBattery(() => Promise.resolve(fake));
    render(<Probe />);
    await settle();
    const probe = screen.getByTestId('probe');
    expect(probe).toHaveTextContent('0.64|false');
    expect(probe).toHaveAttribute('data-level', 'ultra');
    expect(probe).toHaveAttribute('data-reason', 'battery-ok');

    act(() => fake.set(0.3));
    expect(probe).toHaveAttribute('data-level', 'standard');
    expect(probe).toHaveAttribute('data-reason', 'battery-low');

    act(() => fake.set(0.3, true));
    expect(probe).toHaveAttribute('data-level', 'ultra');
    expect(probe).toHaveAttribute('data-reason', 'charging');

    act(() => fake.set(0.31, false));
    expect(probe).toHaveAttribute('data-level', 'ultra');
    expect(probe).toHaveAttribute('data-reason', 'battery-ok');
  });

  it('never overrides a manual level', async () => {
    const fake = new FakeBattery(0.1, false);
    installBattery(() => Promise.resolve(fake));
    render(<Probe motionAuto={false} motionLevel="cinematic" />);
    await settle();
    const probe = screen.getByTestId('probe');
    expect(probe).toHaveTextContent('0.1|false');
    expect(probe).toHaveAttribute('data-level', 'cinematic');
    expect(probe).toHaveAttribute('data-reason', 'manual');
  });

  it('asks the platform once, however many components listen', async () => {
    let calls = 0;
    const fake = new FakeBattery(0.9, true);
    installBattery(() => { calls += 1; return Promise.resolve(fake); });
    const stops = [subscribeBattery(() => {}), subscribeBattery(() => {}), subscribeBattery(() => {})];
    await settle();
    expect(calls).toBe(1);
    expect(getBatterySnapshot()).toEqual({ supported: true, level: 0.9, charging: true });
    stops.forEach((stop) => stop());
  });
});
