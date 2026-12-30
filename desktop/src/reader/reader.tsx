import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api';
import { setFullscreen, toggleFullscreen, useFullscreen } from '../app/fullscreen';
import { play, player, toggle, usePlayer } from '../app/player';
import { addPictures, app, back, change, go, message, openText, place, say, useApp, useBook, type OpenText } from '../app/store';
import { useSystemDark } from '../app/theme';
import { Empty, Icon, IconButton, MenuButton, MenuItem, Segments } from '../kit/kit';
import { AddToCollection } from '../pages/collections';
import { StudyWithAi } from '../pages/make';
import { archiveXml } from '../text/archive';
import type { Book, SourceInfo } from '../types';
import { useBookmark, useMarks } from './marks';
import { NarrationSheet } from './narration-sheet';
import { Original, type OriginalHandle } from './original';
import { Contents, Look, Search } from './panels';
import { chapterAt, indexAt, inkStyle, pageStarts, paper, toneOf } from './paper';
import { PassageBar, PassageSheets, TranslateSheet, type Passage, type PassageSheet } from './passage';
import { closePictures } from './pdf-picture';
import { SleepSheet, sleepText } from './sleep';
import { TextEditor } from './text-editor';
import { TextView, type TextHandle, type TextLook } from './text-view';
import './reader.css';

export function useOpenBook(id: string) {
  const [open, setOpen] = useState<{ text: OpenText; info: SourceInfo | null } | null>(null);
  const [problem, setProblem] = useState('');
  const version = useApp((s) => s.textVersion);
  useEffect(() => {
    let live = true;
    setProblem('');
    Promise.all([openText(id), api.sourceInfo(id).catch(() => null)])
      .then(([text, info]) => live && setOpen({ text, info }))
      .catch((reason) => live && setProblem(message(reason)));
    return () => {
      live = false;
    };
  }, [id, version]);
  return { open, problem };
}
/** Pictures of the book, taken out of its file when the text first shows one. */
function usePictures(book: Book, text: OpenText, wanted: boolean) {
  const [files, setFiles] = useState<Record<string, Uint8Array> | null>(null);
  const needed = wanted && book.hasSource && book.format !== 'PDF' && text.layout.blocks.some((block) => block.t === 'img');
  useEffect(() => {
    if (!needed) return;
    let live = true;
    api.sourceBytes(book.id).then((bytes) => live && setFiles(archiveXml(bytes, 'only'))).catch(() => {});
    return () => {
      live = false;
    };
  }, [needed, book.id]);
  // One set of addresses for each opened file, so that closing the old one never takes away a new picture.
  const urls = useMemo(() => ({ files, made: new Map<string, string>() }), [files]);
  useEffect(() => () => urls.made.forEach((one) => URL.revokeObjectURL(one)), [urls]);
  return useCallback(
    (src: string) => {
      const bytes = urls.files?.[src];
      if (!bytes) return undefined;
      if (!urls.made.has(src))
        urls.made.set(src, URL.createObjectURL(new Blob([bytes.slice()], { type: /\.svg$/i.test(src) ? 'image/svg+xml' : '' })));
      return urls.made.get(src);
    },
    [urls],
  );
}

export function Read({ id }: { id: string }) {
  const book = useBook(id);
  const { open, problem } = useOpenBook(id);
  if (!book || problem)
    return (
      <div className="reader-empty">
        <Empty title="This book cannot be opened" text={problem || 'It is no longer in your library.'} action="Back" onAction={back} />
      </div>
    );
  if (!open) return <div className="reader-empty"><p className="line quiet"><span className="spinner" /> Opening {book.title}</p></div>;
  return <Reader key={id} book={book} text={open.text} info={open.info} />;
}

