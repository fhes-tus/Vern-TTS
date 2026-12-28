import { expect, it } from 'vitest';
import { pageLook } from '../reader/dark-page';
import { collect, drawnFigures, pictureAddress, readAddress, type Box, type Ink } from './pdf-pictures';
import { writePdf, type PdfLine } from './pdf';

const OPS = { save: 10, restore: 11, transform: 12, setGState: 9, clip: 29, endPath: 28, stroke: 20, paintFormXObjectBegin: 74, paintFormXObjectEnd: 75, paintImageXObject: 85, constructPath: 91 };
const flip = [1, 0, 0, -1, 0, 800]; // A PDF counts from the bottom.
const line = (text: string, y: number): PdfLine => ({ text, x: 50, end: 540, y, h: 11, left: 50, right: 550 });

it('finds a picture where the page shows it, inside its window and not when it is faint', () => {
  const path = new Float32Array([0, 0, 0, 1, 10, 10]);
  const found = collect(
    [10, 12, 85, 11, 10, 29, 91, 12, 85, 11, 9, 12, 85],
    [null, [200, 0, 0, 100, 50, 600], ['a', 900, 450], null, null, null, [28, [path], [0, 0, 100, 100]], [200, 0, 0, 200, 0, 0], ['b', 90, 90], null, [[['ca', 0.2]]], [200, 0, 0, 100, 50, 600], ['c', 900, 450]],
    OPS, flip, 600, 800,
  );
  expect(found.pictures.map((one) => one.box)).toEqual([[50, 100, 250, 200], [0, 700, 100, 800]]);
  expect(found.ink).toEqual([]);
});
it('puts a picture between the paragraphs it stands between', () => {
  const page = [line('The first paragraph ends here.', 100), line('The second paragraph begins under it.', 400)];
  const out = writePdf([page], [], true, [{ width: 600, height: 800, boxes: [[100, 120, 400, 360]] }]);
  expect(out.blocks.map((block) => block.t)).toEqual(['p', 'img', 'p']);
  const picture = out.blocks[1] as { src: string; s: number; w: number };
  expect([picture.s, picture.w]).toEqual([1, 400]);
  expect(readAddress(picture.src)).toEqual({ page: 0, box: [0.1667, 0.15, 0.6667, 0.45] });
  expect(readAddress('image1.png')).toBeNull();
  expect(pictureAddress(2, [0, 0, 1, 1], 1, 1)).toBe('pdf:2:0.0000,0.0000,1.0000,1.0000');
});
it('takes a chart with its labels, and leaves tables and text alone', () => {
  const strokes: Ink[] = Array.from({ length: 30 }, (_, n) => ({ box: [100 + n * 8, 200, 104 + n * 8, 380] as Box, ruled: n > 3 }));
  expect(drawnFigures(strokes, [[60, 280, 98, 292]], 600, 800)).toEqual([[56, 196, 340, 384]]);
  expect(drawnFigures(strokes.map((one) => ({ ...one, ruled: true })), [], 600, 800)).toEqual([]);
});
it('turns paper dark, leaves its pictures, and lets a dark page be', () => {
  const page = (shade: number) => new Uint8Array(48 * 60 * 4).fill(shade);
  expect(pageLook(page(255), 48, 60, [[0.1, 0.1, 0.5, 0.4]])).toEqual({ turned: true, dimmed: false, pictures: [[0.1, 0.1, 0.5, 0.4]] });
  expect(pageLook(page(20), 48, 60, []).turned).toBe(false);
  const photo = page(255).map((_, n) => [240, 120, 40, 255][n % 4]);
  expect(pageLook(photo, 48, 60, [[0, 0, 1, 1]])).toEqual({ turned: false, dimmed: true, pictures: [] });
});
