// Listening: which book is spoken, by whom, and when it stops.
import { useSyncExternalStore } from 'react';
import { call, native } from '../api';
import { linesAt, DIALOGUE, NARRATOR } from '../reader/narration';
import { app, change, fail, flushPlace, go, openText, place, say, type OpenText } from './store';
import { Playback, type Sound } from './playback';

export type PlayerState = {
  bookId: string | null;
  playing: boolean;
  preparing: boolean;
  /** The sentence that is heard right now. */
  spoken: number | null;
  sleepAt: number | null;
  sleepAtSection: boolean;
  /** The voice that is being tried out. */
  preview: string;
};
let state: PlayerState = {
  bookId: null, playing: false, preparing: false, spoken: null, sleepAt: null, sleepAtSection: false, preview: '',
};
const listeners = new Set<() => void>();
export const player = () => state;
function set(patch: Partial<PlayerState>) {
  state = { ...state, ...patch };
  for (const listener of [...listeners]) listener();
}
const subscribe = (listener: () => void) => {
  listeners.add(listener);
  return () => void listeners.delete(listener);
};
export function usePlayer<T>(select: (state: PlayerState) => T): T {
  return useSyncExternalStore(subscribe, () => select(state));
}

const playback = new Playback((generation) =>
  native ? call('cancel_speech', { generation }).catch(fail) : Promise.resolve(),
);
let run = 0;

