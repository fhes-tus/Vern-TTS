import { invoke } from '@tauri-apps/api/core';
import { native } from './api';
import { buildPdfBook, chunksFromText, type WorkerParsedBook } from './import';
import { MAX_OCR_PAGES, type GrayImage, type OcrCrop } from './ocr-image';
import { defaultSettings, type ParsedBook, type PdfImportSettings } from './types';

const IMAGE_FORMATS = ['png', 'jpg', 'jpeg', 'webp', 'bmp'];

/** Sends Gray8 pixels to native Windows OCR as a raw IPC body (no JSON number arrays). */
function recognize(image: GrayImage): Promise<string> {
  return invoke<string>('ocr_image', image.gray, {
    headers: { 'x-ocr-width': String(image.width), 'x-ocr-height': String(image.height) },
  });
}

/** Request/response wrapper around the OCR render worker, one page at a time. */
function ocrRenderer() {
  const worker = new Worker(new URL('./ocr-render.worker.ts', import.meta.url), {
    type: 'module',
  });
  let next = 0;
  const pending = new Map<number, { resolve: (v: never) => void; reject: (e: Error) => void }>();
  worker.onmessage = ({ data }) => {
    const entry = pending.get(data?.id);
    if (!entry) return;
    pending.delete(data.id);
    if (data.error) entry.reject(new Error(data.error));
    else entry.resolve(data as never);
  };
  worker.onerror = (event) => {
    for (const entry of pending.values())
      entry.reject(new Error(event.message || 'OCR rendering failed.'));
    pending.clear();
  };
  const request = <T>(message: Record<string, unknown>, transfer: Transferable[] = []) =>
    new Promise<T>((resolve, reject) => {
      const id = ++next;
      const timer = setTimeout(() => {
        pending.delete(id);
        reject(new Error('OCR rendering timed out.'));
      }, 60_000);
      pending.set(id, {
        resolve: (value) => {
          clearTimeout(timer);
          resolve(value);
        },
        reject: (error) => {
          clearTimeout(timer);
          reject(error);
        },
      });
      worker.postMessage({ id, ...message }, transfer);
    });
  return {
    open: (bytes: Uint8Array) =>
      request<{ pages: number }>({ type: 'open', bytes }, [bytes.buffer]),
    page: (pageNo: number, crop: OcrCrop) => request<GrayImage>({ type: 'page', pageNo, crop }),
    image: (bytes: Uint8Array) => request<GrayImage>({ type: 'image', bytes }, [bytes.buffer]),
    close: () => worker.terminate(),
  };
}

async function ocrImageFile(name: string, bytes: Uint8Array): Promise<ParsedBook> {
  if (!native) throw new Error('Image OCR requires the Vern desktop application.');
  const renderer = ocrRenderer();
  let text: string;
  try {
    text = await recognize(await renderer.image(bytes));
  } finally {
    renderer.close();
  }
  if (!text.trim()) throw new Error('No readable text was detected in this image.');
  return {
    title: name.replace(/\.[^.]+$/, '').replace(/_/g, ' '),
    author: '',
    format: 'TXT',
    chunks: chunksFromText(text),
    textAvailable: true,
    position: 0,
    favorite: false,
  };
}

async function runPdfOcrPages(
  bytes: Uint8Array,
  pageNumbers: number[],
  rawPages: string[],
  crop: OcrCrop,
): Promise<string[]> {
  if (pageNumbers.length > MAX_OCR_PAGES)
    throw new Error(
      `OCR is limited to ${MAX_OCR_PAGES} pages per import. Narrow the PDF page range in Settings.`,
    );
  const renderer = ocrRenderer();
  const updated = [...rawPages];
  try {
    await renderer.open(bytes);
    for (const pageNo of pageNumbers) {
      // A page that fails OCR keeps whatever text layer it already had.
      const recognized = await recognize(await renderer.page(pageNo, crop)).catch(() => '');
      if (recognized.trim()) updated[pageNo - 1] = recognized;
    }
  } finally {
    renderer.close();
  }
  return updated;
}

export async function importInWorker(
  name: string,
  bytes: Uint8Array,
  pdfOptions?: PdfImportSettings,
): Promise<ParsedBook> {
  const format = name.split('.').pop()?.toLowerCase() ?? '';
  if (IMAGE_FORMATS.includes(format)) {
    return ocrImageFile(name, bytes);
  }
  const sourceCopy = format === 'pdf' ? bytes.slice() : null;
  const result = await runWorker<WorkerParsedBook>(name, bytes, { pdfOptions });
  const options = { ...defaultSettings.pdfImport, ...pdfOptions };
  if (
    native &&
    format === 'pdf' &&
    sourceCopy &&
    options.extractionMode !== 'text' &&
    result.ocrPages?.length &&
    result.rawPages?.length &&
    typeof document !== 'undefined'
  ) {
    const ocrRaw = await runPdfOcrPages(sourceCopy, result.ocrPages, result.rawPages, options);
    return { ...buildPdfBook(result.title, result.author, ocrRaw, options), cover: result.cover };
  }
  // rawPages/ocrPages are worker-only OCR hints, not part of the stored book.
  const parsed: WorkerParsedBook = { ...result };
  delete parsed.rawPages;
  delete parsed.ocrPages;
  return parsed;
}

export const isImageImport = (name: string) =>
  IMAGE_FORMATS.includes(name.split('.').pop()?.toLowerCase() ?? '');

export function extractCoverInWorker(name: string, bytes: Uint8Array): Promise<{ cover?: string }> {
  return runWorker(name, bytes, { coverOnly: true });
}

function runWorker<T>(
  name: string,
  bytes: Uint8Array,
  options: { pdfOptions?: PdfImportSettings; coverOnly?: boolean },
): Promise<T> {
  return new Promise((resolve, reject) => {
    const worker = new Worker(new URL('./import.worker.ts', import.meta.url), { type: 'module' });
    const timer = setTimeout(() => {
      worker.terminate();
      reject(new Error('Import timed out. Try a smaller book.'));
    }, 120_000);
    const stop = () => {
      clearTimeout(timer);
      worker.terminate();
    };
    worker.onmessage = ({ data }) => {
      if (data?.type !== 'vern:import:result') return;
      stop();
      if (data.error) {
        const error = new Error(data.error);
        if (data.stack) error.stack = data.stack;
        reject(error);
      } else resolve(data.book);
    };
    worker.onerror = (event) => {
      stop();
      reject(new Error(event.message || 'Import worker failed.'));
    };
    worker.postMessage({ name, bytes, ...options }, [bytes.buffer]);
  });
}
