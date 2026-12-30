// Where the pictures of a PDF page are. Follows Vern for Android (PdfIllustrationExtractor, PdfDrawnFigures, PdfPicturePlaces).
import type { PDFPageProxy } from 'pdfjs-dist';
import type { PdfLine } from './pdf';

export type Box = [left: number, top: number, right: number, bottom: number];
/** One drawn path. `ruled`: it has only level and upright lines, as tables do. */
export type Ink = { box: Box; ruled: boolean };
type Matrix = readonly number[];
type Found = { pictures: { box: Box; pixels: number; least: number }[]; ink: Ink[] };

const times = (a: Matrix, b: Matrix): Matrix => [
  a[0] * b[0] + a[2] * b[1], a[1] * b[0] + a[3] * b[1],
  a[0] * b[2] + a[2] * b[3], a[1] * b[2] + a[3] * b[3],
  a[0] * b[4] + a[2] * b[5] + a[4], a[1] * b[4] + a[3] * b[5] + a[5],
];
function place(m: Matrix, [left, top, right, bottom]: Box): Box {
  const corners = [[left, top], [right, top], [left, bottom], [right, bottom]].map(([x, y]) => [m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5]]);
  const [xs, ys] = [corners.map(([x]) => x), corners.map(([, y]) => y)];
  return [Math.min(...xs), Math.min(...ys), Math.max(...xs), Math.max(...ys)];
}
const within = (a: Box, b: Box): Box => [Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.min(a[2], b[2]), Math.min(a[3], b[3])];

/** Pictures and drawn lines as the page shows them, in points from its top left. */
export async function drawnOn(page: PDFPageProxy): Promise<Found & { width: number; height: number }> {
  const { OPS } = await import('pdfjs-dist');
  const view = page.getViewport({ scale: 1 });
  const { fnArray, argsArray } = await page.getOperatorList();
  return { ...collect(fnArray, argsArray, OPS, view.transform, view.width, view.height), width: view.width, height: view.height };
}
// eslint-disable-next-line @typescript-eslint/no-explicit-any -- pdf.js gives every instruction its own arguments.
export function collect(names: number[], args: any[], OPS: Record<string, number>, start: Matrix, width: number, height: number): Found {
  const found: Found = { pictures: [], ink: [] };
  let now = { m: start, clip: [0, 0, width, height] as Box, clear: 1 };
  const kept: (typeof now)[] = [];
  let clips = false;
  const picture = (m: Matrix, wide: number, tall: number) => {
    const box = within(place(m, [0, 0, 1, 1]), now.clip);
    // A faint picture is a watermark behind the text.
    if (now.clear >= 0.5 && found.pictures.length < 400 && box[2] > box[0] && box[3] > box[1]) found.pictures.push({ box, pixels: wide * tall, least: Math.min(wide, tall) });
  };
  names.forEach((name, at) => {
    const own = args[at];
    switch (name) {
      case OPS.save: kept.push(now); break;
      case OPS.restore: now = kept.pop() ?? now; break;
      case OPS.transform: now = { ...now, m: times(now.m, own) }; break;
      case OPS.paintFormXObjectBegin:
        kept.push(now);
        if (own[0]) now = { ...now, m: times(now.m, own[0]) };
        if (own[1]) now = { ...now, clip: within(now.clip, place(now.m, [...own[1]] as Box)) };
        break;
      case OPS.paintFormXObjectEnd: now = kept.pop() ?? now; break;
      case OPS.setGState:
        for (const [key, value] of own[0]) if (key === 'ca') now = { ...now, clear: value };
        break;
      case OPS.clip: case OPS.eoClip: clips = true; break;
      // Stencils (paintImageMaskXObject) are ink in the shape of letters.
      case OPS.paintImageXObject: picture(now.m, own[1], own[2]); break;
      case OPS.paintInlineImageXObject: picture(now.m, own[0].width, own[0].height); break;
      case OPS.paintImageXObjectRepeat:
        for (let n = 0; n < own[3].length; n += 2) picture(times(now.m, [own[1], 0, 0, own[2], own[3][n], own[3][n + 1]]), 80, 80);
        break;
      case OPS.constructPath: {
        const [paint, [path], reach] = own;
        const box = reach && within(place(now.m, [...reach] as Box), now.clip);
        if (box && paint !== OPS.endPath && found.ink.length < 50_000 && box[2] >= box[0] && box[3] >= box[1]) found.ink.push({ box, ruled: isRuled(path) });
        if (box && clips) now = { ...now, clip: box };
        clips = false;
      }
    }
  });
  return found;
}
/** pdf.js writes a path as: 0 move x y, 1 line x y, 2 curve with three points, 3 curve with two, 4 close. */
function isRuled(path: ArrayLike<number>) {
  let [x, y] = [0, 0];
  for (let at = 0; at < path.length; ) {
    const kind = path[at++];
    if (kind === 2 || kind === 3) return false;
    if (kind === 4) continue;
    const [a, b] = [path[at++], path[at++]];
    if (kind === 1 && Math.abs(a - x) > 0.5 && Math.abs(b - y) > 0.5) return false;
    [x, y] = [a, b];
  }
  return true;
}

