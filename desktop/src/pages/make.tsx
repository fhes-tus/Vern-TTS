import { useMemo, useState } from 'react';
import { api, call } from '../api';
import { assistants, LONGEST, studyPrompt, tasks, useAiReady, type Task } from '../app/ai';
import { count } from '../app/format';
import { speakText } from '../app/player';
import { app, change, fail, go, message, notesChanged, openText, say, useApp, useBook, type OpenText } from '../app/store';
import { useLoaded } from '../app/use-loaded';
import { Rich } from '../kit/rich';
import { Button, Chip, Chips, Group, Icon, Row, Select, Sheet } from '../kit/kit';
import { indexAt, pageStarts } from '../reader/paper';
import { parseCards, parseQuiz } from '../study-import';
import type { SourceInfo } from '../types';

type Scope = 'passage' | 'page' | 'section' | 'book' | 'range';
function scopeText({ text, info }: { text: OpenText; info: SourceInfo | null }, scope: Scope, position: number, passage: string, from: number, to: number) {
  if (scope === 'passage') return passage;
  const { chunks, layout } = text;
  const starts = pageStarts(text, info);
  let range: [number, number] = [0, chunks.length];
  if (scope === 'page') {
    const page = indexAt(starts, position);
    range = [starts[page], starts[page + 1] ?? chunks.length];
  } else if (scope === 'section') {
    const at = layout.toc.findLastIndex((entry) => entry[1] <= position);
    range = [layout.toc[at]?.[1] ?? 0, layout.toc.slice(at + 1).find((entry) => entry[1] > position)?.[1] ?? chunks.length];
  } else if (scope === 'range') range = [starts[from - 1] ?? 0, starts[to] ?? chunks.length];
  return chunks.slice(...range).join(' ');
}

