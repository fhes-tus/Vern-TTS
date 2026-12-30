import { invoke, isTauri } from '@tauri-apps/api/core';
import { listen } from '@tauri-apps/api/event';
import type {
  Annotation,
  BackupPreview,
  OpenedBook,
  BackupInspection,
  AndroidImportSummary,
  Book,
  BookText,
  CardInput,
  Flashcard,
  Quiz,
  QuizInput,
  PersonalNote,
  NoteInput,
  Notebook,
  Settings,
  Voice,
  ActivityEvent,
  ActivityReport,
  ActivityTarget,
  ReadingList,
  ReadingListInput,
  NoteRevision,
  NoteMedia,
  ReadingHighlight,
  HighlightInput,
  AutoBackupOverview,
  DictionaryEntry,
  DictionaryPackInfo,
  DictionaryWordPage,
  DictionaryDownloadState,
  CloudVoiceConfig,
  CloudVoiceStatus,
  CatalogVoice,
  AiStudyConfig,
  AiStudyStatus,
} from './types';
import { defaultSettings, defaultCloudVoiceConfig } from './types';
import classics from './data/classics.json';
import type { ParsedBook, SourceInfo } from './types';
import type { Layout } from './text/model';
import type { AndroidIndex, AndroidIndexInput } from './android-text-index';

export const native = isTauri();
// Browser preview is explicitly read-only: it never owns an alternative database or speech engine.
export async function call<T>(command: string, args?: Record<string, unknown>): Promise<T> {
  if (!native) throw new Error('Open Vern in its desktop window to import, save, or listen.');
  return invoke<T>(command, args);
}
type Place = { x: number; y: number; width: number; height: number };
/** A file from a book site that Vern has checked. */
export type SiteBook = { id: string; name: string; format: 'epub' | 'pdf' | 'txt'; bytes: number; host: string };
export type SyncNews = 'paired' | 'joined' | 'book' | 'done' | 'left';
export type PairingCode = { code: string; until: number; picture: string[] };
export type SyncStatus = {
  devices: { id: string; name: string; pairedAt: number; lastAt: number | null }[];
  gone: { key: string; kind: string; text: string; at: number }[];
};
/** A book that is on the paired phone only. `part` is how far it was read, of 10,000. */
export type RemoteBook = { key: string; title: string; author: string; format: string; cover: string | null; part: number; wanted: boolean };
export type SiteNews =
  | { kind: 'page'; url: string; loading: boolean }
  | { kind: 'title'; title: string }
  | { kind: 'stopped'; host: string }
  | { kind: 'downloading'; name: string }
  | { kind: 'failed'; reason: string }
  | ({ kind: 'ready' } & SiteBook);
