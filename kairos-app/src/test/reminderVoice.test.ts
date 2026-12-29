import { describe, expect, it } from 'vitest';
import type { ReminderTone } from '@/types/domain';
import { allVoiceLines, chooseTone, composeMessage, TONE_META, type VoiceContext } from '@/lib/reminderVoice';

const base: VoiceContext = { source: 'task', kind: 'due', title: 'مرور فصل سه', seed: 't1:2026-12-20', hour: 14 };

describe('reminder voice', () => {
  it('reaches all six tones from real context', () => {
    const cases: Array<[ReminderTone, Partial<VoiceContext>]> = [
      ['friendly', {}],
      ['motivational', { kind: 'lead', minutesBefore: 30, important: true }],
      ['firm', { postponeCount: 3, important: true }],
      ['playful', { postponeCount: 1 }],
      ['caring', { hour: 23 }],
      ['celebratory', { kind: 'celebrate', source: 'habit', streak: 4 }],
    ];
    for (const [tone, overrides] of cases) expect(chooseTone({ ...base, ...overrides }), tone).toBe(tone);
    expect(Object.keys(TONE_META).sort()).toEqual(['caring', 'celebratory', 'firm', 'friendly', 'motivational', 'playful']);
  });

  it('puts care before pressure: late at night or after slips it is caring, whatever the postpone count', () => {
    expect(chooseTone({ ...base, postponeCount: 6, important: true, hour: 23 })).toBe('caring');
    expect(chooseTone({ ...base, postponeCount: 6, important: true, hour: 4 })).toBe('caring');
    expect(chooseTone({ ...base, source: 'habit', kind: 'habit', recentSlips: 2, streak: 0 })).toBe('caring');
  });

  it('the gentle setting never lets a message turn firm or playful', () => {
    const gentle = { ...base, gentle: true };
    expect(chooseTone({ ...gentle, postponeCount: 5, important: true })).toBe('caring');
    expect(chooseTone({ ...gentle, postponeCount: 1 })).toBe('friendly');
    for (let postponeCount = 0; postponeCount < 8; postponeCount++) {
      for (const hour of [7, 12, 18, 23]) {
        const tone = composeMessage({ ...gentle, postponeCount, hour, important: postponeCount % 2 === 0, seed: `g${postponeCount}${hour}` }).tone;
        expect(['firm', 'playful']).not.toContain(tone);
      }
    }
  });

  it('always names the item in the title, clipped for long names, and keeps the variant stable', () => {
    for (let index = 0; index < 40; index++) {
      const message = composeMessage({ ...base, seed: `seed-${index}`, postponeCount: index % 5, hour: (index * 5) % 24, important: index % 3 === 0 });
      expect(message.title, message.tone).toContain('مرور فصل سه');
      expect(message.body.length).toBeGreaterThan(0);
    }
    const long = 'نوشتن گزارش کامل پروژهٔ پایانی ترم با همهٔ پیوست‌ها و منابع';
    const title = composeMessage({ ...base, title: long }).title;
    expect(title).toContain('…');
    expect(title).toContain(long.slice(0, 20));
    expect(composeMessage(base)).toEqual(composeMessage(base));
  });

  it('speaks from the real numbers: postpone count, minutes left and streak', () => {
    const firmTitles = Array.from({ length: 12 }, (_, index) => composeMessage({ ...base, postponeCount: 3, important: true, seed: `n${index}` }).title);
    expect(firmTitles.some((title) => title.includes('۳ بار عقب افتاده'))).toBe(true);
    expect(firmTitles.every((title) => !/[۰-۹]+ بار/.test(title) || title.includes('۳ بار'))).toBe(true);
    expect(composeMessage({ ...base, kind: 'lead', minutesBefore: 15, seed: 'm' }).body).toContain('۱۵ دقیقه');
    expect(composeMessage({ ...base, source: 'habit', kind: 'habit', streak: 5, seed: 's' }).body).toContain('۵ روز');
  });

  it('never insults, shames or guilt-trips (every line it can say)', () => {
    const banned = [
      'احمق', 'تنبل', 'بی‌عرضه', 'بیعرضه', 'خنگ', 'بی‌مصرف', 'بی‌خاصیت', 'شرم', 'خجالت', 'شرمنده', 'لعنت',
      'مقصر', 'ناامیدم کردی', 'ناامید کردی', 'گناه', 'افتضاح', 'بدبخت', 'هیچ‌وقت', 'همیشه عقبی', 'شکست‌خورده',
    ];
    const lines = allVoiceLines();
    expect(lines.length).toBeGreaterThan(30);
    for (const line of lines) {
      for (const word of banned) expect(line, line).not.toContain(word);
    }
  });
});
