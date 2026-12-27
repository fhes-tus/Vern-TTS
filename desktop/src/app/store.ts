// What the whole window shares. Pages read it with useApp and change it only through the functions here.
import { useSyncExternalStore } from 'react';
import { api, native } from '../api';
import {
  defaultSettings,
  defaultUi,
  type ActivityReport,
  type Book,
  type BookText,
  type ReadingList,
  type Settings,
  type Ui,
  type Voice,
} from '../types';
import { align, plainLayout, type Layout } from '../text/model';
import { extractCoverInWorker, importInWorker } from '../import-client';

export type Page =
  | 'home' | 'library' | 'study' | 'notes' // the four tabs
  | 'read' | 'listen' | 'speed'
  | 'insights' | 'history' | 'collections'
  | 'bookmarks' | 'vocabulary' | 'cards' | 'quizzes' | 'studybook' | 'make' | 'dictionary'
  | 'settings';
export type Route = { page: Page; id?: string; tab?: string; key: number };
export type Toast = { text: string; bad?: boolean; action?: string; onAction?: () => void; key: number };
export type AppState = {
  ready: boolean;
  route: Route;
  canBack: boolean;
  canForward: boolean;
  books: Book[];
  lists: ReadingList[];
  settings: Settings;
  ui: Ui;
  voices: Voice[];
  activity: ActivityReport | null;
  importing: { name: string; at: number; total: number } | null;
  /** The Add sheet is open. */
  adding: boolean;
  toast: Toast | null;
  /** Grows when notes, highlights, cards or words change, so open pages read them again. */
  notesVersion: number;
  /** Grows when the text of a book was corrected. */
  textVersion: number;
};

const home: Route = { page: 'home', key: 0 };
let state: AppState = {
  ready: false,
  route: home,
  canBack: false,
  canForward: false,
  books: [],
  lists: [],
  settings: defaultSettings,
  ui: defaultUi,
  voices: [],
  activity: null,
  importing: null,
  adding: false,
  toast: null,
  notesVersion: 0,
  textVersion: 0,
};
const listeners = new Set<() => void>();
export const app = () => state;
export function set(patch: Partial<AppState>) {
  state = { ...state, ...patch };
  for (const listener of [...listeners]) listener();
}
export function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => void listeners.delete(listener);
}
/** `select` must return a value that stays the same while nothing changed: a field, not a new object. */
export function useApp<T>(select: (state: AppState) => T): T {
  return useSyncExternalStore(subscribe, () => select(state));
}
export const useBook = (id: string | undefined) => useApp((s) => s.books.find((book) => book.id === id));

let key = 0;
export function say(text: string, more: Omit<Toast, 'text' | 'key'> = {}) {
  const toast = { text, ...more, key: ++key };
  set({ toast });
  setTimeout(() => state.toast === toast && set({ toast: null }), more.bad ? 9000 : more.action ? 7000 : 3500);
}
export const message = (reason: unknown) => String(reason).replace(/^(Error|TypeError): /, '');
export const fail = (reason: unknown) => say(message(reason), { bad: true });

// Where the reader is. The window has its own history, so Back works everywhere, also with the mouse.
let trail: Route[] = [home];
let at = 0;
export const scrollPlaces = new Map<number, number>();
const show = () => set({ route: trail[at], canBack: at > 0, canForward: at < trail.length - 1 });
export function go(page: Page, more: { id?: string; tab?: string; replace?: boolean } = {}) {
  const { replace, ...rest } = more;
  const now = trail[at];
  if (now.page === page && now.id === rest.id && now.tab === rest.tab) return;
  const route = { page, ...rest, key: ++key };
  trail = [...trail.slice(0, replace ? at : at + 1), route].slice(-60);
  at = trail.length - 1;
  show();
}
export function back() {
  if (at > 0) at--;
  else if (trail[at].page !== 'home') trail = [home];
  show();
}
export function forward() {
  if (at < trail.length - 1) at++;
  show();
}

// Settings are saved one after another; a failed save puts the last saved values back.
let saved: Settings = defaultSettings;
let saving = Promise.resolve();
const withUi = (settings: Settings) => ({ ...defaultUi, ...settings.ui, listen: { ...defaultUi.listen, ...settings.ui?.listen } });
export async function change(patch: Partial<Settings>): Promise<boolean> {
  const next = { ...state.settings, ...patch };
  set({ settings: next, ui: withUi(next) });
  saving = saving
    .catch(() => {})
    .then(async () => {
      if (native) await api.saveSettings(next);
      saved = next;
    });
  try {
    await saving;
    return true;
  } catch (reason) {
    fail(reason);
    if (state.settings === next) set({ settings: saved, ui: withUi(saved) });
    return false;
  }
}
export const changeUi = (patch: Partial<Ui>) => change({ ui: { ...state.settings.ui, ...patch } });
export const savesDone = () => Promise.all([saving.catch(() => {}), placing.catch(() => {})]);

