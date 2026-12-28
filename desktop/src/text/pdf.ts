import type { PdfImportSettings } from '../types';
import { Writer, type TocEntry } from './model';
import { pictureAddress, type Box } from './pdf-pictures';
import { numberedLevel, placeTitle, printedContents, promote, tidy, titleLevel, usefulBookmarks } from './outline';

/** A line of a PDF page. Lines read by OCR have no place, only text. */
export type PdfLine = { text: string; x: number; end: number; y: number; h: number; left: number; right: number };

export type PdfTextRun = {
  str: string;
  x: number;
  y: number;
  width: number;
  height: number;
};

type VisualLine = {
  y: number;
  minX: number;
  maxX: number;
  height: number;
  text: string;
  runs: PdfTextRun[];
};

const LINK_TOKEN =
  /(?:https?:\/\/|www\.)[^\s<>]+|[^\s<>]+@[^\s<>]+|\b(?:[a-z0-9-]+\.)+(?:com|org|net|edu|gov|io|dev|uk)\b/i;

export function repairPdfSpacing(text: string): string {
  const dotted =
    /\b[\p{L}\p{M}]{2,}(?:[’'-][\p{L}\p{M}]+)*(?:[ \t]*(?:\n[ \t]*)?[.\u00b7][ \t]*(?:\n[ \t]*)?[\p{L}\p{M}]{2,}(?:[’'-][\p{L}\p{M}]+)*){4,96}/gu;
  return text.replace(dotted, (phrase) => {
    if (LINK_TOKEN.test(phrase)) return phrase;
    return phrase.replace(/[ \t]*(\n)?[ \t]*[.\u00b7][ \t]*(\n)?[ \t]*/g, (_, a, b) =>
      a || b ? '\n' : ' ',
    );
  });
}

function joinRuns(runs: PdfTextRun[]): string {
  const sorted = [...runs].sort((a, b) => a.x - b.x);
  let out = '';
  for (let i = 0; i < sorted.length; i++) {
    const run = sorted[i];
    const prev = sorted[i - 1];
    if (
      prev &&
      out &&
      !out.endsWith(' ') &&
      !run.str.startsWith(' ') &&
      run.x - (prev.x + prev.width) > Math.max(1.2, run.height * 0.16)
    ) {
      out += ' ';
    }
    out += run.str;
  }
  return out.trim();
}

function groupIntoVisualLines(runs: PdfTextRun[]): VisualLine[] {
  const ordered = [...runs]
    .filter((r) => r.str.trim().length > 0)
    .sort((a, b) => a.y - b.y || a.x - b.x);
  const rows: PdfTextRun[][] = [];
  for (const run of ordered) {
    const last = rows.at(-1);
    const tol = Math.max(2, Math.min(run.height || 10, last?.[0]?.height || 10) * 0.45);
    if (last && Math.abs(last[0].y - run.y) <= tol) {
      last.push(run);
    } else {
      rows.push([run]);
    }
  }
  return rows
    .map((row) => {
      const sorted = [...row].sort((a, b) => a.x - b.x);
      return {
        y: row.reduce((s, r) => s + r.y, 0) / row.length,
        minX: Math.min(...sorted.map((r) => r.x)),
        maxX: Math.max(...sorted.map((r) => r.x + Math.max(0, r.width))),
        height: Math.max(4, sorted[Math.floor(sorted.length / 2)].height || 10),
        text: joinRuns(sorted),
        runs: sorted,
      };
    })
    .filter((line) => line.text.length > 0);
}

