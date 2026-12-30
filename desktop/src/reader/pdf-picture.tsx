import { useEffect, useRef, useState } from 'react';
import type { PDFDocumentProxy } from 'pdfjs-dist';
import { api } from '../api';
import { readAddress } from '../text/pdf-pictures';

let opened: { id: string; file: Promise<PDFDocumentProxy> } | null = null;
let turn: Promise<unknown> = Promise.resolve();
const drawn = new Map<string, Promise<string>>();

/** Lets the file and its drawn pictures go, when the book is closed. */
export function closePictures() {
  const file = opened?.file;
  opened = null;
  void file?.then((pdf) => pdf.loadingTask.destroy()).catch(() => {});
  for (const one of drawn.values()) void one.then(URL.revokeObjectURL).catch(() => {});
  drawn.clear();
}
async function open(id: string) {
  const pdfjs = await import('pdfjs-dist');
  pdfjs.GlobalWorkerOptions.workerSrc = new URL('pdfjs-dist/build/pdf.worker.min.mjs', import.meta.url).href;
  return pdfjs.getDocument({ data: await api.sourceBytes(id), useSystemFonts: true }).promise;
}
/** The part of the page that holds the picture, drawn once, one after another. */
function draw(id: string, src: string): Promise<string> {
  const found = drawn.get(src);
  if (found) return found;
  const made = turn.catch(() => {}).then(async () => {
    const { page, box: [left, top, right, bottom] } = readAddress(src)!;
    if (opened?.id !== id) {
      if (opened) closePictures();
      opened = { id, file: open(id) };
    }
    const paper = await (await opened.file).getPage(page + 1);
    const size = paper.getViewport({ scale: 1 });
    const [wide, tall] = [(right - left) * size.width, (bottom - top) * size.height];
    const scale = Math.min(3, 1600 / Math.max(wide, tall));
    const canvas = document.createElement('canvas');
    [canvas.width, canvas.height] = [wide * scale, tall * scale].map((one) => Math.max(1, Math.round(one)));
    await paper.render({
      canvas, canvasContext: canvas.getContext('2d')!, viewport: paper.getViewport({ scale }),
      transform: [1, 0, 0, 1, -left * size.width * scale, -top * size.height * scale],
    }).promise;
    paper.cleanup();
    const file = await new Promise<Blob | null>((done) => canvas.toBlob(done, 'image/webp', 0.9));
    canvas.width = 0;
    if (!file) throw new Error('The picture could not be drawn.');
    return URL.createObjectURL(file);
  });
  turn = made;
  drawn.set(src, made);
  return made;
}
const NOTHING = 'data:image/gif;base64,R0lGODlhAQABAAAAACH5BAEKAAEALAAAAAABAAEAAAICTAEAOw==';
/** A picture of a PDF in its text. Its room is there from the start; it is drawn when it comes into sight. */
export function PdfPicture({ book, src, w = 400, h = 300 }: { book: string; src: string; w?: number; h?: number }) {
  const image = useRef<HTMLImageElement>(null);
  const [url, setUrl] = useState('');
  useEffect(() => {
    let live = true;
    const seen = new IntersectionObserver((entries) => {
      if (!entries.some((one) => one.isIntersecting)) return;
      seen.disconnect();
      draw(book, src).then((made) => live && setUrl(made)).catch(() => {});
      // The next two as well, so turning the page does not wait for them.
      const all = [...document.querySelectorAll<HTMLElement>('img[data-picture]')];
      for (const next of all.slice(all.indexOf(image.current!) + 1).slice(0, 2)) draw(book, next.dataset.picture!).catch(() => {});
    });
    seen.observe(image.current!);
    return () => {
      live = false;
      seen.disconnect();
    };
  }, [book, src]);
  return <img ref={image} data-picture={src} src={url || NOTHING} alt={`Picture on page ${readAddress(src)!.page + 1}`} style={{ width: w, aspectRatio: `${w} / ${h}` }} />;
}
