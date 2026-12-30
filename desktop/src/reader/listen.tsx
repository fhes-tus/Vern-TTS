import { useEffect, useMemo, useRef, useState } from 'react';
import { count, minutesOf, span } from '../app/format';
import { nextSection, play, seek, speakText, toggle, usePlayer } from '../app/player';
import { back, change, changeUi, go, say, useApp, useBook, type OpenText } from '../app/store';
import { Cover } from '../kit/cover';
import { Button, Chips, Empty, Icon, IconButton, MenuButton, MenuItem, Sheet, Slider, SwitchRow } from '../kit/kit';
import { QueueSheet } from '../pages/library';
import type { Block } from '../text/model';
import type { Book, Ui } from '../types';
import { NarrationSheet } from './narration-sheet';
import { QuoteSheet } from './quote';
import { MOST_LINES, quoteOf } from './shorten';
import { chapterAt } from './paper';
import { useOpenBook } from './reader';
import { SleepSheet, sleepText } from './sleep';

export function Listen({ id }: { id: string }) {
  const book = useBook(id);
  const { open, problem } = useOpenBook(id);
  if (!book || problem) return <div className="reader-empty"><Empty title="This book cannot be played" text={problem || 'It is no longer in your library.'} action="Back" onAction={back} /></div>;
  if (!open) return <div className="reader-empty"><p className="line quiet"><span className="spinner" /> Opening {book.title}</p></div>;
  return <Player key={id} book={book} text={open.text} />;
}

