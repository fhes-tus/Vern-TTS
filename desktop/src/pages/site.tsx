// The free book sites, inside Vern's window. The site itself is a web view of its own, kept apart in book_sites.rs.
import { useCallback, useEffect, useRef, useState } from 'react';
import { api, type SiteBook, type SiteNews } from '../api';
import { addSiteBook, read, withoutSite } from '../app/books';
import { back, fail, message, useApp } from '../app/store';
import { Button, Icon, IconButton, SearchField } from '../kit/kit';

export const bookSites = [
  { id: 'gutenberg', name: 'Project Gutenberg', detail: '70,000+ classics whose copyright has ended' },
  { id: 'standardebooks', name: 'Standard Ebooks', detail: 'Classics, carefully set for modern readers' },
  { id: 'openlibrary', name: 'Open Library', detail: 'Millions of books to borrow and read' },
  { id: 'manybooks', name: 'ManyBooks', detail: '50,000+ free titles in every genre' },
  { id: 'oceanofpdf', name: 'Ocean of PDF', detail: 'A wide search for books and manuscripts' },
] as const;

type Notice =
  | { is: 'stopped' | 'failed' | 'busy'; text: string }
  | { is: 'ready'; book: SiteBook }
  | { is: 'added'; id: string; name: string };

// Opening and closing wait for each other, so a site that was left quickly is closed as well.
let turn: Promise<unknown> = Promise.resolve();
const inTurn = (work: () => Promise<unknown>) => (turn = turn.then(work, work));

const size = (bytes: number) => (bytes < 1_048_576 ? `${Math.max(1, Math.round(bytes / 1024))} KB` : `${(bytes / 1_048_576).toFixed(1)} MB`);
const place = (element: HTMLElement) => {
  const { x, y, width, height } = element.getBoundingClientRect();
  return { x, y, width, height };
};

export function SitePage({ id, query }: { id: string; query: string }) {
  const site = bookSites.find((one) => one.id === id)!;
  const hole = useRef<HTMLDivElement>(null);
  const covered = useApp((s) => s.adding);
  const [words, setWords] = useState(query);
  const [host, setHost] = useState('');
  const [title, setTitle] = useState('');
  const [loading, setLoading] = useState(true);
  const [notice, setNotice] = useState<Notice | null>(null);
  const [adding, setAdding] = useState(false);

  const hear = useCallback((news: SiteNews) => {
    if (news.kind === 'page') {
      setHost(new URL(news.url).hostname.replace(/^www\./, ''));
      setLoading(news.loading);
    } else if (news.kind === 'title') setTitle(news.title);
    else if (news.kind === 'stopped') setNotice((now) => (now?.is === 'ready' || now?.is === 'busy' ? now : { is: 'stopped', text: `Vern stopped the page from going to ${news.host}.` }));
    else if (news.kind === 'downloading') setNotice({ is: 'busy', text: 'Downloading. Vern checks the file before you can add it.' });
    else if (news.kind === 'failed') setNotice({ is: 'failed', text: news.reason });
    else setNotice({ is: 'ready', book: news });
  }, []);

  useEffect(() => {
    let stop = () => {};
    let left = false;
    void inTurn(async () => {
      stop = await api.onBookSite((news) => !left && hear(news));
      if (!left && hole.current) await api.openBookSite(id, query, place(hole.current));
    }).catch((reason) => setNotice({ is: 'failed', text: message(reason) }));
    return () => {
      left = true;
      void inTurn(async () => {
        stop();
        await api.closeBookSite();
      });
    };
  }, [id, query, hear]);

  // The site lies above the page, so it makes room for the bar and for sheets.
  useEffect(() => {
    const element = hole.current!;
    const move = () => void inTurn(() => api.placeBookSite(place(element), !covered)).catch(() => {});
    const watch = new ResizeObserver(move);
    watch.observe(element);
    addEventListener('resize', move);
    move();
    return () => {
      watch.disconnect();
      removeEventListener('resize', move);
    };
  }, [covered]);

  const steer = (way: 'back' | 'forward' | 'reload') => void api.steerBookSite(way).catch(fail);
  const add = async (book: SiteBook) => {
    setAdding(true);
    try {
      const added = await addSiteBook(book, title);
      setNotice({ is: 'added', ...added });
    } catch (reason) {
      setNotice({ is: 'failed', text: message(reason) });
    } finally {
      setAdding(false);
    }
  };
  return (
    <div className="site">
      <header className="site-bar">
        <IconButton icon="arrow_back" label="Previous page" onClick={() => steer('back')} />
        <IconButton icon="arrow_forward" label="Next page" onClick={() => steer('forward')} />
        <IconButton icon="refresh" label="Load again" onClick={() => steer('reload')} />
        <div className="site-name">
          <h1>{site.name}</h1>
          <span className="quiet small"><Icon name="lock" size={14} /> {loading ? 'Loading…' : `${host}${title ? ` · ${title}` : ''}`}</span>
        </div>
        <form onSubmit={(event) => { event.preventDefault(); void api.searchBookSite(id, words).catch(fail); }}>
          <SearchField value={words} onChange={setWords} placeholder={`Search ${site.name}`} />
        </form>
        <Button icon="close" onClick={back}>Close</Button>
      </header>
      {notice && (
        <div className={`site-note ${notice.is}`} role="status">
          {notice.is === 'ready' ? (
            <>
              <Icon name="check_circle" />
              <span className="grow"><b>{withoutSite(notice.book.name) || withoutSite(title) || 'Your book'}</b> · {notice.book.format.toUpperCase()} · {size(notice.book.bytes)} · from {notice.book.host}</span>
              <Button kind="text" disabled={adding} onClick={() => { setNotice(null); void api.discardSiteBook().catch(fail); }}>Delete</Button>
              <Button kind="main" disabled={adding} onClick={() => void add(notice.book)}>{adding ? 'Adding…' : 'Add to library'}</Button>
            </>
          ) : notice.is === 'added' ? (
            <>
              <Icon name="check_circle" />
              <span className="grow"><b>{notice.name}</b> is in your library.</span>
              <Button kind="text" onClick={() => setNotice(null)}>Keep looking</Button>
              <Button kind="main" onClick={() => read({ id: notice.id })}>Read</Button>
            </>
          ) : (
            <>
              {notice.is === 'busy' ? <span className="spinner" /> : <Icon name="info" />}
              <span className="grow">{notice.text}</span>
              {notice.is !== 'busy' && <IconButton icon="close" label="Dismiss" size={18} onClick={() => setNotice(null)} />}
            </>
          )}
        </div>
      )}
      <div ref={hole} className="site-hole"><span className="spinner" /></div>
    </div>
  );
}