type PanelName = 'contents' | 'search' | 'look' | null;
type SheetName = 'ai' | 'sleep' | 'narration' | 'collect' | 'translate' | 'edit' | null;
function Reader({ book, text, info: source }: { book: Book; text: OpenText; info: SourceInfo | null }) {
  const settings = useApp((s) => s.settings);
  const ui = useApp((s) => s.ui);
  const tab = useApp((s) => s.route.tab);
  const mine = usePlayer((s) => s.bookId === book.id);
  const playing = usePlayer((s) => s.playing && s.bookId === book.id);
  const preparing = usePlayer((s) => s.preparing && s.bookId === book.id);
  const spoken = usePlayer((s) => (s.bookId === book.id ? s.spoken : null));
  const sleeping = usePlayer(sleepText);
  const marks = useMarks(book.id);
  const bookmark = useBookmark(book.id, marks);
  const system = useSystemDark();
  const full = useFullscreen();
  const [info, setInfo] = useState(source);
  const canOriginal = !!source && /^(PDF|EPUB|DOCX|PPTX)$/.test(source.format);
  const original = canOriginal && (tab ?? (!book.textAvailable ? 'original' : settings.readerView)) === 'original';
  const [panel, setPanel] = useState<PanelName>(null);
  const [sheet, setSheet] = useState<SheetName>(null);
  const [zoom, setZoom] = useState(1);
  const [passage, setPassage] = useState<Passage | null>(null);
  const [passageSheet, setPassageSheet] = useState<PassageSheet | null>(null);
  const [view, setView] = useState({ first: book.position, last: book.position });
  const [originalPage, setOriginalPage] = useState<[number, number] | null>(null);
  const textView = useRef<TextHandle>(null);
  const originalView = useRef<OriginalHandle>(null);
  const stage = useRef<HTMLDivElement>(null);
  const [wide, setWide] = useState(true);
  useEffect(() => {
    const observer = new ResizeObserver(([entry]) => setWide(entry.contentRect.width > 900));
    observer.observe(stage.current!);
    return () => observer.disconnect();
  }, []);
  useEffect(() => () => void setFullscreen(false), []);

  const tone = toneOf(settings.paperTone);
  const dark = settings.theme === 'dark' || (settings.theme === 'system' && system);
  const sheetPaper = paper(tone, dark);
  const picture = usePictures(book, text, ui.pictures && !original);
  useEffect(() => {
    if (!ui.pictures || original) return;
    const timer = setTimeout(() => void addPictures(book.id).catch(() => {}), 2000); // First the pages, then the pictures.
    return () => clearTimeout(timer);
  }, [book.id, ui.pictures, original]);
  useEffect(() => closePictures, [book.id]);
  const look: TextLook = useMemo(
    () => ({
      mode: settings.readerLayout === 'scroll' ? 'scroll' : 'pages',
      double: settings.readerLayout === 'double' && wide,
      turn: ui.pageTurn,
      bionic: settings.bionicReading,
      pictures: ui.pictures,
      picture,
      book: book.id,
      stamp: [settings.readerFont, settings.fontSize, settings.lineSpacing, ui.width, ui.align, settings.showSectionNumbers].join(),
    }),
    [settings.readerLayout, settings.bionicReading, settings.readerFont, settings.fontSize, settings.lineSpacing, settings.showSectionNumbers, ui.pageTurn, ui.pictures, ui.width, ui.align, wide, picture, book.id],
  );
  const pages = useMemo(() => pageStarts(text, info), [text, info]);
  const at = spoken ?? view.first;
  const page = original && originalPage ? originalPage[0] : indexAt(pages, at);
  const pageCount = original && originalPage ? originalPage[1] : pages.length;
  const chapter = chapterAt(text, at)?.[0] ?? '';

  const onPlace = useCallback(
    (sentence: number, last: number, turned: boolean) => {
      setView({ first: sentence, last });
      setPassage(null);
      // While Vern speaks, the voice says where the reader is.
      if (player().playing && player().bookId === book.id) return;
      place(book.id, turned && last >= text.chunks.length - 1 ? last : sentence);
    },
    [book.id, text],
  );
  const onOriginalPlace = useCallback(
    (sentence: number, now: number, all: number) => {
      setOriginalPage([now, all]);
      setPassage(null);
      if (sentence < 0) return;
      setView({ first: sentence, last: sentence });
      if (player().playing && player().bookId === book.id) return;
      place(book.id, now === all - 1 ? text.chunks.length - 1 : sentence);
    },
    [book.id, text],
  );
  const onStarts = useCallback((starts: number[]) => setInfo((now) => now && { ...now, pageStarts: starts }), []);
  const onEnd = useCallback(() => {
    place(book.id, text.chunks.length - 1);
    say('You reached the end');
  }, [book.id, text]);
  const show = (sentence: number) => {
    (original ? originalView : textView).current?.show(sentence);
    if (playing) void play(book.id, sentence);
    else place(book.id, sentence);
  };
  useEffect(() => {
    if (spoken !== null && ui.followSpeech) (original ? originalView : textView).current?.show(spoken, true);
  }, [spoken, ui.followSpeech, original]);

  // Selected words, or the highlight that was clicked, get the small bar.
  const select = useCallback(() => {
    if (original) {
      const found = originalView.current?.passage() ?? null;
      setPassage(found && { ...found, highlight: undefined });
      return;
    }
    const root = textView.current?.root();
    const selection = getSelection();
    if (!root || !selection || selection.isCollapsed || !selection.rangeCount) return setPassage(null);
    const range = selection.getRangeAt(0);
    const spans = [...root.querySelectorAll<HTMLElement>('[data-s]')].filter((span) => range.intersectsNode(span) && !/^\s*$/.test(selection.toString()));
    if (!spans.length) return setPassage(null);
    const rects = [...range.getClientRects()].filter((rect) => rect.width > 1);
    const rect = range.getBoundingClientRect();
    const first = rects[0] ?? rect;
    setPassage({ from: Number(spans[0].dataset.s), to: Number(spans.at(-1)!.dataset.s), text: selection.toString().replace(/\s+/g, ' ').trim(), x: first.left + first.width / 2, top: Math.max(rect.top, 0), bottom: Math.min(rect.bottom, innerHeight) });
  }, [original]);
  const openHighlight = (event: React.MouseEvent, whole: boolean) => {
    const span = (event.target as Element).closest<HTMLElement>('[data-s]');
    if (!span) return;
    const n = Number(span.dataset.s);
    const highlight = marks.at.get(n);
    if (!highlight && !whole) return;
    const [from, to] = highlight ? [highlight.position, highlight.endPosition] : [n, n];
    if (whole && !highlight) getSelection()?.selectAllChildren(span);
    setPassage({ from, to, text: text.chunks.slice(from, to + 1).join(' '), x: event.clientX, top: event.clientY - 14, bottom: event.clientY + 14, highlight });
  };
  const kept = marks.bookmarks.some((one) => one.position >= view.first && one.position <= Math.max(view.last, view.first));
  const keep = () => void bookmark(view.first, Math.max(view.first, view.last), text.chunks[view.first]);
  const turn = useCallback((step: 1 | -1) => (original ? originalView : textView).current?.turn(step), [original]);
  const setTab = (next: string) => {
    setPassage(null);
    setOriginalPage(null);
    go('read', { id: book.id, tab: next, replace: true });
    void change({ readerView: next === 'original' ? 'original' : 'flow' });
  };

  const keys = useRef<(event: KeyboardEvent) => void>(() => {});
  keys.current = (event) => {
    if (event.defaultPrevented || document.querySelector('dialog[open], .menu')) return;
    const typing = (event.target as HTMLElement).closest?.('input,textarea,select,[contenteditable]');
    const done = () => event.preventDefault();
    if (event.key === 'Escape') {
      done();
      if (passage) return setPassage(null);
      if (panel) return setPanel(null);
      if (full) return void setFullscreen(false);
      return back();
    }
    if (event.ctrlKey && event.key === 'f') return done(), setPanel('search');
    if (event.key === 'F11') return done(), void toggleFullscreen();
    if (typing || event.altKey) return;
    if (event.ctrlKey) {
      if (event.key === '+' || event.key === '=' || event.key === '-') {
        done();
        const step = event.key === '-' ? -1 : 1;
        if (original) setZoom((now) => Math.max(0.5, Math.min(4, now * (step > 0 ? 1.15 : 1 / 1.15))));
        else void change({ fontSize: Math.max(12, Math.min(40, app().settings.fontSize + step)) });
      } else if (event.key === '0' && original) {
        done();
        setZoom(1);
      }
      return;
    }
    const button = (event.target as HTMLElement).closest?.('button');
    if (event.key === ' ' && !button) return done(), toggle(book.id);
    if (['ArrowRight', 'PageDown'].includes(event.key)) return done(), turn(1);
    if (['ArrowLeft', 'PageUp'].includes(event.key)) return done(), turn(-1);
    if (event.key === 'Home') return done(), show(0);
    if (event.key === 'End') return done(), show(text.chunks.length - 1);
    const letter = event.key.toLowerCase();
    if (letter === 'b') keep();
    else if (letter === 'c') setPanel(panel === 'contents' ? null : 'contents');
    else if (letter === 't') setPanel(panel === 'look' ? null : 'look');
    else if (letter === 'f') void toggleFullscreen();
  };
  useEffect(() => {
    const press = (event: KeyboardEvent) => keys.current(event);
    const zooming = (event: WheelEvent) => {
      if (!event.ctrlKey || !(event.target as Element).closest?.('.reader')) return;
      event.preventDefault();
      if ((event.target as Element).closest('.original')) setZoom((now) => Math.max(0.5, Math.min(4, now * Math.exp(-event.deltaY / 500))));
      else void change({ fontSize: Math.max(12, Math.min(40, app().settings.fontSize - Math.sign(event.deltaY))) });
    };
    addEventListener('keydown', press);
    addEventListener('wheel', zooming, { passive: false });
    return () => {
      removeEventListener('keydown', press);
      removeEventListener('wheel', zooming);
    };
  }, []);

  // Search marks lie over the text and need no new drawing of it.
  const query = useRef('');
  const [searched, setSearched] = useState('');
  const onQuery = useCallback((next: string) => {
    query.current = next;
    setSearched(next);
  }, []);
  useEffect(() => {
    if (!CSS.highlights || original) return;
    CSS.highlights.delete('vern-found');
    const root = textView.current?.root();
    if (!searched || !root) return;
    const ranges: Range[] = [];
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    for (let node = walker.nextNode() as Text | null; node; node = walker.nextNode() as Text | null) {
      const low = node.data.toLowerCase();
      for (let from = low.indexOf(searched); from >= 0; from = low.indexOf(searched, from + searched.length)) {
        const range = document.createRange();
        range.setStart(node, from);
        range.setEnd(node, from + searched.length);
        ranges.push(range);
      }
    }
    CSS.highlights.set('vern-found', new Highlight(...ranges));
    return () => void CSS.highlights.delete('vern-found');
  }, [searched, view, original]);

  const [typed, setTyped] = useState<string | null>(null);
  const goPage = (value: string) => {
    setTyped(null);
    const wanted = Math.round(Number(value));
    if (!value.trim() || !Number.isFinite(wanted)) return;
    const next = Math.max(0, Math.min(pageCount - 1, wanted - 1));
    if (original && originalPage) originalView.current?.goPage(next);
    else show(pages[next]);
  };
  const progress = pageCount > 1 ? page / (pageCount - 1) : at / Math.max(1, text.chunks.length - 1);
  return (
    <div
      className={`reader ${full ? 'full' : ''} ${sheetPaper.dark ? 'dark-paper' : ''} ${panel ? `with-${panel === 'look' ? 'right' : 'left'}` : ''}`}
      style={{ ...sheetPaper.style, ...inkStyle(settings, ui) }}
      data-tone={tone}
    >
      <header className="reader-top">
        <IconButton icon="arrow_back" label="Back" onClick={back} />
        <IconButton icon="toc" label="Contents, bookmarks and notes (C)" on={panel === 'contents'} onClick={() => setPanel(panel === 'contents' ? null : 'contents')} />
        <div className="reader-title"><span className="book-title">{book.title}</span>{chapter && chapter !== book.title && <span className="quiet">{chapter}</span>}</div>
        <IconButton icon="search" label="Search in this book (Ctrl+F)" data-search on={panel === 'search'} onClick={() => setPanel(panel === 'search' ? null : 'search')} />
        <IconButton icon={kept ? 'bookmark_fill' : 'bookmark'} label={kept ? 'Remove the bookmark (B)' : 'Keep this page (B)'} on={kept} onClick={keep} />
        <IconButton icon={full ? 'fullscreen_exit' : 'fullscreen'} label={full ? 'Leave full screen (F11)' : 'Full screen (F11)'} onClick={() => void toggleFullscreen()} />
        <MenuButton label="More">
          <MenuItem icon="psychology" onClick={() => setSheet('ai')}>Study with AI</MenuItem>
          <MenuItem icon="translate" onClick={() => setSheet('translate')}>Translate this page</MenuItem>
          <MenuItem icon="bolt" onClick={() => go('speed', { id: book.id })}>Speed read</MenuItem>
          <MenuItem icon="school" onClick={() => go('studybook', { id: book.id })}>Study this book</MenuItem>
          <hr />
          <MenuItem icon="timer" onClick={() => setSheet('sleep')}>{sleeping ? `Sleep timer: ${sleeping}` : 'Sleep timer'}</MenuItem>
          <MenuItem icon="theater_comedy" onClick={() => setSheet('narration')}>Narration</MenuItem>
          <MenuItem icon="spellcheck" onClick={() => go('settings', { tab: 'pronunciation' })}>Pronunciation</MenuItem>
          <hr />
          <MenuItem icon="edit" disabled={!book.textAvailable} onClick={() => setSheet('edit')}>Correct the text</MenuItem>
          <MenuItem icon="folder" onClick={() => setSheet('collect')}>Add to a collection</MenuItem>
          <MenuItem icon="info" onClick={() => go('library', { id: book.id })}>Book details</MenuItem>
        </MenuButton>
      </header>

      <div className="reader-body">
        {panel === 'contents' && <Contents {...{ book, text, marks, pages, at }} onGo={show} onClose={() => setPanel(null)} />}
        {panel === 'search' && <Search text={text} pages={pages} onGo={show} onQuery={onQuery} onClose={() => setPanel(null)} />}
        <div ref={stage} className="stage" onScrollCapture={() => passage && !passageSheet && setPassage(null)}>
          <div className={`sheet-of-paper ${original ? 'desk' : ''} ${look.double && look.mode === 'pages' && !original ? 'spread' : ''} ${settings.showSectionNumbers ? 'numbered' : ''}`}
            onMouseUp={original ? undefined : () => setTimeout(select)}
            onClick={(event) => { if (!original && getSelection()?.isCollapsed) openHighlight(event, false); }}
            onContextMenu={(event) => { if (original || !(event.target as Element).closest('[data-s]')) return; event.preventDefault(); if (getSelection()?.isCollapsed) openHighlight(event, true); else select(); }}
          >
            {kept && !original && <span className="ribbon" aria-hidden="true" />}
            {original && info ? (
              <Original key={source!.format} ref={originalView} {...{ book, text, info, zoom, spoken }} start={at} dark={sheetPaper.dark} highlights={marks.paint} onStarts={onStarts} onPlace={onOriginalPlace} onSelect={select} />
            ) : (
              <TextView ref={textView} text={text} start={player().playing && spoken !== null ? spoken : book.position} look={look} highlights={marks.paint} bookmarks={marks.bookmarked} spoken={spoken} onPlace={onPlace} onEnd={onEnd} />
            )}
          </div>
        </div>
        {panel === 'look' && <Look original={original} onClose={() => setPanel(null)} />}
        <nav className="dock" aria-label="Reading">
          <button type="button" className="play-key" aria-label={playing ? 'Pause (Space)' : 'Play (Space)'} title={playing ? 'Pause (Space)' : 'Play (Space)'} onClick={() => toggle(book.id)}>
            {preparing ? <span className="spinner" /> : <Icon name={playing ? 'pause_fill' : 'play_arrow_fill'} size={28} />}
          </button>
          <IconButton raised icon="headphones" label="Open the Listen page" onClick={() => go('listen', { id: book.id })} />
          <button type="button" className={`icon-btn key letters ${panel === 'look' ? 'on' : ''}`} aria-label="Look (T)" title="Look (T)" aria-pressed={panel === 'look'} onClick={() => setPanel(panel === 'look' ? null : 'look')}>Aa</button>
          {original && (
            <>
              <IconButton raised icon="zoom_in" label="Zoom in" onClick={() => setZoom((now) => Math.min(4, now * 1.2))} />
              <button type="button" className="zoom-now" title="Back to full width" onClick={() => setZoom(1)}>{Math.round(zoom * 100)}%</button>
              <IconButton raised icon="zoom_out" label="Zoom out" onClick={() => setZoom((now) => Math.max(0.5, now / 1.2))} />
            </>
          )}
        </nav>
      </div>

      <footer className="reader-foot">
        {canOriginal && book.textAvailable ? (
          <Segments label="View" value={original ? 'original' : 'text'} onChange={setTab} options={[['text', 'Text'], ['original', 'Original']]} />
        ) : <span />}
        <input type="range" aria-label="Page" min={0} max={Math.max(0, pageCount - 1)} value={page} style={{ '--fill': `${progress * 100}%` } as React.CSSProperties}
          onChange={(event) => goPage(String(Number(event.target.value) + 1))} />
        <form className="page-box" onSubmit={(event) => { event.preventDefault(); goPage(typed ?? ''); }}>
          <IconButton icon="chevron_left" label="Previous page" onClick={() => turn(-1)} />
          <label>Page <input aria-label="Go to page" inputMode="numeric" value={typed ?? page + 1} style={{ width: `${String(pageCount).length + 1.5}ch` }} onFocus={(event) => event.target.select()} onChange={(event) => setTyped(event.target.value)} onBlur={() => typed !== null && goPage(typed)} /> of {pageCount.toLocaleString()}</label>
          <IconButton icon="chevron_right" label="Next page" onClick={() => turn(1)} />
        </form>
        {sleeping && mine && <button type="button" className="sleep-now" onClick={() => setSheet('sleep')}><Icon name="timer" size={16} />{sleeping}</button>}
      </footer>

      {passage && !passageSheet && <PassageBar passage={passage} book={book} onSheet={setPassageSheet} onClose={() => setPassage(null)} />}
      {passage && passageSheet && <PassageSheets sheet={passageSheet} passage={passage} book={book} onClose={() => { setPassageSheet(null); setPassage(null); }} />}
      {sheet === 'ai' && <StudyWithAi bookId={book.id} onClose={() => setSheet(null)} />}
      {sheet === 'sleep' && <SleepSheet bookId={book.id} onClose={() => setSheet(null)} />}
      {sheet === 'narration' && <NarrationSheet bookId={book.id} onClose={() => setSheet(null)} />}
      {sheet === 'collect' && <AddToCollection books={[book]} onClose={() => setSheet(null)} />}
      {sheet === 'translate' && <TranslateSheet text={text.chunks.slice(pages[indexAt(pages, at)], pages[indexAt(pages, at) + 1] ?? text.chunks.length).join(' ')} onClose={() => setSheet(null)} />}
      {sheet === 'edit' && <TextEditor book={book} text={text} at={at} onClose={() => setSheet(null)} />}
    </div>
  );
}
