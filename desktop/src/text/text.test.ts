import { describe, expect, it } from 'vitest';
import { strToU8, zipSync } from 'fflate';
import { align, sentences } from './model';
import { parseBook } from './parse';
import { cleanPdfPages, extractPdfLines, plainLines, writePdf } from './pdf';
import { defaultSettings } from '../types';

const utf8 = (text: string) => new TextEncoder().encode(text);
const shape = (book: Awaited<ReturnType<typeof parseBook>>) =>
  book.layout!.blocks.map((block) =>
    'e' in block ? `${block.t}${'l' in block && block.l ? block.l : ''}:${book.chunks.slice(block.s, block.e).join('|')}` : block.t,
  );

describe('sentences', () => {
  it('does not stop at titles, initials or abbreviations', () => {
    const text = 'Mr. J. R. Smith met Dr. Jones. They talked, e.g. about books. Good.';
    expect(sentences(text).map(([a, b]) => text.slice(a, b))).toEqual([
      'Mr. J. R. Smith met Dr. Jones.', 'They talked, e.g. about books.', 'Good.',
    ]);
  });
  it('cuts endless sentences without losing a letter', () => {
    const text = 'word '.repeat(400).trim();
    const parts = sentences(text).map(([a, b]) => text.slice(a, b));
    expect(parts.every((part) => part.length <= 600)).toBe(true);
    expect(parts.join(' ')).toBe(text);
  });
});

const container = strToU8('<container><rootfiles><rootfile full-path="OPS/book.opf"/></rootfiles></container>');
describe('books', () => {
  it('reads EPUB in spine order with headings, marks, pictures, verse and contents', async () => {
    const bytes = zipSync({
      'META-INF/container.xml': container,
      'OPS/book.opf': strToU8(
        '<package xmlns:dc="http://purl.org/dc/elements/1.1/"><metadata><dc:title>A real EPUB</dc:title><dc:creator>Author</dc:creator></metadata><manifest><item id="a" href="a.xhtml"/><item id="z" href="z.xhtml"/><item id="n" href="nav.xhtml" properties="nav"/></manifest><spine><itemref idref="z"/><itemref idref="a"/></spine></package>',
      ),
      'OPS/nav.xhtml': strToU8('<html><body><nav epub:type="toc" xmlns:epub="x"><ol><li><a href="z.xhtml#t">One</a></li><li><a href="a.xhtml">Two</a></li></ol></nav></body></html>'),
      'OPS/s.css': strToU8('.mid { text-align: center } .it, .other { font-style: italic }'),
      'OPS/p.png': new Uint8Array([1]),
      'OPS/a.xhtml': strToU8('<html><body><h2>Two</h2><p>Second&nbsp;chapter.</p><ol><li>First item</li><li>Next</li></ol></body></html>'),
      'OPS/z.xhtml': strToU8(
        '<html><head><title>Hidden</title></head><body><script>Never speak this.</script><p class="mid" id="t">One</p><p>First <span class="it">chapter</span>. Here.</p><p>Line one<br/>line two</p><img src="p.png" alt="A map"/></body></html>',
      ),
    });
    const book = await parseBook('test.epub', bytes);
    expect([book.title, book.author]).toEqual(['A real EPUB', 'Author']);
    expect(shape(book)).toEqual([
      'h2:One', 'p:First chapter.|Here.', 'p:Line one', 'p:line two', 'img', 'h2:Two', 'p:Second chapter.', 'li1:First item', 'li1:Next',
    ]);
    expect(book.layout!.marks).toEqual([[1, 6, 13, 'i']]);
    expect(book.layout!.toc).toEqual([['One', 0, 1], ['Two', 5, 1]]);
    expect(book.sourcePageStarts).toEqual([0, 5]);
  });
  it('reads Word headings, numbering, bold and tables', async () => {
    const w = 'xmlns:w="w"';
    const p = (text: string, look = '') => `<w:p><w:pPr>${look}</w:pPr><w:r><w:t>${text}</w:t></w:r></w:p>`;
    const list = '<w:numPr><w:ilvl w:val="0"/><w:numId w:val="4"/></w:numPr>';
    const bytes = zipSync({
      'word/styles.xml': strToU8(`<w:styles ${w}><w:style w:styleId="Big"><w:name w:val="heading 1"/></w:style></w:styles>`),
      'word/numbering.xml': strToU8(`<w:numbering ${w}><w:abstractNum w:abstractNumId="1"><w:lvl w:ilvl="0"><w:start w:val="1"/><w:numFmt w:val="decimal"/><w:lvlText w:val="%1)"/></w:lvl></w:abstractNum><w:num w:numId="4"><w:abstractNumId w:val="1"/></w:num></w:numbering>`),
      'word/document.xml': strToU8(
        `<w:document ${w}><w:body>${p('Title', '<w:pStyle w:val="Big"/>')}<w:p><w:r><w:t xml:space="preserve">Plain </w:t></w:r><w:r><w:rPr><w:b/></w:rPr><w:t>bold</w:t></w:r></w:p>${p('One', list)}${p('Two', list)}<w:tbl><w:tr><w:tc>${p('A')}</w:tc><w:tc>${p('B')}${p('C', list)}</w:tc></w:tr></w:tbl></w:body></w:document>`,
      ),
    });
    const book = await parseBook('paper.docx', bytes);
    expect(shape(book)).toEqual(['h1:Title', 'p:Plain bold', 'li1:One', 'li1:Two', 'table:A|B|3) C']);
    expect(book.layout!.blocks[3]).toMatchObject({ m: '2)' });
    expect(book.layout!.blocks[4]).toMatchObject({ lines: [6] });
    expect(book.layout!.marks).toEqual([[1, 6, 10, 'b']]);
  });
  it('joins hard-wrapped text and finds chapters', async () => {
    const line = 'This is a line of an old text file that was wrapped at';
    const book = await parseBook('old.txt', utf8(`CHAPTER I\n\n${`${line}\n`.repeat(6)}the end.\n\n${`${line}\n`.repeat(4)}`));
    expect(book.layout!.blocks.map((block) => block.t)).toEqual(['h', 'p', 'p']);
  });
  it('reads Markdown', async () => {
    const book = await parseBook('n.md', utf8('# Name\n\nSome **bold** text.\n\n- one\n- two\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\n> said'));
    expect(book.title).toBe('Name');
    expect(shape(book)).toEqual(['h1:Name', 'p:Some bold text.', 'li1:one', 'li1:two', 'table:a|b|1|2', 'q:said']);
  });
  it('refuses empty, unknown and unsafe files', async () => {
    await expect(parseBook('a.txt', utf8('  '))).rejects.toThrow('No readable text');
    await expect(parseBook('a.xyz', new Uint8Array())).rejects.toThrow('Choose');
    await expect(parseBook('a.epub', zipSync({ '../escape.xml': strToU8('bad') }))).rejects.toThrow('Unsafe');
  });
});