function Player({ book, text }: { book: Book; text: OpenText }) {
  const ui = useApp((s) => s.ui);
  const settings = useApp((s) => s.settings);
  const voices = useApp((s) => s.voices);
  const books = useApp((s) => s.books);
  const playing = usePlayer((s) => s.playing && s.bookId === book.id);
  const preparing = usePlayer((s) => s.preparing && s.bookId === book.id);
  const spoken = usePlayer((s) => (s.bookId === book.id ? s.spoken : null));
  const sleeping = usePlayer(sleepText);
  const [sheet, setSheet] = useState<'look' | 'sleep' | 'voice' | 'queue' | 'narration' | null>(null);
  // The lines that are being chosen for a picture.
  const [chosen, setChosen] = useState<number[] | null>(null);
  const [sharing, setSharing] = useState('');
  const at = spoken ?? book.position;
  const lengths = useMemo(() => {
    let sum = 0;
    return text.chunks.map((chunk) => (sum += chunk.length));
  }, [text]);
  const total = lengths.at(-1) ?? 1;
  const heard = at ? lengths[at - 1] : 0;
  const chapter = chapterAt(text, at);
  const voice = voices.find((one) => one.id === settings.voice);
  const jump = (sentence: number) => void seek(book.id, Math.max(0, Math.min(text.chunks.length - 1, sentence)));
  const sectionBack = () => {
    const starts = text.layout.toc.map((entry) => entry[1]);
    const here = starts.findLast((one) => one <= at) ?? 0;
    jump(at - here > 2 ? here : (starts.findLast((one) => one < here) ?? 0));
  };
  const listen = ui.listen;
  useEffect(() => {
    const press = (event: KeyboardEvent) => {
      if (event.defaultPrevented || event.ctrlKey || event.altKey || document.querySelector('dialog[open], .menu')) return;
      if ((event.target as HTMLElement).closest?.('input,textarea,select')) return;
      const act: Record<string, () => void> = {
        ' ': () => toggle(book.id), ArrowRight: () => jump(at + 1), ArrowLeft: () => jump(at - 1),
        PageDown: () => jump(nextSection(text, at)), PageUp: sectionBack, Escape: () => (chosen ? setChosen(null) : back()),
      };
      if (!act[event.key] || (event.key === ' ' && (event.target as HTMLElement).closest('button'))) return;
      event.preventDefault();
      act[event.key]();
    };
    addEventListener('keydown', press);
    return () => removeEventListener('keydown', press);
  });
  return (
    <div className={`listen back-${listen.background}`}>
      <Backdrop kind={listen.background} book={book} books={books} />
      <header className="reader-top">
        <IconButton icon="arrow_back" label="Back" onClick={back} />
        <div className="reader-title"><span className="quiet">Listening</span></div>
        <IconButton icon="format_quote" label="Share lines" on={!!chosen} aria-pressed={!!chosen} onClick={() => setChosen(chosen ? null : [])} />
        <Button icon="menu_book" onClick={() => go('read', { id: book.id, replace: true })}>Read along</Button>
        <MenuButton label="More">
          <MenuItem icon="style" onClick={() => setSheet('look')}>Look of this page</MenuItem>
          <MenuItem icon="theater_comedy" onClick={() => setSheet('narration')}>Narration</MenuItem>
          <MenuItem icon="spellcheck" onClick={() => go('settings', { tab: 'pronunciation' })}>Pronunciation</MenuItem>
          <MenuItem icon="info" onClick={() => go('library', { id: book.id })}>Book details</MenuItem>
        </MenuButton>
      </header>
      <div className={`listen-body ${listen.text || chosen ? '' : 'no-text'}`}>
        <div className="listen-side">
          <div className="listen-cover"><Cover book={book} /></div>
          <div className="listen-names"><h1>{book.title}</h1><p>{chapter?.[0] && chapter[0] !== book.title ? chapter[0] : book.author}</p></div>
          <Seek kind={listen.seek} text={text} at={at} part={heard / total} playing={playing} onSeek={jump} />
          <div className="listen-times"><span>{span(minutesOf(heard) / settings.rate)}</span><span>{sleeping && <><Icon name="timer" size={15} /> {sleeping}</>}</span><span>{span(minutesOf(total - heard) / settings.rate)} left</span></div>
          <div className={`listen-keys ${listen.buttons}`} style={{ '--part': heard / total } as React.CSSProperties}>
            <IconButton raised icon="skip_previous_fill" label="Previous section (Page Up)" onClick={sectionBack} />
            <IconButton raised icon="fast_rewind" label="Previous sentence (←)" onClick={() => jump(at - 1)} />
            <span className="play-ring"><button type="button" className="play-key" aria-label={playing ? 'Pause' : 'Play'} onClick={() => toggle(book.id)}>{preparing ? <span className="spinner" /> : <Icon name={playing ? 'pause_fill' : 'play_arrow_fill'} size={40} />}</button></span>
            <IconButton raised icon="fast_forward" label="Next sentence (→)" onClick={() => jump(at + 1)} />
            <IconButton raised icon="skip_next_fill" label="Next section (Page Down)" onClick={() => jump(nextSection(text, at))} />
          </div>
          <div className="listen-tools">
            <button type="button" onClick={() => setSheet('voice')}><Icon name="record_voice_over" /><span>{voice?.state === 'installed' ? voice.name : 'Voice'}</span></button>
            <button type="button" onClick={() => setSheet('voice')}><Icon name="speed" /><span>{settings.rate.toFixed(2).replace(/0$/, '')}×</span></button>
            <button type="button" onClick={() => setSheet('sleep')}><Icon name="timer" /><span>{sleeping || 'Sleep'}</span></button>
            <button type="button" onClick={() => setSheet('queue')}><Icon name="queue_music" /><span>Queue{settings.queue.length ? ` ${settings.queue.length}` : ''}</span></button>
          </div>
        </div>
        {(listen.text || chosen) && (
          <div className="lines-side">
            <Lines text={text} at={at} size={listen.fontSize} chosen={chosen} onSeek={(sentence) => {
              if (!chosen) return void play(book.id, sentence);
              if (chosen.includes(sentence)) setChosen(chosen.filter((one) => one !== sentence));
              else if (chosen.length < MOST_LINES) setChosen([...chosen, sentence]);
              else say(`Up to ${MOST_LINES} lines fit on a picture`);
            }} />
            {chosen && (
              <div className="lines-bar" role="status">
                <span>{chosen.length ? count(chosen.length, 'line') : `Choose up to ${MOST_LINES} lines`}</span>
                <Button kind="text" onClick={() => setChosen(null)}>Cancel</Button>
                <Button kind="main" disabled={!chosen.length} onClick={() => setSharing(quoteOf(text.chunks, chosen))}>Next</Button>
              </div>
            )}
          </div>
        )}
      </div>
      {sharing && <QuoteSheet text={sharing} book={book} onClose={() => { setSharing(''); setChosen(null); }} />}
      {sheet === 'sleep' && <SleepSheet bookId={book.id} onClose={() => setSheet(null)} />}
      {sheet === 'queue' && <QueueSheet onClose={() => setSheet(null)} />}
      {sheet === 'narration' && <NarrationSheet bookId={book.id} onClose={() => setSheet(null)} />}
      {sheet === 'voice' && <VoiceSheet onClose={() => setSheet(null)} />}
      {sheet === 'look' && (
        <Sheet title="Look of this page" onClose={() => setSheet(null)}><ListenLook /></Sheet>
      )}
    </div>
  );
}
export function ListenLook() {
  const listen = useApp((s) => s.ui.listen);
  const setLook = (patch: Partial<Ui['listen']>) => void changeUi({ listen: { ...listen, ...patch } });
  return (
    <>
      <h3>Background</h3>
      <Chips label="Background" value={listen.background} onChange={(background) => setLook({ background })} options={[['theme', 'Theme'], ['gallery', 'Gallery'], ['blurred', 'Blurred cover'], ['gradient', 'Gradient']]} />
      <h3>Seek bar</h3>
      <Chips label="Seek bar" value={listen.seek} onChange={(kind) => setLook({ seek: kind })} options={[['classic', 'Classic'], ['wavy', 'Wavy'], ['waveform', 'Waveform']]} />
      <h3>Buttons</h3>
      <Chips label="Buttons" value={listen.buttons} onChange={(buttons) => setLook({ buttons })} options={[['classic', 'Classic'], ['orbit', 'Orbit'], ['mosaic', 'Mosaic'], ['focus', 'Focus']]} />
      <div className="card group"><SwitchRow title="Show the text" checked={listen.text} onChange={(shown) => setLook({ text: shown })} /></div>
      {listen.text && <Slider label="Text size" value={listen.fontSize} min={16} max={44} step={1} onChange={(fontSize) => setLook({ fontSize })} />}
    </>
  );
}
export function VoiceSheet({ onClose }: { onClose: () => void }) {
  const settings = useApp((s) => s.settings);
  const voices = useApp((s) => s.voices).filter((voice) => voice.state === 'installed');
  const preview = usePlayer((s) => s.preview);
  return (
    <Sheet title="Voice" onClose={onClose} footer={<Button icon="download" onClick={() => { onClose(); go('settings', { tab: 'voice' }); }}>Get more voices</Button>}>
      <div className="card group">
        <Slider label="Speed" value={settings.rate} min={0.5} max={2} show={(value) => `${value.toFixed(2)}×`} onChange={(rate) => void change({ rate })} />
        <Slider label="Pitch" value={settings.pitch} min={0.7} max={1.4} show={(value) => value.toFixed(2)} onChange={(pitch) => void change({ pitch })} />
      </div>
      <p className="note">A change is heard from the next sentence.</p>
      <div className="card group">
        {voices.map((voice) => (
          <div key={voice.id} className="row">
            <button type="button" className="row-text" aria-pressed={voice.id === settings.voice} onClick={() => void change({ voice: voice.id })}><span className="row-title">{voice.name}</span><span className="row-detail">{voice.family}{voice.language ? ` · ${voice.language}` : ''}</span></button>
            {voice.id === settings.voice && <Icon name="check" className="accent" />}
            <IconButton icon={preview === voice.id ? 'graphic_eq' : 'volume_up'} label={`Hear ${voice.name}`} onClick={() => void speakText('This is how I sound when I read to you.', voice.id)} />
          </div>
        ))}
      </div>
    </Sheet>
  );
}

