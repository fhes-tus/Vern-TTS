import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { count, minutesOf } from '../app/format';
import { play, player, spokenPart, stop, usePlayer } from '../app/player';
import { back, change, changeUi, place, useApp, useBook, type OpenText } from '../app/store';
import { Empty, Icon, IconButton, Segments, Slider } from '../kit/kit';
import type { Book } from '../types';
import { indexAt } from './paper';
import { useOpenBook } from './reader';
import { wordAt } from './words';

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
  const rate = useApp((s) => s.settings.rate);
  /** The voice leads and the words follow it, instead of the clock. */
  const aloud = useApp((s) => s.ui.speedAloud);
  const speaking = usePlayer((s) => s.playing && s.bookId === book.id);
  const preparing = usePlayer((s) => s.preparing && s.bookId === book.id);
  const spoken = usePlayer((s) => (s.bookId === book.id ? s.spoken : null));
  const { words, starts, characters } = useMemo(() => {
    const words: string[] = [];
    const starts: number[] = [];
    for (const chunk of text.chunks) {
      starts.push(words.length);
      words.push(...chunk.split(/\s+/).filter(Boolean));
    }
    return { words, starts, characters: text.chunks.reduce((sum, chunk) => sum + chunk.length, 0) };
  }, [text]);
  const [at, setAt] = useState(() => starts[Math.min(book.position, starts.length - 1)] ?? 0);
  const [timed, setTimed] = useState(false);
  const running = aloud ? speaking : timed;
  const sentence = indexAt(starts, at);
  const now = useRef(at);
  now.current = at;
  useEffect(() => {
    if (!aloud || player().bookId !== book.id) void stop();
  }, [aloud, book.id]);
  useEffect(() => place(book.id, sentence), [book.id, sentence]);
  const goTo = useCallback((word: number, from?: number) => {
    const next = Math.max(0, Math.min(words.length - 1, word));
    setAt(next);
    const { playing, bookId } = player();
    if (aloud && playing && bookId === book.id) void play(book.id, from ?? indexAt(starts, next));
  }, [words, starts, aloud, book.id]);
  const move = useCallback((step: number) => {
    const next = indexAt(starts, now.current + step);
    // The voice starts at a sentence, so a step forward always reaches a later one.
    goTo(now.current + step, step > 0 ? Math.min(starts.length - 1, Math.max(next, indexAt(starts, now.current) + 1)) : next);
  }, [starts, goTo]);
  const start = useCallback(() => {
    if (!aloud) setTimed((old) => !old);
    else if (speaking) void stop();
    else void play(book.id, indexAt(starts, now.current));
  }, [aloud, speaking, book.id, starts]);
  useEffect(() => {
    if (!aloud || spoken === null) return;
    const from = starts[spoken] ?? 0;
    const sentence = words.slice(from, starts[spoken + 1]);
    const follow = () => setAt(Math.min(words.length - 1, from + wordAt(sentence, spokenPart())));
    follow();
    const timer = setInterval(follow, 40);
    return () => clearInterval(timer);
  }, [aloud, spoken, starts, words]);
  const pace = useCallback((step: number) => {
    if (aloud) void change({ rate: Math.max(0.5, Math.min(2, Math.round((rate + step * 0.1) * 100) / 100)) });
    else void changeUi({ wordsPerMinute: Math.max(100, Math.min(1000, wpm + step * 25)) });
  }, [aloud, rate, wpm]);
  // While the slider is held the voice waits.
  const waiting = useRef(false);
  const letGo = () => {
    if (waiting.current) void play(book.id, indexAt(starts, now.current));
    waiting.current = false;
  };
  useEffect(() => {
    if (!timed || aloud) return;
    let timer: ReturnType<typeof setTimeout>;
    const next = () => {
      const word = words[now.current] ?? '';
      const weight = /[.!?]["”’)]*$/.test(word) ? 2.2 : /[,;:—]["”’)]*$/.test(word) ? 1.5 : word.length > 9 ? 1.3 : 1;
      timer = setTimeout(() => {
        if (now.current >= words.length - 1) return setTimed(false);
        setAt(now.current + 1);
        now.current++;
        next();
      }, (60_000 / wpm) * weight);
    };
    next();
    return () => clearTimeout(timer);
  }, [timed, aloud, wpm, words]);
  useEffect(() => {
    const press = (event: KeyboardEvent) => {
      if (event.defaultPrevented || event.ctrlKey || event.altKey || (event.target as HTMLElement).closest?.('input')) return;
      const act: Record<string, () => void> = {
        ' ': start, ArrowLeft: () => move(-20), ArrowRight: () => move(20), Escape: back,
        ArrowUp: () => pace(1), ArrowDown: () => pace(-1),
      };
      if (!act[event.key] || (event.key === ' ' && (event.target as HTMLElement).closest('button'))) return;
      event.preventDefault();
      act[event.key]();
    };
    addEventListener('keydown', press);
    return () => removeEventListener('keydown', press);
  }, [move, pace, start]);
  const word = words[at] ?? '';
  const letters = [...word];
  const pivot = Math.min(letters.length - 1, letters.length <= 1 ? 0 : letters.length <= 5 ? 1 : letters.length <= 9 ? 2 : 3);
  const part = at / Math.max(1, words.length - 1);
  const left = aloud ? ((1 - part) * minutesOf(characters)) / rate : (words.length - at) / wpm;
  return (
    <div className="speed">
      <header className="reader-top">
        <IconButton icon="arrow_back" label="Back" onClick={back} />
        <div className="reader-title"><span className="book-title">{book.title}</span></div>
        <IconButton icon="undo" label="Start again from the beginning" onClick={() => { setTimed(false); if (aloud) void stop(); setAt(0); }} />
      </header>
      <div className="speed-stage" onClick={start}>
        <div className="speed-word" aria-live="off"><span>{letters.slice(0, pivot).join('')}</span><b>{letters[pivot]}</b><span>{letters.slice(pivot + 1).join('')}</span></div>
        <p className={`speed-context ${running ? 'off' : ''}`}>{text.chunks[sentence]}</p>
      </div>
      <div className="speed-foot">
        <input type="range" aria-label="Place in the book" min={0} max={words.length - 1} value={at} style={{ '--fill': `${part * 100}%` } as React.CSSProperties} onPointerUp={letGo} onKeyUp={letGo}
          onChange={(event) => { if (aloud && running) { waiting.current = true; void stop(); } setAt(Number(event.target.value)); }} />
        <div className="listen-times"><span>Word {(at + 1).toLocaleString()} of {count(words.length, 'word')}</span><span>{left < 1 ? 'Less than a minute' : `${Math.round(left).toLocaleString()} min`} left</span></div>
        <div className="listen-keys classic">
          <IconButton raised icon="fast_rewind" label="Back 20 words (←)" onClick={() => move(-20)} />
          <button type="button" className="play-key" aria-label={running ? 'Pause (Space)' : 'Start (Space)'} title={running ? 'Pause (Space)' : 'Start (Space)'} onClick={start}>{aloud && preparing ? <span className="spinner" /> : <Icon name={running ? 'pause_fill' : 'play_arrow_fill'} size={34} />}</button>
          <IconButton raised icon="fast_forward" label="On 20 words (→)" onClick={() => move(20)} />
        </div>
        <Segments label="Sound" value={aloud ? 'aloud' : 'silent'} onChange={(value) => { setTimed(false); if (speaking) void stop(); void changeUi({ speedAloud: value === 'aloud' }); }}
          options={[['silent', 'Words only'], ['aloud', <><Icon name="volume_up" size={18} /> Read aloud</>]]} />
        {aloud ? <Slider label="Voice speed" value={rate} min={0.5} max={2} show={(value) => `${value.toFixed(2)}×`} onChange={(next) => void change({ rate: next })} />
          : <Slider label="Words a minute" value={wpm} min={100} max={1000} step={25} onChange={(wordsPerMinute) => void changeUi({ wordsPerMinute })} />}
      </div>
    </div>
  );
}
