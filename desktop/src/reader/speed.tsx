import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { count } from '../app/format';
import { stop } from '../app/player';
import { back, changeUi, place, useApp, useBook, type OpenText } from '../app/store';
import { Empty, Icon, IconButton, Slider } from '../kit/kit';
import type { Book } from '../types';
import { indexAt } from './paper';
import { useOpenBook } from './reader';

export function Speed({ id }: { id: string }) {
  const book = useBook(id);
  const { open, problem } = useOpenBook(id);
  if (!book || problem || !book.textAvailable) return <div className="reader-empty"><Empty title="Nothing to speed read" text={problem || 'This book has no text.'} action="Back" onAction={back} /></div>;
  if (!open) return <div className="reader-empty"><p className="line quiet"><span className="spinner" /> Opening {book.title}</p></div>;
  return <Words key={id} book={book} text={open.text} />;
}
/** One word at a time, always in the same place, so the eyes rest. */
function Words({ book, text }: { book: Book; text: OpenText }) {
  const wpm = useApp((s) => s.ui.wordsPerMinute);
  const { words, starts } = useMemo(() => {
    const words: string[] = [];
    const starts: number[] = [];
    for (const chunk of text.chunks) {
      starts.push(words.length);
      words.push(...chunk.split(/\s+/).filter(Boolean));
    }
    return { words, starts };
  }, [text]);
  const [at, setAt] = useState(() => starts[Math.min(book.position, starts.length - 1)] ?? 0);
  const [running, setRunning] = useState(false);
  const sentence = indexAt(starts, at);
  const now = useRef(at);
  now.current = at;
  useEffect(() => void stop(), []);
  useEffect(() => place(book.id, sentence), [book.id, sentence]);
  const move = useCallback((step: number) => setAt((old) => Math.max(0, Math.min(words.length - 1, old + step))), [words]);
  useEffect(() => {
    if (!running) return;
    let timer: ReturnType<typeof setTimeout>;
    const next = () => {
      const word = words[now.current] ?? '';
      const weight = /[.!?]["”’)]*$/.test(word) ? 2.2 : /[,;:—]["”’)]*$/.test(word) ? 1.5 : word.length > 9 ? 1.3 : 1;
      timer = setTimeout(() => {
        if (now.current >= words.length - 1) return setRunning(false);
        setAt(now.current + 1);
        now.current++;
        next();
      }, (60_000 / wpm) * weight);
    };
    next();
    return () => clearTimeout(timer);
  }, [running, wpm, words]);
  useEffect(() => {
    const press = (event: KeyboardEvent) => {
      if (event.defaultPrevented || event.ctrlKey || event.altKey || (event.target as HTMLElement).closest?.('input')) return;
      const act: Record<string, () => void> = {
        ' ': () => setRunning((old) => !old), ArrowLeft: () => move(-20), ArrowRight: () => move(20), Escape: back,
        ArrowUp: () => void changeUi({ wordsPerMinute: Math.min(1000, wpm + 25) }), ArrowDown: () => void changeUi({ wordsPerMinute: Math.max(100, wpm - 25) }),
      };
      if (!act[event.key] || (event.key === ' ' && (event.target as HTMLElement).closest('button'))) return;
      event.preventDefault();
      act[event.key]();
    };
    addEventListener('keydown', press);
    return () => removeEventListener('keydown', press);
  }, [move, wpm]);
  const word = words[at] ?? '';
  const letters = [...word];
  const pivot = Math.min(letters.length - 1, letters.length <= 1 ? 0 : letters.length <= 5 ? 1 : letters.length <= 9 ? 2 : 3);
  const left = (words.length - at) / wpm;
  return (
    <div className="speed">
      <header className="reader-top">
        <IconButton icon="arrow_back" label="Back" onClick={back} />
        <div className="reader-title"><span className="book-title">{book.title}</span></div>
        <IconButton icon="undo" label="Start again from the beginning" onClick={() => { setRunning(false); setAt(0); }} />
      </header>
      <div className="speed-stage" onClick={() => setRunning(!running)}>
        <div className="speed-word" aria-live="off"><span>{letters.slice(0, pivot).join('')}</span><b>{letters[pivot]}</b><span>{letters.slice(pivot + 1).join('')}</span></div>
        <p className={`speed-context ${running ? 'off' : ''}`}>{text.chunks[sentence]}</p>
      </div>
      <div className="speed-foot">
        <input type="range" aria-label="Place in the book" min={0} max={words.length - 1} value={at} style={{ '--fill': `${(at / Math.max(1, words.length - 1)) * 100}%` } as React.CSSProperties} onChange={(event) => setAt(Number(event.target.value))} />
        <div className="listen-times"><span>Word {(at + 1).toLocaleString()} of {count(words.length, 'word')}</span><span>{left < 1 ? 'Less than a minute' : `${Math.round(left).toLocaleString()} min`} left</span></div>
        <div className="listen-keys classic">
          <IconButton raised icon="fast_rewind" label="Back 20 words (←)" onClick={() => move(-20)} />
          <button type="button" className="play-key" aria-label={running ? 'Pause' : 'Start'} onClick={() => setRunning(!running)}><Icon name={running ? 'pause_fill' : 'play_arrow_fill'} size={34} /></button>
          <IconButton raised icon="fast_forward" label="On 20 words (→)" onClick={() => move(20)} />
        </div>
        <Slider label="Words a minute" value={wpm} min={100} max={1000} step={25} onChange={(wordsPerMinute) => void changeUi({ wordsPerMinute })} />
      </div>
    </div>
  );
}