function detectColumnSplit(
  lines: VisualLine[],
  minX: number,
  maxX: number,
): {
  splitX: number;
  topY: number;
  bottomY: number;
} | null {
  const width = maxX - minX;
  if (width <= 20 || lines.length < 6) return null;
  const segments = lines.flatMap((line) => {
    const segs: { minX: number; maxX: number; y: number; height: number }[] = [];
    let current: PdfTextRun[] = [];
    const gapThreshold = Math.max(8, line.height * 1.4);
    for (const run of line.runs) {
      const prev = current.at(-1);
      if (prev && run.x - (prev.x + prev.width) > gapThreshold) {
        segs.push({
          minX: current[0].x,
          maxX: Math.max(...current.map((r) => r.x + r.width)),
          y: line.y,
          height: line.height,
        });
        current = [run];
      } else {
        current.push(run);
      }
    }
    if (current.length) {
      segs.push({
        minX: current[0].x,
        maxX: Math.max(...current.map((r) => r.x + r.width)),
        y: line.y,
        height: line.height,
      });
    }
    return segs;
  });
  const body = segments.filter((s) => s.maxX - s.minX >= width * 0.1);
  if (body.length < 6) return null;
  const edges = Array.from(new Set(body.flatMap((s) => [s.minX, s.maxX]))).sort((a, b) => a - b);
  let best: { splitX: number; topY: number; bottomY: number; score: number } | null = null;
  for (let i = 0; i < edges.length - 1; i++) {
    const split = (edges[i] + edges[i + 1]) / 2;
    if (split < minX + width * 0.25 || split > minX + width * 0.75) continue;
    const left = body.filter((s) => s.maxX <= split - 3);
    const right = body.filter((s) => s.minX >= split + 3);
    if (left.length < 3 || right.length < 3) continue;
    const crossing = body.length - left.length - right.length;
    if (crossing > Math.max(2, Math.floor(body.length / 5))) continue;
    const gutter = Math.min(...right.map((s) => s.minX)) - Math.max(...left.map((s) => s.maxX));
    if (gutter < Math.max(8, width * 0.012)) continue;
    const leftTop = Math.min(...left.map((s) => s.y));
    const leftBottom = Math.max(...left.map((s) => s.y));
    const rightTop = Math.min(...right.map((s) => s.y));
    const rightBottom = Math.max(...right.map((s) => s.y));
    const lineHeight = body[Math.floor(body.length / 2)].height;
    if (Math.min(leftBottom, rightBottom) - Math.max(leftTop, rightTop) < lineHeight * 2) continue;
    const pairedRows = left.filter((l) =>
      right.some((r) => Math.abs(l.y - r.y) <= lineHeight),
    ).length;
    const score =
      Math.min(left.length, right.length) * 4 +
      pairedRows * 2 +
      left.length +
      right.length -
      crossing * 8;
    if (!best || score > best.score) {
      best = {
        splitX: split,
        topY: Math.min(leftTop, rightTop) - lineHeight,
        bottomY: Math.max(leftBottom, rightBottom) + lineHeight,
        score,
      };
    }
  }
  return best ? { splitX: best.splitX, topY: best.topY, bottomY: best.bottomY } : null;
}

