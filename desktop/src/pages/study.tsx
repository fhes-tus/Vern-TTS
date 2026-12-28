import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { api } from '../api';
import { tasks, type Task } from '../app/ai';
import { read } from '../app/books';
import { count, progressOf, through } from '../app/format';
import { speakText } from '../app/player';
import { Screen, SettingsButton } from '../app/shell';
import { app, back, change, fail, go, message, notesChanged, say, useApp, useBook } from '../app/store';
import { useLoaded } from '../app/use-loaded';
import { Cover } from '../kit/cover';
import { Button, Chip, Confirm, Empty, Field, Group, Icon, IconButton, MenuButton, MenuItem, PageHeader, Progress, Row, SearchField, Section, Sheet } from '../kit/kit';
import { addWord, deleteAnnotation, deleteHighlight, saveHighlight, saveNote } from '../reader/marks';
import { CardSheet, Senses, WordSheet } from '../reader/passage';
import '../reader/reader.css';
import { parseCards, parseQuiz } from '../study-import';
import type { Annotation, Flashcard, Quiz, QuizQuestion, ReadingHighlight, Vocabulary } from '../types';
import { Shelf } from './home';
import { ChooseBookFor, StudyWithAi } from './make';
import './study.css';

export const useCards = () => { const version = useApp((s) => s.notesVersion); return useLoaded(() => api.flashcards(), [version]); };
export const useQuizzes = () => { const version = useApp((s) => s.notesVersion); return useLoaded(() => api.quizzes(), [version]); };
export const useAllMarks = () => {
  const version = useApp((s) => s.notesVersion);
  return useLoaded(async () => { const [highlights, notes] = await Promise.all([api.highlights(), api.allAnnotations()]); return { highlights, notes }; }, [version]);
};
const isDue = (card: Flashcard) => card.dueAt <= Date.now();
const changed = async (work: Promise<unknown>) => { try { await work; notesChanged(); } catch (reason) { fail(reason); } };

export function Study() {
  const cards = useCards();
  const quizzes = useQuizzes();
  const marks = useAllMarks();
  const words = useApp((s) => s.settings.vocabulary);
  const books = useApp((s) => s.books);
  const [making, setMaking] = useState<Task | 'any' | null>(null);
  const due = cards?.filter(isDue).length ?? 0;
  const studied = books.filter((book) => book.textAvailable && (book.position > 0 || cards?.some((card) => card.bookId === book.id))).slice(0, 12);
  const tiles: [Parameters<typeof Icon>[0]['name'], string, string, string, () => void][] = [
    ['note_stack', 'violet', 'Flashcards', cards ? (cards.length ? `${count(cards.length, 'card')}` : 'None yet') : '', () => go('cards')],
    ['quiz', 'orange', 'Quizzes', quizzes ? (quizzes.length ? count(quizzes.length, 'quiz', 'quizzes') : 'None yet') : '', () => go('quizzes')],
    ['bookmark', 'pink', 'Bookmarks & notes', marks ? count(marks.highlights.length + marks.notes.length, 'mark') : '', () => go('bookmarks')],
    ['spellcheck', 'teal', 'Vocabulary', words.length ? count(words.length, 'word') : 'None yet', () => go('vocabulary')],
    ['dictionary', 'blue', 'Dictionary', 'Works without the internet', () => go('dictionary')],
  ];
  return (
    <Screen>
      <PageHeader title="Study"><SettingsButton /></PageHeader>
      <div className="study-top">
        <div className={`hero due ${due ? '' : 'calm'}`}>
          <div className="hero-text">
            <span className="hero-label">Practice</span>
            <span className="hero-title book-title">{cards === undefined ? ' ' : due ? `${count(due, 'card')} to review` : cards.length ? 'You are up to date' : 'Remember what you read'}</span>
            <span className="hero-quiet">{due ? 'A few minutes now keeps them in your memory.' : cards?.length ? 'New cards become due as time passes.' : 'Make cards from any passage, or let AI make a set for you.'}</span>
            <span className="grow" />
            <div className="hero-actions">
              {due ? <Button kind="main" icon="play_arrow_fill" onClick={() => go('cards', { tab: 'review' })}>Start review</Button> : <Button kind="main" icon="psychology" onClick={() => setMaking('cards')}>Make flashcards</Button>}
            </div>
          </div>
        </div>
        <div className="card make">
          <h3>Study with AI</h3>
          {tasks.map((task) => (
            <button type="button" key={task.id} onClick={() => setMaking(task.id)}><Icon name={task.icon} size={20} /><span>{task.name}</span><Icon name="chevron_right" size={18} className="quiet" /></button>
          ))}
        </div>
      </div>
      <div className="tiles">
        {tiles.map(([icon, hue, name, detail, act]) => (
          <button type="button" key={name} className="card press tile" onClick={act}><span className={`row-icon ${hue}`}><Icon name={icon} size={28} /></span><span className="row-title">{name}</span><span className="row-detail">{detail}</span></button>
        ))}
      </div>
      {studied.length > 0 && <Section title="Study a book"><Shelf books={studied} page="study" /></Section>}
      {making && <ChooseBookFor task={making === 'any' ? undefined : making} onClose={() => setMaking(null)} />}
    </Screen>
  );
}