describe('PDF', () => {
  const item = (str: string, x: number, top: number, width = str.length * 5, h = 10) => ({
    str, transform: [h, 0, 0, h, x, 800 - top], width, height: h,
  });
  it('reads columns in order and drops cropped edges', () => {
    const items = [item('A two column heading', 150, 40, 300)];
    for (let row = 0; row < 8; row++) items.push(item(`Left ${row}`, 40, 100 + row * 14, 220), item(`Right ${row}`, 330, 100 + row * 14, 220));
    const text = extractPdfLines(items, 600, 800).map((line) => line.text);
    expect(text.slice(0, 2)).toEqual(['A two column heading', 'Left 0']);
    expect(text[9]).toBe('Right 0');
    expect(extractPdfLines(items, 600, 800, { cropTopPercent: 10 })[0].text).toBe('Left 0');
  });
  it('builds paragraphs, joins hyphens and pages, and removes running lines', () => {
    const page = (body: string[], n: number) =>
      [item('My Book', 250, 20), ...body.map((text, row) => item(text, 40, 80 + row * 14, 480)), item(String(n), 290, 780)];
    const pages = [
      [item('My Book', 250, 20), item('Big Title', 40, 60, 200, 20), item('A hyphen-', 40, 100, 480), item('ated word goes', 40, 114, 480), item('1', 290, 780)],
      page(['on the next page.', 'It ends here.'], 2),
      page(['Another one.', 'More of it.'], 3),
    ].map((items) => extractPdfLines(items, 600, 800));
    const out = writePdf(cleanPdfPages(pages, defaultSettings.pdfImport), []);
    expect(out.chunks).toEqual(['Big Title', 'A hyphenated word goes on the next page.', 'It ends here.', 'Another one.', 'More of it.']);
    expect(out.blocks[0]).toMatchObject({ t: 'h', l: 1 });
    expect(out.pageStarts).toHaveLength(3);
    expect(() => cleanPdfPages(pages, { ...defaultSettings.pdfImport, startPage: 9 })).toThrow('outside');
    expect(writePdf([plainLines('Read by OCR\nas lines.')], []).chunks).toEqual(['Read by OCR as lines.']);
  });
});

it('fits a new layout under sentences saved by an older version', async () => {
  const fresh = await parseBook('a.md', utf8('# Chapter One\n\nMr. Smith came. He sat.\n\n- item'));
  const saved = ['Chapter One Mr.', 'Smith came.', 'He sat.', 'item'];
  const layout = align(saved, { chunks: fresh.chunks, layout: fresh.layout! })!;
  expect(layout.blocks.map((block) => [block.t, block.s, 'e' in block && block.e])).toEqual([['h', 0, 1], ['p', 1, 3], ['li', 3, 4]]);
  expect(align(['Something else entirely.', 'And more.'], { chunks: fresh.chunks, layout: fresh.layout! })).toBeNull();
});
