// Practice with flash cards and quizzes, one at a time, after PracticePage.kt, CardReview.kt and QuizPlayer.kt.
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { api } from '../api';
import { read } from '../app/books';
import { count } from '../app/format';
import { speakText } from '../app/player';
import { Screen } from '../app/shell';
import { app, back, changeUi, fail, notesChanged, openText, say, useApp, useBook } from '../app/store';
import { useLoaded } from '../app/use-loaded';
import { Cover } from '../kit/cover';
import { Button, Chips, Confirm, Empty, Icon, IconButton, MenuButton, MenuItem, PageHeader, Progress, Row, Group, Sheet } from '../kit/kit';
import { indexAt, pageStarts } from '../reader/paper';
import { CardSheet } from '../reader/passage';
import type { Book, Flashcard, Quiz, QuizQuestion, Ui } from '../types';

export const isDue = (card: Flashcard) => card.dueAt <= Date.now();
/** Practice that was left in the middle goes on where it stopped. shortcut: kept until Vern is closed; the ratings themselves are saved at once. */
const left = new Map<string, unknown>();
const typing = (event: KeyboardEvent) => event.defaultPrevented || event.ctrlKey || event.altKey || !!document.querySelector('dialog[open], .menu');
const usePages = (bookId?: string | null) =>
  useLoaded(async () => {
    if (!bookId || !app().books.some((book) => book.id === bookId)) return null;
    return { bookId, starts: pageStarts(await openText(bookId), await api.sourceInfo(bookId).catch(() => null)) };
  }, [bookId]);

type Mark = 'right' | 'wrong' | 'now' | 'later';
/** One mark for each card: filled once it is known, a low one in the colour of a mistake when it has to come back. */
function Marks({ marks, at }: { marks: Mark[]; at: string }) {
  if (marks.length > 60) return <Progress value={marks.filter((one) => one === 'right' || one === 'wrong').length / marks.length} />;
  return <div className="marks" role="img" aria-label={at}>{marks.map((one, n) => <i key={n} className={one} />)}</div>;
}
/** The book a card or question came from. With a page it opens the book there. */
function Source({ book, page, onOpen }: { book?: Book; page?: number | null; onOpen?: () => void }) {
  if (!book) return null;
  const words = <><Cover book={book} className="tiny" /><span><span className="book-title">{book.title}</span>{page ? <span className={`small ${onOpen ? 'accent' : 'quiet'}`}>{onOpen ? `Open page ${page}` : `Page ${page}`}</span> : null}</span></>;
  return onOpen ? <button type="button" className="practice-source" onClick={onOpen}>{words}</button> : <span className="practice-source">{words}</span>;
}
function Outcome({ title, detail, book, children }: { title: string; detail?: string; book?: Book; children?: ReactNode }) {
  return (
    <div className="outcome">
      {book && <Cover book={book} />}
      <div><h1>{title}</h1>{detail && <p className="quiet">{detail}</p>}{children}</div>
    </div>
  );
}

