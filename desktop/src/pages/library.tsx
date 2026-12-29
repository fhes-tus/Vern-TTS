import { useEffect, useMemo, useState } from 'react';
import { api, type Classic } from '../api';
import { addClassic, read, removeBooks, toggleFavorite, toggleQueue } from '../app/books';
import { count, progressOf, through } from '../app/format';
import { play } from '../app/player';
import { syncReady } from '../app/sync';
import { bookPane, Screen, SettingsButton } from '../app/shell';
import { change, changeUi, fail, go, refreshLists, say, set, useApp } from '../app/store';
import { useLoaded } from '../app/use-loaded';
import { Cover } from '../kit/cover';
import { Button, Card, Chip, Confirm, Empty, Group, Icon, IconButton, Menu, MenuButton, MenuItem, PageHeader, Progress, SearchField, Section, Sheet, Tabs, type Anchor } from '../kit/kit';
import type { Book, Ui } from '../types';
import { AddToCollection, ListSheet } from './collections';
import { EditDetails } from './book';
import { bookSites } from './site';
import { lengthOf } from './home';

const sorts: [Ui['librarySort'], string][] = [
  ['updated', 'Last updated'],
  ['title', 'Title'],
  ['author', 'Author'],
  ['progress', 'Progress'],
  ['length', 'Length'],
];
const compare: Record<Ui['librarySort'], (a: Book, b: Book) => number> = {
  updated: (a, b) => b.updatedAt - a.updatedAt,
  title: (a, b) => a.title.localeCompare(b.title, undefined, { numeric: true }),
  author: (a, b) => (a.author || '\uffff').localeCompare(b.author || '\uffff') || a.title.localeCompare(b.title),
  progress: (a, b) => progressOf(b) - progressOf(a),
  length: (a, b) => a.characters - b.characters,
};

export function BookMenu({ book, onEdit, onDelete, onCollect }: { book: Book; onEdit: () => void; onDelete: () => void; onCollect: () => void }) {
  const queued = useApp((s) => s.settings.queue.includes(book.id));
  return (
    <>
      <MenuItem icon="menu_book" onClick={() => read(book)}>Read</MenuItem>
      <MenuItem icon="headphones" onClick={() => void play(book.id)}>Listen</MenuItem>
      <MenuItem icon="info" onClick={() => go('library', { id: book.id })}>Details</MenuItem>
      <hr />
      <MenuItem icon={book.favorite ? 'favorite_fill' : 'favorite'} onClick={() => void toggleFavorite(book)}>
        {book.favorite ? 'Remove from favourites' : 'Add to favourites'}
      </MenuItem>
      <MenuItem icon="queue_music" onClick={() => void toggleQueue(book)}>{queued ? 'Remove from queue' : 'Add to queue'}</MenuItem>
      <MenuItem icon="folder" onClick={onCollect}>Add to a collection</MenuItem>
      <MenuItem icon="edit" onClick={onEdit}>Edit title and author</MenuItem>
      <hr />
      <MenuItem icon="delete" danger onClick={onDelete}>Delete</MenuItem>
    </>
  );
}

export function Library() {
  const tab = useApp((s) => s.route.tab);
  const id = useApp((s) => s.route.id);
  const discover = tab === 'discover';
  const list = useApp((s) => s.ui.libraryList);
  const [searching, setSearching] = useState(tab === 'search');
  const [query, setQuery] = useState('');
  return (
    <Screen
      className="library"
      pane={bookPane(id)}
      floating={!discover && <Button kind="main" icon="add" onClick={() => set({ adding: true })}>Add</Button>}
    >
      <PageHeader title="Library">
        {searching ? (
          <SearchField autoFocus value={query} onChange={setQuery} placeholder={discover ? 'Search classics and book sites' : 'Search your books'} />
        ) : (
          <button type="button" data-search className="icon-btn" aria-label="Search" title="Search (Ctrl+F)" onClick={() => setSearching(true)}>
            <Icon name="search" />
          </button>
        )}
        {!discover && (
          <IconButton icon={list ? 'grid_view' : 'view_list'} label={list ? 'Show as covers' : 'Show as a list'} onClick={() => void changeUi({ libraryList: !list })} />
        )}
        <SettingsButton />
      </PageHeader>
      <Tabs options={[['mine', 'My books'], ['discover', 'Discover']]} value={discover ? 'discover' : 'mine'} onChange={(next) => go('library', { tab: next === 'mine' ? undefined : next })} />
      {discover ? <Discover query={query} /> : <MyBooks query={query} list={list} />}
    </Screen>
  );
}

