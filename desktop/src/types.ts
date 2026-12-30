import type { Layout } from './text/model';
/** A book on the shelf. Its text is asked for separately, when it is opened. */
export type Book = {
  id: string;
  title: string;
  author: string;
  format: string;
  position: number;
  favorite: boolean;
  collection?: string;
  textAvailable: boolean;
  updatedAt: number;
  cover?: string | null;
  sentences: number;
  characters: number;
  parts: number;
  hasSource: boolean;
};
export type BookText = { chunks: string[]; layout: Layout | null };
export type Annotation = {
  id: string;
  bookId: string;
  position: number;
  text: string;
  kind: 'note' | 'bookmark';
};
export type HighlightColor = 'yellow' | 'sage' | 'blue' | 'rose' | `#${string}`;
export type ReadingHighlight = {
  id: string;
  bookId: string;
  position: number;
  endPosition: number;
  color: HighlightColor;
  note: string;
  createdAt: number;
  updatedAt: number;
};
export type HighlightInput = Omit<ReadingHighlight, 'id' | 'createdAt' | 'updatedAt'> & {
  id?: string;
};
export type Settings = {
  theme: 'light' | 'dark' | 'system';
  colorTheme: string;
  accentColor: string;
  reduceMotion: boolean;
  fontSize: number;
  readerFont: string;
  voice: string;
  rate: number;
  pitch: number;
  kokoroShaping: boolean;
  lastBook: string;
  queue: string[];
  pronunciationRules: PronunciationRule[];
  vocabulary: Vocabulary[];
  readerLayout: 'single' | 'double' | 'scroll';
  readerView: 'flow' | 'original';
  dailyGoalMinutes: number;
  readingIdleSeconds: number;
  lineSpacing: number;
  paperTone: 'theme' | 'white' | 'sepia' | 'dark' | 'slate' | 'bone' | 'aged';
  reduceTransparency: boolean;
  bionicReading: boolean;
  showSectionNumbers: boolean;
  notes: NotesSettings;
  pdfImport: PdfImportSettings;
  aiAssistant: string;
  cloudVoice: CloudVoiceConfig;
  pauseOnDeviceDisconnect: boolean;
  autoBackupWeekly: boolean;
  aiStudy: AiStudyConfig;
  ui: Partial<Ui> | null;
};
export type NotesSettings = {
  paper: 'blank' | 'ruled' | 'grid' | 'dots';
  fontScale: number;
  lineSpacing: number;
  newChecklist: boolean;
  previewLines: number;
  checkedToBottom: boolean;
  grid: boolean;
  sort: 'updated' | 'created' | 'title';
};
export type PdfImportSettings = {
  startPage: number;
  endPage: number;
  cleanupRepeatedLines: boolean;
  removePageNumbers: boolean;
  repairHyphenation: boolean;
  extractionMode?: 'auto' | 'text' | 'ocr';
  detectColumns?: boolean;
  removeTopPageNoise?: boolean;
  removeBottomPageNoise?: boolean;
  cropTopPercent?: number;
  cropBottomPercent?: number;
  cropLeftPercent?: number;
  cropRightPercent?: number;
  textEncoding?: 'auto' | 'utf-8' | 'utf-16le' | 'utf-16be' | 'windows-1252' | 'iso-8859-1';
};
/** Choices only the window uses. They are saved with the settings and travel in backups. */
export type Ui = {
  pack: 'neumorphic' | 'material_you' | 'liquid_glass' | 'one_ui';
  uiFont: 'crisp' | 'gazette' | 'typewriter' | 'atkinson' | 'system';
  amoled: boolean;
  highContrast: boolean;
  name: string;
  /** What the reader said they read, in the welcome pages. */
  reads: string;
  welcomed: boolean;
  navLabels: boolean;
  colourfulCard: boolean;
  shelfTilt: boolean;
  librarySort: 'updated' | 'title' | 'author' | 'progress' | 'length';
  libraryList: boolean;
  pageTurn: 'slide' | 'curl' | 'flip' | 'none';
  width: 'narrow' | 'normal' | 'wide';
  align: 'left' | 'justify';
  pictures: boolean;
  showBars: boolean;
  followSpeech: boolean;
  autoPlayQueue: boolean;
  longGoal: { kind: 'year' | 'month' | 'week'; target: number } | null;
  restDay: boolean;
  listen: {
    seek: 'classic' | 'wavy' | 'waveform';
    buttons: 'classic' | 'orbit' | 'mosaic' | 'focus';
    background: 'theme' | 'gallery' | 'blurred' | 'gradient';
    fontSize: number;
    text: boolean;
  };
  narration: boolean;
  cast: { name: string; voice: string; rate: number; pitch: number }[];
  punctuation: number;
  wordsPerMinute: number;
  /** The speed reader follows the voice. */
  speedAloud: boolean;
  /** The tips that were read. */
  tips: Record<string, number>;
  translateTo: string;
  highlight: string;
  /** How flash cards look. `theme` is the card of the theme pack, with nothing added to it. */
  cards: { face: 'theme' | 'lined' | 'paper'; size: 'small' | 'medium' | 'large'; centred: boolean };
};
export const defaultUi: Ui = {
  pack: 'neumorphic',
  uiFont: 'crisp',
  amoled: false,
  highContrast: false,
  name: '',
  reads: '',
  welcomed: false,
  navLabels: true,
  colourfulCard: false,
  shelfTilt: false,
  librarySort: 'updated',
  libraryList: false,
  pageTurn: 'slide',
  width: 'normal',
  align: 'left',
  pictures: true,
  showBars: true,
  followSpeech: true,
  autoPlayQueue: true,
  longGoal: null,
  restDay: true,
  listen: { seek: 'classic', buttons: 'classic', background: 'theme', fontSize: 24, text: true },
  narration: false,
  cast: [],
  punctuation: 0,
  wordsPerMinute: 300,
  speedAloud: false,
  tips: {},
  translateTo: 'en',
  highlight: 'yellow',
  cards: { face: 'theme', size: 'medium', centred: false },
};