/* Flash cards */
type Sitting = { deck: string[]; round: string[]; at: number; results: Record<string, string>; dated: string[] };
const ratings: [string, string][] = [['again', 'Again'], ['hard', 'Hard'], ['good', 'Good'], ['easy', 'Easy']];
/** Days until the card would come back; the dates themselves are set in study.rs. */
export function daysAfter({ repetitions: reps, intervalDays: days, ease }: Flashcard, rating: string) {
  if (rating === 'again') return 0;
  if (rating === 'hard') return days <= 1 ? 1 : Math.round(days * 1.2);
  if (rating === 'good') return reps === 0 ? 1 : reps === 1 ? 3 : Math.max(Math.round(days * ease), days + 1);
  return reps === 0 ? 3 : reps === 1 ? 7 : Math.max(Math.round(days * ease * 1.3), days + 2);
}
export function Review({ deck, bookId }: { deck: string | null; bookId?: string }) {
  const [cards, setCards] = useState<Map<string, Flashcard> | null>(null);
  const [sitting, setSitting] = useState<Sitting>({ deck: [], round: [], at: 0, results: {}, dated: [] });
  const [open, setOpen] = useState(false);
  const [before, setBefore] = useState<{ sitting: Sitting; card: Flashcard | null }[]>([]);
  const [sheet, setSheet] = useState<'look' | 'edit' | 'delete' | null>(null);
  const [way, setWay] = useState<'on' | 'back'>('on');
  const busy = useRef(false);
  const look = useApp((s) => s.ui.cards);
  const key = `cards:${deck}:${bookId ?? ''}`;
  useEffect(() => {
    void api.flashcards().then((all) => {
      const byId = new Map(all.map((card) => [card.id, card]));
      const mine = all.filter((card) => (deck === null || card.deck === deck) && (!bookId || card.bookId === bookId));
      const due = mine.filter(isDue);
      const kept = left.get(key) as Sitting | undefined;
      // Nothing is due: practise the deck anyway, those that come up soonest first.
      const fresh = (due.length ? due : [...mine].sort((a, b) => a.dueAt - b.dueAt)).slice(0, 100).map((card) => card.id);
      setSitting(kept?.deck.every((id) => byId.has(id)) ? kept : { deck: fresh, round: fresh, at: 0, results: {}, dated: [] });
      setCards(byId);
    }).catch(fail);
  }, [key, deck, bookId]);
  useEffect(() => {
    if (!cards) return;
    if (sitting.at < sitting.round.length && Object.keys(sitting.results).length) left.set(key, sitting);
    else left.delete(key);
  }, [cards, sitting, key]);
  const card = cards?.get(sitting.round[sitting.at]);
  const book = useBook((card ?? cards?.get(sitting.deck[0]))?.bookId ?? undefined);
  const pages = usePages(card?.bookId);
  const page = card?.position != null && pages && pages.bookId === card.bookId ? indexAt(pages.starts, card.position) + 1 : null;
  const move = (at: number) => {
    if (at < 0 || at > sitting.round.length) return;
    setWay(at < sitting.at ? 'back' : 'on');
    setOpen(false);
    setSitting({ ...sitting, at });
  };
  /** A rating moves a card's date once; going over it again in the same sitting is practice. */
  const rate = async (rating: string) => {
    if (!card || busy.current) return;
    busy.current = true;
    const dates = !sitting.dated.includes(card.id);
    try {
      if (dates) await api.reviewFlashcard(card.id, rating);
      setBefore([...before, { sitting, card: dates ? card : null }]);
      setWay('on');
      setOpen(false);
      setSitting({ ...sitting, at: sitting.at + 1, results: { ...sitting.results, [card.id]: rating }, dated: dates ? [...sitting.dated, card.id] : sitting.dated });
    } catch (reason) { fail(reason); } finally { busy.current = false; }
  };
  const undo = async () => {
    const last = before.at(-1);
    if (!last || busy.current) return;
    busy.current = true;
    try {
      if (last.card) await api.restoreFlashcard(last.card);
      setBefore(before.slice(0, -1));
      setWay('back');
      setOpen(false);
      setSitting(last.sitting);
    } catch (reason) { fail(reason); } finally { busy.current = false; }
  };
  const leave = () => { notesChanged(); back(); };
  useEffect(() => {
    const press = (event: KeyboardEvent) => {
      if (typing(event)) return;
      const rating = ratings[Number(event.key) - 1];
      // A button that has the focus is pressed by these keys itself.
      const onButton = (event.target as HTMLElement).closest('button:not(.flip-card)');
      if (event.key === 'Escape') leave();
      else if ((event.key === ' ' || event.key === 'Enter') && card && !onButton) setOpen(!open);
      else if (event.key === 'ArrowRight' && card) move(sitting.at + 1);
      else if (event.key === 'ArrowLeft') move(sitting.at - 1);
      else if (event.key.toLowerCase() === 'u') void undo();
      else if (rating && open) void rate(rating[0]);
      else return;
      event.preventDefault();
    };
    addEventListener('keydown', press);
    return () => removeEventListener('keydown', press);
  });
  if (!cards) return null;
  const { round, at, results } = sitting;
  const over = sitting.deck.filter((id) => !results[id] || results[id] === 'again').flatMap((id) => cards.get(id) ?? []);
  const known = sitting.deck.length - over.length;
  const next = Math.min(...sitting.dated.map((id) => daysAfter(cards.get(id)!, results[id]) || 1));
  const under = Math.max(0, Math.min(2, round.length - at - 1));
  const remove = () => {
    const without = (ids: string[]) => ids.filter((id) => id !== card!.id);
    void api.deleteFlashcard(card!.id).then(() => { setBefore([]); setOpen(false); setSitting({ ...sitting, deck: without(sitting.deck), round: without(round), dated: without(sitting.dated) }); }, fail);
  };
  return (
    <Screen className="narrow practice">
      <PageHeader title={deck ?? (bookId && book ? book.title : 'Review')} onBack={leave}>
        {round.length > 0 && <span className="quiet">{Math.min(at + 1, round.length)} of {round.length}</span>}
        {before.length > 0 && <IconButton icon="undo" label="Take back the last answer (U)" onClick={() => void undo()} />}
        {card && (
          <MenuButton label="More">
            <MenuItem icon="style" onClick={() => setSheet('look')}>How cards look</MenuItem>
            <MenuItem icon="edit" onClick={() => setSheet('edit')}>Edit this card</MenuItem>
            <MenuItem icon="delete" danger onClick={() => setSheet('delete')}>Delete this card</MenuItem>
          </MenuButton>
        )}
      </PageHeader>
      <Marks at={`${Math.min(at + 1, round.length)} of ${round.length}`} marks={round.map((id, n) => (n === at ? 'now' : !results[id] ? 'later' : results[id] === 'again' ? 'wrong' : 'right'))} />
      {card ? (
        <>
          <div className={`deck-pile under-${under}`}>
            {under > 1 && <span className="card pile two" />}
            {under > 0 && <span className="card pile one" />}
            <div key={`${card.id} ${at}`} className={`flip ${way} ${open ? 'open' : ''} ${look.face} ${look.size} ${look.centred ? 'centred' : ''}`}>
              {([false, true] as const).map((answer) => {
                const words = answer ? card.back : card.front;
                return (
                  <div key={String(answer)} className={`face card ${answer ? 'back' : ''}`} inert={answer !== open}>
                    <button type="button" className="flip-card" onClick={() => setOpen(!open)} aria-label={answer ? 'Show the question' : 'Show the answer'}>
                      {answer && <span className="asked">{card.front}</span>}
                      <span className="flip-space"><span className={`flip-text ${words.length > 160 ? 'long' : ''}`}>{words}</span></span>
                    </button>
                    <div className="line face-foot">
                      <Source book={book} page={page} onOpen={book && card.position != null ? () => read(book, card.position!) : undefined} />
                      <span className="grow" />
                      <IconButton icon="volume_up" label="Hear it" onClick={() => void speakText(words)} />
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
          {open ? (
            <div className="ratings">
              {ratings.map(([id, name], n) => {
                const days = daysAfter(card, id);
                return <Button key={id} kind={id === 'good' ? 'main' : 'quiet'} title={`Press ${n + 1}`} onClick={() => void rate(id)}><span>{name}{!sitting.dated.includes(card.id) && <small>{days ? count(days, 'day') : 'now'}</small>}</span></Button>;
              })}
            </div>
          ) : <Button kind="main" className="wide-btn" onClick={() => setOpen(true)}>Show answer</Button>}
        </>
      ) : !sitting.deck.length ? (
        <Empty title="No cards here" text="Add a few cards first." action="Back" onAction={leave} />
      ) : (
        <>
          <Outcome book={book} title={`${known} of ${sitting.deck.length} remembered`} detail={sitting.dated.length ? `The next cards are due ${next === 1 ? 'tomorrow' : `on ${new Date(Date.now() + next * 86_400_000).toLocaleDateString(undefined, { day: 'numeric', month: 'long' })}`}.` : undefined} />
          {over.length > 0 && <div className="go-over"><h3>To go over</h3>{over.map((one) => <p key={one.id}><span className="book-title">{one.front}</span><span className="quiet clamp">{one.back}</span></p>)}</div>}
          <div className="line">
            {over.length > 0 && <Button kind="main" onClick={() => { setBefore([]); const ids = over.map((one) => one.id); setSitting({ ...sitting, round: ids, at: 0, results: Object.fromEntries(Object.entries(results).filter(([id]) => !ids.includes(id))) }); }}>{over.length === 1 ? 'Go over this one again' : `Go over these ${over.length} again`}</Button>}
            <Button kind={over.length ? 'text' : 'main'} onClick={leave}>Done</Button>
          </div>
        </>
      )}
      {sheet === 'look' && <CardLook onClose={() => setSheet(null)} />}
      {sheet === 'edit' && card && <CardSheet {...card} onClose={() => { setSheet(null); void api.flashcards().then((all) => setCards(new Map(all.map((one) => [one.id, { ...((sitting.dated.includes(one.id) && cards.get(one.id)) || one), ...pickWords(one) }]))), fail); }} />}
      {sheet === 'delete' && <Confirm title="Delete this card?" text="It will be gone for good." action="Delete" onClose={() => setSheet(null)} onConfirm={remove} />}
    </Screen>
  );
}
const pickWords = ({ id, bookId, position, deck, front, back }: Flashcard) => ({ id, bookId, position, deck, front, back });
function CardLook({ onClose }: { onClose: () => void }) {
  const look = useApp((s) => s.ui.cards);
  const turn = (patch: Partial<Ui['cards']>) => void changeUi({ cards: { ...look, ...patch } });
  return (
    <Sheet title="How cards look" onClose={onClose}>
      <h3>Card</h3>
      <Chips label="Card" value={look.face} onChange={(face) => turn({ face })} options={[['theme', 'Theme'], ['lined', 'Index card'], ['paper', 'Aged paper']]} />
      <h3>Text size</h3>
      <Chips label="Text size" value={look.size} onChange={(size) => turn({ size })} options={[['small', 'Small'], ['medium', 'Medium'], ['large', 'Large']]} />
      <h3>Words</h3>
      <Chips label="Words" value={look.centred ? 'centre' : 'side'} onChange={(side) => turn({ centred: side === 'centre' })} options={[['side', 'From the side'], ['centre', 'In the middle']]} />
    </Sheet>
  );
}

/* Quizzes */
/** One go: `order` holds the questions of it, all of them or only the missed ones. */
type Go = { order: number[]; at: number; answers: Record<number, number>; flagged: number[]; skipped: number[] };
const start = (order: number[]): Go => ({ order, at: 0, answers: {}, flagged: [], skipped: [] });
export function TakeQuiz({ quiz }: { quiz: Quiz }) {
  const { questions } = quiz;
  const key = `quiz:${quiz.id}`;
  const [go, setGo] = useState<Go>(() => (left.get(key) as Go | undefined) ?? start(questions.map((_, n) => n)));
  const [chosen, setChosen] = useState<number | null>(null);
  const [list, setList] = useState(false);
  const [made, setMade] = useState<number[]>([]);
  const [last] = useState(quiz.tries?.at(-1));
  const book = useBook(quiz.bookId ?? undefined);
  const pages = usePages(quiz.bookId);
  const at = go.order[go.at] as number | undefined;
  const one: QuizQuestion | undefined = at === undefined ? undefined : questions[at];
  const answered = at === undefined ? undefined : go.answers[at];
  const right = (n: number) => questions[n].options[go.answers[n]] === questions[n].answer;
  const whole = go.order.length === questions.length;
  const missed = go.order.filter((n) => !right(n));
  useEffect(() => {
    if (at !== undefined && (go.at || Object.keys(go.answers).length)) left.set(key, go);
    else left.delete(key);
  }, [go, at, key]);
  const step = (now: Go) => {
    const next = { ...now, at: now.at + 1 };
    // Only a whole quiz counts as a try; going over the missed ones is practice.
    if (next.at === next.order.length && whole) void api.submitQuiz(quiz.id, questions.map((_, n) => next.answers[n] ?? null)).catch(fail);
    setGo(next);
    setChosen(null);
  };
  const check = () => { if (at !== undefined && chosen !== null) setGo({ ...go, answers: { ...go.answers, [at]: chosen }, skipped: go.skipped.filter((n) => n !== at) }); };
  const makeCards = async (which: number[]) => {
    const fresh = which.filter((n) => !made.includes(n));
    try {
      if (fresh.length) await api.importFlashcards(fresh.map((n) => {
        const q = questions[n];
        const position = quiz.bookId ? (q.page && pages ? (pages.starts[q.page - 1] ?? null) : null) : null;
        return { front: q.question, back: [q.answer, q.explanation].filter(Boolean).join('\n\n'), deck: quiz.title.slice(0, 80), bookId: book ? quiz.bookId : null, position: book ? position : null };
      }));
      setMade([...made, ...fresh]);
      say(`${count(which.length, 'card')} added to the deck “${quiz.title.slice(0, 80)}”`);
    } catch (reason) { fail(reason); }
  };
  const leave = () => { notesChanged(); back(); };
  useEffect(() => {
    const press = (event: KeyboardEvent) => {
      if (typing(event)) return;
      const letter = 'abcdefgh'.indexOf(event.key.toLowerCase());
      const n = letter >= 0 ? letter : Number(event.key) - 1;
      if (event.key === 'Escape') leave();
      else if (event.key === 'Enter' && one && !(event.target as HTMLElement).closest('button:not(.option)')) {
        if (answered !== undefined) step(go);
        else check();
      } else if (one && answered === undefined && n >= 0 && n < one.options.length) setChosen(n);
      else return;
      event.preventDefault();
    };
    addEventListener('keydown', press);
    return () => removeEventListener('keydown', press);
  });
  const marks = <Marks at={`Question ${Math.min(go.at + 1, go.order.length)} of ${go.order.length}`} marks={go.order.map((n, i) => (i === go.at ? 'now' : go.answers[n] === undefined ? 'later' : right(n) ? 'right' : 'wrong'))} />;
  if (!one || at === undefined) {
    const score = go.order.length - missed.length;
    return (
      <Screen className="narrow practice">
        <PageHeader title={quiz.title} onBack={leave}><IconButton icon="content_copy" label="Copy my result" onClick={() => void navigator.clipboard.writeText(`I got ${score} of ${go.order.length} right in “${quiz.title}”.`).then(() => say('Copied'), fail)} /></PageHeader>
        {marks}
        <Outcome book={book} title={`${score} of ${go.order.length} right`} detail={whole && last ? `Last time: ${last.score} of ${last.total}` : undefined} />
        {missed.length > 0 && <div className="go-over"><h3>Missed</h3>{missed.map((n) => <p key={n}><span className="book-title">{questions[n].question}</span><span className="quiet">{questions[n].answer}</span></p>)}</div>}
        <div className="line">
          {missed.length > 0 && <Button kind="main" onClick={() => { setGo(start(missed)); setChosen(null); }}>{missed.length === 1 ? 'Try the one I missed' : `Try the ${missed.length} I missed`}</Button>}
          {missed.length > 0 && <Button disabled={missed.every((n) => made.includes(n))} onClick={() => void makeCards(missed)}>{missed.every((n) => made.includes(n)) ? 'Cards made' : 'Make cards'}</Button>}
          <Button kind={missed.length ? 'text' : 'main'} onClick={leave}>Done</Button>
        </div>
      </Screen>
    );
  }
  const flagged = go.flagged.includes(at);
  const good = answered !== undefined && right(at);
  const pick = answered ?? chosen;
  return (
    <Screen className="narrow practice">
      <PageHeader title={quiz.title} onBack={leave}>
        <Button kind="text" onClick={() => setList(true)} aria-haspopup="dialog">Question {go.at + 1} of {go.order.length}<Icon name="expand_more" size={20} /></Button>
        <IconButton icon="flag" on={flagged} aria-pressed={flagged} label={flagged ? 'Remove the flag' : 'Flag this question'} onClick={() => setGo({ ...go, flagged: flagged ? go.flagged.filter((n) => n !== at) : [...go.flagged, at] })} />
      </PageHeader>
      {marks}
      <h2 className="question">{one.question}</h2>
      <div className="card group options" role="radiogroup" aria-label="Answers">
        {one.options.map((option, n) => {
          const state = answered === undefined ? (pick === n ? 'chosen' : '') : option === one.answer ? 'right' : pick === n ? 'wrong' : 'rest';
          return (
            <button type="button" key={n} role="radio" aria-checked={pick === n} disabled={answered !== undefined} className={`option ${state}`} onClick={() => setChosen(n)} onDoubleClick={check}>
              <b>{state === 'right' ? <Icon name="check" size={22} /> : state === 'wrong' ? <Icon name="close" size={22} /> : 'ABCDEFGH'[n]}</b><span>{option}</span>
              {state === 'right' && <span className="sr">Right answer</span>}
            </button>
          );
        })}
      </div>
      {answered !== undefined && (
        <div className="why" role="status">
          <p className="why-title">{good ? 'That is right.' : `Not quite. The answer is: ${one.answer}`}</p>
          {one.explanation && <p className="why-text">{one.explanation}</p>}
          <div className="line">
            <Source book={book} page={one.page} onOpen={book && one.page && pages?.starts[one.page - 1] !== undefined ? () => read(book, pages!.starts[one.page! - 1]) : undefined} />
            <span className="grow" />
            {!good && <Button disabled={made.includes(at)} onClick={() => void makeCards([at])}>{made.includes(at) ? 'Card made' : 'Make a card of this'}</Button>}
          </div>
        </div>
      )}
      {/* The keys keep the focus of "Next question" from landing on "Skip", where Enter would skip. */}
      <div className="line quiz-foot">
        {answered === undefined ? (
          <><Button key="skip" kind="text" onClick={() => step({ ...go, skipped: [...go.skipped.filter((n) => n !== at), at] })}>Skip</Button><Button kind="main" className="grow" disabled={chosen === null} onClick={check}>Check answer</Button></>
        ) : <Button key="next" kind="main" className="grow" onClick={() => step(go)}>{go.at === go.order.length - 1 ? 'See the result' : 'Next question'}</Button>}
      </div>
      {list && (
        <Sheet title="All questions" onClose={() => setList(false)}>
          <Group>
            {go.order.map((n, i) => (
              <Row key={n} title={`${i + 1}. ${questions[n].question}`} detail={go.answers[n] !== undefined ? (right(n) ? 'Right' : 'Missed') : go.skipped.includes(n) ? 'Skipped' : undefined} end={go.flagged.includes(n) ? <Icon name="flag" size={20} className="accent" /> : undefined} onClick={() => { setList(false); setChosen(null); setGo({ ...go, at: i }); }} />
            ))}
          </Group>
        </Sheet>
      )}
    </Screen>
  );
}