export function extractPdfLines(
  items: readonly unknown[],
  pageWidth: number,
  pageHeight: number,
  options: Partial<PdfImportSettings> = {},
): PdfLine[] {
  const cropTop = ((options.cropTopPercent ?? 0) / 100) * pageHeight;
  const cropBottom = pageHeight - ((options.cropBottomPercent ?? 0) / 100) * pageHeight;
  const cropLeft = ((options.cropLeftPercent ?? 0) / 100) * pageWidth;
  const cropRight = pageWidth - ((options.cropRightPercent ?? 0) / 100) * pageWidth;
  const runs: PdfTextRun[] = [];
  // A stamp up the side of a page would land in the middle of a sentence; a page that is all sideways is read.
  const sideways = (raw: unknown) => {
    const at = (raw as { transform?: number[] }).transform;
    return !!at && Math.abs(at[1]) > Math.abs(at[0]);
  };
  const letters = (some: readonly unknown[]) => some.reduce<number>((sum, raw) => sum + ((raw as { str?: string }).str?.length ?? 0), 0);
  const turned = items.filter(sideways);
  const skipTurned = letters(turned) < letters(items) * 0.2;
  for (const raw of items) {
    if (skipTurned && raw && typeof raw === 'object' && sideways(raw)) continue;
    if (!raw || typeof raw !== 'object' || !('str' in raw)) continue;
    const item = raw as { str: string; transform?: number[]; width?: number; height?: number };
    if (!item.transform || item.transform.length < 6) continue;
    const x = item.transform[4];
    const y = pageHeight - item.transform[5];
    const width = item.width ?? 0;
    const height = item.height || Math.abs(item.transform[3]) || 10;
    const middle = x + width / 2;
    if (middle < cropLeft || middle > cropRight || y < cropTop || y > cropBottom) continue;
    runs.push({ str: item.str, x, y, width, height });
  }
  if (!runs.length) return [];
  const lines = groupIntoVisualLines(runs);
  const columns = options.detectColumns !== false ? detectColumnSplit(lines, cropLeft, cropRight) : null;
  const group = (found: VisualLine[]): PdfLine[] => {
    const left = Math.min(...found.map((line) => line.minX));
    const right = Math.max(...found.map((line) => line.maxX));
    return found.map((line) => ({ text: line.text, x: line.minX, end: line.maxX, y: line.y, h: line.height, left, right }));
  };
  if (!columns) return group(lines);
  const part = (line: VisualLine, of: PdfTextRun[]): VisualLine => ({
    ...line,
    runs: of,
    minX: Math.min(...of.map((run) => run.x)),
    maxX: Math.max(...of.map((run) => run.x + run.width)),
    text: joinRuns(of),
  });
  const [above, first, second, below]: VisualLine[][] = [[], [], [], []];
  for (const line of lines) {
    if (line.y < columns.topY) above.push(line);
    else if (line.y > columns.bottomY) below.push(line);
    else {
      const left = line.runs.filter((run) => run.x + run.width / 2 <= columns.splitX);
      const right = line.runs.filter((run) => run.x + run.width / 2 > columns.splitX);
      if (left.length && right.length) {
        first.push(part(line, left));
        second.push(part(line, right));
      } else if (line.maxX <= columns.splitX + 8) first.push(line);
      else if (line.minX >= columns.splitX - 8) second.push(line);
      else above.push(line);
    }
  }
  return [above, first, second, below].flatMap(group);
}
export const plainLines = (text: string): PdfLine[] =>
  text.split(/\r?\n/).map((line) => ({ text: line, x: 0, end: 0, y: 0, h: 0, left: 0, right: 0 }));

/** Takes away running headers, page numbers and pages outside the range. The page count stays. */
export function cleanPdfPages(pages: PdfLine[][], options: PdfImportSettings): PdfLine[][] {
  const { startPage, endPage } = options;
  if (
    !Number.isInteger(startPage) ||
    !Number.isInteger(endPage) ||
    startPage < 1 ||
    startPage > pages.length ||
    endPage < 0 ||
    endPage > 3000 ||
    (endPage !== 0 && endPage < startPage)
  )
    throw new Error('The PDF page range is outside this document. Adjust PDF import tools in Settings.');
  const last = Math.min(endPage || pages.length, pages.length);
  const selected = pages
    .slice(startPage - 1, last)
    .map((page) => page.filter((line) => line.text.trim()));
  // The number in a running header changes from page to page, so it does not count.
  const normalize = (line?: PdfLine) => (line?.text ?? '').trim().replace(/\s+/g, ' ').replace(/^\d+ | \d+$/g, '');
  const occurrences = new Map<string, number>();
  if (options.cleanupRepeatedLines)
    for (const lines of selected) {
      if (lines.length < 3) continue;
      for (const line of new Set([normalize(lines[0]), normalize(lines.at(-1))]))
        if (line && line.length <= 160) occurrences.set(line, (occurrences.get(line) ?? 0) + 1);
    }
  // Left and right pages often carry different headers, so a third of the pages is enough in a long book.
  const often = Math.max(3, Math.ceil(selected.length * (selected.length > 20 ? 0.3 : 0.6)));
  return pages.map((_, index) => {
    if (index < startPage - 1 || index >= last) return [];
    const lines = selected[index - startPage + 1];
    return lines
      .filter((line, n) => {
        const [first, final] = [n === 0, n === lines.length - 1];
        const cleaned = line.text.trim().replace(/\s+/g, ' ');
        const removable = lines.length >= 3 && cleaned.length <= 60;
        if (options.removeTopPageNoise && first && removable) return false;
        if (options.removeBottomPageNoise && final && removable) return false;
        if (
          options.removePageNumbers &&
          /^(?:page\s+|p\.\s*)?[-–—\s]*\d{1,5}[-–—\s]*(?:\s*(?:of|\/)\s*\d{1,5})?$/i.test(cleaned)
        )
          return false;
        return !((first || final) && lines.length >= 3 && (occurrences.get(normalize(line)) ?? 0) >= often);
      })
      .map((line) => ({ ...line, text: repairPdfSpacing(line.text) }));
  });
}

