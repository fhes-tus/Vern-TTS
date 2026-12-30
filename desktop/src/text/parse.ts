import { defaultSettings, type ParsedBook, type PdfImportSettings } from '../types';
import { FILE_LIMIT, LIMIT } from './archive';
import { readEpub } from './epub';
import { readDocx, readPptx } from './office';
import { cleanPdfPages, extractPdfLines, writePdf, type PagePictures, type PdfLine } from './pdf';
import { textPictures } from './pdf-pictures';
import { writeCsv, writeMarkdown, writeText } from './plain';
import type { Draft, Writer } from './model';

export type Outline = [title: string, page: number, level: number][];
export type WorkerParsedBook = ParsedBook & { rawPages?: PdfLine[][]; ocrPages?: number[]; outline?: Outline };
export const TEXT_FORMATS = ['txt', 'md', 'log', 'csv'];
export const nameTitle = (name: string) => name.replace(/\.[^.]+$/, '').replace(/_/g, ' ');

function book(draft: Draft, format: string, fallback: string): ParsedBook {
  if (!draft.chunks.length) throw new Error('No readable text found in this file.');
  if (draft.chunks.reduce((sum, chunk) => sum + chunk.length, 0) > LIMIT)
    throw new Error('Extracted document text exceeds 32 MB.');
  return {
    title: draft.title || fallback,
    author: draft.author,
    format: format.toUpperCase(),
    chunks: draft.chunks,
    layout: draft.layout,
    textAvailable: true,
    sourcePageStarts: draft.pageStarts,
    position: 0,
    favorite: false,
  };
}
export function buildPdfBook(
  title: string,
  author: string,
  rawPages: PdfLine[][],
  outline: Outline,
  options: PdfImportSettings,
  pictures?: (PagePictures | undefined)[],
): ParsedBook {
  const pages = cleanPdfPages(rawPages, options);
  const out = writePdf(pages, outline, options.repairHyphenation, pictures);
  if (out.chunks.length) return book(out.finish(title, author), 'PDF', title);
  return {
    title,
    author,
    format: 'PDF',
    chunks: pages.map((_, n) => `Page ${n + 1} — no extracted text`),
    textAvailable: false,
    sourcePageStarts: pages.map((_, n) => n),
    position: 0,
    favorite: false,
  };
}

async function parsePdf(name: string, bytes: Uint8Array, options: PdfImportSettings, withPictures: boolean): Promise<WorkerParsedBook> {
  const pdfjs = await import('pdfjs-dist');
  pdfjs.GlobalWorkerOptions.workerSrc = new URL('pdfjs-dist/build/pdf.worker.min.mjs', import.meta.url).href;
  const task = pdfjs.getDocument({ data: bytes, useSystemFonts: true });
  const pdf = await task.promise;
  try {
    if (pdf.numPages > 3000) throw new Error('PDF exceeds the 3,000-page import limit.');
    const rawPages: PdfLine[][] = [];
    const ocrPages: number[] = [];
    const pictures: (PagePictures | undefined)[] = [];
    const mode = options.extractionMode ?? 'auto';
    for (let n = 1; n <= pdf.numPages; n++) {
      if (n < options.startPage || (options.endPage && n > options.endPage)) {
        rawPages.push([]);
        continue;
      }
      const page = await pdf.getPage(n);
      const view = page.getViewport({ scale: 1 });
      const lines = extractPdfLines((await page.getTextContent()).items, view.width, view.height, options);
      // Slow, because the pictures are read for it: only when asked, never while a book is added.
      if (withPictures) pictures[n - 1] = await textPictures(page, lines).catch(() => undefined);
      page.cleanup();
      rawPages.push(lines);
      const letters = lines.reduce((sum, line) => sum + line.text.replace(/\s/g, '').length, 0);
      if (mode === 'ocr' || (mode === 'auto' && letters < 24)) ocrPages.push(n);
    }
    const outline: Outline = [];
    type Node = { title: string; dest: string | unknown[] | null; items: Node[] };
    const walk = async (nodes: Node[], level: number) => {
      for (const node of nodes) {
        if (outline.length > 2000 || level > 6) return;
        const target = typeof node.dest === 'string' ? await pdf.getDestination(node.dest) : node.dest;
        const ref = target?.[0];
        const page =
          typeof ref === 'number' ? ref : ref ? await pdf.getPageIndex(ref as never).catch(() => -1) : -1;
        if (page >= 0 && node.title.trim()) outline.push([node.title, page, level]);
        await walk(node.items ?? [], level + 1);
      }
    };
    await walk(((await pdf.getOutline().catch(() => null)) ?? []) as Node[], 1);
    const about = ((await pdf.getMetadata().catch(() => null))?.info ?? {}) as { Title?: string; Author?: string };
    // Many PDFs carry the name of the program or the draft file as their title.
    const named = about.Title?.trim() ?? '';
    const title = named.length > 3 && !/\.\w{2,5}$|^(microsoft|untitled|document\d*|slide)/i.test(named) ? named : nameTitle(name);
    return {
      ...buildPdfBook(title, about.Author?.trim() ?? '', rawPages, outline, options, pictures),
      rawPages,
      outline,
      ocrPages: ocrPages.length ? ocrPages : undefined,
    };
  } finally {
    await task.destroy();
  }
}

export function readText(bytes: Uint8Array, encoding: PdfImportSettings['textEncoding'] = 'auto') {
  if (encoding && encoding !== 'auto') return new TextDecoder(encoding, { fatal: true }).decode(bytes);
  if (bytes[0] === 0xff && bytes[1] === 0xfe) return new TextDecoder('utf-16le', { fatal: true }).decode(bytes);
  if (bytes[0] === 0xfe && bytes[1] === 0xff) return new TextDecoder('utf-16be', { fatal: true }).decode(bytes);
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(bytes);
  } catch {
    const text = new TextDecoder('windows-1252').decode(bytes);
    // eslint-disable-next-line no-control-regex
    if (/[\0-\x08]/.test(text)) throw new Error('This does not look like a text file.');
    return text;
  }
}

export async function parseBook(
  name: string,
  bytes: Uint8Array,
  options: PdfImportSettings = defaultSettings.pdfImport,
  pictures = false,
): Promise<WorkerParsedBook> {
  if (bytes.length > FILE_LIMIT) throw new Error('Please choose a book smaller than 64 MB.');
  const format = name.split('.').pop()?.toLowerCase() ?? '';
  const title = nameTitle(name);
  if (format === 'epub') return book(readEpub(bytes), format, title);
  if (format === 'docx') return book(readDocx(bytes), format, title);
  if (format === 'pptx') return book(readPptx(bytes), format, title);
  if (format === 'pdf') return parsePdf(name, bytes, options, pictures);
  if (TEXT_FORMATS.includes(format)) {
    const text = readText(bytes, options.textEncoding);
    const out: Writer = format === 'md' ? writeMarkdown(text) : format === 'csv' ? writeCsv(text) : writeText(text);
    const top = out.blocks[0];
    const first = format === 'md' && top?.t === 'h' && top.l === 1 ? out.chunks.slice(top.s, top.e).join(' ').slice(0, 200) : '';
    return book(out.finish(first, ''), format, title);
  }
  throw new Error('Choose an EPUB, PDF, Word, PowerPoint, text, Markdown, CSV, web page or picture file.');
}