/** Study with AI: what to make, from which part, and by whom. Everything is looked over before it is saved. */
export function StudyWithAi({ bookId, passage = '', task: first, onClose }: { bookId: string; passage?: string; task?: Task; onClose: () => void }) {
  const book = useBook(bookId)!;
  const assistant = useApp((s) => s.settings.aiAssistant);
  const provider = useApp((s) => s.settings.aiStudy.provider);
  const ready = useAiReady();
  const [task, setTask] = useState<Task | null>(first ?? null);
  const [question, setQuestion] = useState('');
  const [scope, setScope] = useState<Scope>(passage ? 'passage' : 'page');
  const [from, setFrom] = useState(1);
  const [to, setTo] = useState(5);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState('');
  const [pasting, setPasting] = useState(false);
  const [reply, setReply] = useState('');
  const [done, setDone] = useState<'saved' | null>(null);
  const loaded = useLoaded(async () => ({ text: await openText(bookId), info: await api.sourceInfo(bookId).catch(() => null) }), [bookId]);
  const source = useMemo(
    () => (loaded ? scopeText(loaded, scope, book.position, passage, from, Math.max(from, to)) : ''),
    [loaded, scope, book.position, passage, from, to],
  );
  const pages = loaded ? pageStarts(loaded.text, loaded.info).length : 1;
  const name = tasks.find((one) => one.id === task)?.name ?? 'Answer';
  const title = `${book.title} — ${name.toLowerCase()}`.slice(0, 200);
  const make = async () => {
    setBusy(true);
    setProblem('');
    try {
      setReply(await api.aiGenerate(studyPrompt(task!, question, book.title, source), false));
    } catch (reason) {
      setProblem(message(reason));
    } finally {
      setBusy(false);
    }
  };
  const elsewhere = async (open: boolean) => {
    try {
      await navigator.clipboard.writeText(studyPrompt(task!, question, book.title, source));
      setPasting(true);
      if (open) await call('open_assistant', { id: assistant });
      else say('Prompt copied');
    } catch (reason) {
      fail(reason);
    }
  };

  if (reply && !pasting)
    return (
      <Reply
        {...{ reply, task: task!, title, bookId, position: scope === 'book' || scope === 'range' ? null : book.position, done, onClose }}
        onBack={() => { setReply(''); setDone(null); }}
        onDone={() => setDone('saved')}
      />
    );
  if (!task)
    return (
      <Sheet title="Study with AI" onClose={onClose}>
        <p className="quiet">{book.title}</p>
        <Group>
          {tasks.map((one) => (
            <Row key={one.id} icon={one.icon} hue="violet" title={one.name} detail={one.detail} onClick={() => setTask(one.id)} />
          ))}
          <Row icon="edit" hue="violet" title="Ask a question" detail="Anything about this text" onClick={() => setTask('ask')} />
        </Group>
      </Sheet>
    );
  return (
    <Sheet
      title={task === 'ask' ? 'Ask a question' : name}
      onClose={onClose}
      footer={
        pasting ? (
          <>
            <Button kind="text" onClick={() => setPasting(false)}>Back</Button>
            <Button kind="main" disabled={!reply.trim()} onClick={() => setPasting(false)}>Use this reply</Button>
          </>
        ) : (
          <>
            {!first && <Button kind="text" onClick={() => setTask(null)}>Back</Button>}
            {ready ? (
              <>
                <Button onClick={() => void elsewhere(true)} disabled={!source.trim() || (task === 'ask' && !question.trim())}>Use another app</Button>
                <Button kind="main" disabled={busy || !source.trim() || (task === 'ask' && !question.trim())} onClick={() => void make()}>
                  {busy ? <><span className="spinner" /> Working</> : 'Make it here'}
                </Button>
              </>
            ) : (
              <>
                <Button onClick={() => void elsewhere(false)} disabled={!source.trim() || (task === 'ask' && !question.trim())}>Copy the prompt</Button>
                <Button kind="main" disabled={!source.trim() || (task === 'ask' && !question.trim())} onClick={() => void elsewhere(true)}>
                  Open {assistants.find(([id]) => id === assistant)?.[1]}
                </Button>
              </>
            )}
          </>
        )
      }
    >
      {pasting ? (
        <>
          <p className="quiet">The prompt is on your clipboard. Paste it into the assistant, then paste its reply here.</p>
          <label className="field">
            <span>Reply</span>
            <textarea rows={10} autoFocus value={reply} maxLength={500_000} onChange={(event) => setReply(event.target.value)} />
          </label>
        </>
      ) : (
        <>
          {task === 'ask' && (
            <label className="field">
              <span>Your question</span>
              <textarea rows={3} autoFocus value={question} maxLength={3000} onChange={(event) => setQuestion(event.target.value)} />
            </label>
          )}
          <h3>From</h3>
          <Chips
            label="Part of the book"
            value={scope}
            onChange={setScope}
            options={[...(passage ? [['passage', 'Selected text'] as const] : []), ['page', 'This page'], ['section', 'This section'], ['range', 'Choose pages'], ['book', 'Whole book']]}
          />
          {scope === 'range' && (
            <div className="inline">
              <label className="field"><span>First page</span><input type="number" min={1} max={pages} value={from} onChange={(event) => setFrom(Math.max(1, Math.min(pages, Number(event.target.value))))} /></label>
              <label className="field"><span>Last page (of {pages})</span><input type="number" min={from} max={pages} value={to} onChange={(event) => setTo(Math.max(1, Math.min(pages, Number(event.target.value))))} /></label>
            </div>
          )}
          <p className="preview-text">{source.slice(0, 260)}{source.length > 260 ? '…' : ''}</p>
          <p className="note">
            {count(source.length, 'letter')}
            {source.length > LONGEST ? `. The first ${LONGEST.toLocaleString()} are used; choose fewer pages to use all.` : ''}
          </p>
          {!ready && (
            <>
              <h3>Assistant</h3>
              <div className="chips">
                {assistants.map(([id, label]) => (
                  <Chip key={id} on={id === assistant} onClick={() => void change({ aiAssistant: id })}>{label}</Chip>
                ))}
              </div>
              <p className="note">Vern copies the prompt with this text and opens the assistant in your browser. With a key of your own, answers come straight into Vern.</p>
              <Button kind="text" onClick={() => { onClose(); go('settings', { tab: 'ai' }); }}>Add a key</Button>
            </>
          )}
          {ready && <p className="note">This text is sent to {provider === 'custom' ? 'your own server' : provider} when you choose “Make it here”.</p>}
          {problem && <p className="problem" role="alert">{problem}</p>}
        </>
      )}
    </Sheet>
  );
}

