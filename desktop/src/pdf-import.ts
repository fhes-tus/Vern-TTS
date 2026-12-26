import type { PdfImportSettings } from './types';

export type PdfTextRun = {
  str: string;
  x: number;
  y: number;
  width: number;
  height: number;
  hasEOL?: boolean;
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

export function extractPdfPageText(
  items: readonly unknown[],
  pageWidth: number,
  pageHeight: number,
  options: Partial<PdfImportSettings> = {},
): string {
  const cropTop = ((options.cropTopPercent ?? 0) / 100) * pageHeight;
  const cropBottom = pageHeight - ((options.cropBottomPercent ?? 0) / 100) * pageHeight;
  const cropLeft = ((options.cropLeftPercent ?? 0) / 100) * pageWidth;
  const cropRight = pageWidth - ((options.cropRightPercent ?? 0) / 100) * pageWidth;

  const runs: PdfTextRun[] = [];
  for (const raw of items) {
    if (!raw || typeof raw !== 'object' || !('str' in raw)) continue;
    const item = raw as {
      str: string;
      transform?: number[];
      width?: number;
      height?: number;
      hasEOL?: boolean;
    };
    const transform = item.transform;
    if (!transform || transform.length < 6) {
      if (item.str)
        runs.push({
          str: item.str,
          x: 0,
          y: runs.length * 12,
          width: 10,
          height: 10,
          hasEOL: item.hasEOL,
        });
      continue;
    }
    const x = transform[4];
    const y = pageHeight > 0 ? pageHeight - transform[5] : -transform[5];
    const width = item.width ?? 0;
    const height = item.height || Math.abs(transform[3]) || 10;
    if (pageWidth > 0 && pageHeight > 0) {
      const centerX = x + width / 2;
      if (centerX < cropLeft || centerX > cropRight || y < cropTop || y > cropBottom) continue;
    }
    runs.push({ str: item.str, x, y, width, height, hasEOL: item.hasEOL });
  }
  if (!runs.length) return '';

  const lines = groupIntoVisualLines(runs);
  if (options.detectColumns !== false && pageWidth > 0 && pageHeight > 0) {
    const layout = detectColumnSplit(lines, cropLeft, cropRight);
    if (layout) {
      const headers: string[] = [];
      const leftCol: string[] = [];
      const rightCol: string[] = [];
      const footers: string[] = [];
      for (const line of lines) {
        if (line.y < layout.topY) {
          headers.push(line.text);
        } else if (line.y > layout.bottomY) {
          footers.push(line.text);
        } else {
          const leftRuns = line.runs.filter((r) => r.x + r.width / 2 <= layout.splitX);
          const rightRuns = line.runs.filter((r) => r.x + r.width / 2 > layout.splitX);
          if (leftRuns.length && rightRuns.length) {
            leftCol.push(joinRuns(leftRuns));
            rightCol.push(joinRuns(rightRuns));
          } else if (line.maxX <= layout.splitX + 8) {
            leftCol.push(line.text);
          } else if (line.minX >= layout.splitX - 8) {
            rightCol.push(line.text);
          } else {
            headers.push(line.text);
          }
        }
      }
      return [...headers, ...leftCol, ...rightCol, ...footers].filter(Boolean).join('\n');
    }
  }
  return lines.map((l) => l.text).join('\n');
}

export function cleanPdfPages(pages: string[], options: PdfImportSettings): string[] {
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
    throw new Error(
      'The PDF page range is outside this document. Adjust PDF import tools in Settings.',
    );
  const last = Math.min(endPage || pages.length, pages.length);
  const selected = pages
    .slice(startPage - 1, last)
    .map((page) => repairPdfSpacing(page.replace(/\r\n?/g, '\n')).split('\n'));
  const normalize = (line: string) => line.trim().replace(/\s+/g, ' ');
  const occurrences = new Map<string, number>();
  if (options.cleanupRepeatedLines)
    for (const lines of selected) {
      if (lines.length < 3) continue;
      for (const line of new Set([normalize(lines[0]), normalize(lines.at(-1) ?? '')])) {
        if (line && line.length <= 160) occurrences.set(line, (occurrences.get(line) ?? 0) + 1);
      }
    }
  return pages.map((_, index) => {
    if (index < startPage - 1 || index >= last) return '';
    const lines = selected[index - startPage + 1];
    let text = lines
      .filter((line, n) => {
        const isFirst = n === 0;
        const isLast = n === lines.length - 1;
        const edge = isFirst || isLast;
        const cleaned = normalize(line);
        if (!cleaned) return true;
        if (options.removeTopPageNoise && isFirst && lines.length >= 3 && cleaned.length <= 60) {
          return false;
        }
        if (options.removeBottomPageNoise && isLast && lines.length >= 3 && cleaned.length <= 60) {
          return false;
        }
        if (
          options.removePageNumbers &&
          /^(?:page\s+|p\.\s*)?\d{1,5}(?:\s*(?:of|\/)\s*\d{1,5})?$/i.test(cleaned)
        )
          return false;
        return !(
          edge &&
          lines.length >= 3 &&
          (occurrences.get(cleaned) ?? 0) >= Math.max(3, Math.ceil(selected.length * 0.6))
        );
      })
      .join('\n');
    if (options.repairHyphenation) text = text.replace(/(\p{L})-\s*\n\s*(?=\p{L})/gu, '$1');
    return text;
  });
}