const middle = (values: number[]) => values.sort((a, b) => a - b)[values.length >> 1] ?? 0;
const BULLET = /^\s*([•▪■●◦‣∙·*–-]|\(?\d{1,3}[.)]|\(?[a-z][.)])\s+(?=\S)/;

/** Puts lines back into paragraphs by the space between them, their indents and their sizes. */
export type PagePictures = { width: number; height: number; boxes: Box[] };
export function writePdf(pages: PdfLine[][], outline: [title: string, page: number, level: number][], repair = true, pictures: (PagePictures | undefined)[] = []) {
  const out = new Writer();
  const marked = usefulBookmarks(outline, pages.length);
  const printed = printedContents(pages);
  const contents = marked.length ? marked : printed.outline;
  const body = middle(pages.flatMap((page) => page.flatMap((line) => (line.h ? Array(Math.ceil(line.text.length / 20)).fill(line.h) : []))) as number[]);
  const spacing =
    middle(
      pages.flatMap((page) =>
        page.slice(1).flatMap((line, n) => {
          const gap = line.y - page[n].y;
          return line.h && gap > 2 && gap < line.h * 3.2 ? [gap] : [];
        }),
      ),
    ) || body * 1.25;
  /** Heading levels by the size of the letters, by the sentence they begin at. */
  const sizes = new Map<number, number>();
  type Open = { kind: 'p' | 'li' | 'h'; text: string; h: number; level: number; size: number; mark?: string; center: boolean; pages: number };
  let open: Open | null = null;
  let waiting = 0; // Pages that begin inside a paragraph which is still open.
  let shown: (() => void)[] = []; // Pictures wait for the end of the paragraph they stand in.
  const flush = () => {
    if (!open) return drawn();
    if (open.size) sizes.set(out.chunks.length, open.size);
    out.text(open.kind, open.text, {
      ...(open.kind === 'h' ? { l: open.level } : open.kind === 'li' ? { l: 1, m: open.mark } : {}),
      ...(open.center && open.kind === 'h' ? { a: 'c' as const } : {}),
    });
    open = null;
    for (; waiting; waiting--) out.page();
    drawn();
  };
  const drawn = () => {
    shown.forEach((one) => one());
    shown = [];
  };
  /** Titles in letters as large as the text: they stand alone, with space around them, and do not fill the line. */
  const titleOf = (page: PdfLine[], at: number) => {
    const line = page[at];
    if (!line.h || contents.length || printed.pages.has(pages.indexOf(page))) return 0;
    const above = page[at - 1];
    const below = page[at + 1];
    const alone = !above || line.y < above.y || line.y - above.y > spacing * 1.3;
    if (!alone || line.end > line.right - (line.right - line.left) * 0.08) return 0;
    const words = titleLevel(line.text);
    const depth = words ? 0 : numberedLevel(line.text);
    // The next item right under it makes it a list, not a section.
    if (depth && below && numberedLevel(below.text) && below.y - line.y < spacing * 1.3) return 0;
    return words || (depth && depth + 1);
  };
  const levelOf = (line: PdfLine) => {
    if (!line.h || !body || line.text.length > 140) return 0;
    const ratio = line.h / body;
    if (ratio >= 1.7) return 1;
    if (ratio >= 1.35) return 2;
    if (ratio >= 1.13) return 3;
    return 0;
  };
  for (const [number, page] of pages.entries()) {
    const before = page[0] && open && levelOf(page[0]) === 0 && titleOf(page, 0) === 0 && !/[.!?:;"”’)\]]\s*$/.test((open as Open).text);
    if (open && before && (open as Open).kind !== 'h') waiting++;
    else {
      flush();
      out.page();
    }
    let previous: PdfLine | null = null;
    // Each picture stands before the first line under it in its own column.
    const { width = 1, height = 1, boxes = [] } = pictures[number] ?? {};
    const under = boxes.map(([left, top, right]) => {
      const found = page.findIndex((line) => line.h && line.y > top + 4 && line.left < (left + right) / 2 && line.right > (left + right) / 2);
      return found < 0 ? page.length : found;
    });
    const pass = (place: number) => boxes.forEach((box, n) => {
      const [w, h] = [box[2] - box[0], box[3] - box[1]].map((one) => Math.round((one * 4) / 3)); // Points to pixels.
      if (under[n] === place) shown.push(() => out.image(pictureAddress(number, box, width, height), '', { w, h }));
    });
    for (const [at, line] of page.entries()) {
      pass(at);
      const own = titleOf(page, at);
      const size = levelOf(line);
      const level = size || own;
      const bullet = !level ? BULLET.exec(line.text) : null;
      const now: Open | null = open;
      let starts = !now;
      if (now) {
        const ended = /[.!?:;"”’)\]]\s*$/.test(now.text);
        if (!line.h) {
          // Text without places: an empty line, or a short finished line, ends a paragraph.
          starts = !line.text.trim() || (ended && !!previous && previous.text.length < 45);
        } else if (previous) {
          const gap = line.y - previous.y;
          const width = line.right - line.left;
          const indent = line.x - line.left;
          const sameColumn = gap > 0;
          starts =
            (sameColumn && gap > spacing * 1.45) ||
            level !== (now.kind === 'h' ? now.level : 0) ||
            own > 0 ||
            (sameColumn && now.kind !== 'li' && indent > line.h * 0.8 && indent < width * 0.25 && previous.x - previous.left < line.h * 0.5) ||
            (ended && previous.end < previous.right - width * 0.12) ||
            (!sameColumn && ended);
        } else starts = false;
        if (bullet && (starts || now.kind === 'li' || /[.:;]\s*$/.test(now.text))) starts = true;
      }
      const text = line.text.trim();
      previous = line;
      if (!text) {
        flush();
        continue;
      }
      if (starts) {
        flush();
        const gapLeft = line.x - line.left;
        const gapRight = line.right - line.end;
        open = {
          kind: level ? 'h' : bullet ? 'li' : 'p',
          level,
          h: line.h,
          size,
          text: bullet ? text.slice(bullet[0].trimStart().length) : text,
          mark: bullet ? (/[a-z0-9]/i.test(bullet[1]) ? bullet[1] : '•') : undefined,
          center: gapLeft > 12 && Math.abs(gapLeft - gapRight) < (line.right - line.left) * 0.08,
          pages: 0,
        };
      } else if (repair && /\p{L}[-\u00ad\u2010]$/u.test(now!.text) && /^\p{Ll}/u.test(text))
        now!.text = now!.text.replace(/[-\u00ad\u2010]$/, '') + text;
      else now!.text += ` ${text}`;
    }
    pass(page.length);
  }
  flush();
  const count = out.chunks.length;
  if (contents.length) {
    // A bookmark or a printed list names a page; the title on that page is the exact place.
    out.toc = contents
      .filter(([, page]) => page < out.pageStarts.length)
      .map(([title, page, level]): TocEntry => {
        const [from, to] = [out.pageStarts[page], out.pageStarts[page + 1] ?? count];
        return [title, Math.min(placeTitle(out, title, from, to, level), Math.max(0, count - 1)), level];
      })
      .sort((a, b) => a[1] - b[1]);
    tidy(out, true);
    return out;
  }
  promote(out);
  // Chapters named by words rank above smaller titles inside them, whatever their size is on the page.
  const chapters = out.toc.filter(([title, at]) => titleLevel(title) === 2 && sizes.has(at));
  const chapter = Math.min(...chapters.map(([, at]) => sizes.get(at)!));
  if (chapters.length > 1)
    for (const entry of out.toc) entry[2] = titleLevel(entry[0]) || (sizes.has(entry[1]) ? Math.max(2, 2 + sizes.get(entry[1])! - chapter) : entry[2]);
  // Size alone finds too much in some files, such as forms; a contents list of hundreds is no help.
  if (out.toc.length > Math.max(60, pages.length * 2)) out.toc = out.toc.filter((entry) => entry[2] === 1 || titleLevel(entry[0]));
  tidy(out);
  return out;
}
