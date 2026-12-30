import { memo, useCallback, useEffect, useImperativeHandle, useLayoutEffect, useMemo, useRef, useState, type Ref } from 'react';
import type { PDFDocumentProxy } from 'pdfjs-dist';
import { api } from '../api';
import { fail, message, type OpenText } from '../app/store';
import { Icon } from '../kit/kit';
import { PdfPage, patchAt } from '../PdfPage';
import type { Book, SourceInfo } from '../types';
import { openChapters, type Chapters } from './chapters';
import { PageText, pagesFromWords } from './page-text';
import { lookOfPage, type PageLook } from './dark-page';
import { indexAt } from './paper';
import type { Passage } from './passage';

type Box = [number, number, number, number];
/** Words and links come as left, top, width, height; pictures as left, top, right, bottom. All from 0 to 1. */
type Drawn = { jpeg: string; width: number; height: number; words: [string, ...Box][]; links: [string, ...Box][]; pictures: Box[]; notes: string | null; blank: boolean };
type Reply = { at: string; what?: string; page?: number; message?: string; pages?: number; final?: boolean } & Partial<Drawn>;
type Office = { draw: (page: number, width: number) => Promise<Drawn>; words: (page: number) => Promise<Drawn['words']> };
type Source =
  | { kind: 'pdf'; pages: number; ratio: number; pdf: PDFDocumentProxy }
  | { kind: 'office'; pages: number; ratio: number; office: Office }
  | { kind: 'chapters'; pages: number; ratio: number; chapters: Chapters };

export type OriginalHandle = {
  turn: (step: 1 | -1) => void;
  show: (sentence: number, smooth?: boolean) => void;
  goPage: (page: number) => void;
  passage: () => Passage | null;
};
export type OriginalProps = {
  ref: Ref<OriginalHandle>;
  book: Book;
  text: OpenText;
  info: SourceInfo;
  start: number;
  dark: boolean;
  zoom: number;
  highlights: Map<number, string>;
  spoken: number | null;
  onStarts: (starts: number[]) => void;
  /** The first sentence of the page in view, only when the place moved to another page. */
  onPlace: (sentence: number, page: number, pages: number) => void;
  onSelect: () => void;
};

/** Vern Android's own renderer of Word and PowerPoint files, in a frame of its own. */
function openOffice(kind: 'word' | 'slides', bytes: Uint8Array, onPages: (pages: number, final: boolean) => void) {
  const frame = document.createElement('iframe');
  frame.src = '/original-page.html';
  frame.title = 'Page renderer';
  frame.setAttribute('aria-hidden', 'true');
  frame.tabIndex = -1;
  frame.className = 'renderer';
  const waiting = new Map<string, { resolve: (value: never) => void; reject: (reason: Error) => void }>();
  let queue = Promise.resolve();
  const renderer = () => (frame.contentWindow as unknown as { vern: Record<string, (...all: unknown[]) => void>; bookBytes: Uint8Array })!;
  const ask = <T,>(name: 'draw' | 'words', page: number, ...more: unknown[]) => {
    // One page after another, so the frame never holds many drawings at once.
    const answer = queue.then(() => new Promise<T>((resolve, reject) => {
      waiting.set(`${name}:${page}`, { resolve: resolve as never, reject });
      renderer().vern[name](page, ...more);
    }));
    queue = answer.then(() => {}, () => {});
    return answer;
  };
  let opened: (error?: Error) => void = () => {};
  const ready = new Promise<void>((resolve, reject) => (opened = (error) => (error ? reject(error) : resolve())));
  const listen = (event: MessageEvent) => {
    if (event.source !== frame.contentWindow || typeof event.data?.vern !== 'string') return;
    const reply = JSON.parse(event.data.vern) as Reply;
    if (reply.at === 'ready') {
      renderer().bookBytes = bytes;
      renderer().vern.open({ kind });
    } else if (reply.at === 'opened') {
      onPages(reply.pages!, reply.final!);
      opened();
    } else if (reply.at === 'failed') {
      const error = new Error(reply.message || 'The page could not be drawn.');
      if (reply.what === 'open') opened(error);
      else waiting.get(`${reply.what}:${reply.page}`)?.reject(error);
    } else waiting.get(`${reply.at === 'page' ? 'draw' : 'words'}:${reply.page}`)?.resolve((reply.at === 'page' ? reply : reply.words) as never);
  };
  addEventListener('message', listen);
  document.body.append(frame);
  return {
    ready,
    office: { draw: (page, width) => ask<Drawn>('draw', page, width), words: (page) => ask<Drawn['words']>('words', page) } as Office,
    close: () => {
      removeEventListener('message', listen);
      frame.remove();
    },
  };
}