function Reply({ reply, task, title, bookId, position, done, onDone, onBack, onClose }: { reply: string; task: Task; title: string; bookId: string; position: number | null; done: 'saved' | null; onDone: () => void; onBack: () => void; onClose: () => void }) {
  const lists = useApp((s) => s.notesVersion);
  const decks = useLoaded(async () => [...new Set((await api.flashcards()).map((card) => card.deck))], [lists]) ?? [];
  const [deck, setDeck] = useState(title.slice(0, 80));
  const [off, setOff] = useState<Set<number>>(new Set());
  const found = useMemo(() => {
    try {
      if (task === 'cards') return { cards: parseCards(reply) };
      if (task === 'quiz') return { questions: parseQuiz(reply) };
    } catch (reason) {
      return { problem: message(reason) };
    }
    return {};
  }, [reply, task]);
  const turn = (at: number) => setOff((now) => { const next = new Set(now); if (!next.delete(at)) next.add(at); return next; });
  const save = async () => {
    try {
      if (found.cards) {
        const cards = found.cards.filter((_, at) => !off.has(at)).map((card) => ({ ...card, deck: deck.trim() || 'General', bookId, position: position ?? 0 }));
        await api.importFlashcards(cards);
        say(`${count(cards.length, 'card')} added`);
      } else if (found.questions) await api.saveQuiz({ title, bookId, questions: found.questions.filter((_, at) => !off.has(at)) });
      else await api.savePersonalNote({ title, content: reply, color: 'paper', pinned: false, isChecklist: false, labelIds: [], reminderAt: null });
      notesChanged();
      onDone();
    } catch (reason) {
      fail(reason);
    }
  };
  const items = found.cards ?? found.questions;
  const left = items ? items.length - off.size : 0;
  return (
    <Sheet
      wide
      title={title}
      onClose={onClose}
      footer={
        <>
          <Button kind="text" onClick={onBack}>Back</Button>
          <Button icon="content_copy" onClick={() => void navigator.clipboard.writeText(reply).then(() => say('Copied'), fail)}>Copy</Button>
          {!items && <Button icon="volume_up" onClick={() => void speakText(reply.replace(/[#*_`|>]/g, ' '))}>Listen</Button>}
          {done ? (
            <Button kind="main" onClick={() => { onClose(); go(found.cards ? 'cards' : found.questions ? 'quizzes' : 'notes'); }}>{items ? 'Practise now' : 'Open Notes'}</Button>
          ) : (
            <Button kind="main" disabled={!!items && !left} onClick={() => void save()}>{found.cards ? `Save ${count(left, 'card')}` : found.questions ? `Save ${count(left, 'question')}` : 'Save to Notes'}</Button>
          )}
        </>
      }
    >
      {found.problem && <p className="problem">{found.problem} The reply is shown as it came; you can save it as a note.</p>}
      {done && <p className="line accent"><Icon name="check_circle" size={20} /> Saved</p>}
      {found.cards && !done && (
        <label className="field"><span>Deck</span><input list="decks" value={deck} maxLength={80} onChange={(event) => setDeck(event.target.value)} /><datalist id="decks">{decks.map((one) => <option key={one} value={one} />)}</datalist></label>
      )}
      {items ? (
        <div className="made">
          {found.cards?.map((card, at) => (
            <button type="button" key={at} className={`made-item ${off.has(at) ? 'off' : ''}`} aria-pressed={!off.has(at)} onClick={() => turn(at)}>
              <Icon name={off.has(at) ? 'radio_button_unchecked' : 'check_circle'} size={22} />
              <span><b>{card.front}</b><span className="quiet">{card.back}</span></span>
            </button>
          ))}
          {found.questions?.map((one, at) => (
            <button type="button" key={at} className={`made-item ${off.has(at) ? 'off' : ''}`} aria-pressed={!off.has(at)} onClick={() => turn(at)}>
              <Icon name={off.has(at) ? 'radio_button_unchecked' : 'check_circle'} size={22} />
              <span><b>{one.question}</b><span className="quiet">{one.options.map((option) => (option === one.answer ? `✓ ${option}` : option)).join(' · ')}</span></span>
            </button>
          ))}
        </div>
      ) : (
        <Rich text={reply} />
      )}
      <p className="note">AI can be wrong. Check it against the text.</p>
    </Sheet>
  );
}
/** Choose a book first, from the Study page. */
export function ChooseBookFor({ task, onClose }: { task?: Task; onClose: () => void }) {
  const books = useApp((s) => s.books).filter((book) => book.textAvailable);
  const last = app().settings.lastBook;
  const [id, setId] = useState(books.find((book) => book.id === last)?.id ?? books[0]?.id ?? '');
  const [chosen, setChosen] = useState(false);
  if (chosen) return <StudyWithAi bookId={id} task={task} onClose={onClose} />;
  return (
    <Sheet title="Study with AI" onClose={onClose} footer={<Button kind="main" disabled={!id} onClick={() => setChosen(true)}>Next</Button>}>
      {books.length ? <Select label="Book" value={id} onChange={setId} options={books.map((book) => [book.id, book.title] as const)} /> : <p>Add a book first, then Vern can make cards, quizzes and summaries from it.</p>}
    </Sheet>
  );
}
