// Rasterises PDF pages and images for OCR away from the UI thread. The worker
// cannot reach Tauri IPC, so it returns bounded Gray8 pixels to the caller,
// which forwards them to native Windows OCR one page at a time.
import type { PDFDocumentLoadingTask, PDFDocumentProxy } from 'pdfjs-dist';
import { CoverCanvasFactory } from './book-cover-extraction';
import { cropRect, ocrScale, rgbaToGray, type OcrCrop } from './ocr-image';

type Request =
  | { id: number; type: 'open'; bytes: Uint8Array }
  | { id: number; type: 'page'; pageNo: number; crop: OcrCrop }
  | { id: number; type: 'image'; bytes: Uint8Array };

let task: PDFDocumentLoadingTask | null = null;
let pdf: PDFDocumentProxy | null = null;

function grayFrom(canvas: OffscreenCanvas, crop: OcrCrop = {}) {
  const context = canvas.getContext('2d')!;
  const rect = cropRect(canvas.width, canvas.height, crop);
  const rgba = context.getImageData(rect.left, rect.top, rect.width, rect.height).data;
  return { width: rect.width, height: rect.height, gray: rgbaToGray(rgba) };
}

async function open(bytes: Uint8Array) {
  const pdfjs = await import('pdfjs-dist');
  pdfjs.GlobalWorkerOptions.workerSrc = new URL(
    'pdfjs-dist/build/pdf.worker.min.mjs',
    import.meta.url,
  ).href;
  const assetRoot = globalThis.location.origin;
  task = pdfjs.getDocument({
    data: bytes,
    CanvasFactory: CoverCanvasFactory,
    disableFontFace: true,
    useWorkerFetch: true,
    maxImageSize: 8_000_000,
    canvasMaxAreaInBytes: 32_000_000,
    cMapUrl: `${assetRoot}/pdfjs/cmaps/`,
    cMapPacked: true,
    standardFontDataUrl: `${assetRoot}/pdfjs/standard_fonts/`,
    wasmUrl: `${assetRoot}/pdfjs/wasm/`,
  });
  pdf = await task.promise;
  return { pages: pdf.numPages };
}

async function page(pageNo: number, crop: OcrCrop) {
  if (!pdf) throw new Error('OCR document is not open.');
  if (!Number.isInteger(pageNo) || pageNo < 1 || pageNo > pdf.numPages)
    throw new Error('OCR page is outside this document.');
  const pdfPage = await pdf.getPage(pageNo);
  const natural = pdfPage.getViewport({ scale: 1 });
  // Render at up to 2x for legibility, within OCR bounds.
  const scale = ocrScale(natural.width, natural.height, 2);
  if (!scale) throw new Error('OCR page has invalid dimensions.');
  const viewport = pdfPage.getViewport({ scale });
  const canvas = new OffscreenCanvas(
    Math.max(1, Math.floor(viewport.width)),
    Math.max(1, Math.floor(viewport.height)),
  );
  const context = canvas.getContext('2d')!;
  context.fillStyle = 'white';
  context.fillRect(0, 0, canvas.width, canvas.height);
  await pdfPage.render({
    canvas: canvas as unknown as HTMLCanvasElement,
    canvasContext: context as unknown as CanvasRenderingContext2D,
    viewport,
  }).promise;
  pdfPage.cleanup();
  return grayFrom(canvas, crop);
}

async function image(bytes: Uint8Array) {
  const bitmap = await createImageBitmap(new Blob([Uint8Array.from(bytes)]));
  try {
    const scale = ocrScale(bitmap.width, bitmap.height, 1);
    if (!scale) throw new Error('The image has invalid dimensions.');
    const canvas = new OffscreenCanvas(
      Math.max(1, Math.floor(bitmap.width * scale)),
      Math.max(1, Math.floor(bitmap.height * scale)),
    );
    const context = canvas.getContext('2d')!;
    context.fillStyle = 'white';
    context.fillRect(0, 0, canvas.width, canvas.height);
    context.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    return grayFrom(canvas);
  } finally {
    bitmap.close();
  }
}

self.onmessage = async ({ data }: MessageEvent<Request>) => {
  try {
    if (data.type === 'open') {
      self.postMessage({ id: data.id, ...(await open(data.bytes)) });
    } else {
      const result =
        data.type === 'page' ? await page(data.pageNo, data.crop) : await image(data.bytes);
      self.postMessage({ id: data.id, ...result }, { transfer: [result.gray.buffer] });
    }
  } catch (error) {
    self.postMessage({ id: data.id, error: String(error) });
  }
};

self.addEventListener('close', () => void task?.destroy());