/* Flashcards */
export function Cards() {
  const tab = useApp((s) => s.route.tab);
  const all = useCards();
  const books = useApp((s) => s.books);
  const [deck, setDeck] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [editing, setEditing] = useState<Flashcard | 'new' | null>(null);
  const [importing, setImporting] = useState(false);
  const [removing, setRemoving] = useState<{ name: string; ids: string[] } | null>(null);
  const [making, setMaking] = useState(false);
  if (tab?.startsWith('review')) return <Review deck={tab.slice(7) || null} bookId={app().route.id} />;
  const decks = new Map<string, Flashcard[]>();
  for (const card of all ?? []) decks.set(card.deck, [...(decks.get(card.deck) ?? []), card]);
  const shown = (deck === null ? all : decks.get(deck))?.filter((card) => `${card.front} ${card.back}`.toLowerCase().includes(query.toLowerCase())) ?? [];
  const due = all?.filter(isDue).length ?? 0;
  return (
    <Screen floating={<Button kind="main" icon="add" onClick={() => setEditing('new')}>New card</Button>}>
      <PageHeader title="Flashcards" onBack={back}>
        <MenuButton label="More">
          <MenuItem icon="psychology" onClick={() => setMaking(true)}>Make with AI</MenuItem>
          <MenuItem icon="content_paste" onClick={() => setImporting(true)}>Paste cards</MenuItem>
          {deck !== null && <MenuItem icon="delete" danger onClick={() => setRemoving({ name: `the deck “${deck}”`, ids: decks.get(deck)!.map((card) => card.id) })}>Delete this deck</MenuItem>}
        </MenuButton>
      </PageHeader>
      {all && !all.length ? (
        <Empty title="No cards yet" text="Select words in a book and choose Card, or let AI make a set from a chapter." action="Make with AI" onAction={() => setMaking(true)} />
      ) : (
        <>
          <div className="decks">
            {[...decks].map(([name, cards]) => (
              <div key={name} className={`card deck ${deck === name ? 'chosen' : ''}`}>
                <button type="button" onClick={() => setDeck(deck === name ? null : name)} aria-pressed={deck === name}><span className="book-title">{name}</span><span className="quiet small">{count(cards.length, 'card')} · {cards.filter(isDue).length} due</span></button>
                <IconButton raised icon="play_arrow_fill" label={`Review ${name}`} onClick={() => go('cards', { tab: `review:${name}` })} />
              </div>
            ))}
          </div>
          <div className="list-tools">
            <SearchField placeholder="Search cards" value={query} onChange={setQuery} />
            <span className="grow quiet">{deck ?? 'All cards'}</span>
            {due > 0 && deck === null && <Button kind="main" onClick={() => go('cards', { tab: 'review' })}>Review {due}</Button>}
          </div>
          <Group>
            {shown.slice(0, 300).map((card) => (
              <div key={card.id} className="row">
                <button type="button" className="row-text" onClick={() => setEditing(card)}><span className="row-title">{card.front}</span><span className="row-detail clamp">{card.back}</span></button>
                <span className="quiet small">{isDue(card) ? 'Due' : new Date(card.dueAt).toLocaleDateString(undefined, { day: 'numeric', month: 'short' })}</span>
                <MenuButton label="Card options">
                  <MenuItem icon="edit" onClick={() => setEditing(card)}>Edit</MenuItem>
                  {card.bookId && books.some((book) => book.id === card.bookId) && <MenuItem icon="menu_book" onClick={() => read({ id: card.bookId! }, card.position ?? undefined)}>Open in the book</MenuItem>}
                  <MenuItem icon="delete" danger onClick={() => setRemoving({ name: 'this card', ids: [card.id] })}>Delete</MenuItem>
                </MenuButton>
              </div>
            ))}
          </Group>
          {shown.length > 300 && <p className="note">Showing 300 of {shown.length.toLocaleString()}. Search to find others.</p>}
        </>
      )}
      {editing && <CardSheet {...(editing === 'new' ? { front: '', back: '', deck: deck ?? 'General', bookId: null, position: null } : editing)} onClose={() => setEditing(null)} />}
      {importing && <PasteCards deck={deck ?? 'General'} onClose={() => setImporting(false)} />}
      {making && <ChooseBookFor task="cards" onClose={() => setMaking(false)} />}
      {removing && <Confirm title={`Delete ${removing.name}?`} text={removing.ids.length > 1 ? `${count(removing.ids.length, 'card')} and what you learned about them will be gone.` : 'It will be gone for good.'} action="Delete" onClose={() => setRemoving(null)} onConfirm={() => { setDeck(null); void changed(Promise.all(removing.ids.map((id) => api.deleteFlashcard(id)))); }} />}
    </Screen>
  );
}
function PasteCards({ deck: start, onClose }: { deck: string; onClose: () => void }) {
  const [text, setText] = useState('');
  const [deck, setDeck] = useState(start);
  const found = useMemo(() => { if (!text.trim()) return null; try { return { cards: parseCards(text) }; } catch (reason) { return { problem: message(reason) }; } }, [text]);
  const save = async () => {
    try {
      const n = await api.importFlashcards(found!.cards!.map((card) => ({ ...card, deck: deck.trim() || 'General', bookId: null, position: null })));
      notesChanged();
      say(`${count(n, 'card')} added`);
      onClose();
    } catch (reason) { fail(reason); }
  };
  return (
    <Sheet title="Paste cards" onClose={onClose} footer={<Button kind="main" disabled={!found?.cards} onClick={() => void save()}>Add{found?.cards ? ` ${count(found.cards.length, 'card')}` : ''}</Button>}>
      <Field label="Deck" value={deck} maxLength={80} onChange={(event) => setDeck(event.target.value)} />
      <label className="field"><span>Q: and A: lines, a table, or JSON</span><textarea autoFocus rows={10} value={text} onChange={(event) => setText(event.target.value)} /></label>
      {found?.problem && <p className="problem">{found.problem}</p>}
    </Sheet>
  );
}

