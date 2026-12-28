import { expect, it } from 'vitest';
import { quoteOf, shortened } from './shorten';

it('joins lines and marks what lies between them', () => {
  expect(quoteOf(['One.', 'Two.', 'Three.', 'Four.'], [3, 0, 1])).toBe('One. Two. … Four.');
});
it('lets words be left out, and never changed', () => {
  const said = 'You do not rise to the level of your goals. You fall to the level of your systems.';
  expect(shortened(said, 'You fall to the level of your systems.')).toBe('… You fall to the level of your systems.');
  expect(shortened(said, 'You do not rise to your goals.')).toBe('You do not rise to … your goals. …');
  expect(shortened(said, 'You never rise to the level of your goals.')).toBeNull();
  expect(shortened(said, said)).toBe(said);
  expect(shortened('One. … Four.', 'One. Four.')).toBe('One. … Four.');
  expect(shortened(said, ' ')).toBeNull();
});