function Backdrop({ kind, book, books }: { kind: Ui['listen']['background']; book: Book; books: Book[] }) {
  if (kind === 'theme') return null;
  return (
    <div className="listen-back" aria-hidden="true">
      {kind === 'blurred' && <Cover book={book} />}
      {kind === 'gallery' && <div className="wall">{Array.from({ length: 24 }, (_, n) => books[n % books.length]).map((one, n) => <Cover key={n} book={one} />)}</div>}
    </div>
  );
}

const BARS = 84;
function Seek({ kind, text, at, part, playing, onSeek }: { kind: Ui['listen']['seek']; text: OpenText; at: number; part: number; playing: boolean; onSeek: (sentence: number) => void }) {
  const [held, setHeld] = useState<number | null>(null);
  const last = Math.max(1, text.chunks.length - 1);
  const shown = held === null ? part : held / last;
  const bars = useMemo(() => {
    const each = text.chunks.length / BARS;
    const sums = Array.from({ length: BARS }, (_, n) => {
      const some = text.chunks.slice(Math.floor(n * each), Math.max(Math.floor(n * each) + 1, Math.floor((n + 1) * each)));
      return some.reduce((sum, one) => sum + one.length, 0) / Math.max(1, some.length);
    });
    const most = Math.max(...sums, 1);
    return sums.map((sum, n) => 0.25 + 0.75 * (sum / most) * (0.7 + 0.3 * Math.abs(Math.sin(n * 2.4))));
  }, [text]);
  return (
    <div className={`seek ${kind} ${playing ? 'moving' : ''}`} style={{ '--fill': `${shown * 100}%` } as React.CSSProperties}>
      {kind === 'wavy' && <span className="wave" aria-hidden="true"><svg viewBox="0 0 1200 20" preserveAspectRatio="xMinYMid slice"><path d={`M0 10 ${Array.from({ length: 61 }, () => 'q 5 -9 10 0 t 10 0').join(' ')}`} /></svg></span>}
      {kind === 'waveform' && <span className="bars-seek" aria-hidden="true">{bars.map((height, n) => <i key={n} className={(n + 0.5) / BARS <= shown ? 'past' : ''} style={{ height: `${height * 100}%`, '--n': n } as React.CSSProperties} />)}</span>}
      <input type="range" aria-label="Place in the book" aria-valuetext={`Sentence ${at + 1} of ${text.chunks.length}`} min={0} max={last} value={held ?? at} onChange={(event) => setHeld(Number(event.target.value))}
        onPointerUp={() => { if (held !== null) onSeek(held); setHeld(null); }} onKeyUp={() => { if (held !== null) onSeek(held); setHeld(null); }} />
    </div>
  );
}

