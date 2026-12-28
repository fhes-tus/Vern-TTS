// One place for pasted cards and quizzes: it shows what Vern found, and what it could not read, before anything is added (PasteStudySheet.kt).
import { useMemo, useRef, useState } from 'react';
import { api } from '../api';
import { count } from '../app/format';
import { fail, go, message, notesChanged, openText, say, useApp } from '../app/store';
import { useLoaded } from '../app/use-loaded';
import { Button, Field, IconButton, Select, Sheet } from '../kit/kit';
import { pageStarts } from '../reader/paper';
import { pasteRequest, readPaste, type Pair, type Paste } from '../study-import';
import { readText } from '../text/parse';

const NEW = '\u0000new';
export function PasteStudy({ deck: start, onClose }: { deck?: string; onClose: () => void }) {
  const [text, setText] = useState('');
  const [checking, setChecking] = useState(false);
  const [asQuiz, setAsQuiz] = useState<boolean | undefined>();
  const [name, setName] = useState('');
  const [deck, setDeck] = useState(start ?? NEW);
  const [bookId, setBookId] = useState('');
  const [out, setOut] = useState<Set<number>>(new Set());
  const [changed, setChanged] = useState<Record<number, Pair>>({});
  const [editing, setEditing] = useState<number | null>(null);
  const [busy, setBusy] = useState(false);
  const field = useRef<HTMLTextAreaElement>(null);
  const books = useApp((s) => s.books);
  const known = useLoaded(() => api.flashcards(), []) ?? [];
  const decks = [...new Set(known.map((card) => card.deck))].sort((a, b) => a.localeCompare(b));
  const { found, problem } = useMemo((): { found: Paste | null; problem: string } => {
    try { return { found: readPaste(text, asQuiz), problem: '' }; } catch (reason) { return { found: null, problem: message(reason) }; }
  }, [text, asQuiz]);
  const quiz = !!found?.questions.length;
  const items = quiz ? found!.questions : (found?.cards ?? []);
  const cards = (found?.cards ?? []).map((card, at) => changed[at] ?? card);
  // A card the deck already has is left out, and can be put back.
  const there = useMemo(() => new Set(known.filter((card) => card.deck === deck).map((card) => `${card.front}\n${card.back}`.toLowerCase())), [known, deck]);
  const double = (card: Pair) => !quiz && there.has(`${card.front}\n${card.back}`.toLowerCase());
  const isOut = (at: number) => out.has(at) !== (!quiz && double(cards[at]));
  const kept = items.map((_, at) => at).filter((at) => !isOut(at));
  const reset = () => { setOut(new Set()); setChanged({}); setEditing(null); };
  const look = (next: string) => { setText(next); setAsQuiz(undefined); reset(); setChecking(true); };
  const paste = async () => {
    try {
      const words = await navigator.clipboard.readText();
      if (words.trim()) look(words);
      else say('There is nothing to paste yet. Copy the cards first.');
    } catch { field.current?.focus(); say('Press Ctrl+V to paste'); }
  };
  const turn = (at: number) => setOut((now) => { const next = new Set(now); if (!next.delete(at)) next.add(at); return next; });
  const fix = (line: number) => {
    setChecking(false);
    requestAnimationFrame(() => {
      const from = text.split('\n').slice(0, line - 1).join('\n').length + (line > 1 ? 1 : 0);
      field.current?.focus();
      field.current?.setSelectionRange(from, from + (text.split('\n')[line - 1]?.length ?? 0));
    });
  };
  const add = async () => {
    setBusy(true);
    try {
      if (quiz) {
        const saved = await api.saveQuiz({ title: name.trim() || 'Quiz', bookId: bookId || null, questions: kept.map((at) => found!.questions[at]) });
        notesChanged();
        onClose();
        return go('quizzes', { id: saved.id });
      }
      const starts = bookId ? pageStarts(await openText(bookId), await api.sourceInfo(bookId).catch(() => null)) : [];
      const into = deck === NEW ? name.trim() || books.find((book) => book.id === bookId)?.title.slice(0, 80) || 'General' : deck;
      const all = kept.map((at) => ({ front: cards[at].front, back: cards[at].back, deck: into, bookId: bookId || null, position: starts[(cards[at].page ?? 0) - 1] ?? null }));
      // One call takes 200 cards.
      for (let at = 0; at < all.length; at += 200) await api.importFlashcards(all.slice(at, at + 200));
      notesChanged();
      say(`${count(all.length, 'card')} added to the deck “${into}”`, { action: 'Practise', onAction: () => go('cards', { tab: `review:${into}` }) });
      onClose();
    } catch (reason) { fail(reason); } finally { setBusy(false); }
  };

  if (!checking || !items.length) {
    const nothing = checking && found && !items.length;
    return (
      <Sheet title="Add cards or a quiz" onClose={onClose} footer={<><Button icon="upload_file" onClick={() => document.getElementById('paste-file')!.click()}>Open a file</Button>{text.trim() ? <Button kind="main" onClick={() => look(text)}>See what Vern found</Button> : <Button kind="main" icon="content_paste" onClick={() => void paste()}>Paste</Button>}</>}>
        <p className="quiet">Vern reads what an AI app wrote, Anki and Quizlet lists, and tables from a spreadsheet.</p>
        <label className="field"><span className="sr">Cards or questions</span><textarea ref={field} rows={9} value={text} placeholder="Paste or type here" onChange={(event) => { setText(event.target.value); setChecking(false); }} onPaste={(event) => { if (!text) { event.preventDefault(); look(event.clipboardData.getData('text/plain')); } }} /></label>
        <input id="paste-file" type="file" hidden accept=".txt,.csv,.tsv,.md,.json" onChange={(event) => { const file = event.target.files?.[0]; event.target.value = ''; if (file) void file.arrayBuffer().then((bytes) => look(readText(new Uint8Array(bytes))), fail); }} />
        {problem && <p className="problem" role="alert">{problem}</p>}
        {nothing && <p className="problem" role="alert">{found.ownRequest ? 'This is the request for the AI app. Send it there with your text, then paste its reply here.' : 'Vern found no cards or questions in this. Each card needs a question and an answer, such as “Q: …” and “A: …”.'}</p>}
        <h3>Let an AI app write them</h3>
        <div className="chips">{([[false, 'flash cards'], [true, 'a quiz']] as const).map(([which, what]) => <Button key={what} icon="content_copy" onClick={() => void navigator.clipboard.writeText(pasteRequest(which)).then(() => say('Copied. Send it to the app with your text, then paste the reply here.'), fail)}>Copy a request: {what}</Button>)}</div>
      </Sheet>
    );
  }
  if (editing !== null) {
    const card = cards[editing];
    const put = (patch: Partial<Pair>) => setChanged({ ...changed, [editing]: { ...card, ...patch } });
    return (
      <Sheet title="Edit card" onClose={() => setEditing(null)} footer={<Button kind="main" disabled={!card.front.trim() || !card.back.trim()} onClick={() => setEditing(null)}>Done</Button>}>
        <label className="field"><span>Question or term</span><textarea rows={3} maxLength={10_000} value={card.front} onChange={(event) => put({ front: event.target.value })} /></label>
        <label className="field"><span>Answer</span><textarea rows={6} maxLength={10_000} value={card.back} onChange={(event) => put({ back: event.target.value })} /></label>
      </Sheet>
    );
  }
  const lost = found!.unread;
  return (
    <Sheet
      wide
      title={`${quiz ? count(items.length, 'question') : count(items.length, 'card')} found`}
      onClose={onClose}
      footer={<><Button kind="text" onClick={() => setChecking(false)}>Back</Button><Button kind="main" disabled={busy || !kept.length} onClick={() => void add()}>{quiz ? 'Save and start' : `Add ${count(kept.length, 'card')}`}</Button></>}
    >
      {lost.length > 0 && (
        <div className="unread">
          <p><b>{lost.length === 1 ? '1 line could not be read' : `${lost.length} lines could not be read`}</b></p>
          {lost.slice(0, 4).map((line) => <p key={line.number} className="small">Line {line.number}: {line.text.slice(0, 140)}</p>)}
          <Button kind="text" onClick={() => fix(lost[0].number)}>Fix {lost.length === 1 ? 'it' : 'them'}</Button>
        </div>
      )}
      <div className="pair">
        {quiz ? <Field label="Name of the quiz" value={name} maxLength={200} onChange={(event) => setName(event.target.value)} />
          : <Select label="Add to" value={deck} onChange={(next) => { setDeck(next); setOut(new Set()); }} options={[[NEW, 'A new deck'], ...decks.map((one) => [one, one] as [string, string])]} />}
        <Select label="Book" value={bookId} onChange={setBookId} options={[['', 'No book'], ...books.map((book) => [book.id, book.title] as [string, string])]} />
      </div>
      {!quiz && deck === NEW && <Field label="Name of the deck" value={name} maxLength={80} onChange={(event) => setName(event.target.value)} />}
      {found!.repeated > 0 && <p className="note">{found!.repeated === 1 ? 'One came twice and is shown once.' : `${found!.repeated} came more than once and are shown once.`}</p>}
      <ul className="found">
        {items.map((_, at) => {
          const gone = isOut(at);
          const q = found!.questions[at];
          return (
            <li key={at} className={gone ? 'off' : ''}>
              {quiz ? <span><b>{q.question}</b><span className="quiet">{q.answer}</span></span>
                : <button type="button" title="Change this card" onClick={() => setEditing(at)}><b>{cards[at].front}</b><span className="quiet clamp">{gone && double(cards[at]) ? 'Already in this deck' : cards[at].back}</span></button>}
              <IconButton icon={gone ? 'undo' : 'close'} size={20} label={gone ? 'Put back' : 'Leave out'} onClick={() => turn(at)} />
            </li>
          );
        })}
      </ul>
      {(quiz || asQuiz) && <Button kind="text" onClick={() => { setAsQuiz(false); reset(); }}>These are cards, not a quiz</Button>}
    </Sheet>
  );
}
