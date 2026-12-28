import { expect, it } from 'vitest';
import { strToU8, zipSync } from 'fflate';
import { defaultSettings } from '../types';
import { numberedLevel, titleLevel } from './outline';
import { parseBook } from './parse';
import { cleanPdfPages, extractPdfLines, writePdf } from './pdf';

const text = async (source: string, name = 'a.txt') => (await parseBook(name, new TextEncoder().encode(source))).layout!.toc;
const titles = (toc: [string, number, number][]) => toc.map(([title, , level]) => `${level} ${title}`);

it('knows a title from a sentence that begins like one', () => {
  for (const line of ['Part of me wanted to stay', 'Book now to save 20%', 'Chapter by chapter we moved on', 'Introduction was given by the dean', 'Chapter 3 Results were good.', 'Book 3 of the series', 'Chapter 5 is about birds', 'Notes were left on the table.', 'MIX', 'I could see the house.'])
    expect(titleLevel(line), line).toBe(0);
  for (const [line, level] of [['Part Two: The River', 1], ['Book 3', 1], ['Introduction', 2], ['Chapter 4 The Long Road', 2], ['CHAPTER 1. Loomings.', 2], ['CHAPTER XL.', 2], ['Chapter Twenty-One', 2], ['Section 2', 3], ['IV.', 2]] as const)
    expect(titleLevel(line), line).toBe(level);
  expect([numberedLevel('1.2 Experimental Methods'), numberedLevel('1. We walked down the street.'), numberedLevel('3 Results')]).toEqual([2, 0, 1]);
});

it('leaves the contents page of a text out and joins a number with its name', async () => {
  const body = 'It was a long day, and nobody said very much about it at all.';
  const toc = await text(
    ['CONTENTS', 'PART ONE', 'CHAPTER I. The Start', 'CHAPTER II. The End', 'PART ONE', 'CHAPTER I', 'The Start', body, 'CHAPTER II', 'The End', body, 'EPILOGUE', body].join('\n\n'),
  );
  expect(titles(toc)).toEqual(['1 PART ONE', '2 CHAPTER I: The Start', '2 CHAPTER II: The End', '2 EPILOGUE']);
  expect(toc[0][1]).toBeGreaterThan(3);
});
it('keeps chapters that start again in every story, and names bare numbers', async () => {
  expect((await text('CHAPTER I\n\nProse here.\n\nCHAPTER II\n\nMore prose.\n\nCHAPTER I\n\nA new story.\n\nCHAPTER II\n\nIts end.')).length).toBe(4);
  expect(titles(await text('# 1\n\nOne.\n\n# 2\n\nTwo.\n\n# 3\n\nThree.', 'a.md'))).toEqual(['1 # 1', '1 # 2', '1 # 3'].map((one) => one.replace('#', 'Chapter')));
});
it('cuts the notes and the licence of Project Gutenberg away', async () => {
  const book = await parseBook('pg.txt', new TextEncoder().encode('Notes.\n*** START OF THE PROJECT GUTENBERG EBOOK X ***\n\nThe text.\n\n*** END OF THE PROJECT GUTENBERG EBOOK X ***\nLicence.'));
  expect(book.chunks).toEqual(['The text.']);
});

const epub = (nav: string, ...chapters: string[]) =>
  zipSync({
    'META-INF/container.xml': strToU8('<container><rootfiles><rootfile full-path="b.opf"/></rootfiles></container>'),
    'b.opf': strToU8(`<package><manifest><item id="n" href="n.xhtml" properties="nav"/>${chapters.map((_, n) => `<item id="c${n}" href="c${n}.xhtml"/>`).join('')}</manifest><spine>${chapters.map((_, n) => `<itemref idref="c${n}"/>`).join('')}</spine></package>`),
    'n.xhtml': strToU8(`<html><body><nav><ol>${nav}</ol></nav></body></html>`),
    ...Object.fromEntries(chapters.map((body, n) => [`c${n}.xhtml`, strToU8(`<html><body>${body}</body></html>`)])),
  });