function useSource(book: Book) {
  const [source, setSource] = useState<Source | null>(null);
  const [problem, setProblem] = useState('');
  const [final, setFinal] = useState(false);
  const { id, format } = book;
  useEffect(() => {
    let live = true;
    let close = () => {};
    const open = async () => {
      const bytes = await api.sourceBytes(id);
      if (!live) return;
      if (format === 'PDF') {
        const pdfjs = await import('pdfjs-dist');
        pdfjs.GlobalWorkerOptions.workerSrc = new URL('pdfjs-dist/build/pdf.worker.min.mjs', import.meta.url).href;
        const task = pdfjs.getDocument({ data: bytes, useSystemFonts: true });
        close = () => void task.destroy();
        const pdf = await task.promise;
        const size = (await pdf.getPage(1)).getViewport({ scale: 1 });
        if (live) setSource({ kind: 'pdf', pages: pdf.numPages, ratio: size.height / size.width, pdf });
        setFinal(true);
      } else if (format === 'EPUB') {
        const chapters = openChapters(bytes);
        close = chapters.close;
        setSource({ kind: 'chapters', pages: chapters.count, ratio: 1.6, chapters });
        setFinal(true);
      } else {
        const { ready, office, close: end } = openOffice(format === 'PPTX' ? 'slides' : 'word', bytes, (pages, all) => {
          if (!live) return;
          setSource({ kind: 'office', pages, ratio: format === 'PPTX' ? 0.5625 : 1.414, office });
          setFinal(all);
        });
        close = end;
        await ready;
      }
    };
    void open().catch((reason) => live && setProblem(message(reason)));
    return () => {
      live = false;
      close();
    };
  }, [id, format]);
  return { source, problem, final };
}