function MyBooks({ query, list }: { query: string; list: boolean }) {
  const books = useApp((s) => s.books);
  const lists = useApp((s) => s.lists);
  const queue = useApp((s) => s.settings.queue);
  const sort = useApp((s) => s.ui.librarySort);
  const tilt = useApp((s) => s.ui.shelfTilt);
  const open = useApp((s) => s.route.id);
  const [filter, setFilter] = useState('all');
  const [chosen, setChosen] = useState<string[] | null>(null);
  const [menu, setMenu] = useState<{ book: Book; at: Anchor } | null>(null);
  const [editing, setEditing] = useState<Book | null>(null);
  const [deleting, setDeleting] = useState<Book[] | null>(null);
  const [collecting, setCollecting] = useState<Book[] | null>(null);
  const [editList, setEditList] = useState<string | null>(null);
  const [showQueue, setShowQueue] = useState(false);

  const filters = useMemo(() => {
    const all: { id: string; name: string; books: Book[]; always?: boolean }[] = [
      { id: 'all', name: 'All', books, always: true },
      { id: 'progress', name: 'In progress', books: books.filter((book) => progressOf(book) > 0 && progressOf(book) < 0.995) },
      { id: 'unread', name: 'Unread', books: books.filter((book) => book.position === 0) },
      { id: 'finished', name: 'Finished', books: books.filter((book) => progressOf(book) >= 0.995) },
      { id: 'favorite', name: 'Favourites', books: books.filter((book) => book.favorite) },
      { id: 'queue', name: 'Queue', books: queue.flatMap((id) => books.find((book) => book.id === id) ?? []) },
      ...lists
        .filter((one) => !one.archived)
        .map((one) => ({ id: `list:${one.id}`, name: one.title, always: true, books: one.items.flatMap((item) => books.find((book) => book.id === item.bookId) ?? []) })),
      ...[...new Set(books.map((book) => book.collection).filter((name): name is string => !!name))].sort().map((name) => ({ id: `group:${name}`, name, books: books.filter((book) => book.collection === name) })),
      ...[...new Set(books.map((book) => book.format))].sort().map((format) => ({ id: `format:${format}`, name: format, books: books.filter((book) => book.format === format) })),
    ];
    return all.filter((one) => one.always || one.books.length);
  }, [books, lists, queue]);
  const current = filters.find((one) => one.id === filter) ?? filters[0];
  const words = query.toLowerCase().trim();
  const ordered = current.id === 'queue' || current.id.startsWith('list:');
  const shown = current.books.filter((book) => !words || `${book.title} ${book.author}`.toLowerCase().includes(words));
  if (!ordered) shown.sort(compare[sort]);
  const listId = current.id.startsWith('list:') ? current.id.slice(5) : null;

  useEffect(() => {
    if (!chosen) return;
    const keys = (event: KeyboardEvent) => {
      if (document.querySelector('dialog[open]')) return;
      if (event.key === 'Escape') setChosen(null);
      else if (event.key === 'Delete' && chosen.length) setDeleting(books.filter((book) => chosen.includes(book.id)));
      else if (event.ctrlKey && event.key === 'a') {
        event.preventDefault();
        setChosen(shown.map((book) => book.id));
      }
    };
    addEventListener('keydown', keys);
    return () => removeEventListener('keydown', keys);
  });
  if (!books.length)
    return <Empty title="Nothing here yet" text="Add books and documents from this computer, from the web, or from the free classics." action="Add a book" onAction={() => set({ adding: true })} />;

  const pick = (book: Book) =>
    setChosen((now) => (now?.includes(book.id) ? now.filter((id) => id !== book.id) : [...(now ?? []), book.id]));
  const click = (book: Book, event: React.MouseEvent, action: () => void) => {
    if (chosen || event.ctrlKey) pick(book);
    else action();
  };
  return (
    <>
      <div className="chips scroll">
        {filters.map((one) => (
          <Chip key={one.id} on={one.id === current.id} onClick={() => setFilter(one.id)}>
            {one.name} ({one.books.length})
          </Chip>
        ))}
        <button type="button" className="chip plus" aria-label="New collection" title="New collection" onClick={() => setEditList('new')}>
          <Icon name="add" size={18} />
        </button>
      </div>
      {chosen ? (
        <div className="library-line choosing">
          <span>{count(chosen.length, 'book')} chosen</span>
          <span className="grow" />
          <Button kind="text" onClick={() => setChosen(shown.map((book) => book.id))}>Choose all</Button>
          <Button kind="text" disabled={!chosen.length} onClick={() => setCollecting(books.filter((book) => chosen.includes(book.id)))}>Add to a collection</Button>
          <Button kind="text" disabled={!chosen.length} onClick={() => { void change({ queue: [...new Set([...queue, ...chosen])] }); setChosen(null); say('Added to the queue'); }}>Add to queue</Button>
          <Button kind="text" className="bad" disabled={!chosen.length} onClick={() => setDeleting(books.filter((book) => chosen.includes(book.id)))}>Delete</Button>
          <IconButton icon="close" label="Stop choosing" onClick={() => setChosen(null)} />
        </div>
      ) : (
        <div className="library-line">
          <span className="quiet small">Saved items: {shown.length}</span>
          <span className="grow" />
          {current.id === 'queue' && shown.length > 0 && (
            <>
              <Button kind="text" onClick={() => setShowQueue(true)}>Change order</Button>
              <Button kind="text" onClick={() => void play(shown[0].id)}>Play queue</Button>
            </>
          )}
          {listId && <Button kind="text" onClick={() => setEditList(listId)}>Edit collection</Button>}
          <Button kind="text" onClick={() => setChosen([])}>Choose</Button>
          {!ordered && (
            <MenuButton label="Sort" text={`Sort: ${sorts.find((one) => one[0] === sort)![1]}`}>
              {sorts.map(([id, name]) => (
                <MenuItem key={id} checked={id === sort} onClick={() => void changeUi({ librarySort: id })}>{name}</MenuItem>
              ))}
            </MenuButton>
          )}
        </div>
      )}
      {!shown.length && (
        <Empty title={words ? 'No book has that name' : 'No books here yet'} text={words ? 'Try part of the title or the author.' : listId ? 'Choose books and add them to this collection.' : 'Books will show here when they match.'} />
      )}
      <div className={list ? 'book-rows' : `book-grid ${tilt ? 'tilt' : ''}`}>
        {shown.map((book) => {
          const on = chosen?.includes(book.id);
          const context = (event: React.MouseEvent) => {
            event.preventDefault();
            setMenu({ book, at: { x: event.clientX, y: event.clientY } });
          };
          return (
            <article key={book.id} className={`${on ? 'chosen' : ''} ${open === book.id ? 'open' : ''}`} onContextMenu={context}>
              <div className="cover-place" onClickCapture={(event) => { if (chosen || event.ctrlKey) { event.stopPropagation(); pick(book); } }}>
                <Cover book={book} onClick={() => go('library', { id: book.id })} />
                {book.favorite && <span className="badge"><Icon name="star_fill" size={14} /></span>}
                {chosen && <span className="tick"><Icon name={on ? 'check_circle' : 'radio_button_unchecked'} /></span>}
              </div>
              <button type="button" className="book-text" onClick={(event) => click(book, event, () => read(book))}>
                <span className="book-title">{book.title}</span>
                {list && <span className="quiet small">{book.author || 'Unknown author'}</span>}
                {list && <span className="quiet small">{book.format} · {lengthOf(book)}</span>}
                <span className="quiet small">{through(book)}</span>
                <Progress value={progressOf(book)} />
              </button>
              <IconButton
                icon="more_vert"
                size={20}
                label={`More for ${book.title}`}
                aria-haspopup="menu"
                onClick={(event) => {
                  const box = event.currentTarget.getBoundingClientRect();
                  setMenu({ book, at: { x: box.right, y: box.bottom, right: true } });
                }}
              />
            </article>
          );
        })}
      </div>
      {current.id === 'all' && !words && !chosen && <PhoneShelf />}
      {menu && (
        <Menu at={menu.at} onClose={() => setMenu(null)}>
          <BookMenu book={menu.book} onEdit={() => setEditing(menu.book)} onDelete={() => setDeleting([menu.book])} onCollect={() => setCollecting([menu.book])} />
          <MenuItem icon="check_circle" onClick={() => setChosen([menu.book.id])}>Choose several</MenuItem>
        </Menu>
      )}
      {editing && <EditDetails book={editing} onClose={() => setEditing(null)} />}
      {collecting && <AddToCollection books={collecting} onClose={() => { setCollecting(null); setChosen(null); }} />}
      {editList && <ListSheet id={editList === 'new' ? null : editList} onClose={() => { setEditList(null); void refreshLists(); }} />}
      {showQueue && <QueueSheet onClose={() => setShowQueue(false)} />}
      {deleting && <DeleteBooks books={deleting} onClose={() => { setDeleting(null); setChosen(null); }} />}
    </>
  );
}
/** Books that are on the paired phone only. The phone brings one over the next time it syncs. */
function PhoneShelf() {
  const version = useApp((s) => s.syncVersion);
  const books = useApp((s) => s.books);
  const [again, setAgain] = useState(0);
  const there = useLoaded(() => (syncReady ? api.remoteBooks() : Promise.resolve([])), [version, books.length, again]);
  if (!there?.length) return null;
  const act = (work: Promise<void>) => void work.then(() => setAgain((n) => n + 1), fail);
  return (
    <Section title="On your phone" note="Choose a book to have it here too. It comes over the next time Vern opens on your phone.">
      <div className="book-grid">
        {there.map((one) => (
          <article key={one.key} className={one.wanted ? '' : 'away'}>
            <Cover book={{ ...one, id: one.key }} />
            <button type="button" className="book-text" aria-pressed={one.wanted} onClick={() => act(api.wantRemoteBook(one.key, !one.wanted))}>
              <span className="book-title">{one.title}</span>
              <span className={`small ${one.wanted ? 'accent' : 'quiet'}`}>{one.wanted ? 'Comes over next time' : one.part ? `${Math.round(one.part / 100)}% read` : 'Not started'}</span>
            </button>
            <MenuButton label={`More for ${one.title}`}>
              <MenuItem icon={one.wanted ? 'undo' : 'download'} onClick={() => act(api.wantRemoteBook(one.key, !one.wanted))}>{one.wanted ? 'Leave it on the phone' : 'Bring it here'}</MenuItem>
              <MenuItem icon="close" onClick={() => act(api.hideRemoteBook(one.key))}>Hide from this shelf</MenuItem>
            </MenuButton>
          </article>
        ))}
      </div>
    </Section>
  );
}
export function DeleteBooks({ books, onClose }: { books: Book[]; onClose: () => void }) {
  return (
    <Confirm
      title={books.length === 1 ? 'Delete this book?' : `Delete ${books.length} books?`}
      text={`${books.length === 1 ? `“${books[0].title}”` : 'They'} and the bookmarks, highlights, book notes, cards and quizzes made from ${books.length === 1 ? 'it' : 'them'} will be removed from Vern. Your original files are not touched. This cannot be undone.`}
      action="Delete"
      onClose={onClose}
      onConfirm={() => void removeBooks(books.map((book) => book.id)).catch(fail)}
    />
  );
}
export function QueueSheet({ onClose }: { onClose: () => void }) {
  const queue = useApp((s) => s.settings.queue);
  const books = useApp((s) => s.books);
  const move = (at: number, to: number) => {
    const next = [...queue];
    next.splice(to, 0, ...next.splice(at, 1));
    void change({ queue: next });
  };
  return (
    <Sheet title="Queue" onClose={onClose}>
      {!queue.length && <p className="quiet">Add books to hear them one after another.</p>}
      {queue.length > 0 && (
        <Group>
          {queue.map((id, at) => {
            const book = books.find((one) => one.id === id);
            if (!book) return null;
            return (
              <div
                className="row queue-row"
                key={id}
                draggable
                onDragStart={(event) => event.dataTransfer.setData('text/vern-queue', String(at))}
                onDragOver={(event) => event.dataTransfer.types.includes('text/vern-queue') && event.preventDefault()}
                onDrop={(event) => {
                  event.preventDefault();
                  move(Number(event.dataTransfer.getData('text/vern-queue')), at);
                }}
              >
                <Icon name="drag_indicator" className="quiet" />
                <Cover book={book} className="tiny" />
                <span className="row-text">
                  <span className="book-title">{book.title}</span>
                  <span className="row-detail">{through(book)}</span>
                </span>
                <IconButton icon="arrow_upward" size={18} label="Move up" disabled={!at} onClick={() => move(at, at - 1)} />
                <IconButton icon="arrow_downward" size={18} label="Move down" disabled={at === queue.length - 1} onClick={() => move(at, at + 1)} />
                <IconButton icon="close" size={18} label="Remove" onClick={() => void change({ queue: queue.filter((one) => one !== id) })} />
              </div>
            );
          })}
        </Group>
      )}
    </Sheet>
  );
}