const ratings: [string, string, string][] = [['again', 'Again', '1'], ['hard', 'Hard', '2'], ['good', 'Good', '3'], ['easy', 'Easy', '4']];
function Review({ deck, bookId }: { deck: string | null; bookId?: string }) {
  const [cards, setCards] = useState<Flashcard[] | null>(null);
  const [at, setAt] = useState(0);
  const [open, setOpen] = useState(false);
  const [score, setScore] = useState({ known: 0, again: 0 });
  const busy = useRef(false);
  useEffect(() => {
    void api.flashcards().then((all) => {
      const mine = all.filter((card) => (deck === null || card.deck === deck) && (!bookId || card.bookId === bookId));
      const due = mine.filter(isDue);
      // Nothing is due: practise the deck anyway, those that come up soonest first.
      setCards((due.length ? due : [...mine].sort((a, b) => a.dueAt - b.dueAt)).slice(0, 100));
    }).catch(fail);
  }, [deck, bookId]);
  const card = cards?.[at];
  const rate = async (rating: string) => {
    if (!card || busy.current) return;
    busy.current = true;
    try {
      await api.reviewFlashcard(card.id, rating);
      setScore((now) => (rating === 'again' ? { ...now, again: now.again + 1 } : { ...now, known: now.known + 1 }));
      if (rating === 'again') setCards((now) => [...now!, card]);
      setOpen(false);
      setAt(at + 1);
    } catch (reason) { fail(reason); } finally { busy.current = false; }
  };
  const leave = () => { notesChanged(); back(); };
  useEffect(() => {
    const press = (event: KeyboardEvent) => {
      if (event.defaultPrevented || event.ctrlKey || event.altKey || document.querySelector('dialog[open], .menu')) return;
      const rating = ratings.find(([, , key]) => key === event.key);
      if (event.key === 'Escape') leave();
      else if ((event.key === ' ' || event.key === 'Enter') && card) setOpen(!open);
      else if (rating && open) void rate(rating[0]);
      else return;
      event.preventDefault();
    };
    addEventListener('keydown', press);
    return () => removeEventListener('keydown', press);
  });
  if (!cards) return null;
  return (
    <Screen className="narrow review">
      <PageHeader title={deck ?? 'Review'} onBack={leave}><span className="quiet">{Math.min(at + 1, cards.length)} of {cards.length}</span></PageHeader>
      <Progress value={at / Math.max(1, cards.length)} />
      {card ? (
        <>
          <button type="button" className={`flip-card ${open ? 'open' : ''}`} onClick={() => setOpen(!open)} aria-label={open ? 'Show the question' : 'Show the answer'}>
            <span className="face card" aria-hidden={open}><span className="kicker">{card.deck}</span><span className="flip-text">{card.front}</span><span className="quiet small">Space shows the answer</span></span>
            <span className="face back card" aria-hidden={!open}><span className="kicker">{card.front}</span><span className="flip-text">{card.back}</span><span /></span>
          </button>
          <div className={`ratings ${open ? '' : 'off'}`}>
            {ratings.map(([id, name, key]) => <Button key={id} kind={id === 'good' ? 'main' : 'quiet'} disabled={!open} onClick={() => void rate(id)}>{name}<kbd>{key}</kbd></Button>)}
          </div>
          <div className="line"><span className="grow" /><IconButton icon="volume_up" label="Read this card aloud" onClick={() => void speakText(open ? card.back : card.front)} />{card.bookId && inLibrary(card.bookId) && <IconButton icon="menu_book" label="Open in the book" onClick={() => read({ id: card.bookId! }, card.position ?? undefined)} />}<span className="grow" /></div>
        </>
      ) : (
        <Empty title={cards.length ? 'Done for now' : 'No cards here'} text={cards.length ? `You knew ${score.known} and will see ${count(score.again, 'card')} again soon.` : 'Add a few cards first.'} action="Back" onAction={leave} />
      )}
    </Screen>
  );
}
const inLibrary = (id: string) => app().books.some((book) => book.id === id);