const PicturePage = memo(function PicturePage({ office, page, width, zoom, dark, ratio, onText, onRatio, onPage }: { office: Office; page: number; width: number; zoom: number; dark: boolean; ratio: number; onText: (page: number, root: HTMLElement) => void; onRatio: (ratio: number) => void; onPage: (page: number) => void }) {
  const [drawn, setDrawn] = useState<Drawn | null>(null);
  const [problem, setProblem] = useState('');
  const [look, setLook] = useState<PageLook | null>(null);
  const layer = useRef<HTMLDivElement>(null);
  const wide = Math.min(2600, Math.round(width * zoom * Math.min(2, devicePixelRatio)));
  useEffect(() => {
    let live = true;
    // A zoom in progress asks once, at its end.
    const timer = setTimeout(() => {
      office.draw(page, wide).then((reply) => {
        if (!live) return;
        setDrawn(reply);
        onRatio(reply.height / reply.width);
      }).catch((reason) => live && setProblem(message(reason)));
    }, drawn ? 250 : 0);
    return () => {
      live = false;
      clearTimeout(timer);
    };
     
  }, [office, page, wide]);
  useLayoutEffect(() => {
    if (drawn) onText(page, layer.current!);
  }, [drawn, page, onText]);
  const tone = !dark ? '' : !look || look.turned ? 'dimmed' : look.dimmed ? 'photo' : '';
  const [w, h] = [width * zoom, width * zoom * (drawn ? drawn.height / drawn.width : ratio)];
  return (
    <div className={`picture-page original-paper ${tone}`} style={{ width: w, height: h }} aria-busy={!drawn}>
      {drawn && <img src={`data:image/jpeg;base64,${drawn.jpeg}`} alt={`Page ${page + 1}`} draggable={false} onLoad={(event) => setLook(lookOfPage(event.currentTarget, drawn.height / drawn.width, drawn.pictures ?? []))} />}
      {tone === 'dimmed' && look?.pictures.map((box, n) => <span key={n} className="patch" style={at(box)} />)}
      <div ref={layer} className="word-layer" style={{ fontSize: 10 }}>
        {drawn?.words.map(([word, ...box], n) => (
          <Word key={n} word={word} box={box} width={w} height={h} />
        ))}
      </div>
      {drawn?.links.map(([target, left, top, wide, tall], n) => (
        <button type="button" key={n} className="page-link" style={at([left, top, left + wide, top + tall])} aria-label={target.startsWith('page:') ? `Go to page ${Number(target.slice(5)) + 1}` : 'Link'} onClick={() => target.startsWith('page:') && onPage(Number(target.slice(5)))} />
      ))}
      {!drawn && <span className="page-wait">{problem || `Page ${page + 1}`}</span>}
      {drawn?.notes && <details className="speaker-notes"><summary>Speaker notes</summary><p>{drawn.notes}</p></details>}
    </div>
  );
});
const at = patchAt;
/** A word that can be selected, stretched over the drawn one. */
function Word({ word, box: [left, top, wide, tall], width, height }: { word: string; box: Box; width: number; height: number }) {
  const size = tall * height;
  return (
    <span ref={(element) => {
      if (!element) return;
      const own = word.length * size * 0.5;
      element.style.transform = `scaleX(${(wide * width) / (element.offsetWidth || own)})`;
    }} style={{ left: left * width, top: top * height, fontSize: size * 0.82, lineHeight: `${size}px` }}>
      {word}{' '}
    </span>
  );
}

const ChapterPage = memo(function ChapterPage({ chapters, page, width, zoom, dark, height, onText, onRatio, onLink, onSelect, onKey }: { chapters: Chapters; page: number; width: number; zoom: number; dark: boolean; height: number; onText: (page: number, root: HTMLElement) => void; onRatio: (ratio: number) => void; onLink: (page: number, id: string) => void; onSelect: () => void; onKey: (event: KeyboardEvent | WheelEvent) => void }) {
  const frame = useRef<HTMLIFrameElement>(null);
  const html = useMemo(() => chapters.html(page), [chapters, page]);
  const loaded = () => {
    const inside = frame.current?.contentDocument;
    if (!inside?.body) return;
    const measure = () => {
      if (!frame.current) return;
      const tall = Math.max(120, inside.documentElement.getBoundingClientRect().height);
      frame.current.style.height = `${tall}px`;
      onRatio(tall / width);
    };
    inside.documentElement.style.zoom = String(zoom);
    inside.documentElement.toggleAttribute('data-dark', dark);
    measure();
    new ResizeObserver(measure).observe(inside.body);
    inside.addEventListener('mouseup', () => setTimeout(onSelect));
    inside.addEventListener('keydown', onKey);
    inside.addEventListener('wheel', (event) => event.ctrlKey && onKey(event), { passive: false });
    inside.addEventListener('click', (event) => {
      const link = (event.target as Element).closest?.('a');
      if (!link) return;
      const target = link.getAttribute('data-book');
      const inner = link.getAttribute('href');
      if (inner?.startsWith('#')) return;
      event.preventDefault();
      if (target) {
        const [path, id] = target.split('#');
        if (chapters.at(path) >= 0) onLink(chapters.at(path), id);
      }
    });
    onText(page, inside.body);
  };
  useEffect(() => {
    const inside = frame.current?.contentDocument;
    if (!inside?.documentElement) return;
    inside.documentElement.style.zoom = String(zoom);
    inside.documentElement.toggleAttribute('data-dark', dark);
  }, [zoom, dark]);
  // Its scripts cannot run: the frame allows none, and they were taken out before.
  return <iframe ref={frame} title={`Chapter ${page + 1}`} className={`chapter original-paper ${dark ? 'dimmed' : ''}`} sandbox="allow-same-origin" srcDoc={html} onLoad={loaded} style={{ width, height }} />;
});