export const defaultSettings: Settings = {
  theme: 'system',
  colorTheme: 'sage',
  accentColor: '',
  reduceMotion: false,
  fontSize: 20,
  readerFont: 'Literata',
  voice: 'piper_en_us_lessac',
  rate: 1,
  pitch: 1,
  kokoroShaping: true,
  lastBook: '',
  queue: [],
  pronunciationRules: [],
  vocabulary: [],
  readerLayout: 'double',
  readerView: 'flow',
  dailyGoalMinutes: 0,
  readingIdleSeconds: 120,
  lineSpacing: 1.6,
  paperTone: 'theme',
  reduceTransparency: false,
  bionicReading: false,
  showSectionNumbers: false,
  notes: {
    paper: 'blank',
    fontScale: 1,
    lineSpacing: 1.5,
    newChecklist: false,
    previewLines: 5,
    checkedToBottom: true,
    grid: true,
    sort: 'updated',
  },
  pdfImport: {
    startPage: 1,
    endPage: 0,
    cleanupRepeatedLines: true,
    removePageNumbers: true,
    repairHyphenation: true,
    extractionMode: 'auto',
    detectColumns: true,
    removeTopPageNoise: false,
    removeBottomPageNoise: false,
    cropTopPercent: 0,
    cropBottomPercent: 0,
    cropLeftPercent: 0,
    cropRightPercent: 0,
    textEncoding: 'auto',
  },
  aiAssistant: 'chatgpt',
  cloudVoice: {
    enabled: false,
    provider: 'ELEVENLABS',
    endpoint: 'https://api.elevenlabs.io/v1/text-to-speech',
    model: 'eleven_v4',
    voice: 'JBFqnCBsd6RMkjVDRZzb',
    language: '',
    wifiOnly: true,
    fallbackToLocal: false,
    cacheAudio: false,
    timeoutSeconds: 30,
    retries: 0,
    pricePerMillion: 0,
    region: '',
  },
  pauseOnDeviceDisconnect: true,
  autoBackupWeekly: false,
  aiStudy: { provider: 'gemini', model: '', endpoint: '' },
  ui: null,
};
export type Voice = {
  id: string;
  name: string;
  family: string;
  engine: string;
  size: string;
  language?: string;
  gender?: string;
  state: string;
  /** A better package of this installed voice can be downloaded. */
  better?: boolean;
  downloaded: number;
  total: number;
  error: string | null;
};
export type ParsedBook = {
  title: string;
  author: string;
  format: string;
  chunks: string[];
  position: number;
  favorite: boolean;
  textAvailable: boolean;
  cover?: string | null;
  sourcePageStarts?: number[];
  layout?: Layout;
};
export type SourceInfo = {
  name: string;
  format: string;
  pageStarts: number[];
  page: number;
  textAvailable: boolean;
};
export type Flashcard = {
  id: string;
  bookId: string | null;
  position: number | null;
  deck: string;
  front: string;
  back: string;
  recall: string;
  dueAt: number;
  intervalDays: number;
  repetitions: number;
  ease: number;
};
export type CardInput = Pick<Flashcard, 'bookId' | 'position' | 'deck' | 'front' | 'back'> & {
  id?: string;
};
export type BackupPreview = {
  token: string;
  books: number;
  annotations: number;
  highlights?: number;
  flashcards: number;
  quizzes: number;
  notes: number;
  notebooks: number;
  sessions: number;
  openedBooks?: number;
  legacyDays?: number;
  legacyBookTimes?: number;
  vocabulary: number;
  pronunciationRules: number;
  sourceFiles?: number;
  source?: string;
  warnings?: string[];
  readingLists?: number;
  noteRevisions?: number;
  noteMedia?: number;
  retainedAndroidBackups?: number;
};
export type OpenedBook = {
  id: string;
  bookId: string | null;
  title: string;
  format: string;
  openedAt: number;
  position: number | null;
  passages: number;
  androidSource?: unknown;
};
export type BackupInspection =
  | { kind: 'desktop'; preview: BackupPreview }
  | { kind: 'android'; token: string; documents: number };