const PIECE = 1024 * 1024;
export const api = {
  openedBooks: () => (native ? call<OpenedBook[]>('list_opened_books') : Promise.resolve([])),
  recordReadingOpen: (id: string) => call<void>('record_reading_open', { id }),
  removeOpenedBook: (id: string) => call<void>('remove_opened_book', { id }),
  clearOpenedBooks: () => call<void>('clear_opened_books'),
  openReference: (site: 'wikipedia' | 'wiktionary' | 'translate', text: string) =>
    call<void>('open_reference', { site, text }),
  highlights: (bookId?: string) =>
    native
      ? call<ReadingHighlight[]>('list_highlights', { bookId: bookId ?? null })
      : Promise.resolve([]),
  saveHighlight: (input: HighlightInput) => call<ReadingHighlight>('save_highlight', { input }),
  deleteHighlight: (id: string) => call<void>('delete_highlight', { id }),
  readingLists: () => (native ? call<ReadingList[]>('list_reading_lists') : Promise.resolve([])),
  saveReadingList: (input: ReadingListInput) => call<ReadingList>('save_reading_list', { input }),
  deleteReadingList: (id: string) => call<void>('delete_reading_list', { id }),
  activity: () =>
    native
      ? call<ActivityReport>('get_reading_activity')
      : Promise.resolve<ActivityReport>({
          today: new Date().toLocaleDateString('en-CA'),
          days: [],
          books: [],
          sessions: [],
          totalSessions: 0,
          currentStreak: 0,
          bestStreak: 0,
        }),
  recordActivity: (event: ActivityEvent) => call<void>('record_reading_activity', { event }),
  correctSession: (id: string, correctedMs: number | null, excluded: boolean) =>
    call<void>('correct_reading_session', { id, correctedMs, excluded }),
  addSession: (
    target: ActivityTarget,
    mode: 'reading' | 'listening',
    startedAt: number,
    durationMs: number,
  ) => call<void>('add_reading_session', { target, mode, startedAt, durationMs }),
  exportSessions: () => call<boolean>('export_reading_sessions'),
  personalNotes: () => (native ? call<PersonalNote[]>('list_personal_notes') : Promise.resolve([])),
  noteRevisions: (id: string) => call<NoteRevision[]>('list_note_revisions', { id }),
  noteMedia: (id: string) => call<NoteMedia[]>('list_note_media', { id }),
  attachNoteMedia: (id: string) => call<NoteMedia | null>('attach_note_media', { id }),
  noteMediaUrl: (id: string) => call<string>('get_note_media', { id }),
  deleteNoteMedia: (id: string) => call<void>('delete_note_media', { id }),
  notebooks: () => (native ? call<Notebook[]>('list_notebooks') : Promise.resolve([])),
  savePersonalNote: (input: NoteInput) => call<PersonalNote>('save_personal_note', { input }),
  updateNoteReminder: (id: string, reminderAt: number | null) =>
    call<PersonalNote>('update_note_reminder', { id, reminderAt }),
  saveNotebook: (id: string | null, name: string) => call<void>('save_notebook', { id, name }),
  trashPersonalNote: (id: string, trashed: boolean) =>
    call<void>('trash_personal_note', { id, trashed }),
  deletePersonalNote: (id: string) => call<void>('delete_personal_note', { id }),
  deleteNotebook: (id: string) => call<void>('delete_notebook', { id }),
  quizzes: () => (native ? call<Quiz[]>('list_quizzes') : Promise.resolve([])),
  saveQuiz: (input: QuizInput) => call<Quiz>('save_quiz', { input }),
  submitQuiz: (id: string, answers: (number | null)[]) => call<Quiz>('submit_quiz', { id, answers }),
  deleteQuiz: (id: string) => call<void>('delete_quiz', { id }),
  importFlashcards: (cards: CardInput[]) => call<number>('import_flashcards', { cards }),
  classics: () =>
    native
      ? call<Classic[]>('list_classics')
      : Promise.resolve(classics.map((book) => ({ ...book, bookId: null }))),
  /** Gutenberg's own EPUB of a classic, or with `text` its plain text. */
  downloadClassic: async (id: string, text: boolean) => new Uint8Array(await call<ArrayBuffer>('download_classic', { id, text })),
  cancelClassic: (id: string) => call<void>('cancel_classic_download', { id }),
  exportBackup: () => call<boolean>('export_backup'),
  listAutoBackups: () =>
    native
      ? call<AutoBackupOverview>('list_auto_backups')
      : Promise.resolve<AutoBackupOverview>({ files: [], lastStatus: null, lastRunAt: null }),
  runAutoBackup: () => call<AutoBackupOverview>('run_auto_backup'),
  checkAutoBackupDue: () => call<AutoBackupOverview | null>('check_auto_backup_due'),
  previewAutoBackup: (name: string) => call<BackupPreview>('preview_auto_backup', { name }),
  exportAutoBackup: (name: string) => call<boolean>('export_auto_backup', { name }),
  inspectBackup: () => call<BackupInspection | null>('inspect_backup'),
  androidBackupText: (token: string) =>
    call<AndroidIndexInput | null>('android_backup_text', { token }),
  acceptAndroidText: (token: string, index: number, converted: AndroidIndex) =>
    call<void>('accept_android_text', { token, index, converted }),
  finishAndroidBackup: (token: string) => call<BackupPreview>('finish_android_backup', { token }),
  androidImports: () =>
    native ? call<AndroidImportSummary[]>('list_android_imports') : Promise.resolve([]),
  exportAndroidImport: (id: string) => call<boolean>('export_android_import', { id }),
  deleteAndroidImport: (id: string) => call<void>('delete_android_import', { id }),
  restoreBackup: (token: string, restoreSettings: boolean) =>
    call<void>('restore_backup', { token, restoreSettings }),
  discardBackup: (token: string) => call<void>('discard_backup', { token }),
  exportBook: (id: string, kind: 'text' | 'notes') => call<boolean>('export_book', { id, kind }),
  exportAudio: (title: string, texts: string[], voiceId: string, rate: number) =>
    call<boolean>('export_audio', { title, texts, voiceId, rate }),
  updateBookPassage: (id: string, position: number, text: string) =>
    call<void>('update_book_passage', { id, position, text }),
  exportAndroidSyncPack: () => call<boolean>('export_android_sync_pack'),
  books: () => (native ? call<Book[]>('list_books') : Promise.resolve([])),
  bookText: (id: string) => call<BookText>('get_book_text', { id }),
  saveLayout: (id: string, layout: Layout) => call<void>('save_book_layout', { id, layout }),
  webPage: (url: string) =>
    call<{ url: string; kind: 'html' | 'text'; text: string }>('fetch_web_page', { url }),
  saveCover: (id: string, cover: string) => call<void>('save_book_cover', { id, cover }),
  settings: async (): Promise<Settings> => {
    const saved = native ? await call<Settings>('get_settings') : defaultSettings;
    return {
      ...defaultSettings,
      ...saved,
      notes: { ...defaultSettings.notes, ...saved.notes },
      pdfImport: { ...defaultSettings.pdfImport, ...saved.pdfImport },
    };
  },
  saveSettings: (settings: Settings) => call<void>('save_settings', { settings }),
  /**
   * One body: the length of the description, the description, the file. Answers with the book's id.
   * It goes in pieces, because the web view dies when it sends a large book at once.
   */
  importSource: async (
    { layout, sourcePageStarts, ...book }: ParsedBook,
    name: string,
    file: Uint8Array,
    classic?: string,
  ): Promise<string> => {
    if (!native) return call('save_book_with_source');
    const about = new TextEncoder().encode(
      JSON.stringify({ book, name, pageStarts: sourcePageStarts ?? [], layout, classic }),
    );
    const length = new Uint8Array(4);
    new DataView(length.buffer).setUint32(0, about.length, true);
    const id = crypto.randomUUID();
    let rest = length.length + about.length + file.length;
    let saved: string | null = null;
    for (const part of [length, about, file])
      for (let at = 0; at < part.length; at += PIECE) {
        const piece = part.slice(at, at + PIECE);
        rest -= piece.length;
        saved = await invoke<string | null>('save_book_with_source', piece, { headers: { 'x-import': id, 'x-rest': String(rest) } });
      }
    if (!saved) throw new Error('The book was not saved.');
    return saved;
  },
  sourceInfo: (id: string) => call<SourceInfo | null>('get_source_info', { id }),
  sourceBytes: async (id: string) =>
    new Uint8Array(await call<ArrayBuffer>('get_source_bytes', { id })),
  sourcePage: (id: string, page: number) => call<void>('save_source_page', { id, page }),
  sourceIndex: (id: string, pages: number[]) => call<void>('save_source_index', { id, pages }),
  progress: (id: string, position: number) => call<void>('save_progress', { id, position }),
  favorite: (id: string) => call<void>('toggle_favorite', { id }),
  updateBook: (id: string, title: string, author: string, collection: string) =>
    call<void>('update_book', { id, title, author, collection }),
  deleteBook: (id: string) => call<void>('delete_book', { id }),
  allAnnotations: () => (native ? call<Annotation[]>('list_all_annotations') : Promise.resolve([])),
  deleteAnnotation: (id: string) => call<void>('delete_annotation', { id }),
  flashcards: () => (native ? call<Flashcard[]>('list_flashcards') : Promise.resolve([])),
  saveFlashcard: (input: CardInput) => call<void>('save_flashcard', { input }),
  restoreFlashcard: (card: Flashcard) => call<void>('restore_flashcard', { card }),
  reviewFlashcard: (id: string, rating: string) => call<void>('review_flashcard', { id, rating }),
  deleteFlashcard: (id: string) => call<void>('delete_flashcard', { id }),
  annotations: (bookId: string) =>
    native ? call<Annotation[]>('list_annotations', { bookId }) : Promise.resolve([]),
  annotate: (annotation: Annotation) => call<void>('save_annotation', { annotation }),
  voices: () =>
    native
      ? call<Voice[]>('list_voices')
      : Promise.resolve<Voice[]>([
          {
            id: 'piper_en_us_lessac',
            name: 'Lessac',
            family: 'Lite',
            engine: 'Piper',
            size: '~64 MB',
            state: 'unavailable',
            downloaded: 0,
            total: 0,
            error: 'Downloads are available in the desktop app.',
          },
          {
            id: 'kokoro_af_heart',
            name: 'Heart',
            family: 'Studio',
            engine: 'Kokoro',
            size: '~126 MB',
            state: 'unavailable',
            downloaded: 0,
            total: 0,
            error: 'Downloads are available in the desktop app.',
          },
          {
            id: 'kitten_0',
            name: 'Voice 1',
            family: 'Kitten',
            engine: 'Kitten',
            size: '~61 MB',
            state: 'unavailable',
            downloaded: 0,
            total: 0,
            error: 'Downloads are available in the desktop app.',
          },
        ]),
  downloadVoice: (voiceId: string) => call<void>('download_voice', { voiceId }),
  cancelVoiceDownload: (voiceId: string) => call<void>('cancel_download', { voiceId }),
  deleteVoice: (voiceId: string) => call<void>('delete_voice', { voiceId }),
  openVoiceSettings: () => call<void>('open_voice_settings'),
  openAppLink: (id: string) => call<void>('open_app_link', { id }),
  storageSizes: () =>
    call<{ library: number; voices: number; backups: number; dictionary: number; other: number }>(
      'storage_sizes',
    ),
  openBookSite: (id: string, query: string, place: Place) => call<void>('open_book_site', { id, query, place }),
  placeBookSite: (place: Place, visible: boolean) => call<void>('place_book_site', { place, visible }),
  searchBookSite: (id: string, query: string) => call<void>('search_book_site', { id, query }),
  steerBookSite: (way: 'back' | 'forward' | 'reload') => call<void>('steer_book_site', { way }),
  closeBookSite: () => call<void>('close_book_site'),
  onBookSite: (hear: (news: SiteNews) => void) => listen<SiteNews>('book-site', (event) => hear(event.payload)),
  takeSiteBook: async (id: string) => new Uint8Array(await call<ArrayBuffer>('take_site_book', { id })),
  discardSiteBook: () => call<void>('discard_site_book'),
  syncStatus: () => (native ? call<SyncStatus>('sync_status') : Promise.resolve<SyncStatus>({ devices: [], gone: [] })),
  startPairing: () => call<PairingCode>('start_pairing'),
  stopPairing: () => (native ? call<void>('stop_pairing') : Promise.resolve()),
  removeSyncDevice: (id: string) => call<void>('remove_sync_device', { id }),
  remoteBooks: () => (native ? call<RemoteBook[]>('list_remote_books') : Promise.resolve([])),
  wantRemoteBook: (key: string, wanted: boolean) => call<void>('want_remote_book', { key, wanted }),
  hideRemoteBook: (key: string) => call<void>('hide_remote_book', { key }),
  restoreSyncRemoved: (key: string) => call<void>('restore_sync_removed', { key }),
  arrivedBooks: () => call<{ key: string; name: string; title: string; author: string }[]>('list_arrived_books'),
  takeArrivedBook: async (key: string) => new Uint8Array(await call<ArrayBuffer>('take_arrived_book', { key })),
  /** Without a book the file is let go. */
  settleArrivedBook: (key: string, book: string) => call<void>('settle_arrived_book', { key, book }),
  onSync: (hear: (news: SyncNews) => void) => listen<SyncNews>('sync', (event) => hear(event.payload)),
  dictionaryStatus: () =>
    native
      ? call<[DictionaryPackInfo | null, DictionaryDownloadState]>('get_dictionary_status')
      : Promise.resolve<[DictionaryPackInfo | null, DictionaryDownloadState]>([
          null,
          { isDownloading: false, progress: 0, error: null },
        ]),
  lookupWord: (word: string) =>
    native
      ? call<DictionaryEntry | null>('lookup_dictionary_word', { word })
      : Promise.resolve(null),
  suggestWords: (input: string) =>
    native ? call<string[]>('suggest_dictionary_words', { input }) : Promise.resolve([]),
  browseWords: (prefix: string, after: string | null = null, pageSize = 40) =>
    native
      ? call<DictionaryWordPage>('browse_dictionary_words', { prefix, after, pageSize })
      : Promise.resolve({ words: [], hasMore: false }),
  downloadDictionary: () => call<void>('download_dictionary'),
  cancelDictionaryDownload: () => call<void>('cancel_dictionary_download'),
  deleteDictionary: () => call<void>('delete_dictionary'),
  cloudVoiceStatus: () =>
    native
      ? call<CloudVoiceStatus>('get_cloud_voice_status')
      : Promise.resolve<CloudVoiceStatus>({
          config: defaultCloudVoiceConfig,
          hasKey: false,
          usage: { characters: 0, requests: 0 },
        }),
  saveCloudVoiceConfig: (config: CloudVoiceConfig, key: string | null = null) =>
    call<CloudVoiceStatus>('save_cloud_voice_config', { config, key }),
  testCloudVoice: (text: string) =>
    call<{ samples: number[]; sampleRate: number }>('test_cloud_voice', { text }),
  listCloudCatalogVoices: () =>
    native ? call<CatalogVoice[]>('list_cloud_catalog_voices') : Promise.resolve([]),
  clearCloudVoiceUsage: (provider: string) => call<void>('clear_cloud_voice_usage', { provider }),
  aiStudyStatus: () =>
    native
      ? call<AiStudyStatus>('get_ai_study_status')
      : Promise.resolve<AiStudyStatus>({ config: defaultSettings.aiStudy, hasKey: false }),
  /** `key: null` keeps the stored key; an empty string removes it. */
  saveAiStudyConfig: (config: AiStudyConfig, key: string | null = null) =>
    call<AiStudyStatus>('save_ai_study_config', { config, key }),
  aiGenerate: (prompt: string, jsonOutput: boolean) =>
    call<string>('ai_generate', { prompt, jsonOutput }),
};
export type Classic = (typeof classics)[number] & { bookId: string | null };
