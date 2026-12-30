import { expect, it } from 'vitest';
import { wordAt } from './words';

it('follows the voice through a sentence', () => {
  const words = ['I', 'understood,', 'then', 'left.'];
  expect(wordAt(words, 0)).toBe(0);
  expect(wordAt(words, 0.3)).toBe(1); // The long word takes most of the time.
  expect(wordAt(words, 0.99)).toBe(3);
  expect(wordAt(words, 1)).toBe(3);
  expect(wordAt([], 0.5)).toBe(0);
});