/* Quizzes */
export function Quizzes() {
  const id = useApp((s) => s.route.id);
  const quizzes = useQuizzes();
  const books = useApp((s) => s.books);
  const [removing, setRemoving] = useState<Quiz | null>(null);
  const [editing, setEditing] = useState<Quiz | 'new' | null>(null);
  const [making, setMaking] = useState(false);
  const quiz = quizzes?.find((one) => one.id === id);
  if (quiz) return <TakeQuiz key={quiz.id} quiz={quiz} />;
  return (
    <Screen floating={<Button kind="main" icon="psychology" onClick={() => setMaking(true)}>Make a quiz</Button>}>
      <PageHeader title="Quizzes" onBack={back}><IconButton icon="content_paste" label="Paste a quiz" onClick={() => setEditing('new')} /></PageHeader>
      {quizzes && !quizzes.length ? <Empty title="No quizzes yet" text="AI can write a multiple-choice quiz from any part of a book. Vern marks it and keeps your best score." action="Make a quiz" onAction={() => setMaking(true)} /> : (
        <div className="quiz-list">
          {quizzes?.map((one) => (
            <article key={one.id} className="card">
              <h3 className="book-title">{one.title}</h3>
              <p className="quiet small">{books.find((book) => book.id === one.bookId)?.title}</p>
              <p className="small">{count(one.questions.length, 'question')}{one.attempts ? ` · best ${one.bestScore}% · last ${one.lastScore}%` : ' · not tried yet'}</p>
              <div className="line"><Button kind="main" onClick={() => go('quizzes', { id: one.id })}>{one.attempts ? 'Try again' : 'Start'}</Button><span className="grow" />
                <MenuButton label="Quiz options"><MenuItem icon="edit" onClick={() => setEditing(one)}>Edit</MenuItem><MenuItem icon="delete" danger onClick={() => setRemoving(one)}>Delete</MenuItem></MenuButton></div>
            </article>
          ))}
        </div>
      )}
      {making && <ChooseBookFor task="quiz" onClose={() => setMaking(false)} />}
      {editing && <EditQuiz quiz={editing === 'new' ? null : editing} onClose={() => setEditing(null)} />}
      {removing && <Confirm title="Delete this quiz?" text={`“${removing.title}” and its scores will be gone.`} action="Delete" onClose={() => setRemoving(null)} onConfirm={() => void changed(api.deleteQuiz(removing.id))} />}
    </Screen>
  );
}
const quizText = (questions: QuizQuestion[]) =>
  questions.map((one) => [`Q: ${one.question}`, ...one.options.map((option, at) => `${'ABCDEFGH'[at]}) ${option}`), `Answer: ${'ABCDEFGH'[one.options.indexOf(one.answer)]}`, one.explanation && `Explanation: ${one.explanation}`].filter(Boolean).join('\n')).join('\n\n');
function EditQuiz({ quiz, onClose }: { quiz: Quiz | null; onClose: () => void }) {
  const [title, setTitle] = useState(quiz?.title ?? '');
  const [text, setText] = useState(quiz ? quizText(quiz.questions) : '');
  const found = useMemo(() => { if (!text.trim()) return null; try { return { questions: parseQuiz(text) }; } catch (reason) { return { problem: message(reason) }; } }, [text]);
  return (
    <Sheet wide title={quiz ? 'Edit quiz' : 'Paste a quiz'} onClose={onClose} footer={<Button kind="main" disabled={!title.trim() || !found?.questions} onClick={() => void changed(api.saveQuiz({ id: quiz?.id, title: title.trim(), bookId: quiz?.bookId ?? null, questions: found!.questions! })).then(onClose)}>Save{found?.questions ? ` ${count(found.questions.length, 'question')}` : ''}</Button>}>
      <Field label="Title" value={title} maxLength={200} onChange={(event) => setTitle(event.target.value)} />
      <label className="field"><span>Q:, A) to D), Answer: and Explanation: lines, or JSON</span><textarea rows={16} value={text} onChange={(event) => setText(event.target.value)} /></label>
      {found?.problem && <p className="problem">{found.problem}</p>}
    </Sheet>
  );
}
function TakeQuiz({ quiz }: { quiz: Quiz }) {
  const [at, setAt] = useState(0);
  const [answers, setAnswers] = useState<number[]>([]);
  const [chosen, setChosen] = useState<number | null>(null);
  const [checked, setChecked] = useState(false);
  const [result, setResult] = useState<Quiz | null>(null);
  const one = quiz.questions[at];
  const next = async () => {
    if (!checked) return setChecked(true);
    const all = [...answers, chosen!];
    if (at < quiz.questions.length - 1) {
      setAnswers(all);
      setAt(at + 1);
      setChosen(null);
      setChecked(false);
      return;
    }
    try {
      setResult(await api.submitQuiz(quiz.id, all));
      setAnswers(all);
    } catch (reason) { fail(reason); }
  };
  useEffect(() => {
    const press = (event: KeyboardEvent) => {
      if (event.defaultPrevented || event.ctrlKey || event.altKey || document.querySelector('dialog[open], .menu')) return;
      const pick = 'abcdefgh'.indexOf(event.key.toLowerCase());
      const n = pick >= 0 ? pick : Number(event.key) - 1;
      if (event.key === 'Escape') back();
      else if (event.key === 'Enter' && chosen !== null && !result && !(event.target as HTMLElement).closest('.btn')) void next();
      else if (!checked && !result && n >= 0 && n < one.options.length) setChosen(n);
      else return;
      event.preventDefault();
    };
    addEventListener('keydown', press);
    return () => removeEventListener('keydown', press);
  });
  if (result) {
    const right = quiz.questions.filter((question, n) => question.options[answers[n]] === question.answer).length;
    return (
      <Screen className="narrow">
        <PageHeader title={quiz.title} onBack={() => { notesChanged(); back(); }} />
        <div className="hero result"><div className="hero-text"><span className="hero-label">Your score</span><span className="score">{result.lastScore}%</span><span className="hero-quiet">{right} of {quiz.questions.length} right · best {result.bestScore}%</span><div className="hero-actions"><Button kind="main" onClick={() => { setResult(null); setAt(0); setAnswers([]); setChosen(null); setChecked(false); }}>Try again</Button></div></div></div>
        <Section title="Answers">
          <Group>{quiz.questions.map((question, n) => { const good = question.options[answers[n]] === question.answer; return <Row key={n} icon={good ? 'check_circle' : 'error'} hue={good ? 'green' : 'pink'} title={question.question} detail={<>{good ? question.answer : <><s>{question.options[answers[n]]}</s> → <b>{question.answer}</b></>}{question.explanation && <><br />{question.explanation}</>}</>} />; })}</Group>
        </Section>
      </Screen>
    );
  }
  return (
    <Screen className="narrow">
      <PageHeader title={quiz.title} onBack={back}><span className="quiet">{at + 1} of {quiz.questions.length}</span></PageHeader>
      <Progress value={at / quiz.questions.length} />
      <div className="question">
        <h2>{one.question}</h2>
        <div className="options" role="radiogroup" aria-label="Answers">
          {one.options.map((option, n) => (
            <button type="button" key={n} role="radio" aria-checked={chosen === n} disabled={checked} className={`card option ${chosen === n ? 'chosen' : ''} ${checked && option === one.answer ? 'right' : checked && chosen === n ? 'wrong' : ''}`} onClick={() => setChosen(n)}>
              <b>{'ABCDEFGH'[n]}</b><span>{option}</span>{checked && option === one.answer && <Icon name="check_circle" />}
            </button>
          ))}
        </div>
        {checked && <p className="explain" role="status"><b>{one.options[chosen!] === one.answer ? 'Right.' : 'Not quite.'}</b> {one.explanation}</p>}
        <Button kind="main" disabled={chosen === null} onClick={() => void next()}>{!checked ? 'Check' : at < quiz.questions.length - 1 ? 'Next question' : 'See my score'}</Button>
      </div>
    </Screen>
  );
}