export type AndroidImportSummary = {
  id: string;
  createdAt: number;
  readings: number;
  assets: number;
};
export type ReadingList = {
  id: string;
  title: string;
  description: string;
  createdAt: number;
  updatedAt: number;
  archived: boolean;
  sortMode: 'manual' | 'title' | 'title-desc' | 'newest' | 'oldest';
  items: { bookId: string; addedAt: number }[];
};
export type ReadingListInput = Pick<
  ReadingList,
  'title' | 'description' | 'archived' | 'sortMode'
> & {
  id: string | null;
  bookIds: string[];
};
export type PronunciationRule = { id: string; find: string; replaceWith: string; enabled: boolean };
export type Vocabulary = {
  id: string;
  word: string;
  definition: string;
  bookId: string | null;
  position: number | null;
};
export type QuizQuestion = {
  question: string;
  options: string[];
  answer: string;
  explanation: string;
  page?: number | null;
};
/** `bestScore` and `lastScore` count right answers. */
export type Quiz = {
  id: string;
  title: string;
  bookId: string | null;
  questions: QuizQuestion[];
  bestScore: number | null;
  lastScore: number | null;
  attempts: number;
  createdAt: number;
  tries: { score: number; total: number; at: number }[];
};
export type QuizInput = Pick<Quiz, 'title' | 'bookId' | 'questions'> & { id?: string };
export type Notebook = { id: string; name: string; createdAt: number };
export type PersonalNote = {
  id: string;
  title: string;
  content: string;
  color: string;
  pinned: boolean;
  isChecklist: boolean;
  labelIds: string[];
  reminderAt?: number | null;
  createdAt: number;
  updatedAt: number;
  deletedAt: number | null;
};
export type NoteInput = Omit<PersonalNote, 'id' | 'createdAt' | 'updatedAt' | 'deletedAt'> & {
  id?: string;
};
export type AutoBackupEntry = {
  name: string;
  date: string;
  size: number;
  modifiedAt: number;
};
export type AutoBackupOverview = {
  files: AutoBackupEntry[];
  lastStatus: string | null;
  lastRunAt: number | null;
};
export type NoteRevision = { id: string; noteId: string; note: PersonalNote };
export type NoteMedia = {
  id: string;
  noteId: string;
  name: string;
  mime: string;
  size: number;
  sha256: string;
  createdAt: number;
};