const NEAR = 12;
const area = ([left, top, right, bottom]: Box) => (right - left) * (bottom - top);
/** Charts and drawings that are drawn with lines and so are no pictures in the file. */
export function drawnFigures(ink: Ink[], words: Box[], width: number, height: number): Box[] {
  const page = width * height;
  // The page's own frame or ground would join everything that stands on it.
  const drawn = ink.filter((one) => area(one.box) < page * 0.8);
  if (drawn.filter((one) => !one.ruled).length < 2) return [];
  return groups(drawn, width, height).flatMap((group) => {
    if (group.length < 20 || group.filter((one) => !one.ruled).length < 2) return [];
    let [left, top, right, bottom] = group.reduce<Box>((all, { box }) => [Math.min(all[0], box[0]), Math.min(all[1], box[1]), Math.max(all[2], box[2]), Math.max(all[3], box[3])], [Infinity, Infinity, -Infinity, -Infinity]);
    const whole = area([left, top, right, bottom]);
    if (whole < page * 0.03 || whole > page * 0.8) return [];
    // A line as wide as the text is text; the short ones are the figure's own labels.
    const covered = words
      .filter((word) => word[2] > left && word[0] < right && word[3] > top && word[1] < bottom && word[2] - word[0] > (right - left) * 0.5)
      .reduce((sum, word) => sum + (Math.min(word[2], right) - Math.max(word[0], left)) * (word[3] - word[1]) * 1.3, 0);
    if (covered > whole / 3) return [];
    for (const word of words)
      if (word[2] - word[0] < (right - left) * 0.7 && word[2] > left - 6 && word[0] < right + 6 && word[3] > top - 6 && word[1] < bottom + 6)
        [left, top, right, bottom] = [Math.min(left, word[0]), Math.min(top, word[1]), Math.max(right, word[2]), Math.max(bottom, word[3])];
    return [within([left - 4, top - 4, right + 4, bottom + 4], [0, 0, width, height])];
  });
}
/** Paths closer than NEAR belong together. They meet in the squares of a grid, so many paths cost no more than few. */
function groups(ink: Ink[], width: number, height: number): Ink[][] {
  const [columns, rows] = [Math.floor(width / NEAR) + 1, Math.floor(height / NEAR) + 1];
  const parent = Array.from({ length: columns * rows }, (_, n) => n);
  const root = (at: number) => {
    while (parent[at] !== at) at = parent[at] = parent[parent[at]];
    return at;
  };
  const used = new Set<number>();
  const cell = (value: number, most: number) => Math.max(0, Math.min(most - 1, Math.floor(value / NEAR)));
  const home = ink.map(({ box: [left, top, right, bottom] }) => {
    const first = cell(top, rows) * columns + cell(left, columns);
    for (let y = cell(top, rows); y <= cell(bottom, rows); y++)
      for (let x = cell(left, columns); x <= cell(right, columns); x++) {
        used.add(y * columns + x);
        parent[root(y * columns + x)] = root(first);
      }
    return first;
  });
  for (const at of used) {
    const x = at % columns;
    if (x + 1 < columns && used.has(at + 1)) parent[root(at + 1)] = root(at);
    for (const step of [-1, 0, 1]) if (x + step >= 0 && x + step < columns && used.has(at + columns + step)) parent[root(at + columns + step)] = root(at);
  }
  const out = new Map<number, Ink[]>();
  ink.forEach((one, n) => out.set(root(home[n]), [...(out.get(root(home[n])) ?? []), one]));
  return [...out.values()];
}

/** The pictures the text shows: large enough to be one, and not a scan of the whole page under its own words. */
export async function textPictures(page: PDFPageProxy, lines: PdfLine[]) {
  const { pictures, ink, width, height } = await drawnOn(page);
  const boxes = pictures.filter(({ box, pixels, least }) =>
    least >= 80 && box[2] - box[0] >= 30 && box[3] - box[1] >= 30 &&
    !(box[2] - box[0] > width * 0.9 && box[3] - box[1] > height * 0.9 && pixels > 4_000_000),
  ).map((one) => one.box);
  const words = lines.filter((line) => line.h).map((line): Box => [line.x, line.y - line.h * 1.2, line.end, line.y + line.h * 0.3]);
  const figures = page.rotate === 0 && ink.length >= 20 ? drawnFigures(ink, words, width, height) : [];
  return { width, height, boxes: join([...boxes, ...figures], 2).slice(0, 12) };
}
/** Where a picture is, as the address of its block: the page and its place on it, from 0 to 1. */
export const pictureAddress = (page: number, [left, top, right, bottom]: Box, width: number, height: number) =>
  `pdf:${page}:${[left / width, top / height, right / width, bottom / height].map((one) => one.toFixed(4)).join()}`;
export function readAddress(src: string): { page: number; box: Box } | null {
  const found = /^pdf:(\d+):([\d.]+),([\d.]+),([\d.]+),([\d.]+)$/.exec(src);
  return found && { page: Number(found[1]), box: found.slice(2).map(Number) as Box };
}

/** Some programs save one picture as many strips. */
export function join(boxes: Box[], slack = 0.004): Box[] {
  const near = (a: number, b: number) => Math.abs(a - b) < slack;
  const out: Box[] = [];
  for (const box of [...boxes].sort((a, b) => a[1] - b[1] || a[0] - b[0])) {
    const at = out.findLastIndex((one) =>
      (near(one[0], box[0]) && near(one[2], box[2]) && box[1] <= one[3] + slack) ||
      (near(one[1], box[1]) && near(one[3], box[3]) && box[0] <= one[2] + slack && one[0] <= box[2] + slack));
    if (at < 0) out.push(box);
    else out[at] = [Math.min(out[at][0], box[0]), Math.min(out[at][1], box[1]), Math.max(out[at][2], box[2]), Math.max(out[at][3], box[3])];
  }
  return out;
}