/* Bookmarks, highlights and notes of all books, or of one */
type Mark = { id: string; bookId: string; position: number; kind: 'highlight' | 'bookmark' | 'note'; text: string; note: string; colour?: string; at: number; highlight?: ReadingHighlight; annotation?: Annotation };
function useMarkList(bookId?: string): Mark[] | undefined {
  const marks = useAllMarks();
  return useMemo(() => marks && [
    ...marks.highlights.map((one): Mark => ({ id: one.id, bookId: one.bookId, position: one.position, kind: 'highlight', text: '', note: one.note, colour: one.color, at: one.updatedAt, highlight: one })),
    ...marks.notes.map((one): Mark => ({ id: one.id, bookId: one.bookId, position: one.position, kind: one.kind, text: one.kind === 'bookmark' ? one.text : '', note: one.kind === 'note' ? one.text : '', at: 0, annotation: one })),
  ].filter((one) => !bookId || one.bookId === bookId).sort((a, b) => a.bookId.localeCompare(b.bookId) || a.position - b.position), [marks, bookId]);
}
function MarkList({ marks }: { marks: Mark[] }) {
  const books = useApp((s) => s.books);
  const ids = [...new Set(marks.map((one) => one.bookId))].slice(0, 30);
  const key = ids.join();
  // Highlights keep only their place; the words come from the books themselves.
  const texts = useLoaded(async () => {
    const need = [...new Set(marks.filter((one) => !one.text).map((one) => one.bookId))].slice(0, 30);
    const found = new Map<string, string[]>();
    for (const id of need) found.set(id, (await api.bookText(id)).chunks);
    return found;
  }, [key]);
  const [editing, setEditing] = useState<Mark | null>(null);
  const [text, setText] = useState('');
  const words = (one: Mark) => one.text || texts?.get(one.bookId)?.slice(one.position, (one.highlight?.endPosition ?? one.position) + 1).join(' ') || '';
  const save = async () => {
    const kept = editing!.highlight ? await saveHighlight({ ...editing!.highlight, note: text.trim() }) : await saveNote(editing!.bookId, editing!.position, text.trim(), editing!.id);
    if (kept) setEditing(null);
  };
  return (
    <>
      {ids.map((id) => {
        const book = books.find((one) => one.id === id);
        return book && (
          <section key={id} className="mark-book">
            <div className="line"><span className="cover-tiny"><Cover book={book} className="tiny" /></span><h3 className="book-title grow">{book.title}</h3><Button kind="text" onClick={() => void api.exportBook(id, 'notes').then((done) => done && say('Notes saved'), fail)}>Save as a file</Button></div>
            {marks.filter((one) => one.bookId === id).map((one) => (
              <div key={one.id} className="mark-row">
                <Icon name={one.kind === 'highlight' ? 'ink_highlighter' : one.kind === 'note' ? 'edit_note' : 'bookmark'} size={20} className="quiet" />
                <button type="button" onClick={() => read(book, one.position)}>
                  <span className={one.kind === 'highlight' ? 'hl-line' : 'mark-words'} data-hl={one.colour ? (one.colour.startsWith('#') ? 'own' : one.colour) : undefined} style={{ '--hl': one.colour } as React.CSSProperties}>{words(one).slice(0, 420)}</span>
                  {one.note && <span className="line-note">{one.note}</span>}
                </button>
                <MenuButton label="Options">
                  <MenuItem icon="menu_book" onClick={() => read(book, one.position)}>Open in the book</MenuItem>
                  {one.kind !== 'bookmark' && <MenuItem icon="edit" onClick={() => { setEditing(one); setText(one.note); }}>{one.note ? 'Edit the note' : 'Add a note'}</MenuItem>}
                  <MenuItem icon="content_copy" onClick={() => void navigator.clipboard.writeText([words(one), one.note].filter(Boolean).join('\n')).then(() => say('Copied'), fail)}>Copy</MenuItem>
                  <MenuItem icon="delete" danger onClick={() => void (one.highlight ? deleteHighlight(one.id) : deleteAnnotation(one.id))}>Delete</MenuItem>
                </MenuButton>
              </div>
            ))}
          </section>
        );
      })}
      {editing && <Sheet title="Note" onClose={() => setEditing(null)} footer={<Button kind="main" disabled={!text.trim() && !editing.highlight} onClick={() => void save()}>Save</Button>}><blockquote className="quoted">{words(editing).slice(0, 500)}</blockquote><label className="field"><span>Your note</span><textarea autoFocus rows={5} maxLength={10_000} value={text} onChange={(event) => setText(event.target.value)} /></label></Sheet>}
    </>
  );
}
export function Bookmarks() {
  const marks = useMarkList();
  const [kind, setKind] = useState<'all' | Mark['kind']>('all');
  const [query, setQuery] = useState('');
  const books = useApp((s) => s.books);
  const shown = marks?.filter((one) => (kind === 'all' || one.kind === kind) && (!query || `${one.text} ${one.note} ${books.find((book) => book.id === one.bookId)?.title}`.toLowerCase().includes(query.toLowerCase()))) ?? [];
  return (
    <Screen className="narrow">
      <PageHeader title="Bookmarks & notes" onBack={back} />
      <div className="list-tools"><div className="chips">{([['all', 'All'], ['highlight', 'Highlights'], ['bookmark', 'Bookmarks'], ['note', 'Booknotes']] as const).map(([id, name]) => <Chip key={id} on={id === kind} onClick={() => setKind(id)}>{name}</Chip>)}</div><span className="grow" /><SearchField placeholder="Search notes" value={query} onChange={setQuery} /></div>
      {marks && !shown.length ? <Empty title="Nothing here yet" text="Highlight words, keep a page with B, or write a note while you read. They all come together here." /> : <MarkList marks={shown} />}
    </Screen>
  );
}

