// Draws slides and Word pages for Vern. The app calls the functions of window.vern; every answer goes back through Vern.say.
import './picture-places.js';
import { splitWords } from './words.js';

const say = (answer) => globalThis.Vern.say(JSON.stringify(answer));
const pen = new OffscreenCanvas(1, 1).getContext('2d');
const WIDE = 1000; // places are measured on a page this wide
let book = null;

// Word pages are drawn by a worker, which goes on counting a long document meanwhile; it says where their pictures are.
const pictures = new WeakMap();
globalThis.Worker = class extends Worker {
  constructor(...options) {
    super(...options);
    this.addEventListener('message', ({ data }) => { if (data?.bitmap && data.pictures) pictures.set(data.bitmap, data.pictures); });
  }
};

const styles = [['Regular', '400', 'normal'], ['Bold', '700', 'normal'], ['Italic', '400', 'italic'], ['BoldItalic', '700', 'italic']];
const font = (name) => new URL(`fonts/${name}.ttf`, import.meta.url).href;
const faces = ['Carlito', 'Caladea', 'Tinos'].flatMap((family) => styles.map(([name, weight, style]) => ({ family, url: font(`${family}-${name}`), weight, style })));
faces.push({ family: 'Arimo', url: font('Arimo'), weight: '400 700', style: 'normal' }, { family: 'Arimo', url: font('Arimo-Italic'), weight: '400 700', style: 'italic' },
  { family: 'Material Icons', url: font('MaterialIcons-Regular'), weight: '400', style: 'normal' });
const fonts = (library) => [library.fontFiles({ faces, substitutions: [...library.officeFontSubstitutions, { for: 'Times New Roman', use: 'Tinos' }, { for: 'Arial', use: 'Arimo' }] })];

async function slides(bytes, old) {
  const library = await import('./renderer/pptx.mjs');
  const { math } = await import('./renderer/math.mjs');
  const extra = old ? { legacyPpt: (await import('./renderer/legacy/ppt.mjs')).legacyPpt } : {};
  // Slides are not counted ahead, so a worker would only cost its start.
  const deck = await library.PptxPresentation.load(bytes, { mode: 'main', fonts: fonts(library), math, ...extra });
  return {
    get pages() { return deck.slideCount; },
    final: true,
    shape: () => deck.slideHeight / deck.slideWidth,
    bitmap: (page, width) => deck.renderSlideToBitmap(page, { width, dpr: 1 }),
    runs: async (page) => (await deck.collectSlideRuns(page, WIDE)).map((run) => {
      const cx = run.shapeX + run.shapeW / 2, cy = run.shapeY + run.shapeH / 2;
      const matrix = new DOMMatrix().rotate(run.rotation || 0).scale(run.shapeFlipH ? -1 : 1, run.shapeFlipV ? -1 : 1).rotate(run.textBodyRotation || 0);
      return { ...run, x: run.shapeX + run.inShapeX, y: run.shapeY + run.inShapeY, cx, cy, matrix: matrix.isIdentity ? null : numbers(matrix) };
    }),
    pageOf: (link) => link.slideIndex ?? deck.resolveInternalTarget(link.ref),
    notes: (page) => deck.getNotes(page),
    hidden: (page) => deck.isHidden(page),
    failure: (page) => deck.partFailures.find((part) => part.slideIndex === page)?.message,
    close: () => deck.destroy(),
  };
}

