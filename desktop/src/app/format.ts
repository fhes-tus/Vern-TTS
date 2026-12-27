import type { Book, ActivityReport } from '../types';

/** Pages of the original where it has them, otherwise pages of about 1,800 characters. */
export const pagesOf = (book: Pick<Book, 'format' | 'parts' | 'characters'>) =>
  /^(PDF|PPTX)$/.test(book.format) && book.parts > 0 ? book.parts : Math.max(1, Math.round(book.characters / 1800));
export const progressOf = (book: Pick<Book, 'position' | 'sentences'>) =>
  book.sentences > 1 ? book.position / (book.sentences - 1) : 0;
export function through(book: Pick<Book, 'position' | 'sentences'>) {
  const part = progressOf(book);
  if (part <= 0) return 'Not started';
  if (part >= 0.995) return 'Finished';
  return `${Math.max(1, Math.round(part * 100))}% through`;
}
export const minutesOf = (characters: number) => Math.max(1, Math.round(characters / 1250));
export function span(minutes: number) {
  const whole = Math.round(minutes);
  return whole < 60 ? `${whole}m` : `${Math.floor(whole / 60)}h ${whole % 60 ? `${whole % 60}m` : ''}`.trim();
}
export const count = (n: number, one: string, many = `${one}s`) => `${n.toLocaleString()} ${n === 1 ? one : many}`;
export function ago(time: number) {
  const minutes = Math.floor((Date.now() - time) / 60_000);
  if (minutes < 1) return 'Now';
  if (minutes < 60) return `${minutes} min ago`;
  if (minutes < 1440) return `${Math.floor(minutes / 60)} h ago`;
  if (minutes < 2880) return 'Yesterday';
  if (minutes < 10080) return `${Math.floor(minutes / 1440)} days ago`;
  return new Date(time).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: minutes > 400_000 ? 'numeric' : undefined });
}
export const dayKey = (date: Date) =>
  `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
export const addDays = (date: Date, days: number) => new Date(date.getFullYear(), date.getMonth(), date.getDate() + days);
export const weekStart = (date: Date) => addDays(date, -((date.getDay() + 6) % 7));
export type Day = ActivityReport['days'][number];
export const dayMinutes = (day: Day | undefined) =>
  day ? (day.readingMs + day.listeningMs + (day.legacyMs ?? 0)) / 60_000 : 0;
export const daysByDate = (activity: ActivityReport | null) => new Map((activity?.days ?? []).map((day) => [day.date, day]));

/** Days in a row with some reading. One missed day in a week is a rest day and does not break the row. */
export function streaks(activity: ActivityReport | null, restDay: boolean, today = new Date()) {
  const read = new Set((activity?.days ?? []).filter((day) => dayMinutes(day) >= 0.5).map((day) => day.date));
  const rests = new Set<string>();
  const first = [...read].sort()[0];
  if (!first) return { current: 0, best: 0, rests };
  let [run, best, sinceRest] = [0, 0, 7];
  const last = dayKey(today);
  for (let date = new Date(`${first}T12:00`); dayKey(date) <= last; date = addDays(date, 1)) {
    const key = dayKey(date);
    if (read.has(key)) {
      run++;
      sinceRest++;
    } else if (key === last) break; // Today is not over yet.
    else if (restDay && run && sinceRest >= 6 && read.has(dayKey(addDays(date, -1)))) {
      rests.add(key);
      sinceRest = 0;
    } else run = 0;
    best = Math.max(best, run);
  }
  return { current: run, best, rests };
}