/* Vocabulary */
export function VocabularyPage({ inBook }: { inBook?: string }) {
  const words = useApp((s) => s.settings.vocabulary);
  const books = useApp((s) => s.books);
  const [query, setQuery] = useState('');
  const [editing, setEditing] = useState<Vocabulary | 'new' | null>(null);
  const [looking, setLooking] = useState<string | null>(null);
  const mine = words.filter((one) => !inBook || one.bookId === inBook);
  const shown = mine.filter((one) => `${one.word} ${one.definition}`.toLowerCase().includes(query.toLowerCase()));
  const remove = async (word: Vocabulary) => { if (await change({ vocabulary: app().settings.vocabulary.filter((one) => one.id !== word.id) })) say(`“${word.word}” removed`, { action: 'Undo', onAction: () => void change({ vocabulary: [word, ...app().settings.vocabulary] }) }); };
  const cards = async () => {
    try {
      const known = new Set((await api.flashcards()).filter((card) => card.deck === 'Vocabulary').map((card) => card.front.toLowerCase()));
      const fresh = mine.filter((one) => !known.has(one.word.toLowerCase())).slice(0, 200);
      if (!fresh.length) return say('All of these words have cards already');
      await api.importFlashcards(fresh.map((one) => ({ front: one.word, back: one.definition, deck: 'Vocabulary', bookId: one.bookId, position: one.position })));
      notesChanged();
      say(`${count(fresh.length, 'card')} added to the deck “Vocabulary”`, { action: 'Practise', onAction: () => go('cards', { tab: 'review:Vocabulary' }) });
    } catch (reason) { fail(reason); }
  };
  const body = (
    <>
      <div className="list-tools"><SearchField placeholder="Search your words" value={query} onChange={setQuery} /><span className="grow" />{mine.length > 0 && <Button icon="note_stack" onClick={() => void cards()}>Make cards</Button>}</div>
      {!mine.length ? <Empty title="No words yet" text="Select a word while you read and choose Look up. Words you keep are listed here." action="Open the dictionary" onAction={() => go('dictionary')} /> : (
        <Group>
          {shown.map((one) => {
            const book = books.find((each) => each.id === one.bookId);
            return (
              <div key={one.id} className="row">
                <IconButton icon="volume_up" label={`Say ${one.word}`} size={20} onClick={() => void speakText(one.word)} />
                <button type="button" className="row-text" onClick={() => setLooking(one.word)}><span className="row-title book-title">{one.word}</span><span className="row-detail">{one.definition}{book ? ` · ${book.title}` : ''}</span></button>
                <MenuButton label="Word options">
                  <MenuItem icon="edit" onClick={() => setEditing(one)}>Edit</MenuItem>
                  {book && <MenuItem icon="menu_book" onClick={() => read(book, one.position ?? undefined)}>Open in the book</MenuItem>}
                  <MenuItem icon="delete" danger onClick={() => void remove(one)}>Remove</MenuItem>
                </MenuButton>
              </div>
            );
          })}
        </Group>
      )}
      {editing && <EditWord word={editing === 'new' ? null : editing} onClose={() => setEditing(null)} />}
      {looking && <WordSheet word={looking} onClose={() => setLooking(null)} />}
    </>
  );
  if (inBook) return body;
  return <Screen className="narrow" floating={<Button kind="main" icon="add" onClick={() => setEditing('new')}>Add a word</Button>}><PageHeader title="Vocabulary" onBack={back} />{body}</Screen>;
}
function EditWord({ word, onClose }: { word: Vocabulary | null; onClose: () => void }) {
  const [text, setText] = useState(word?.word ?? '');
  const [meaning, setMeaning] = useState(word?.definition ?? '');
  const save = async () => {
    const next = { id: word?.id ?? crypto.randomUUID(), word: text.trim(), definition: meaning.trim(), bookId: word?.bookId ?? null, position: word?.position ?? null };
    const all = app().settings.vocabulary;
    if (await change({ vocabulary: word ? all.map((one) => (one.id === word.id ? next : one)) : [next, ...all] })) onClose();
  };
  return (
    <Sheet title={word ? 'Edit word' : 'Add a word'} onClose={onClose} footer={<Button kind="main" disabled={!text.trim() || !meaning.trim()} onClick={() => void save()}>Save</Button>}>
      <Field label="Word" autoFocus value={text} maxLength={100} onChange={(event) => setText(event.target.value)} onBlur={() => { if (!meaning && text.trim()) void api.lookupWord(text.trim()).then((entry) => entry && setMeaning((now) => now || entry.senses[0]?.definition || '')).catch(() => {}); }} />
      <label className="field"><span>Meaning</span><textarea rows={4} value={meaning} maxLength={2000} onChange={(event) => setMeaning(event.target.value)} /></label>
    </Sheet>
  );
}

