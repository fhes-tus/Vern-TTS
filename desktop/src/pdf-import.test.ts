import { expect, it } from 'vitest';
import { cleanPdfPages, extractPdfPageText, repairPdfSpacing } from './pdf-import';
import { defaultSettings } from './types';
it('applies PDF ranges and independent cleanup choices without changing original page indices', () => {
  const pages = [
    'A book\nA hyphen-\nated word.\n1',
    'A book\nAnother passage.\n2',
    'A book\nThe final passage.\n3',
  ];
  expect(cleanPdfPages(pages, defaultSettings.pdfImport)).toEqual([
    'A hyphenated word.',
    'Another passage.',
    'The final passage.',
  ]);
  expect(cleanPdfPages(pages, { ...defaultSettings.pdfImport, startPage: 2, endPage: 2 })).toEqual([
    '',
    'A book\nAnother passage.',
    '',
  ]);
  expect(
    cleanPdfPages(pages, {
      ...defaultSettings.pdfImport,
      cleanupRepeatedLines: false,
      removePageNumbers: false,
      repairHyphenation: false,
    }),
  ).toEqual(pages);
  expect(() => cleanPdfPages(pages, { ...defaultSettings.pdfImport, startPage: 4 })).toThrow(
    'outside this document',
  );
});

// pdf.js text items: transform[4] = x, transform[5] = baseline from the page bottom.
const item = (str: string, x: number, top: number, width = str.length * 5, pageHeight = 800) => ({
  str,
  transform: [10, 0, 0, 10, x, pageHeight - top],
  width,
  height: 10,
});

it('reads a two-column page left column first, keeping the heading above both', () => {
  const items = [item('A two column heading', 150, 40, 300)];
  for (let row = 0; row < 8; row++) {
    const top = 100 + row * 14;
    items.push(item(`Left ${row}`, 40, top, 220), item(`Right ${row}`, 330, top, 220));
  }
  const text = extractPdfPageText(items, 600, 800).split('\n');
  expect(text[0]).toBe('A two column heading');
  expect(text.slice(1, 9)).toEqual([...Array(8)].map((_, n) => `Left ${n}`));
  expect(text.slice(9)).toEqual([...Array(8)].map((_, n) => `Right ${n}`));
  // With detection off, rows read straight across.
  expect(extractPdfPageText(items, 600, 800, { detectColumns: false }).split('\n')[1]).toBe(
    'Left 0 Right 0',
  );
});

it('drops text inside cropped margins and joins nearby runs with spaces', () => {
  const items = [
    item('Running header', 40, 20),
    item('Body', 40, 400, 20),
    item('text', 70, 400, 20),
    item('Footer 9', 40, 790),
  ];
  expect(extractPdfPageText(items, 600, 800)).toBe('Running header\nBody text\nFooter 9');
  expect(extractPdfPageText(items, 600, 800, { cropTopPercent: 5, cropBottomPercent: 5 })).toBe(
    'Body text',
  );
});

it('repairs dot-separated words without touching links', () => {
  expect(repairPdfSpacing('The.quick.brown.fox.jumps.over')).toBe('The quick brown fox jumps over');
  expect(repairPdfSpacing('Visit www.example.com today')).toBe('Visit www.example.com today');
});
