import { useEffect, useRef, useState } from 'react';
import { api } from '../api';
import { languages, translationPrompt, useAiReady } from '../app/ai';
import { play, speakText } from '../app/player';
import { changeUi, fail, go, message, notesChanged, say, useApp } from '../app/store';
import { useLoaded } from '../app/use-loaded';
import { Button, Field, Icon, IconButton, Select, Sheet, type IconName } from '../kit/kit';
import { StudyWithAi } from '../pages/make';
import type { Book, ReadingHighlight } from '../types';
import { QuoteSheet } from './quote';
import { addWord, colours, deleteHighlight, saveHighlight, saveNote } from './marks';

/** Words the reader chose: the sentences they lie in, the exact text, and where the menu should stand. */
export type Passage = { from: number; to: number; text: string; x: number; top: number; bottom: number; highlight?: ReadingHighlight };
export type PassageSheet = 'note' | 'word' | 'translate' | 'ask' | 'card' | 'quote';

/** The small bar over selected words. */
export function PassageBar({ passage, book, onSheet, onClose }: { passage: Passage; book: Book; onSheet: (sheet: PassageSheet) => void; onClose: () => void }) {
  const preferred = useApp((s) => s.ui.highlight);
  const box = useRef<HTMLDivElement>(null);
  const [place, setPlace] = useState({ left: -999, top: 0 });
  useEffect(() => {
    const { offsetWidth: width, offsetHeight: height } = box.current!;
    const above = passage.top - height - 10;
    setPlace({ left: Math.max(8, Math.min(passage.x - width / 2, innerWidth - width - 8)), top: above > 60 ? above : Math.min(innerHeight - height - 8, passage.bottom + 10) });
  }, [passage]);
  const paint = async (color: string) => {
    const old = passage.highlight;
    onClose();
    getSelection()?.removeAllRanges();
    if (color !== preferred && !color.startsWith('#')) void changeUi({ highlight: color });
    await saveHighlight({ id: old?.id, bookId: book.id, position: old?.position ?? passage.from, endPosition: old?.endPosition ?? passage.to, color: color as ReadingHighlight['color'], note: old?.note ?? '' });
  };
  const does = (sheet: PassageSheet) => () => onSheet(sheet);
  const actions: [IconName, string, () => void][] = [
    ['edit_note', 'Note', does('note')],
    ['content_copy', 'Copy', () => { onClose(); void navigator.clipboard.writeText(passage.text).then(() => say('Copied'), fail); }],
    ['dictionary', 'Look up', does('word')],
    ['translate', 'Translate', does('translate')],
    ['psychology', 'Ask AI', does('ask')],
    ['note_stack', 'Card', does('card')],
    ['format_quote', 'Quote', does('quote')],
    ['volume_up', 'Listen', () => { onClose(); getSelection()?.removeAllRanges(); void play(book.id, passage.from); }],
  ];
  return (
    <div ref={box} className="passage-bar" role="toolbar" aria-label="Selected text" style={place} onMouseDown={(event) => event.preventDefault()}>
      <div className="passage-colours">
        {colours.map(([id, name]) => (
          <button type="button" key={id} className={`dot ${id} ${(passage.highlight?.color ?? '') === id ? 'on' : ''}`} aria-label={`Highlight ${name.toLowerCase()}`} title={name} onClick={() => void paint(id)}>
            {(passage.highlight ? passage.highlight.color === id : preferred === id) && <Icon name="check" size={16} />}
          </button>
        ))}
        <label className="dot own" title="Your own colour">
          <Icon name="palette" size={16} />
          <input type="color" aria-label="Highlight in your own colour" onChange={(event) => { const colour = event.target.value; clearTimeout(Number(box.current!.dataset.timer)); box.current!.dataset.timer = String(setTimeout(() => void paint(colour), 700)); }} />
        </label>
        {passage.highlight && (
          <Button kind="text" className="bad" onClick={() => { onClose(); void deleteHighlight(passage.highlight!.id); }}>Remove</Button>
        )}
        <span className="grow" />
        <IconButton icon="close" label="Close" size={18} onClick={onClose} />
      </div>
      {passage.highlight?.note && <p className="passage-note">{passage.highlight.note}</p>}
      <div className="passage-actions">
        {actions.map(([icon, name, act]) => (
          <button type="button" key={name} onClick={act}><Icon name={icon} size={20} />{name}</button>
        ))}
      </div>
    </div>
  );
}