export async function refreshBooks() {
  await placing.catch(() => {});
  set({ books: await api.books() });
}
export const refreshLists = async () => set({ lists: await api.readingLists() });
export const refreshActivity = async () => set({ activity: await api.activity() });
/** The cloud voice counts only while it is switched on. */
const usable = (voices: Voice[], settings: Settings) => voices.filter((voice) => voice.id !== 'cloud' || settings.cloudVoice.enabled);
export const refreshVoices = async () => set({ voices: usable(await api.voices(), state.settings) });
export const notesChanged = () => set({ notesVersion: state.notesVersion + 1 });

/** Reads everything again, at the start and after a backup was restored. */
export async function load() {
  texts.clear();
  const [books, settings, voices, lists, activity] = await Promise.all([
    api.books(),
    api.settings(),
    api.voices(),
    api.readingLists(),
    api.activity(),
  ]);
  saved = settings;
  set({ ready: true, books, settings, ui: withUi(settings), voices: usable(voices, settings), lists, activity, notesVersion: state.notesVersion + 1 });
}

// The saved place in a book.
let placing = Promise.resolve();
let waiting: { id: string; position: number } | null = null;
let timer: ReturnType<typeof setTimeout> | undefined;
export function flushPlace(): Promise<void> {
  clearTimeout(timer);
  const next = waiting;
  waiting = null;
  if (next && native) placing = placing.catch(() => {}).then(() => api.progress(next.id, next.position));
  return placing;
}
export function place(id: string, position: number) {
  const book = state.books.find((one) => one.id === id);
  if (!book) return;
  const safe = Math.max(0, Math.min(book.sentences - 1, position));
  if (safe === book.position) return;
  set({ books: state.books.map((one) => (one.id === id ? { ...one, position: safe, updatedAt: Date.now() } : one)) });
  if (waiting && waiting.id !== id) void flushPlace().catch(fail);
  waiting = { id, position: safe };
  clearTimeout(timer);
  timer = setTimeout(() => void flushPlace().catch(fail), 500);
}

// The texts of the last books, so moving between reading and listening is instant.
export type OpenText = { chunks: string[]; layout: Layout };
const texts = new Map<string, Promise<OpenText>>();
export const forgetText = (id: string) => texts.delete(id);
export function textChanged(id: string) {
  texts.delete(id);
  set({ textVersion: state.textVersion + 1 });
}
export function openText(id: string): Promise<OpenText> {
  let found = texts.get(id);
  if (!found) {
    found = readText(id);
    found.catch(() => texts.delete(id));
  } else texts.delete(id);
  texts.set(id, found);
  while (texts.size > 3) texts.delete(texts.keys().next().value!);
  return found;
}
async function readText(id: string): Promise<OpenText> {
  const text: BookText = await api.bookText(id);
  if (text.layout) return { chunks: text.chunks, layout: text.layout };
  const book = state.books.find((one) => one.id === id);
  let layout: Layout | null = null;
  // Books from an older version have no layout yet: read the file once more and keep it.
  if (book?.hasSource && book.textAvailable) {
    const info = await api.sourceInfo(id);
    const parsed = info
      ? await importInWorker(info.name, await api.sourceBytes(id), {
          ...state.settings.pdfImport,
          extractionMode: 'text',
        }).catch(() => null)
      : null;
    if (parsed?.layout) layout = align(text.chunks, { chunks: parsed.chunks, layout: parsed.layout });
  }
  layout ??= plainLayout(text.chunks);
  void api.saveLayout(id, layout).catch(() => {});
  return { chunks: text.chunks, layout };
}

// Covers of books that were added without one, for example from a backup.
const tried = new Set<string>();
let covering = false;
export async function findCovers() {
  if (covering || !native) return;
  covering = true;
  try {
    for (;;) {
      const book = state.books.find(
        (one) => !one.cover && one.hasSource && !tried.has(one.id) && /^(PDF|EPUB|DOCX|PPTX)$/.test(one.format),
      );
      if (!book) return;
      tried.add(book.id);
      try {
        const { cover } = await extractCoverInWorker(`book.${book.format.toLowerCase()}`, await api.sourceBytes(book.id));
        if (!cover) continue;
        await api.saveCover(book.id, cover);
        set({ books: state.books.map((one) => (one.id === book.id ? { ...one, cover } : one)) });
      } catch {
        // A cover is optional; the drawn jacket stays.
      }
    }
  } finally {
    covering = false;
  }
}