/** The sites Vern opens in its own window. What was typed is searched for there. */
function BookExplorer({ query }: { query: string }) {
  return (
    <Section title={query ? `Search “${query}” on` : 'Book Explorer'} note="The site opens inside Vern, shut off from your library and your computer. It cannot leave its own address, and Vern checks every file before you can add it.">
      <div className="sites">
        {bookSites.map((site) => (
          <Card key={site.id} className="site-card" onClick={() => go('site', { id: site.id, tab: query || undefined })}>
            <span className="row-icon blue"><Icon name="language" /></span>
            <span><b>{site.name}</b><span className="quiet small">{site.detail}</span></span>
          </Card>
        ))}
      </div>
    </Section>
  );
}

/** The same book for a whole week, chosen by the calendar. */
const weekly = (books: Classic[]) => books[Math.floor((Date.now() / 86_400_000 + 3) / 7) % books.length];
const asBook = (one: Classic) => ({ id: one.id, title: one.title, author: one.author, format: 'Classic', cover: `/covers/${one.id}.jpg` });
function Discover({ query }: { query: string }) {
  const shelf = useApp((s) => s.books);
  const [books, setBooks] = useState<Classic[]>([]);
  const [category, setCategory] = useState('All');
  const [open, setOpen] = useState<Classic | null>(null);
  const [busy, setBusy] = useState('');
  const load = () => void api.classics().then(setBooks).catch(fail);
  useEffect(load, [shelf]);
  if (!books.length) return null;
  const pick = weekly(books);
  const words = query.toLowerCase().trim();
  const shown = books.filter((one) => (category === 'All' || one.category === category) && (!words || `${one.title} ${one.author}`.toLowerCase().includes(words)));
  const get = async (one: Classic) => {
    if (one.bookId) return read({ id: one.bookId });
    setBusy(one.id);
    try {
      const id = await addClassic(one);
      setOpen(null);
      go('library', { id });
    } catch (reason) {
      fail(reason);
    } finally {
      setBusy('');
    }
  };
  const label = (one: Classic) => (one.bookId ? 'Read' : busy === one.id ? 'Downloading…' : 'Add to library');
  return (
    <>
      {!words && category === 'All' && (
        <div className="hero week">
          <Cover book={asBook(pick)} onClick={() => setOpen(pick)} />
          <div className="hero-text">
            <span className="hero-label">This week’s pick</span>
            <button type="button" className="book-title hero-title" onClick={() => setOpen(pick)}>{pick.title}</button>
            <span className="hero-quiet">{pick.author}</span>
            <p>{pick.description}</p>
            <div className="hero-actions">
              <Button kind="main" disabled={!!busy} onClick={() => void get(pick)}>{label(pick)}</Button>
            </div>
          </div>
        </div>
      )}
      <BookExplorer query={query.trim()} />
      <Section title="Classics" note="Free classics from Project Gutenberg. Vern downloads a book only when you add it.">
        <div className="chips scroll">
          {['All', ...new Set(books.map((one) => one.category))].map((name) => (
            <Chip key={name} on={name === category} onClick={() => setCategory(name)}>{name}</Chip>
          ))}
        </div>
        {!shown.length && <Empty title="No classic has that name" text="Try part of the title or the author, or search one of the sites above." />}
        <div className="book-grid">
          {shown.map((one) => (
            <article key={one.id}>
              <Cover book={shelf.find((book) => book.id === one.bookId) ?? asBook(one)} onClick={() => setOpen(one)} />
              <button type="button" className="book-text" onClick={() => setOpen(one)}>
                <span className="book-title">{one.title}</span>
                <span className="quiet small">{one.author}</span>
                {one.bookId && <span className="accent small">In your library</span>}
              </button>
            </article>
          ))}
        </div>
      </Section>
      {open && (
        <Sheet
          title={open.title}
          onClose={() => setOpen(null)}
          footer={
            <>
              {busy === open.id && <Button kind="text" onClick={() => void api.cancelClassic(open.id).catch(fail)}>Cancel download</Button>}
              <Button kind="main" disabled={!!busy} onClick={() => void get(open)}>{label(open)}</Button>
            </>
          }
        >
          <div className="classic">
            <Cover book={asBook(open)} />
            <div>
              <p><b>By {open.author}</b></p>
              <p className="quiet small">{open.category} · about {Math.round(open.minutes / 60) || 1} h</p>
              <p>{open.description}</p>
            </div>
          </div>
        </Sheet>
      )}
    </>
  );
}
