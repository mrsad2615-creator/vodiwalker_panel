import { describe, expect, it } from 'vitest';
import type { FocusSession, Habit, HabitLog, JournalEntry, JournalMoment, Task } from '@/types/domain';
import { buildStageData, metricValue, type StageSources } from '@/lib/stageModel';
import { backupState, statusIssues, type SystemStatus } from '@/lib/systemStatus';
import {
  approach, hexToLinear, invert, lookAt, mat4, multiply, perspective, rayAabb, rayFromNdc, rayPlaneY, transform4, type Vec3,
} from '@/components/gl/glMath';
import { stageHues } from '@/components/gl/CommandStage';
import { compileAll } from '@/components/gl/glKit';

const TODAY = '2026-12-19';

function sources(overrides: Partial<StageSources> = {}): StageSources {
  return { tasks: [], habits: [], habitLogs: [], focusSessions: [], journal: [], moments: [], settings: { dailyTaskGoal: 4, dailyFocusGoalMinutes: 60 }, ...overrides };
}

describe('stage model (Home command stage data)', () => {
  it('counts each day from stored rows against the user\'s goals; an empty day is an honest zero', () => {
    const tasks = [
      { id: 'a', status: 'completed', completedDate: TODAY, archived: false, dueDate: TODAY },
      { id: 'b', status: 'completed', completedDate: '2026-12-18', archived: false, dueDate: null },
      { id: 'c', status: 'todo', archived: false, dueDate: TODAY },
      { id: 'd', status: 'completed', completedDate: TODAY, archived: true, dueDate: TODAY },
    ] as Task[];
    const habits = [
      { id: 'h', archived: false, scheduleType: 'daily', scheduledDays: [0, 1, 2, 3, 4, 5, 6], startDate: '2026-12-01' },
      { id: 'w', archived: false, scheduleType: 'weekly_target', scheduledDays: [], startDate: '2026-12-01' },
    ] as unknown as Habit[];
    const habitLogs = [{ habitId: 'h', dateKey: TODAY, status: 'completed' }, { habitId: 'w', dateKey: TODAY, status: 'completed' }] as HabitLog[];
    const focusSessions = [{ id: 'f', dateKey: TODAY, durationMinutes: 0, durationSeconds: 90 * 60 }] as FocusSession[];
    const journal = [{ dateKey: TODAY, mood: 4 }] as JournalEntry[];
    const moments = [{ dateKey: TODAY }, { dateKey: TODAY }] as JournalMoment[];
    const week = buildStageData('week', sources({ tasks, habits, habitLogs, focusSessions, journal, moments }), TODAY);
    expect(week.days).toHaveLength(7);
    expect(week.today).toMatchObject({ dateKey: TODAY, tasksDone: 1, tasksPlanned: 2, habitsDone: 1, habitsScheduled: 1, focusMinutes: 90, mood: 4, moments: 2 });
    expect(week.today.ratio).toEqual({ tasks: 0.25, habits: 1, focus: 1.5 });
    expect(week.today.goalsMet).toBe(2);
    expect(week.days[5]).toMatchObject({ dateKey: '2026-12-18', tasksDone: 1, focusMinutes: 0, mood: null });
    expect(week.days[0]).toMatchObject({ tasksDone: 0, habitsDone: 0, focusMinutes: 0, goalsMet: 0 });
    expect(week.bestIndex).toBe(6);
    expect(week.totals).toEqual({ tasksDone: 2, habitsDone: 1, habitsScheduled: 7, focusMinutes: 90 });
    expect(metricValue(week.today, 'tasks')).toEqual({ value: 1, of: 2 });
    expect(metricValue(week.days[0], 'habits')).toEqual({ value: 0, of: 1 });
  });

  it('has no best day when nothing was recorded, and covers 1, 7 or 30 days', () => {
    expect(buildStageData('today', sources(), TODAY).days).toHaveLength(1);
    const month = buildStageData('month', sources(), TODAY);
    expect(month.days).toHaveLength(30);
    expect(month.days[0].dateKey).toBe('2026-11-20');
    expect(month.bestIndex).toBe(-1);
  });
});

describe('system status (measured only)', () => {
  const base: Omit<SystemStatus, 'issues'> = {
    database: { ok: true, version: 10, records: 12 },
    storage: { usage: 10, quota: 100, persisted: true, canPersist: true },
    backup: backupState(undefined),
    notifications: { permission: 'granted', enabled: true },
    plannedReminders: 3,
    focusRun: { active: false, mode: null },
    offline: { serviceWorker: true, online: true },
  };

  it('ages backups from the stored time and flags never / stale', () => {
    const at = new Date('2026-12-19T12:00:00Z');
    expect(backupState(undefined, at)).toEqual({ lastBackupAt: null, ageDays: null, state: 'never' });
    expect(backupState('garbage', at).state).toBe('never');
    expect(backupState('2026-12-18T12:00:00Z', at)).toMatchObject({ ageDays: 1, state: 'fresh' });
    expect(backupState('2026-11-01T12:00:00Z', at)).toMatchObject({ ageDays: 48, state: 'stale' });
  });

  it('raises only issues it can prove', () => {
    expect(statusIssues(base).map((issue) => issue.id)).toEqual(['backup-never']);
    expect(statusIssues({ ...base, database: { ...base.database, records: 0 } })).toEqual([]);
    const crowded = statusIssues({
      ...base,
      backup: backupState('2026-10-01T00:00:00Z', new Date('2026-12-19T00:00:00Z')),
      storage: { usage: 95, quota: 100, persisted: false, canPersist: true },
      notifications: { permission: 'denied', enabled: true },
    });
    expect(crowded.map((issue) => issue.id)).toEqual(['backup-stale', 'storage-full', 'notifications-blocked']);
    expect(crowded[0].label).toBe('آخرین پشتیبان ۷۹ روز پیش');
    expect(statusIssues({ ...base, notifications: { permission: 'granted', enabled: false } }).map((issue) => issue.id)).toContain('reminders-off');
    // Unknown storage is not a problem we can claim.
    expect(statusIssues({ ...base, storage: null, backup: backupState(new Date().toISOString()) })).toEqual([]);
  });
});