export type ActivityTarget = { bookId: string; position: number };
export type ActivityEvent = {
  reader: ActivityTarget | null;
  audio: ActivityTarget | null;
  interacting: boolean;
  playbackRequested: boolean;
};
export type ReadingSession = {
  id: string;
  bookId: string | null;
  title: string;
  mode: 'reading' | 'listening';
  startedAt: number;
  updatedAt: number;
  startPosition: number | null;
  endPosition: number | null;
  measuredMs: number;
  correctedMs: number | null;
  excluded: boolean;
  manual: boolean;
  days: { date: string; milliseconds: number }[];
  androidSource?: { record: unknown } | null;
};
export type ActivityReport = {
  today: string;
  days: {
    date: string;
    readingMs: number;
    listeningMs: number;
    legacyMs?: number;
    appUsageMs?: number;
    appOpenCount?: number;
    legacyBookCount?: number;
  }[];
  books: {
    bookId: string | null;
    title: string;
    readingMs: number;
    listeningMs: number;
    sessions: number;
  }[];
  sessions: ReadingSession[];
  totalSessions: number;
  currentStreak: number;
  bestStreak: number;
  legacyDays?: {
    date: string;
    appOpenCount: number;
    usageMs: number;
    readingMs: number;
    recordedBooks: number;
  }[];
  legacyBookTimes?: {
    id: string;
    bookId: string | null;
    title: string;
    milliseconds: number;
    snapshotAt: number;
  }[];
};
export type DictionarySense = {
  partOfSpeech: string;
  pronunciation?: string | null;
  definition: string;
  examples: string[];
  synonyms: string[];
};
export type DictionaryEntry = {
  query: string;
  headword: string;
  pronunciation?: string | null;
  senses: DictionarySense[];
};
export type DictionaryPackInfo = {
  id: string;
  title: string;
  words: number;
  bytes: number;
  source: string;
  license: string;
  credit: string;
};
export type DictionaryWordPage = {
  words: string[];
  hasMore: boolean;
};
export type DictionaryDownloadState = {
  isDownloading: boolean;
  progress: number;
  error?: string | null;
};
export type CloudVoiceProvider =
  'ELEVENLABS' | 'CARTESIA' | 'MINIMAX' | 'KITTEN' | 'AZURE' | 'GOOGLE_CLOUD' | 'CUSTOM';

export type CloudVoiceConfig = {
  enabled: boolean;
  provider: CloudVoiceProvider;
  endpoint: string;
  model: string;
  voice: string;
  language: string;
  wifiOnly: boolean;
  fallbackToLocal: boolean;
  cacheAudio: boolean;
  timeoutSeconds: number;
  retries: number;
  pricePerMillion: number;
  region: string;
};

export type CloudVoiceUsage = {
  characters: number;
  requests: number;
};

export type CatalogVoice = {
  id: string;
  language: string;
  label: string;
};

export type CloudVoiceStatus = {
  config: CloudVoiceConfig;
  hasKey: boolean;
  usage: CloudVoiceUsage;
};

export type AiStudyProvider = 'gemini' | 'openai' | 'anthropic' | 'groq' | 'openrouter' | 'custom';
export type AiStudyConfig = { provider: AiStudyProvider; model: string; endpoint: string };
export type AiStudyStatus = { config: AiStudyConfig; hasKey: boolean };
/** Mirrors ai_study.rs and Android's AiProvider defaults; blank model uses the default. */
export const aiStudyProviders: {
  id: AiStudyProvider;
  label: string;
  defaultModel: string;
  models: string[];
}[] = [
  {
    id: 'gemini',
    label: 'Google Gemini',
    defaultModel: 'gemini-4-hydrogen',
    models: ['gemini-4-hydrogen', 'gemini-4-neon', 'gemini-4-carbon', 'gemini-3.8-flash'],
  },
  {
    id: 'openai',
    label: 'OpenAI',
    defaultModel: 'gpt-6-luna',
    models: ['gpt-6-luna', 'gpt-6.1-terra', 'gpt-6.2-sol'],
  },
  {
    id: 'anthropic',
    label: 'Anthropic Claude',
    defaultModel: 'claude-haiku-5-5',
    models: ['claude-haiku-5-5', 'claude-sonnet-5-5', 'claude-opus-5-5'],
  },
  {
    id: 'groq',
    label: 'Groq (fast inference)',
    defaultModel: 'openai/gpt-oss-120b',
    models: ['openai/gpt-oss-120b', 'openai/gpt-oss-20b'],
  },
  {
    id: 'openrouter',
    label: 'OpenRouter',
    defaultModel: 'openai/gpt-6-luna',
    models: [
      'openai/gpt-6-luna',
      'google/gemini-4-hydrogen',
      'google/gemini-3.8-flash',
      'anthropic/claude-sonnet-5.5',
    ],
  },
  { id: 'custom', label: 'Custom OpenAI-compatible', defaultModel: '', models: [] },
];
export const defaultCloudVoiceConfig: CloudVoiceConfig = {
  enabled: false,
  provider: 'ELEVENLABS',
  endpoint: 'https://api.elevenlabs.io/v1/text-to-speech',
  model: 'eleven_v4',
  voice: 'JBFqnCBsd6RMkjVDRZzb',
  language: '',
  wifiOnly: true,
  fallbackToLocal: false,
  cacheAudio: false,
  timeoutSeconds: 30,
  retries: 0,
  pricePerMillion: 0,
  region: '',
};
