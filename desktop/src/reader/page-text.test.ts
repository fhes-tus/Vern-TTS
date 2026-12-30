// @vitest-environment jsdom
import { expect, it } from 'vitest';
import { PageText, pagesFromWords } from './page-text';

const chunks = ['The first sentence is here.', 'Yes.', 'A sentence that runs over the edge of this page and on to the next.', 'Yes.', 'The end.'];
it('finds sentences on a page although spaces and line ends differ', () => {
  document.body.innerHTML = '<p><span>The first sen</span><span>tence is here.</span><span>Yes.</span><br><span>A sentence that runs over the edge</span></p>';
  const page = new PageText(document.body, chunks, 0, 3);
  expect(page.range(0)?.toString()).toBe('The first sentence is here');
  expect(page.range(1)?.toString()).toBe('Yes');
  expect(page.range(2)?.toString()).toBe('A sentence that runs over the edge');
  const selection = document.createRange();
  const words = document.querySelectorAll('span');
  selection.setStart(words[1].firstChild!, 3);
  selection.setEnd(words[2].firstChild!, 2);
  expect(page.touched(selection)).toEqual([0, 1]);
});
it('finds which sentence a drawn page begins with, past a running header', () => {
  const long = Array.from({ length: 40 }, (_, n) => `Sentence number ${n} has words of its own, like ${n * 7919}.`);
  const pages = [0, 10, 25].map((from, at, all) => `Report 2026 page ${at + 1} ${long.slice(from, all[at + 1] ?? 40).join(' ')}`);
  expect(pagesFromWords(long, pages)).toEqual([0, 10, 25]);
});
