// Shared bounds and pixel helpers for offline OCR. Windows OCR rejects images
// larger than 2600 px on either side, so stay safely below that limit.
export const MAX_OCR_DIMENSION = 2560;
export const MAX_OCR_PIXELS = 4_000_000;
// Each OCR page costs a native recognition pass; keep one import bounded.
export const MAX_OCR_PAGES = 400;

export type OcrCrop = {
  cropTopPercent?: number;
  cropBottomPercent?: number;
  cropLeftPercent?: number;
  cropRightPercent?: number;
};

export type GrayImage = { width: number; height: number; gray: Uint8Array };

/** Scale factor (≤ max) that keeps a source inside the OCR dimension and pixel limits. */
export function ocrScale(width: number, height: number, max = 1): number {
  if (!(width > 0 && height > 0) || !Number.isFinite(width * height)) return 0;
  return Math.min(
    max,
    MAX_OCR_DIMENSION / Math.max(width, height),
    Math.sqrt(MAX_OCR_PIXELS / (width * height)),
  );
}

const percent = (value: number | undefined) =>
  Number.isFinite(value) ? Math.min(45, Math.max(0, value as number)) : 0;

/** Pixel rectangle left after trimming the configured page margins. */
export function cropRect(width: number, height: number, crop: OcrCrop) {
  const left = Math.floor((percent(crop.cropLeftPercent) / 100) * width);
  const top = Math.floor((percent(crop.cropTopPercent) / 100) * height);
  const right = Math.ceil(width - (percent(crop.cropRightPercent) / 100) * width);
  const bottom = Math.ceil(height - (percent(crop.cropBottomPercent) / 100) * height);
  return {
    left,
    top,
    width: Math.max(1, Math.min(width - left, right - left)),
    height: Math.max(1, Math.min(height - top, bottom - top)),
  };
}

/** RGBA (already composited on white) to 8-bit luminance, as Windows OCR's Gray8 expects. */
export function rgbaToGray(rgba: Uint8ClampedArray | Uint8Array): Uint8Array {
  const gray = new Uint8Array(rgba.length >> 2);
  for (let i = 0, p = 0; p < gray.length; i += 4, p++) {
    gray[p] = (rgba[i] * 77 + rgba[i + 1] * 150 + rgba[i + 2] * 29) >> 8;
  }
  return gray;
}