export function Original(props: OriginalProps) {
  const { ref, book, text, info, start, dark, zoom, highlights, spoken, onStarts, onPlace, onSelect } = props;
  const { source, problem, final } = useSource(book);
  const root = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(0);
  const [near, setNear] = useState<ReadonlySet<number>>(new Set());
  const [ratios, setRatios] = useState<Record<number, number>>({});
  const [version, setVersion] = useState(0);
  const texts = useRef(new Map<number, { root: HTMLElement; found: PageText | null }>());
  const pages = source?.pages ?? 0;
  const [starts, setStarts] = useState<number[] | null>(null);
  const known = info.pageStarts.length === pages && final ? info.pageStarts : starts;

  useEffect(() => {
    const observer = new ResizeObserver(() => setWidth(Math.min(root.current!.clientWidth - 64, source?.kind === 'chapters' ? 860 : source?.kind === 'office' && book.format === 'PPTX' ? 1150 : 980)));
    observer.observe(root.current!);
    return () => observer.disconnect();
  }, [source?.kind, book.format]);

  // Word files: which sentence each page begins with is known only after the pages were laid out.
  useEffect(() => {
    if (source?.kind !== 'office' || !final || info.pageStarts.length === pages) return;
    let live = true;
    void (async () => {
      const words: string[] = [];
      for (let page = 0; page < pages && live; page++) words.push((await source.office.words(page)).map(([word]) => word).join(' '));
      if (!live) return;
      const found = pagesFromWords(text.chunks, words);
      found[0] = 0;
      setStarts(found);
      onStarts(found);
      void api.sourceIndex(book.id, found).catch(() => {});
    })().catch(() => {});
    return () => {
      live = false;
    };
  }, [source, final, pages, info, text, book.id, onStarts]);

  const element = (page: number) => root.current?.querySelector<HTMLElement>(`[data-page="${page}"]`);
  const goPage = useCallback((page: number) => {
    element(page)?.scrollIntoView({ block: 'start' });
  }, []);
  const show = useCallback(
    (sentence: number, smooth = false) => {
      if (!known) return;
      const page = indexAt(known, sentence);
      const range = texts.current.get(page)?.found?.range(sentence);
      const box = root.current!;
      const view = box.getBoundingClientRect();
      if (!range) {
        const there = element(page)?.getBoundingClientRect();
        // The page is not drawn yet, or the sentence is not on it: the page itself is enough.
        if (there && (there.top > view.bottom - 80 || there.bottom < view.top + 80 || !smooth)) goPage(page);
        return;
      }
      const frame = range.startContainer.ownerDocument!.defaultView!.frameElement?.getBoundingClientRect();
      const top = range.getBoundingClientRect().top + (frame?.top ?? 0);
      if (smooth && top > view.top + 60 && top < view.bottom - view.height * 0.22) return;
      box.scrollBy({ top: top - view.top - view.height * 0.28, behavior: smooth ? 'smooth' : 'instant' });
    },
    [known, goPage],
  );
  // The place is shown once the pages are known, and kept while the width or the zoom changes.
  const place = useRef(start);
  const opened = useRef(false);
  const current = useRef(-1);
  useLayoutEffect(() => {
    if (!width || !known || opened.current) return;
    opened.current = true;
    // A cover has no sentence, so the start of a book is its first page and not the page of sentence 0.
    current.current = place.current ? indexAt(known, place.current) : 0;
    goPage(current.current);
  }, [width, known, goPage]);
  const spot = useRef<{ page: number; part: number } | null>(null);
  useLayoutEffect(() => {
    const kept = spot.current;
    const there = kept && element(kept.page);
    if (!kept || !there) return;
    root.current!.scrollTop = there.offsetTop + there.offsetHeight * kept.part;
  }, [zoom, width]);

  useEffect(() => {
    if (!pages || !width) return;
    const observer = new IntersectionObserver(
      (entries) =>
        setNear((now) => {
          const next = new Set(now);
          for (const entry of entries) {
            const page = Number((entry.target as HTMLElement).dataset.page);
            if (entry.isIntersecting) next.add(page);
            else {
              next.delete(page);
              texts.current.delete(page);
            }
          }
          return next;
        }),
      { root: root.current, rootMargin: '900px 0px' },
    );
    root.current!.querySelectorAll('[data-page]').forEach((one) => observer.observe(one));
    return () => observer.disconnect();
  }, [pages, width]);

  const timer = useRef(0);
  const scrolled = () => {
    cancelAnimationFrame(timer.current);
    timer.current = requestAnimationFrame(() => {
      const box = root.current;
      if (!box) return;
      const all = box.querySelectorAll<HTMLElement>('[data-page]');
      let [low, high] = [0, all.length - 1];
      const line = box.scrollTop + box.clientHeight * 0.35;
      while (low < high) {
        const middle = (low + high + 1) >> 1;
        if (all[middle].offsetTop <= line) low = middle;
        else high = middle - 1;
      }
      if (!all[low]) return;
      spot.current = { page: low, part: (box.scrollTop - all[low].offsetTop) / all[low].offsetHeight };
      if (!opened.current && known) return;
      if (low !== current.current) {
        current.current = low;
        if (known) onPlace(known[low] ?? 0, low, pages);
      }
    });
  };
  useEffect(() => {
    if (known) onPlace(-1, Math.max(0, current.current), pages);
  }, [known, pages, onPlace]);

  const onText = useCallback(
    (page: number, layer: HTMLElement) => {
      texts.current.set(page, { root: layer, found: known ? new PageText(layer, text.chunks, known[page] ?? 0, Math.min(text.chunks.length, (known[page + 1] ?? text.chunks.length) + 1)) : null });
      setVersion((now) => now + 1);
    },
    [known, text],
  );
  useEffect(() => {
    // Pages that were drawn before their sentences were known.
    if (known) for (const [page, one] of texts.current) if (!one.found) onText(page, one.root);
  }, [known, onText]);

  // Voice and highlights are painted on the letters without touching the page itself.
  useEffect(() => {
    const windows = new Map<Window, Map<string, Range[]>>();
    windows.set(window, new Map());
    for (const [, { root: layer, found }] of texts.current) {
      const view = layer.ownerDocument.defaultView;
      if (!view || !layer.isConnected) continue;
      const names = windows.get(view) ?? new Map<string, Range[]>();
      windows.set(view, names);
      if (!found) continue;
      const add = (name: string, sentence: number) => {
        const range = found.range(sentence);
        if (range) names.set(name, [...(names.get(name) ?? []), range]);
      };
      for (const [sentence, colour] of highlights) add(`vern-${colour.startsWith('#') ? 'yellow' : colour}`, sentence);
      if (spoken !== null) add('vern-spoken', spoken);
    }
    for (const [view, names] of windows) {
      const { CSS: css, Highlight: Paint } = view as Window & typeof globalThis;
      if (!css.highlights) continue;
      css.highlights.clear();
      for (const [name, ranges] of names) css.highlights.set(name, Object.assign(new Paint(...ranges), { priority: name === 'vern-spoken' ? 1 : 0 }));
    }
  }, [version, highlights, spoken]);
  useEffect(() => () => CSS.highlights?.clear(), []);

  useImperativeHandle(ref, () => ({
    show,
    goPage,
    turn: (step) => root.current?.scrollBy({ top: step * (root.current.clientHeight - 90), behavior: 'smooth' }),
    passage: () => {
      for (const [, { root: layer, found }] of texts.current) {
        const view = layer.ownerDocument.defaultView;
        const selection = view?.getSelection();
        if (!selection || selection.isCollapsed || !selection.rangeCount || !found) continue;
        const range = selection.getRangeAt(0);
        if (!range.intersectsNode(layer)) continue;
        const touched = found.touched(range);
        if (!touched) continue;
        const rect = range.getBoundingClientRect();
        const frame = view!.frameElement?.getBoundingClientRect();
        const [left, top] = [rect.left + (frame?.left ?? 0), rect.top + (frame?.top ?? 0)];
        return { from: touched[0], to: touched[1], text: selection.toString().replace(/\s+/g, ' ').trim(), x: left + rect.width / 2, top, bottom: top + rect.height };
      }
      return null;
    },
  }), [show, goPage]);

  const setRatio = useCallback((page: number, ratio: number) => setRatios((now) => (Math.abs((now[page] ?? 0) - ratio) < 0.002 ? now : { ...now, [page]: ratio })), []);
  /** What happens inside a chapter's frame is meant for the reader around it. */
  const relay = useCallback((event: KeyboardEvent | WheelEvent) => {
    const { ctrlKey, altKey, shiftKey } = event;
    const more = { ctrlKey, altKey, shiftKey, bubbles: true, cancelable: true };
    const copy = 'deltaY' in event ? new WheelEvent('wheel', { ...more, deltaY: event.deltaY }) : new KeyboardEvent('keydown', { ...more, key: event.key });
    if (!root.current!.dispatchEvent(copy)) event.preventDefault();
  }, []);
  const link = useCallback((page: number, id: string) => {
    goPage(page);
    if (!id) return;
    setTimeout(() => {
      const frame = element(page)?.querySelector('iframe');
      const target = frame?.contentDocument?.getElementById(id);
      if (target) root.current!.scrollTop = element(page)!.offsetTop + target.getBoundingClientRect().top - 40;
    }, 350);
  }, [goPage]);

  if (problem)
    return (
      <div className="original-problem">
        <Icon name="error" size={32} />
        <h2>This file’s own pages cannot be shown</h2>
        <p className="quiet">{problem}</p>
        <p>The Text view still has all of its words.</p>
      </div>
    );
  return (
    <div ref={root} className={`original ${dark ? 'dark' : ''}`} tabIndex={-1} onScroll={scrolled} onMouseUp={() => setTimeout(onSelect)}>
      {!source && <p className="page-wait"><span className="spinner" /> Opening the original</p>}
      {source && width > 0 && Array.from({ length: pages }, (_, page) => {
        const ratio = ratios[page] ?? source.ratio;
        const wide = source.kind === 'chapters' ? width : width * zoom;
        return (
          <div key={page} data-page={page} className="page-place" style={{ width: wide, minHeight: source.kind === 'chapters' ? undefined : wide * ratio, height: source.kind === 'chapters' ? width * ratio : undefined }}>
            {near.has(page) && (source.kind === 'pdf' ? (
              <PdfHolder pdf={source.pdf} {...{ page, width, zoom, dark, onText, setRatio }} />
            ) : source.kind === 'office' ? (
              <Placed page={page} setRatio={setRatio}>{(onRatio) => <PicturePage office={source.office} {...{ page, width, zoom, dark, ratio, onText, onRatio }} onPage={goPage} />}</Placed>
            ) : (
              <Placed page={page} setRatio={setRatio}>{(onRatio) => <ChapterPage chapters={source.chapters} {...{ page, width, zoom, dark, onText, onRatio, onSelect }} height={width * ratio} onLink={link} onKey={relay} />}</Placed>
            ))}
          </div>
        );
      })}
    </div>
  );
}
function Placed({ page, setRatio, children }: { page: number; setRatio: (page: number, ratio: number) => void; children: (onRatio: (ratio: number) => void) => React.ReactNode }) {
  return children(useCallback((ratio: number) => setRatio(page, ratio), [page, setRatio]));
}
function PdfHolder({ pdf, page, width, zoom, dark, onText, setRatio }: { pdf: PDFDocumentProxy; page: number; width: number; zoom: number; dark: boolean; onText: (page: number, root: HTMLElement) => void; setRatio: (page: number, ratio: number) => void }) {
  const text = useCallback((root: HTMLElement) => {
    onText(page, root);
    const box = root.parentElement!;
    if (box.offsetWidth) setRatio(page, box.offsetHeight / box.offsetWidth);
  }, [page, onText, setRatio]);
  return <div><PdfPage document={pdf} page={page} width={width} zoom={zoom} dark={dark} onError={fail} onText={text} /></div>;
}