/** The text around the voice, like the words of a song. */
function Lines({ text, at, size, chosen, onSeek }: { text: OpenText; at: number; size: number; chosen: number[] | null; onSeek: (sentence: number) => void }) {
  const box = useRef<HTMLDivElement>(null);
  const blocks = useMemo(() => text.layout.blocks.filter((block): block is Extract<Block, { e: number }> => 'e' in block && block.e > block.s), [text]);
  // While lines are chosen the text stays where it is, also when the voice goes on.
  const [held, setHeld] = useState(at);
  if (!chosen && held !== at) setHeld(at);
  const here = Math.max(0, blocks.findLastIndex((block) => block.s <= held));
  const first = Math.max(0, here - 8);
  useEffect(() => {
    const now = box.current?.querySelector<HTMLElement>('.now');
    if (now) box.current!.scrollTo({ top: now.offsetTop - box.current!.clientHeight * 0.36, behavior: 'smooth' });
  }, [held, first, size]);
  return (
    <div ref={box} className={`lines ${chosen ? 'choosing' : ''}`} style={{ fontSize: size }}>
      <div className="lines-pad" />
      {blocks.slice(first, here + 14).map((block) => (
        <p key={block.s} className={`${block.t} ${block.s <= at && block.e > at ? 'near' : ''}`}>
          {text.chunks.slice(block.s, block.e).map((chunk, index) => {
            const n = block.s + index;
            return <span key={n}><button type="button" className={n === at ? 'now' : ''} aria-current={n === at || undefined} aria-pressed={chosen ? chosen.includes(n) : undefined} tabIndex={chosen ? 0 : -1} onClick={() => getSelection()?.isCollapsed !== false && onSeek(n)}>{chunk}</button>{' '}</span>;
          })}
        </p>
      ))}
      <div className="lines-pad" />
    </div>
  );
}