type Manner = { voice: string; rate: number; pitch: number };
async function synthesize(text: string, manner: Manner, generation: number): Promise<Sound> {
  const bytes = await call<ArrayBuffer>('synthesize', {
    voiceId: manner.voice,
    text,
    rate: Math.max(0.5, Math.min(2, manner.rate)),
    pitch: Math.max(0.7, Math.min(1.4, manner.pitch)),
    kokoroShaping: app().settings.kokoroShaping,
    generation,
  });
  return { rate: new DataView(bytes).getInt32(0, true), samples: new Float32Array(bytes.slice(4)) };
}
function joined(sounds: Sound[]): Sound {
  if (sounds.length === 1) return sounds[0];
  const rate = sounds[0].rate;
  const parts = sounds.map(({ samples, rate: own }) => {
    if (own === rate) return samples;
    // Voices of different families speak at different sample rates.
    const out = new Float32Array(Math.floor((samples.length * rate) / own));
    for (let n = 0; n < out.length; n++) {
      const at = (n * own) / rate;
      const low = Math.floor(at);
      out[n] = samples[low] + ((samples[low + 1] ?? samples[low]) - samples[low]) * (at - low);
    }
    return out;
  });
  const samples = new Float32Array(parts.reduce((sum, part) => sum + part.length, 0));
  let from = 0;
  for (const part of parts) {
    samples.set(part, from);
    from += part.length;
  }
  return { samples, rate };
}
const installed = (id: string) => app().voices.some((voice) => voice.id === id && voice.state === 'installed');
async function speakSentence({ chunks, layout }: OpenText, index: number, generation: number): Promise<Sound> {
  const { settings, ui } = app();
  const base = { voice: settings.voice, rate: settings.rate, pitch: settings.pitch };
  const mood = (text: string, manner: Manner): Manner => {
    if (!ui.punctuation) return manner;
    const strength = ui.punctuation;
    if (/\?["”’)]*$/.test(text)) return { ...manner, pitch: manner.pitch * (1 + 0.05 * strength) };
    if (/!["”’)]*$/.test(text)) return { ...manner, pitch: manner.pitch * (1 + 0.03 * strength), rate: manner.rate * (1 + 0.05 * strength) };
    return manner;
  };
  const text = chunks[index];
  if (!ui.narration || !ui.cast.length) return synthesize(text, mood(text, base), generation);
  const manner = (who: string): Manner => {
    const role = ui.cast.find((one) => one.name === who) ?? (who !== NARRATOR ? ui.cast.find((one) => one.name === DIALOGUE) : undefined);
    return role && installed(role.voice) ? { voice: role.voice, rate: settings.rate * role.rate, pitch: role.pitch } : base;
  };
  const sounds: Sound[] = [];
  for (const line of linesAt(chunks, layout, index)) sounds.push(await synthesize(line.text, mood(line.text, manner(line.who)), generation));
  return joined(sounds);
}

/** The first sentence of the section after this one. */
export const nextSection = (text: OpenText, from: number) =>
  text.layout.toc.find((entry) => entry[1] > from)?.[1] ?? text.chunks.length;

export async function stop() {
  run++;
  set({ playing: false, preparing: false, spoken: null, preview: '' });
  await playback.stop();
  await flushPlace().catch(fail);
}
function ready() {
  if (!native) {
    fail('Open Vern in its desktop window to listen.');
    return false;
  }
  if (installed(app().settings.voice)) return true;
  say('Choose a voice to listen. Windows voices are ready; Vern’s own are a small download.', {
    action: 'Voices',
    onAction: () => go('settings', { tab: 'voice' }),
  });
  return false;
}
export async function play(id: string, from?: number) {
  if (!ready()) return;
  const mine = ++run;
  set({ bookId: id, playing: true, preparing: true, spoken: null, preview: '' });
  try {
    let next: string | undefined = id;
    let start = from;
    while (next && mine === run) {
      const book = app().books.find((one) => one.id === next);
      if (!book) throw new Error('This book is no longer in your library.');
      if (!book.textAvailable)
        throw new Error('The pages of this book are pictures. Import it again with text recognition to listen to it.');
      const current = book.id;
      set({ bookId: current });
      const text = await openText(current);
      if (mine !== run) return;
      let first = Math.min(start ?? book.position, text.chunks.length - 1);
      if (start === undefined && first === text.chunks.length - 1 && first > 0) first = 0; // Heard to the end: begin again.
      const finished = await playback.start((index, generation) => speakSentence(text, index, generation), first, text.chunks.length, {
        onPreparing: () => mine === run && set({ preparing: true }),
        onSentence: (index) => {
          if (mine !== run) return;
          if (state.sleepAtSection && index > first && text.layout.toc.some((entry) => entry[1] === index)) {
            set({ sleepAtSection: false });
            place(current, index);
            void stop();
            say('Stopped at the end of the section');
            return;
          }
          place(current, index);
        },
        onOutput: (index) => mine === run && set({ spoken: index, preparing: false }),
      });
      if (!finished || mine !== run) return;
      const queue = app().settings.queue.filter((one) => one !== current);
      if (app().settings.queue.length !== queue.length) await change({ queue });
      if (mine !== run) return;
      next = app().ui.autoPlayQueue ? queue[0] : undefined;
      start = undefined;
      if (next) {
        const { page, id: shown } = app().route;
        if ((page === 'read' || page === 'listen') && shown === current) go(page, { id: next, replace: true });
      }
    }
    if (mine === run) set({ playing: false, preparing: false, spoken: null });
  } catch (reason) {
    if (mine !== run) return;
    set({ playing: false, preparing: false, spoken: null });
    fail(reason);
  }
}
export function toggle(id?: string) {
  const target = id ?? state.bookId ?? app().settings.lastBook;
  if (state.playing && (!id || id === state.bookId)) void stop();
  else if (target) void play(target);
}
/** Moves the place, and goes on speaking from there if it was speaking. */
export async function seek(id: string, sentence: number) {
  const playing = state.playing && state.bookId === id;
  if (playing) void play(id, sentence);
  place(id, sentence);
}
export function skip(step: number) {
  const book = app().books.find((one) => one.id === state.bookId);
  if (book) void seek(book.id, Math.max(0, Math.min(book.sentences - 1, book.position + step)));
}
/** Reads any text aloud without moving the place in the book. */
export async function speakText(text: string, voice?: string) {
  if (voice ? !native : !ready()) return;
  const mine = ++run;
  const { settings } = app();
  set({ playing: false, preparing: true, spoken: null, preview: voice ?? settings.voice });
  const { sentences } = await import('../text/model');
  const clean = text.replace(/\s+/g, ' ').trim().slice(0, 12000);
  const parts = sentences(clean).map(([a, b]) => clean.slice(a, b));
  try {
    await playback.start(
      (index, generation) => synthesize(parts[index], { voice: voice ?? settings.voice, rate: settings.rate, pitch: settings.pitch }, generation),
      0,
      parts.length,
      { onPreparing: () => {}, onSentence: () => {}, onOutput: () => mine === run && set({ preparing: false }) },
    );
  } catch (reason) {
    if (mine === run) fail(reason);
  } finally {
    if (mine === run) set({ preview: '', preparing: false });
  }
}

let sleeper: ReturnType<typeof setTimeout> | undefined;
export function sleepIn(minutes: number | null, atSection = false) {
  clearTimeout(sleeper);
  const sleepAt = minutes ? Date.now() + minutes * 60_000 : null;
  set({ sleepAt, sleepAtSection: atSection });
  if (sleepAt)
    sleeper = setTimeout(() => {
      set({ sleepAt: null });
      if (state.playing) void stop();
      say('Sleep timer ended');
    }, minutes! * 60_000);
}
/** Closes the small player. */
export async function closePlayer() {
  await stop();
  set({ bookId: null });
}
