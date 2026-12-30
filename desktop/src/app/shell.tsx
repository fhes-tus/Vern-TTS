import { useEffect, useLayoutEffect, useRef, useState, type ReactNode } from 'react';
import { Cover } from '../kit/cover';
import { Button, Icon, IconButton, Logo, Row, type IconName } from '../kit/kit';
import { AddSheet } from '../pages/add';
import { BookPane } from '../pages/book';
import { addFiles } from './books';
import { app, back, forward, go, scrollPlaces, set, useApp, useBook, type Page } from './store';
import { closePlayer, player, skip, toggle, usePlayer } from './player';
import { Rhythm } from './rhythm';
import { Tips } from './tips';

const tabs: { page: Page; name: string; icon: IconName; holds: Page[] }[] = [
  { page: 'home', name: 'Home', icon: 'nav_home', holds: ['insights', 'history'] },
  { page: 'library', name: 'Library', icon: 'nav_newsstand', holds: ['read', 'listen', 'speed', 'collections', 'site'] },
  { page: 'study', name: 'Study', icon: 'nav_study', holds: ['bookmarks', 'vocabulary', 'cards', 'quizzes', 'studybook', 'make', 'dictionary'] },
  { page: 'notes', name: 'Notes', icon: 'nav_notebook', holds: [] },
];

/** Reading and the book sites fill the window. */
const alone = (page: Page) => page === 'read' || page === 'listen' || page === 'speed' || page === 'site';

function Rail() {
  const page = useApp((s) => s.route.page);
  const labels = useApp((s) => s.ui.navLabels);
  const [open, setOpen] = useState(false);
  const wide = useRef<HTMLElement>(null);
  useEffect(() => {
    if (!open) return;
    const away = (event: Event) => {
      if (event instanceof KeyboardEvent ? event.key === 'Escape' : !wide.current?.contains(event.target as Node)) setOpen(false);
    };
    addEventListener('pointerdown', away);
    addEventListener('keydown', away);
    return () => {
      removeEventListener('pointerdown', away);
      removeEventListener('keydown', away);
    };
  }, [open]);
  const visit = (target: Page, tab?: string) => {
    setOpen(false);
    go(target, { tab });
  };
  return (
    <aside className="rail-space">
      <nav ref={wide} className={`rail ${open ? 'open' : ''}`} aria-label="Main">
        <div className="rail-top">
          <IconButton icon="menu" label={open ? 'Close menu' : 'Open menu'} aria-expanded={open} onClick={() => setOpen(!open)} />
          {open && (
            <span className="rail-brand">
              <Logo size={22} /> Vern
            </span>
          )}
        </div>
        {tabs.map((tab) => {
          const here = tab.page === page || tab.holds.includes(page);
          return (
            <button
              type="button"
              key={tab.page}
              className={`rail-tab ${here ? 'here' : ''}`}
              aria-current={here ? 'page' : undefined}
              aria-label={tab.name}
              title={labels || open ? undefined : tab.name}
              onClick={() => visit(tab.page)}
            >
              <Icon name={(here ? `${tab.icon}_fill` : tab.icon) as IconName} />
              {(labels || open) && <span>{tab.name}</span>}
            </button>
          );
        })}
        {open && (
          <div className="rail-more">
            <div className="card group">
              <Row icon="insights" hue="violet" title="Reading Insights" onClick={() => visit('insights')} />
              <Row icon="history" hue="teal" title="Reading History" onClick={() => visit('insights', 'history')} />
              <Row icon="cloud_upload" hue="pink" title="Backup" onClick={() => visit('settings', 'backup')} />
              <Row icon="settings" hue="blue" title="Settings" onClick={() => visit('settings')} />
            </div>
            <Rhythm onInsights={() => visit('insights')} />
          </div>
        )}
      </nav>
    </aside>
  );
}

function MiniPlayer() {
  const id = usePlayer((s) => s.bookId);
  const playing = usePlayer((s) => s.playing);
  const preparing = usePlayer((s) => s.preparing);
  const book = useBook(id ?? undefined);
  const page = useApp((s) => s.route.page);
  if (!book || alone(page)) return null;
  return (
    <div className="mini" role="region" aria-label="Player">
      <IconButton icon="close" label="Close the player" size={20} onClick={() => void closePlayer()} />
      <Cover book={book} className="mini-cover" onClick={() => go('listen', { id: book.id })} />
      <button type="button" className="mini-text" onClick={() => go('listen', { id: book.id })}>
        <span className="book-title">{book.title}</span>
        <span className="quiet">
          {playing ? (preparing ? 'Preparing' : 'Playing') : 'Paused'} · Sentence {(book.position + 1).toLocaleString()} of{' '}
          {book.sentences.toLocaleString()}
        </span>
      </button>
      <IconButton raised icon="skip_previous_fill" label="Previous sentence" size={20} onClick={() => skip(-1)} />
      <button type="button" className="play-key" aria-label={playing ? 'Pause' : 'Play'} onClick={() => toggle()}>
        <Icon name={playing ? 'pause_fill' : 'play_arrow_fill'} size={26} />
      </button>
      <IconButton raised icon="skip_next_fill" label="Next sentence" size={20} onClick={() => skip(1)} />
      <span className="mini-line" style={{ width: `${((book.position + 1) / book.sentences) * 100}%` }} />
    </div>
  );
}

