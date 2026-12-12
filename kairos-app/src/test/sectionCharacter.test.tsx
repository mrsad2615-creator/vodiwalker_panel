import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { SectionCharacter } from '@/components/ui/SectionCharacter';
import { MotionProvider } from '@/components/motion/MotionProvider';
import { AppProvider } from '@/context/AppContext';
import type { NavTab } from '@/types/domain';
import { db } from '@/lib/db';

const sections: NavTab[] = ['dashboard', 'planner', 'assistant', 'tasks', 'habits', 'focus', 'motivation', 'projects', 'calendar', 'analytics', 'settings', 'knowledge'];

describe('section companions', () => {
  it('gives every destination its own named guide and section emblem', () => {
    const names = sections.map((section) => {
      const { unmount } = render(<MotionProvider><AppProvider><SectionCharacter section={section} /></AppProvider></MotionProvider>);
      const character = screen.getByRole('region', { name: /همراه .* برای بخش/ });
      const name = character.querySelector('.section-character__name')?.textContent;
      expect(character.querySelector('.section-character__badge svg')).toBeInTheDocument();
      unmount();
      return name;
    });
    expect(new Set(names).size).toBe(sections.length);
  });

  it('renders every section mascot without a baked white backdrop', () => {
    for (const section of sections) {
      const { unmount } = render(<MotionProvider><AppProvider><SectionCharacter section={section} /></AppProvider></MotionProvider>);
      const root = document.querySelector(`.section-character[data-character-section="${section}"]`);
      if (section === 'settings' || section === 'knowledge') {
        expect(root?.querySelector('svg.section-mascot')).toBeInTheDocument();
      } else {
        const image = root?.querySelector<HTMLImageElement>('img.section-character__image');
        expect(image).toHaveAttribute('src', `/section-mascots/${section}.png`);
        expect(image).toHaveAttribute('alt', '');
      }
      unmount();
    }
  });

  it('reacts to a fresh completion event and ignores old ledger entries', async () => {
    await db.eventHistory.clear();
    const { unmount } = render(<MotionProvider><AppProvider><SectionCharacter section="tasks" /></AppProvider></MotionProvider>);
    await waitFor(() => expect(document.querySelector('.section-character__avatar')).toBeInTheDocument());
    await act(async () => {
      await db.eventHistory.add({ id: 'test-task-event', at: new Date().toISOString(), kind: 'task.status', entity: 'task', entityId: 'task-test', source: 'user', level: 2, data: { to: 'completed' } });
    });
    await waitFor(() => expect(document.querySelector('[data-feedback-cue="task-done"]')).toBeInTheDocument());
    unmount();
    await db.eventHistory.clear();
    await db.eventHistory.add({ id: 'test-old-event', at: new Date(Date.now() - 60_000).toISOString(), kind: 'task.status', entity: 'task', entityId: 'task-test', source: 'user', level: 2, data: { to: 'completed' } });
    render(<MotionProvider><AppProvider><SectionCharacter section="tasks" /></AppProvider></MotionProvider>);
    await waitFor(() => expect(document.querySelector('.section-character__avatar')).toBeInTheDocument());
    expect(document.querySelector('[data-feedback-cue]')).not.toBeInTheDocument();
    await db.eventHistory.clear();
  });

  it('celebrates a completed goal with the dashboard companion', async () => {
    await db.eventHistory.clear();
    await db.eventHistory.add({ id: 'test-goal-event', at: new Date().toISOString(), kind: 'goal.updated', entity: 'goal', entityId: 'goal-test', source: 'user', level: 2, data: { completed: true, current: 12, target: 12 } });
    render(<MotionProvider><AppProvider><SectionCharacter section="dashboard" /></AppProvider></MotionProvider>);
    await waitFor(() => expect(document.querySelector('[data-feedback-cue="goal-done"]')).toBeInTheDocument());
    await db.eventHistory.clear();
  });

  it('celebrates a completed project stage with the project companion', async () => {
    await db.eventHistory.clear();
    await db.eventHistory.add({ id: 'test-stage-event', at: new Date().toISOString(), kind: 'stage.toggled', entity: 'project', entityId: 'project-test', source: 'user', level: 2, data: { stageId: 'stage-test', done: true } });
    render(<MotionProvider><AppProvider><SectionCharacter section="projects" /></AppProvider></MotionProvider>);
    await waitFor(() => expect(document.querySelector('[data-feedback-cue="project-stage-done"]')).toBeInTheDocument());
    await db.eventHistory.clear();
  });

  it('expands to a large animated character and collapses accessibly', async () => {
    render(<MotionProvider><AppProvider><SectionCharacter section="focus" /></AppProvider></MotionProvider>);
    const toggle = screen.getByRole('button', { name: /تیک‌تاک.*همراه تمرکز/ });
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    fireEvent.click(toggle);
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    expect(screen.getByText('هر قدم، بخشی از مسیر است.')).toBeInTheDocument();
    expect(document.querySelector('.section-character__art--large')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /تیک‌تاک.*همراه تمرکز/ }));
    await waitFor(() => expect(screen.queryByText('هر قدم، بخشی از مسیر است.')).not.toBeInTheDocument());
  });
});