export function PassageSheets({ sheet, passage, book, onClose }: { sheet: PassageSheet; passage: Passage; book: Book; onClose: () => void }) {
  if (sheet === 'note') return <NoteSheet {...{ passage, book, onClose }} />;
  if (sheet === 'word') return <WordSheet word={passage.text} book={book} position={passage.from} onClose={onClose} />;
  if (sheet === 'translate') return <TranslateSheet text={passage.text} onClose={onClose} />;
  if (sheet === 'ask') return <StudyWithAi bookId={book.id} passage={passage.text} onClose={onClose} />;
  if (sheet === 'card') return <CardSheet front="" back={passage.text} deck={book.title.slice(0, 80)} bookId={book.id} position={passage.from} onClose={onClose} />;
  return <QuoteSheet text={passage.text} book={book} onClose={onClose} />;
}

function NoteSheet({ passage, book, onClose }: { passage: Passage; book: Book; onClose: () => void }) {
  const [text, setText] = useState(passage.highlight?.note ?? '');
  const save = async () => {
    const one = passage.highlight;
    const kept = one
      ? await saveHighlight({ id: one.id, bookId: one.bookId, position: one.position, endPosition: one.endPosition, color: one.color, note: text.trim() })
      : await saveNote(book.id, passage.from, text.trim());
    if (kept) onClose();
  };
  return (
    <Sheet title={passage.highlight ? 'Note on this highlight' : 'Book note'} onClose={onClose} footer={<Button kind="main" disabled={!text.trim() && !passage.highlight} onClick={() => void save()}>Save</Button>}>
      <blockquote className="quoted">{passage.text.slice(0, 500)}</blockquote>
      <label className="field"><span>Your note</span><textarea autoFocus rows={5} maxLength={10_000} value={text} onChange={(event) => setText(event.target.value)} onKeyDown={(event) => { if (event.key === 'Enter' && event.ctrlKey) void save(); }} /></label>
    </Sheet>
  );
}
export function CardSheet({ id, front: first, back: second, deck: start, bookId, position, onClose }: { id?: string; front: string; back: string; deck: string; bookId: string | null; position: number | null; onClose: () => void }) {
  const [front, setFront] = useState(first);
  const [back, setBack] = useState(second);
  const [deck, setDeck] = useState(start);
  const decks = useLoaded(async () => [...new Set((await api.flashcards()).map((card) => card.deck))], []) ?? [];
  const save = async () => {
    try {
      await api.saveFlashcard({ id, front: front.trim(), back: back.trim(), deck: deck.trim() || 'General', bookId, position });
      notesChanged();
      say(id ? 'Card saved' : 'Card added');
      onClose();
    } catch (reason) {
      fail(reason);
    }
  };
  return (
    <Sheet title={id ? 'Edit card' : 'New card'} onClose={onClose} footer={<Button kind="main" disabled={!front.trim() || !back.trim()} onClick={() => void save()}>Save</Button>}>
      <label className="field"><span>Question or term</span><textarea autoFocus rows={2} maxLength={2000} value={front} onChange={(event) => setFront(event.target.value)} /></label>
      <label className="field"><span>Answer</span><textarea rows={5} maxLength={10_000} value={back} onChange={(event) => setBack(event.target.value)} /></label>
      <Field label="Deck" list="card-decks" value={deck} maxLength={80} onChange={(event) => setDeck(event.target.value)} />
      <datalist id="card-decks">{decks.map((one) => <option key={one} value={one} />)}</datalist>
    </Sheet>
  );
}
/** Looks a word up in Vern's dictionary, without the internet once it was downloaded. */
export function WordSheet({ word: first, book, position = null, onClose }: { word: string; book?: Book; position?: number | null; onClose: () => void }) {
  const clean = first.trim().replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, '').slice(0, 100);
  const [word, setWord] = useState(clean);
  const found = useLoaded(async () => ({ word, status: (await api.dictionaryStatus())[0], entry: word ? await api.lookupWord(word) : null }), [word]);
  const [definition, setDefinition] = useState('');
  const known = useApp((s) => s.settings.vocabulary).some((one) => one.word.toLowerCase() === word.toLowerCase());
  const open = (site: 'wikipedia' | 'wiktionary') => void api.openReference(site, word).catch(fail);
  const meaning = definition.trim() || found?.entry?.senses[0]?.definition || '';
  return (
    <Sheet
      title={word || 'Look up'}
      onClose={onClose}
      footer={<Button kind="main" icon="bookmark_add" disabled={!word || !meaning || known} onClick={() => void addWord(word, meaning, book?.id ?? null, book ? position : null).then(onClose)}>{known ? 'In your vocabulary' : 'Add to vocabulary'}</Button>}
    >
      <Field label="Word" value={word} maxLength={100} onChange={(event) => setWord(event.target.value.trimStart())} />
      {found && !found.status && (
        <div className="stack">
          <p>Vern’s dictionary works without the internet. It is a small download.</p>
          <Button kind="quiet" icon="cloud_download" onClick={() => { onClose(); go('dictionary'); }}>Get the dictionary</Button>
        </div>
      )}
      {found?.entry && <Senses entry={found.entry} onWord={setWord} />}
      {found?.status && !found.entry && word && <p className="quiet">“{word}” is not in the dictionary. Write a meaning of your own, or look on the web.</p>}
      {found && !found.entry && <Field label="Meaning" value={definition} maxLength={1000} onChange={(event) => setDefinition(event.target.value)} />}
      <div className="chips">
        <Button icon="volume_up" onClick={() => void speakText(word)}>Say it</Button>
        <Button icon="open_in_new" onClick={() => open('wiktionary')}>Wiktionary</Button>
        <Button icon="open_in_new" onClick={() => open('wikipedia')}>Wikipedia</Button>
      </div>
    </Sheet>
  );
}
export function Senses({ entry, onWord }: { entry: NonNullable<Awaited<ReturnType<typeof api.lookupWord>>>; onWord: (word: string) => void }) {
  return (
    <>
    {entry.pronunciation && <p className="quiet">{entry.pronunciation}</p>}
    <ol className="senses">
      {entry.senses.map((sense, at) => (
        <li key={at}>
          <span className="kicker">{sense.partOfSpeech}</span> {sense.pronunciation && <span className="small quiet">{sense.pronunciation}</span>}
          <p>{sense.definition}</p>
          {sense.examples.slice(0, 2).map((example) => <p key={example} className="quiet"><i>{example}</i></p>)}
          {!!sense.synonyms.length && (
            <p className="small quiet">Also: {sense.synonyms.slice(0, 6).map((one, n) => <span key={one}>{n ? ', ' : ''}<button type="button" className="link" onClick={() => onWord(one)}>{one}</button></span>)}</p>
          )}
        </li>
      ))}
    </ol>
    </>
  );
}
export function TranslateSheet({ text, onClose }: { text: string; onClose: () => void }) {
  const target = useApp((s) => s.ui.translateTo);
  const ready = useAiReady();
  const [result, setResult] = useState('');
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState('');
  const run = useRef(0);
  const name = languages.find(([id]) => id === target)?.[1] ?? 'English';
  useEffect(() => {
    if (!ready) return;
    const mine = ++run.current;
    setBusy(true);
    setProblem('');
    api.aiGenerate(translationPrompt(text.slice(0, 20_000), name), false)
      .then((reply) => mine === run.current && setResult(reply.trim()))
      .catch((reason) => mine === run.current && setProblem(message(reason)))
      .finally(() => mine === run.current && setBusy(false));
    return () => {
      run.current++;
    };
  }, [ready, text, name]);
  return (
    <Sheet
      title="Translate"
      onClose={onClose}
      footer={
        <>
          {result && <Button icon="content_copy" onClick={() => void navigator.clipboard.writeText(result).then(() => say('Copied'), fail)}>Copy</Button>}
          <Button kind={ready ? 'quiet' : 'main'} icon="open_in_new" onClick={() => void api.openReference('translate', text.slice(0, 3500)).catch(fail)}>Google Translate</Button>
        </>
      }
    >
      <Select label="Translate to" value={target} options={languages} onChange={(translateTo) => void changeUi({ translateTo })} />
      <blockquote className="quoted">{text.slice(0, 1200)}{text.length > 1200 ? '…' : ''}</blockquote>
      {busy && <p className="line"><span className="spinner" /> Translating</p>}
      {!busy && result && <p className="translated" lang={target}>{result}</p>}
      {problem && <p className="problem" role="alert">{problem}</p>}
      {ready === false && <p className="note">With an AI key of your own, translations appear right here. Without one, Google Translate opens in your browser. <button type="button" className="link" onClick={() => { onClose(); go('settings', { tab: 'ai' }); }}>Add a key</button></p>}
    </Sheet>
  );
}