function Toasts() {
  const toast = useApp((s) => s.toast);
  const importing = useApp((s) => s.importing);
  return (
    <div className="toasts" aria-live="polite">
      {importing && (
        <div className="toast">
          <span className="spinner" />
          <span>
            {importing.total > 1 ? `Adding ${importing.at} of ${importing.total}: ` : 'Adding '}
            {importing.name}
          </span>
        </div>
      )}
      {toast && (
        <div className={`toast ${toast.bad ? 'bad' : ''}`} key={toast.key} role={toast.bad ? 'alert' : undefined}>
          {toast.bad && <Icon name="error" size={20} />}
          <span>{toast.text}</span>
          {toast.action && (
            <Button
              kind="text"
              onClick={() => {
                set({ toast: null });
                toast.onAction?.();
              }}
            >
              {toast.action}
            </Button>
          )}
          {toast.bad && <IconButton icon="close" label="Dismiss" size={18} onClick={() => set({ toast: null })} />}
        </div>
      )}
    </div>
  );
}

/** A page with a scroller of its own that comes back to where it was. */
export function Screen({ children, className = '', pane, floating }: { children: ReactNode; className?: string; pane?: ReactNode; floating?: ReactNode }) {
  const key = useApp((s) => s.route.key);
  const scroller = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    if (scroller.current) scroller.current.scrollTop = scrollPlaces.get(key) ?? scroller.current.scrollTop;
  }, [key]);
  return (
    <div className={`screen ${pane ? 'with-pane' : ''}`}>
      <div className="screen-main">
        <main ref={scroller} className="scroller" onScroll={(event) => scrollPlaces.set(app().route.key, event.currentTarget.scrollTop)}>
          <div className={`page ${className}`}>{children}</div>
        </main>
        {floating && <div className="floating">{floating}</div>}
      </div>
      {pane && <aside className="pane">{pane}</aside>}
    </div>
  );
}
export const bookPane = (id: string | undefined) => (id ? <BookPane key={id} id={id} /> : undefined);
export const SettingsButton = () => <IconButton icon="settings" label="Settings" onClick={() => go('settings')} />;

/** Files dropped anywhere on the window become books. */
function DropZone() {
  const [over, setOver] = useState(false);
  useEffect(() => {
    let depth = 0;
    const files = (event: DragEvent) => !!event.dataTransfer?.types.includes('Files');
    const enter = (event: DragEvent) => files(event) && ++depth && setOver(true);
    const leave = (event: DragEvent) => {
      if (files(event) && --depth <= 0) setOver(false);
    };
    const move = (event: DragEvent) => files(event) && event.preventDefault();
    const drop = (event: DragEvent) => {
      depth = 0;
      setOver(false);
      if (!files(event) || event.defaultPrevented) return;
      event.preventDefault();
      void addFiles([...event.dataTransfer!.files]);
    };
    addEventListener('dragenter', enter);
    addEventListener('dragleave', leave);
    addEventListener('dragover', move);
    addEventListener('drop', drop);
    return () => {
      removeEventListener('dragenter', enter);
      removeEventListener('dragleave', leave);
      removeEventListener('dragover', move);
      removeEventListener('drop', drop);
    };
  }, []);
  return over ? (
    <div className="drop">
      <div>
        <Icon name="upload_file" size={48} />
        <h2>Drop to add to your library</h2>
      </div>
    </div>
  ) : null;
}

/** Keys that work everywhere. The reader adds its own. */
function useKeys() {
  useEffect(() => {
    const press = (event: KeyboardEvent) => {
      if (event.defaultPrevented) return;
      const dialog = document.querySelector('dialog[open]');
      if (event.altKey && event.key === 'ArrowLeft') {
        event.preventDefault();
        if (!dialog) back();
        return;
      }
      if (event.altKey && event.key === 'ArrowRight') {
        event.preventDefault();
        if (!dialog) forward();
        return;
      }
      if (dialog) return;
      if (event.ctrlKey && !event.shiftKey && !event.altKey) {
        const tab = tabs[Number(event.key) - 1];
        if (tab) go(tab.page);
        else if (event.key === 'o') set({ adding: true });
        else if (event.key === ',') go('settings');
        else if (event.key === 'f') {
          const field = [...document.querySelectorAll<HTMLElement>('main input[type=search], [data-search]')].find((one) => one.offsetParent);
          if (!field) return;
          if (field instanceof HTMLInputElement) field.select();
          else field.click();
        } else return;
        event.preventDefault();
        return;
      }
      if ((event.target as HTMLElement).closest('input,textarea,select,button,[contenteditable]')) return;
      // The reading pages start their own book with this key.
      if (event.key === ' ' && player().bookId && !alone(app().route.page)) {
        event.preventDefault();
        toggle();
      }
    };
    const mouse = (event: MouseEvent) => {
      if (event.button === 3) back();
      if (event.button === 4) forward();
    };
    addEventListener('keydown', press);
    addEventListener('mouseup', mouse);
    return () => {
      removeEventListener('keydown', press);
      removeEventListener('mouseup', mouse);
    };
  }, []);
}

export function Shell({ children }: { children: ReactNode }) {
  const page = useApp((s) => s.route.page);
  const adding = useApp((s) => s.adding);
  useKeys();
  return (
    <div className={`shell ${alone(page) ? 'alone' : ''}`}>
      {!alone(page) && <Rail />}
      {children}
      <MiniPlayer />
      <Toasts />
      <Tips />
      <DropZone />
      {adding && <AddSheet onClose={() => set({ adding: false })} />}
    </div>
  );
}
