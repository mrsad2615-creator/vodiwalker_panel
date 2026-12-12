import { act, fireEvent, render } from '@testing-library/react';
import { afterEach, describe, expect, it } from 'vitest';
import { DepthStage } from '@/components/motion/DepthStage';
import { MotionProvider } from '@/components/motion/MotionProvider';

afterEach(() => {
  delete document.documentElement.dataset.motion;
});

describe('DepthStage', () => {
  it('provides a pointer-responsive, spring-backed 3D stage in cinematic mode', () => {
    document.documentElement.dataset.motion = 'cinematic';
    const { container } = render(<MotionProvider><DepthStage><button>Interactive content</button></DepthStage></MotionProvider>);
    const stage = container.querySelector<HTMLElement>('[data-depth-stage]') ?? container.querySelector<HTMLElement>('.depth-stage');
    expect(stage).toHaveAttribute('data-depth-mode', 'interactive');
    expect(stage?.querySelector('button')).toHaveTextContent('Interactive content');
    stage!.getBoundingClientRect = () => ({ x: 0, y: 0, left: 0, top: 0, right: 100, bottom: 80, width: 100, height: 80, toJSON: () => ({}) });
    fireEvent.pointerMove(stage!, { clientX: 90, clientY: 12, pointerType: 'mouse' });
    expect(stage).toHaveAttribute('data-depth-active', 'true');
    fireEvent.pointerLeave(stage!);
    expect(stage).toHaveAttribute('data-depth-active', 'false');
  });

  it('keeps content flat in the standard motion tier', () => {
    document.documentElement.dataset.motion = 'standard';
    let container!: HTMLElement;
    act(() => {
      ({ container } = render(<MotionProvider><DepthStage><span>Always readable</span></DepthStage></MotionProvider>));
    });
    const stage = container.querySelector('.depth-stage');
    expect(stage).toHaveAttribute('data-depth-mode', 'static');
    expect(stage).toHaveAttribute('data-depth-active', 'false');
    expect(stage?.querySelector('.depth-stage__glare')).toBeNull();
  });
});
