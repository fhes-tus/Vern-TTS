import { expect, it } from 'vitest';
import { nextTip, tips } from './tips';

const all = () => true;
it('shows three tips on a page each time, the unread ones first', () => {
  const reading = tips.filter((tip) => tip.on === 'read').map((tip) => tip.id);
  expect(nextTip('read', {}, new Set(), all)?.id).toBe(reading[0]);
  expect(nextTip('read', { [reading[0]]: 1 }, new Set(reading.slice(0, 1)), all)?.id).toBe(reading[1]);
  const three = new Set(reading.slice(0, 3));
  // Two were read: the third stays until it is read, then the page is quiet until the next start.
  expect(nextTip('read', { [reading[0]]: 1, [reading[1]]: 1 }, three, all)?.id).toBe(reading[2]);
  expect(nextTip('read', Object.fromEntries(reading.slice(0, 3).map((id) => [id, 1])), three, all)).toBeUndefined();
});
it('passes over a tip whose button is not there', () => {
  expect(nextTip('home', {}, new Set(), () => false)?.id).toBe('add');
  expect(nextTip(null, {}, new Set(), all)).toBeUndefined();
  expect(nextTip('home', { all: 1 }, new Set(), all)).toBeUndefined();
  expect(new Set(tips.map((tip) => tip.id)).size).toBe(tips.length);
});
