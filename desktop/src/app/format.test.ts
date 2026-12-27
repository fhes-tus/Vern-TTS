import { expect, it } from 'vitest';
import { streaks } from './format';
import type { ActivityReport } from '../types';

const report = (...dates: string[]) =>
  ({ days: dates.map((date) => ({ date, readingMs: 600_000, listeningMs: 0 })) }) as unknown as ActivityReport;
it('counts reading days, keeps the row over one rest day a week and waits for today', () => {
  const today = new Date('2026-12-10T09:00');
  expect(streaks(report('2026-12-07', '2026-12-08', '2026-12-09'), true, today).current).toBe(3);
  const rested = streaks(report('2026-12-05', '2026-12-06', '2026-12-08', '2026-12-09', '2026-12-10'), true, today);
  expect([rested.current, [...rested.rests]]).toEqual([5, ['2026-12-07']]);
  expect(streaks(report('2026-12-05', '2026-12-06', '2026-12-08'), false, today).current).toBe(0);
  expect(streaks(report('2026-12-03', '2026-12-05', '2026-12-07', '2026-12-08', '2026-12-09'), true, today).current).toBe(3);
});