it('follows every entry of an EPUB list, also several in one file and lost places', async () => {
  const bytes = epub(
    '<li><a href="c0.xhtml#a">Contents</a></li><li><a href="c0.xhtml#a">Part I</a><ol><li><a href="c0.xhtml#b">One</a></li><li><a href="c0.xhtml#gone">Two</a></li></ol></li>',
    '<p id="a">Part I</p><p id="b">One</p><p>Text.</p><p>Two</p><p>More.</p>',
  );
  expect((await parseBook('a.epub', bytes)).layout!.toc).toEqual([['Part I', 0, 1], ['One', 1, 2], ['Two', 3, 2]]);
});
it('finds bold titles when an EPUB brings no useful list', async () => {
  const bytes = epub('<li><a href="c0.xhtml">Start</a></li>', '<p><b>The River</b></p><p>Text here.</p><p><b>The Sea</b></p><p>More text.</p><p><b>The Hill</b></p><p>End.</p>');
  expect(titles((await parseBook('a.epub', bytes)).layout!.toc)).toEqual(['1 The River', '1 The Sea', '1 The Hill']);
});

const item = (str: string, x: number, top: number, h = 10) => ({ str, transform: [h, 0, 0, h, x, 800 - top], width: str.length * 5, height: h });
const pdf = (pages: ReturnType<typeof item>[][], outline: [string, number, number][] = []) => {
  const out = writePdf(cleanPdfPages(pages.map((page) => extractPdfLines(page, 600, 800)), defaultSettings.pdfImport), outline);
  return out.toc.map(([title, at, level]) => `${level} ${title} @${out.pageStarts.findLastIndex((from) => from <= at) + 1}`);
};
const full = 'These words go on to the far edge of the page as the text of a book does, and more.';
const prose = (n: number) => [0, 1, 2, 3].map((row) => item(full, 40, 140 + row * 14 + n * 0));
it('reads a printed contents page and finds the titles behind it', () => {
  const pages = [
    [item('My Book', 200, 200, 20)],
    [item('Contents', 40, 60), item('Part One', 40, 90), item('1 The River ........ 1', 60, 104), item('2 A Very Long Name That', 60, 118), item('Goes On ........ 3', 60, 132), item('3 The Hill ........ 4', 60, 146)],
    [item('The River', 40, 100), ...prose(1)],
    prose(2),
    [item('2 A Very Long Name That Goes On', 40, 100), ...prose(3)],
    [item('The Hill', 40, 100), ...prose(4)],
  ];
  expect(pdf(pages)).toEqual(['1 Part One @3', '2 1 The River @3', '2 2 A Very Long Name That Goes On @5', '2 3 The Hill @6']);
});
it('finds chapters and numbered sections in letters of the size of the text', () => {
  const pages = [
    [item('Chapter 1', 40, 80), item('The River', 40, 100), ...prose(1), item('1.1 First Things', 40, 220), item(full, 40, 244)],
    [item('Chapter 2', 40, 80), ...prose(2), item('1. Bread', 40, 220), item('2. Milk', 40, 234), item('3. Salt', 40, 248)],
  ];
  expect(pdf(pages)).toEqual(['1 Chapter 1: The River @1', '2 1.1 First Things @1', '1 Chapter 2 @2']);
});
it('does not use bookmarks that only number the pages', () => {
  const pages = [[item('Chapter 1', 40, 80), ...prose(1)], [item('Chapter 2', 40, 80), ...prose(2)]];
  expect(pdf(pages, [['Page 1', 0, 1], ['Page 2', 1, 1]])).toEqual(['1 Chapter 1 @1', '1 Chapter 2 @2']);
  expect(pdf(pages, [['The Start', 0, 1], ['Chapter 2', 1, 1]])).toEqual(['1 The Start @1', '1 Chapter 2 @2']);
});