describe('GL math', () => {
  it('projects a point in front of the camera to the middle of the screen and inverts the projection', () => {
    const proj = perspective(mat4(), Math.PI / 3, 1.5, 0.1, 100);
    const view = lookAt(mat4(), [0, 2, 6], [0, 0, 0], [0, 1, 0]);
    const viewProj = multiply(mat4(), proj, view);
    const [x, y, , w] = transform4(viewProj, [0, 0, 0]);
    expect(x / w).toBeCloseTo(0, 6);
    expect(y / w).toBeCloseTo(0, 6);
    const inverse = invert(mat4(), viewProj)!;
    const identity = multiply(mat4(), viewProj, inverse);
    for (let i = 0; i < 16; i++) expect(identity[i]).toBeCloseTo(i % 5 === 0 ? 1 : 0, 5);
    // A ray through the centre of the screen hits the target.
    const { origin, dir } = rayFromNdc(inverse, 0, 0);
    const hit = rayPlaneY(origin, dir, 0)!;
    expect(hit[0]).toBeCloseTo(0, 4);
    expect(hit[2]).toBeCloseTo(0, 4);
  });

  it('picks boxes along a ray and refuses a singular matrix', () => {
    const origin: Vec3 = [0, 0, 5];
    const dir: Vec3 = [0, 0, -1];
    expect(rayAabb(origin, dir, [-1, -1, -1], [1, 1, 1])).toBeCloseTo(4);
    expect(rayAabb(origin, dir, [2, 2, -1], [3, 3, 1])).toBeNull();
    expect(invert(mat4(), new Float32Array(16))).toBeNull();
  });

  it('eases toward a target without overshoot and converts sRGB to linear', () => {
    let value = 0;
    for (let i = 0; i < 60; i++) value = approach(value, 1, 10, 1 / 60);
    expect(value).toBeGreaterThan(0.99);
    expect(value).toBeLessThanOrEqual(1);
    expect(hexToLinear('#ffffff')).toEqual([1, 1, 1]);
    expect(hexToLinear('#000000')).toEqual([0, 0, 0]);
    expect(hexToLinear('#808080')[0]).toBeCloseTo(0.2158, 3);
  });

  it('derives the three metric hues from the accent', () => {
    expect(stageHues(292)).toEqual({ tasks: 292, habits: 72, focus: 162 });
    expect(stageHues(-10)).toEqual({ tasks: 350, habits: 130, focus: 220 });
  });
});

describe('shader programs (glKit.compileAll)', () => {
  // A stand-in for a WebGL context that records the order of the calls.
  function recordingGl(linkOk = true) {
    const calls: string[] = [];
    let id = 0;
    const gl = {
      VERTEX_SHADER: 1, FRAGMENT_SHADER: 2, LINK_STATUS: 3,
      getExtension: (name: string) => { calls.push(`ext:${name}`); return null; },
      createShader: () => ({ id: (id += 1) }),
      shaderSource: () => undefined,
      compileShader: () => calls.push('compile'),
      createProgram: () => ({ id: (id += 1) }),
      attachShader: () => undefined,
      bindAttribLocation: () => undefined,
      linkProgram: () => calls.push('link'),
      getProgramParameter: () => { calls.push('status'); return linkOk; },
      getShaderInfoLog: () => 'shader log',
      getProgramInfoLog: () => 'program log',
      detachShader: () => undefined,
      deleteShader: () => undefined,
      getUniformLocation: (_program: unknown, name: string) => ({ name }),
    };
    return { gl: gl as unknown as WebGLRenderingContext, calls };
  }
  const spec = (n: string) => ({ vs: `vs${n}`, fs: `fs${n}`, attribs: ['aPos'], uniforms: ['uColor', 'uAlpha'] });

  it('submits every program before the first status round trip, with parallel compilation asked for', () => {
    const { gl, calls } = recordingGl();
    const programs = compileAll(gl, [spec('a'), spec('b'), spec('c'), spec('d')]);
    expect(programs).toHaveLength(4);
    expect(calls[0]).toBe('ext:KHR_parallel_shader_compile');
    const firstStatus = calls.indexOf('status');
    expect(calls.filter((c) => c === 'link')).toHaveLength(4);
    expect(calls.lastIndexOf('link')).toBeLessThan(firstStatus);
    expect(calls.filter((c) => c === 'status')).toHaveLength(4);
    expect(Object.keys(programs[2].u)).toEqual(['uColor', 'uAlpha']);
  });

  it('reports a failed link with the shader log', () => {
    const { gl } = recordingGl(false);
    expect(() => compileAll(gl, [spec('a')])).toThrow('link: shader log');
  });
});