/* Dictionary */
export function Dictionary() {
  const [query, setQuery] = useState('');
  const [word, setWord] = useState('');
  const [letter, setLetter] = useState('a');
  const [words, setWords] = useState<string[]>([]);
  const [more, setMore] = useState(false);
  const [tick, setTick] = useState(0);
  const [removing, setRemoving] = useState(false);
  const status = useLoaded(() => api.dictionaryStatus(), [tick]);
  const [pack, work] = status ?? [null, null];
  const busy = work?.isDownloading;
  useEffect(() => { if (!busy) return; const timer = setTimeout(() => setTick((now) => now + 1), 900); return () => clearTimeout(timer); }, [busy, tick]);
  const wanted = query.trim().toLowerCase();
  const suggestions = useLoaded(() => (pack && wanted ? api.suggestWords(wanted) : Promise.resolve([])), [wanted, !!pack]) ?? [];
  const entry = useLoaded(async () => (word ? api.lookupWord(word) : null), [word]);
  useEffect(() => { if (pack) void api.browseWords(letter).then((page) => { setWords(page.words); setMore(page.hasMore); }).catch(fail); }, [letter, !!pack]);  
  const known = useApp((s) => s.settings.vocabulary).some((one) => one.word.toLowerCase() === word.toLowerCase());
  const open = (next: string) => { setWord(next); setQuery(''); };
  return (
    <Screen>
      <PageHeader title="Dictionary" onBack={back}>{pack && <MenuButton label="More"><MenuItem icon="delete" danger onClick={() => setRemoving(true)}>Remove from this computer</MenuItem></MenuButton>}</PageHeader>
      {status && !pack ? (
        <div className="stack narrow-block">
          <h2>A whole dictionary, without the internet</h2>
          <p className="quiet">About 127,000 English words with meanings, examples and synonyms. It is downloaded once and stays on this computer.</p>
          {busy ? <><Progress value={work!.progress > 1 ? work!.progress / 100 : work!.progress} active /><div className="line"><span className="quiet grow">Downloading</span><Button onClick={() => void api.cancelDictionaryDownload().then(() => setTick(tick + 1), fail)}>Cancel</Button></div></> : <div><Button kind="main" icon="cloud_download" onClick={() => void api.downloadDictionary().then(() => setTick((now) => now + 1), fail)}>Download</Button></div>}
          {work?.error && <p className="problem">{work.error}</p>}
        </div>
      ) : pack && (
        <div className="dictionary">
          <div>
            <form onSubmit={(event) => { event.preventDefault(); if (wanted) open(wanted); }}><SearchField autoFocus placeholder="Find a word" value={query} onChange={setQuery} /></form>
            {!wanted && <div className="letters-row">{[...'abcdefghijklmnopqrstuvwxyz'].map((one) => <button type="button" key={one} aria-pressed={one === letter} onClick={() => setLetter(one)}>{one}</button>)}</div>}
            <div className="word-list">
              {(wanted ? suggestions : words).map((one) => <button type="button" key={one} className={one === word ? 'here' : ''} onClick={() => open(one)}>{one}</button>)}
              {!wanted && more && <Button kind="text" onClick={() => void api.browseWords(letter, words.at(-1)).then((page) => { setWords([...words, ...page.words]); setMore(page.hasMore); }).catch(fail)}>More words</Button>}
            </div>
          </div>
          <div className="card entry">
            {entry ? (
              <>
                <div className="line"><h1 className="grow">{entry.headword}</h1><IconButton raised icon="volume_up" label="Say it" onClick={() => void speakText(entry.headword)} /></div>
                <Senses entry={entry} onWord={open} />
                <div className="line"><Button kind="main" icon="bookmark_add" disabled={known} onClick={() => void addWord(entry.headword, entry.senses[0]?.definition ?? '', null, null)}>{known ? 'In your vocabulary' : 'Add to vocabulary'}</Button><Button icon="open_in_new" onClick={() => void api.openReference('wiktionary', entry.headword).catch(fail)}>Wiktionary</Button></div>
              </>
            ) : <p className="quiet">{word && entry === null ? `“${word}” is not in the dictionary.` : 'Choose a word to read its meaning.'}</p>}
          </div>
        </div>
      )}
      {pack?.license && <p className="note">{pack.title} · {pack.license}</p>}
      {removing && <Confirm title="Remove the dictionary?" text="You can download it again at any time. Your vocabulary stays." action="Remove" onClose={() => setRemoving(false)} onConfirm={() => void api.deleteDictionary().then(() => { setWord(''); setTick(tick + 1); }, fail)} />}
    </Screen>
  );
}

