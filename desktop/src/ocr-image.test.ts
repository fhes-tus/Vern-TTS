import { expect, it } from 'vitest';
import { cropRect, MAX_OCR_DIMENSION, MAX_OCR_PIXELS, ocrScale, rgbaToGray } from './ocr-image';

it('keeps OCR images inside the Windows dimension and pixel limits', () => {
  expect(ocrScale(612, 792, 2)).toBe(2);
  const scale = ocrScale(4000, 3000, 1);
  expect(4000 * scale).toBeLessThanOrEqual(MAX_OCR_DIMENSION);
  expect(4000 * scale * 3000 * scale).toBeLessThanOrEqual(MAX_OCR_PIXELS + 1);
  expect(ocrScale(0, 10)).toBe(0);
  expect(ocrScale(Number.NaN, 10)).toBe(0);
});

it('crops margins by percentage and clamps out-of-range values', () => {
  expect(cropRect(1000, 2000, { cropLeftPercent: 10, cropTopPercent: 5 })).toEqual({
    left: 100,
    top: 100,
    width: 900,
    height: 1900,
  });
  const clamped = cropRect(100, 100, { cropLeftPercent: 90, cropRightPercent: -5 });
  expect(clamped.left).toBe(45);
  expect(clamped.width).toBe(55);
});

it('converts composited RGBA to luminance bytes', () => {
  const rgba = new Uint8ClampedArray([255, 255, 255, 255, 0, 0, 0, 255, 255, 0, 0, 255]);
  expect([...rgbaToGray(rgba)]).toEqual([255, 0, 76]);
});
