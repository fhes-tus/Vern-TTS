// Real pages in a dark tone, as in Vern for Android (DarkPage): the paper goes dark, pictures keep their colours,
// and a page that is dark already stays.
import { join, type Box } from '../text/pdf-pictures';

/** `turned`: light and dark change places but for `pictures`. `dimmed`: a bright photo that fills the page. */
export type PageLook = { turned: boolean; dimmed: boolean; pictures: Box[] };
const WIDE = 48;

/** `pixels` are RGBA; the boxes go from 0 to 1. */
export function pageLook(pixels: ArrayLike<number>, width: number, height: number, pictures: Box[]): PageLook {
  const covered = new Uint8Array(width * height);
  for (const [left, top, right, bottom] of pictures)
    for (let y = Math.max(0, Math.floor(top * height)); y < Math.min(height, Math.ceil(bottom * height - 0.01)); y++)
      for (let x = Math.max(0, Math.floor(left * width)); x < Math.min(width, Math.ceil(right * width - 0.01)); x++) covered[y * width + x] = 1;
  const whole = covered.reduce((sum, one) => sum + one, 0) >= covered.length * 0.9;
  const shades: number[] = [];
  let paper = 0;
  for (let n = 0; n < covered.length; n++) {
    if (covered[n] && !whole) continue;
    const [r, g, b] = [pixels[n * 4], pixels[n * 4 + 1], pixels[n * 4 + 2]];
    const light = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255;
    shades.push(light);
    if (light > 0.6 && Math.max(r, g, b) - Math.min(r, g, b) < 60) paper++;
  }
  shades.sort((a, b) => a - b);
  if ((shades[shades.length >> 1] ?? 1) < 0.35) return { turned: false, dimmed: false, pictures: [] };
  // One picture for the whole page: a scan of paper is turned like paper, a photo or a cover is not.
  if (whole) return paper >= shades.length * 0.55 ? { turned: true, dimmed: false, pictures: [] } : { turned: false, dimmed: true, pictures: [] };
  return { turned: true, dimmed: false, pictures: join(pictures).filter(([left, top, right, bottom]) => right - left >= 0.03 && bottom - top >= 0.02) };
}
export function lookOfPage(page: CanvasImageSource, ratio: number, pictures: Box[]): PageLook {
  const canvas = document.createElement('canvas');
  canvas.width = WIDE;
  canvas.height = Math.max(8, Math.min(WIDE * 4, Math.round(WIDE * ratio)));
  const context = canvas.getContext('2d', { willReadFrequently: true })!;
  context.imageSmoothingQuality = 'high';
  context.drawImage(page, 0, 0, canvas.width, canvas.height);
  return pageLook(context.getImageData(0, 0, canvas.width, canvas.height).data, canvas.width, canvas.height, pictures);
}