/* One book and everything learned from it */
export function StudyBook({ id }: { id: string }) {
  const book = useBook(id);
  const cards = useCards()?.filter((card) => card.bookId === id) ?? [];
  const quizzes = useQuizzes()?.filter((quiz) => quiz.bookId === id) ?? [];
  const marks = useMarkList(id) ?? [];
  const [tab, setTab] = useState<'cards' | 'quizzes' | 'marks' | 'words'>('cards');
  const [making, setMaking] = useState<Task | 'any' | null>(null);
  const [editing, setEditing] = useState<Flashcard | 'new' | null>(null);
  if (!book) return <Screen><PageHeader title="Study" onBack={back} /><Empty title="This book is gone" text="It is no longer in your library." /></Screen>;
  const due = cards.filter(isDue).length;
  let body: ReactNode;
  if (tab === 'cards')
    body = cards.length ? <Group>{cards.map((card) => <Row key={card.id} title={card.front} detail={card.back} onClick={() => setEditing(card)} />)}</Group> : <Empty title="No cards from this book" text="Make them from a chapter with AI, or from words you select." action="Make flashcards" onAction={() => setMaking('cards')} />;
  else if (tab === 'quizzes')
    body = quizzes.length ? <Group>{quizzes.map((quiz) => <Row key={quiz.id} icon="quiz" hue="orange" title={quiz.title} detail={`${count(quiz.questions.length, 'question')}${quiz.attempts ? ` · best ${quiz.bestScore}%` : ''}`} onClick={() => go('quizzes', { id: quiz.id })} />)}</Group> : <Empty title="No quizzes from this book" text="AI can write one from the pages you choose." action="Make a quiz" onAction={() => setMaking('quiz')} />;
  else if (tab === 'marks') body = marks.length ? <MarkList marks={marks} /> : <Empty title="No marks in this book" text="Highlights, bookmarks and notes show up here." action="Open the book" onAction={() => read(book)} />;
  else body = <VocabularyPage inBook={id} />;
  return (
    <Screen className="narrow">
      <PageHeader title="Study a book" onBack={back} />
      <div className="hero study-book">
        <Cover book={book} onClick={() => go('library', { id })} />
        <div className="hero-text">
          <span className="hero-title book-title">{book.title}</span><span className="hero-quiet">{book.author || book.format} · {through(book)}</span><Progress value={progressOf(book)} />
          <span className="grow" />
          <div className="hero-actions"><Button kind="main" icon="psychology" onClick={() => setMaking('any')}>Study with AI</Button>{due > 0 ? <Button onClick={() => go('cards', { id, tab: 'review' })}>Review {due}</Button> : <Button icon="menu_book" onClick={() => read(book)}>Read</Button>}</div>
        </div>
      </div>
      <div className="list-tools"><div className="chips">{([['cards', `Flashcards ${cards.length || ''}`], ['quizzes', `Quizzes ${quizzes.length || ''}`], ['marks', `Marks ${marks.length || ''}`], ['words', 'Vocabulary']] as const).map(([one, name]) => <Chip key={one} on={one === tab} onClick={() => setTab(one)}>{name}</Chip>)}</div><span className="grow" />{tab === 'cards' && <Button icon="add" onClick={() => setEditing('new')}>New card</Button>}</div>
      {body}
      {making && <StudyWithAi bookId={id} task={making === 'any' ? undefined : making} onClose={() => setMaking(null)} />}
      {editing && <CardSheet {...(editing === 'new' ? { front: '', back: '', deck: book.title.slice(0, 80), bookId: id, position: book.position } : editing)} onClose={() => setEditing(null)} />}
    </Screen>
  );
}