async function word(bytes) {
  const library = await import('./renderer/docx.mjs');
  const { math } = await import('./renderer/math.mjs');
  const text = await library.DocxDocument.load(bytes, { mode: 'worker', progressiveLayout: true, fonts: fonts(library), math });
  return {
    get pages() { return text.pageCount; },
    get final() { return text.layoutComplete; },
    complete: () => text.waitUntilLayoutComplete(),
    shape: (page) => { const size = text.pageSize(page); return size.heightPt / size.widthPt; },
    bitmap: (page, width) => text.renderPageToBitmap(page, { width, dpr: 1 }),
    runs: async (page) => (await text.collectPageRuns(page, { width: WIDE })).map((run) =>
      ({ ...run, cx: run.x, cy: run.y, matrix: run.transform ? numbers(new DOMMatrix(run.transform)) : null })),
    pageOf: (link) => text.getBookmarkPage(link.ref.replace(/^#/, '')),
    notes: () => null,
    hidden: () => false,
    // A file it cannot read gives one page that says so, in English: Vern shows its simple view instead.
    failure: () => text.partFailures[0]?.message,
    close: () => text.destroy(),
  };
}

const numbers = ({ a, b, c, d, e, f }) => [a, b, c, d, e, f];
const share = (box, height) => [box[0] / WIDE, box[1] / height, box[2] / WIDE, box[3] / height].map((part) => Math.round(part * 1e5) / 1e5);

/** The words of a page and its links, with places from 0 to 1. */
async function places(page) {
  const height = WIDE * book.shape(page), words = [], links = [];
  for (const run of await book.runs(page)) {
    pen.font = run.font;
    const found = splitWords(run, (text) => pen.measureText(text).width);
    for (const [text, ...box] of found) words.push([text, ...share(box, height)]);
    const link = run.hyperlink;
    const address = link && (link.kind === 'external' ? link.url : `page:${book.pageOf(link) ?? ''}`);
    if (address && address !== 'page:') for (const [, ...box] of found) links.push([address, ...share(box, height)]);
  }
  return { width: WIDE, height: Math.round(height), words, links };
}

async function jpeg(bitmap) {
  const canvas = new OffscreenCanvas(bitmap.width, bitmap.height), paint = canvas.getContext('2d', { alpha: false });
  paint.fillStyle = '#fff';
  paint.fillRect(0, 0, canvas.width, canvas.height);
  paint.drawImage(bitmap, 0, 0);
  const small = new OffscreenCanvas(24, 24).getContext('2d');
  small.drawImage(canvas, 0, 0, 24, 24);
  const dots = small.getImageData(0, 0, 24, 24).data;
  let blank = true;
  for (let at = 4; at < dots.length && blank; at++) blank = Math.abs(dots[at] - dots[at % 4]) < 3;
  bitmap.close();
  const blob = await canvas.convertToBlob({ type: 'image/jpeg', quality: 0.92 });
  const url = await new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result);
    reader.onerror = () => reject(reader.error);
    reader.readAsDataURL(blob);
  });
  return { width: canvas.width, height: canvas.height, blank, jpeg: url.slice(url.indexOf(',') + 1) };
}

/** Runs [work] and tells the app when it fails. */
const answer = (what, page, work) => work().catch((error) => say({ at: 'failed', what, page, message: String(error?.message ?? error).slice(0, 300) }));

globalThis.vern = {
  open: ({ kind }) => answer('open', null, async () => {
    const reply = await fetch('/book');
    if (!reply.ok) throw Error(`book ${reply.status}`);
    const bytes = await reply.arrayBuffer();
    const opened = await (kind === 'word' ? word(bytes) : slides(bytes, kind === 'oldSlides'));
    if (kind === 'word' && opened.failure()) throw Error(opened.failure());
    book = opened;
    say({ at: 'opened', pages: opened.pages, final: opened.final });
    if (opened.final) return;
    let told = opened.pages;
    const watch = setInterval(() => {
      if (opened.pages !== told && !opened.final) say({ at: 'opened', pages: (told = opened.pages), final: false });
    }, 400);
    await opened.complete().finally(() => clearInterval(watch));
    if (book === opened) say({ at: 'opened', pages: opened.pages, final: true });
  }),
  draw: (page, width) => answer('draw', page, async () => {
    const bitmap = await book.bitmap(page, width), seen = pictures.get(bitmap) ?? picturesOn(bitmap);
    const [picture, found] = [await jpeg(bitmap), await places(page)];
    const failure = book.failure(page);
    if (failure) throw Error(failure);
    say({ at: 'page', page, ...found, ...picture, pictures: seen.map((box) => box.map((part) => Math.round(part * 1e4) / 1e4)), notes: book.notes(page), hidden: book.hidden(page) });
  }),
  words: (page) => answer('words', page, async () => say({ at: 'words', page, ...(await places(page)) })),
  close: () => { book?.close(); book = null; },
};
say({ at: 'ready' });
