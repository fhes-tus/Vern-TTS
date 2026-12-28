import { useMemo, useState } from 'react';
import { read } from '../app/books';
import { count, dayKey, dayMinutes, daysByDate, pagesOf, progressOf, streaks, through } from '../app/format';
import { toggle, usePlayer } from '../app/player';
import { Flame, Rhythm } from '../app/rhythm';
import { bookPane, Screen, SettingsButton } from '../app/shell';
import { change, go, set, useApp } from '../app/store';
import { Cover } from '../kit/cover';
import { Button, Group, IconButton, PageHeader, Progress, Row, Section, Sheet } from '../kit/kit';
import type { Book } from '../types';

function greeting(name: string, hour: number) {
  const words =
    hour < 4 ? 'Good to see you'
    : hour < 6 ? 'Welcome to a new day'
    : hour === 6 ? 'Rise and shine'
    : hour < 12 ? 'Good morning'
    : hour < 17 ? 'Good afternoon'
    : hour < 21 ? 'Good evening'
    : 'Good night';
  return name.trim() ? `${words}, ${name.trim()}` : words;
}
export function GoalSheet({ onClose }: { onClose: () => void }) {
  const goal = useApp((s) => s.settings.dailyGoalMinutes);
  return (
    <Sheet title="Daily reading goal" onClose={onClose}>
      <p className="quiet">A small target to help make reading a habit. Reading and listening both count.</p>
      <div className="chips">
        {[0, 5, 10, 15, 20, 30, 45, 60, 90, 120].map((minutes) => (
          <button
            type="button"
            key={minutes}
            className={`chip ${minutes === goal ? 'on' : ''}`}
            aria-pressed={minutes === goal}
            onClick={() => {
              void change({ dailyGoalMinutes: minutes });
              onClose();
            }}
          >
            {minutes ? `${minutes} min` : 'No goal'}
          </button>
        ))}
      </div>
    </Sheet>
  );
}

function Hero({ book, onHide }: { book: Book; onHide: () => void }) {
  const colour = useApp((s) => s.ui.colourfulCard);
  const playing = usePlayer((s) => s.playing && s.bookId === book.id);
  const started = book.position > 0;
  return (
    <div className={`hero ${colour ? 'colour' : ''}`}>
      <Cover book={book} onClick={() => go('home', { id: book.id })} />
      <div className="hero-text">
        <span className="hero-label">{started ? 'Continue reading' : 'Start reading'}</span>
        <button type="button" className="book-title hero-title" onClick={() => read(book)}>
          {book.title}
        </button>
        {book.author && <span className="hero-quiet">{book.author}</span>}
        <span className="grow" />
        <span className="hero-quiet small">
          {book.format} · {through(book)}
        </span>
        <Progress value={progressOf(book)} />
        <div className="hero-actions">
          <Button kind="main" icon="menu_book" onClick={() => read(book)}>
            {started ? 'Continue' : 'Read'}
          </Button>
          <IconButton raised icon={playing ? 'pause_fill' : 'headphones'} label={playing ? 'Pause' : 'Listen'} onClick={() => toggle(book.id)} />
        </div>
      </div>
      <IconButton icon="close" size={18} label="Hide this book here" className="hero-close" onClick={onHide} />
    </div>
  );
}
export function Shelf({ books, page, detail }: { books: Book[]; page: 'home' | 'library' | 'study'; detail?: (book: Book) => string }) {
  return (
    <div className="shelf">
      {books.map((book) => (
        <div key={book.id} className="shelf-book">
          <Cover book={book} onClick={() => (page === 'study' ? go('studybook', { id: book.id }) : go(page, { id: book.id }))} />
          <button type="button" className="book-title" onClick={() => (page === 'study' ? go('studybook', { id: book.id }) : read(book))}>
            {book.title}
          </button>
          <span className="quiet small">{detail ? detail(book) : through(book)}</span>
          {!detail && progressOf(book) > 0 && <Progress value={progressOf(book)} />}
        </div>
      ))}
    </div>
  );
}

export function Home() {
  const books = useApp((s) => s.books);
  const last = useApp((s) => s.settings.lastBook);
  const goal = useApp((s) => s.settings.dailyGoalMinutes);
  const name = useApp((s) => s.ui.name);
  const rest = useApp((s) => s.ui.restDay);
  const activity = useApp((s) => s.activity);
  const id = useApp((s) => s.route.id);
  const [hidden, setHidden] = useState<string[]>([]);
  const [goals, setGoals] = useState(false);
  const shown = books.filter((book) => !hidden.includes(book.id));
  const hero = shown.find((book) => book.id === last) ?? shown[0];
  const recent = books.filter((book) => book.id !== hero?.id).slice(0, 12);
  const minutes = Math.floor(dayMinutes(daysByDate(activity).get(dayKey(new Date()))));
  const streak = useMemo(() => streaks(activity, rest).current, [activity, rest]);
  return (
    <Screen pane={bookPane(id)}>
      <PageHeader title={greeting(name, new Date().getHours())}>
        <IconButton icon="search" label="Search your library" onClick={() => go('library', { tab: 'search' })} />
        <SettingsButton />
      </PageHeader>
      {hero ? (
        <>
          <div className="home-top">
            <Hero book={hero} onHide={() => setHidden([...hidden, hero.id])} />
            <Rhythm onInsights={() => go('insights')} />
          </div>
          <div className="today">
            <button type="button" data-tip="goal" onClick={() => setGoals(true)}>
              <b>{minutes}</b> {goal ? `of ${goal} min today` : 'min today'}
              {goal ? <Progress value={minutes / goal} /> : <span className="accent">Set a goal</span>}
            </button>
            {streak >= 2 && (
              <button type="button" onClick={() => go('insights')}>
                <Flame /> {streak}-day streak
              </button>
            )}
          </div>
          {recent.length > 0 && (
            <Section title="Recent books" action="See all" onAction={() => go('library')}>
              <Shelf books={recent} page="home" />
            </Section>
          )}
        </>
      ) : (
        <div className="first">
          <img src="/art/vern_setup_bookshelf.jpg" alt="" />
          <div>
            <h2>Your shelf is ready</h2>
            <p className="quiet">Add a book or a document, or choose one of the free classics.</p>
            <Button kind="main" icon="add" onClick={() => set({ adding: true })}>
              Add a book
            </Button>
          </div>
        </div>
      )}
      <Group className="home-links">
        <Row icon="newsstand" hue="blue" title="Discover books" detail="Find your next read" onClick={() => go('library', { tab: 'discover' })} />
        <Row icon="add" hue="teal" title="Add a book or document" onClick={() => set({ adding: true })} />
      </Group>
      {goals && <GoalSheet onClose={() => setGoals(false)} />}
    </Screen>
  );
}
export const lengthOf = (book: Book) => (/^PPTX$/.test(book.format) ? count(pagesOf(book), 'slide') : count(pagesOf(book), 'page'));
