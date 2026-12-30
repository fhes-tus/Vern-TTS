// A stand-in for the Rust side, for browser checks only. It keeps everything in memory.
(() => {
  const day = 86_400_000;
  const now = Date.now();
  const key = (time) => {
    const d = new Date(time);
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  };
  const uuid = () => crypto.randomUUID();
  /** What a check wants to start with, over a reload. */
  const kept = (name) => JSON.parse(sessionStorage.getItem(name) ?? '{}');
  const passage = [
    'It is a truth universally acknowledged, that a single man in possession of a good fortune, must be in want of a wife.',
    'However little known the feelings or views of such a man may be on his first entering a neighbourhood, this truth is so well fixed in the minds of the surrounding families, that he is considered as the rightful property of some one or other of their daughters.',
    '“My dear Mr. Bennet,” said his lady to him one day, “have you heard that Netherfield Park is let at last?”',
    'Mr. Bennet replied that he had not.',
    '“But it is,” returned she; “for Mrs. Long has just been here, and she told me all about it.”',
    'Mr. Bennet made no answer.',
    '“Do not you want to know who has taken it?” cried his wife impatiently.',
    '“You want to tell me, and I have no objection to hearing it.”',
    'This was invitation enough.',
  ];
  const text = (chapters) => {
    const chunks = [];
    const blocks = [];
    const toc = [];
    for (let n = 1; n <= chapters; n++) {
      toc.push([`Chapter ${n}`, chunks.length, 1]);
      blocks.push({ t: 'h', l: 2, a: 'c', s: chunks.length, e: chunks.length + 1 });
      chunks.push(`Chapter ${n}`);
      for (let r = 0; r < 4; r++) {
        const s = chunks.length;
        chunks.push(...passage);
        blocks.push({ t: 'p', s, e: s + 2 }, { t: 'p', s: s + 2, e: s + 4 }, { t: 'p', s: s + 4, e: s + 5 }, { t: 'p', s: s + 5, e: s + 7 }, { t: 'p', s: s + 7, e: s + 9 });
      }
    }
    return { chunks, layout: { v: 1, blocks, marks: [[1, 6, 11, 'i']], toc } };
  };
  const books = [];
  const texts = new Map();
  const sources = new Map();
  const add = (id, title, author, format, chapters, position, more = {}) => {
    const t = text(chapters);
    texts.set(id, t);
    books.push({ id, title, author, format, position, favorite: false, updatedAt: now - books.length * 3 * 3_600_000, collection: '', textAvailable: true, cover: null, sentences: t.chunks.length, characters: t.chunks.join('').length, parts: format === 'EPUB' ? chapters : 0, hasSource: false, ...more });
  };
  if (!window.__empty) {
    add('b1', 'Pride and Prejudice', 'Jane Austen', 'EPUB', 24, 53, { favorite: true });
    add('b2', 'Lecture 4 notes', '', 'DOCX', 6, 130);
    add('b3', 'Organic Chemistry: Structure and Function', 'K. Peter C. Vollhardt', 'PDF', 40, 0);
    add('b4', 'The Adventures of Sherlock Holmes', 'Arthur Conan Doyle', 'EPUB', 12, 0);
    add('b5', 'Walden', 'Henry David Thoreau', 'TXT', 18, 400);
    add('b6', 'The Time Machine', 'H. G. Wells', 'EPUB', 9, 332);
  }
  const state = {
    settings: { ui: { welcomed: true, name: 'Ama', tips: { all: 1 }, ...(window.__ui ?? kept('ui')) }, lastBook: 'b1', queue: ['b4', 'b5'], dailyGoalMinutes: 0, vocabulary: [{ id: uuid(), word: 'acknowledged', definition: 'recognized as true', bookId: 'b1', position: 1 }], pronunciationRules: [], voice: 'windows_a', ...(window.__settings ?? kept('settings')) },
    annotations: [
      { id: uuid(), bookId: 'b1', position: 1, text: passage[0], kind: 'bookmark' },
      { id: uuid(), bookId: 'b1', position: 3, text: 'The irony starts with the very first line.', kind: 'note' },
    ],
    highlights: [{ id: uuid(), bookId: 'b1', position: 1, endPosition: 2, color: 'yellow', note: '', createdAt: now - day, updatedAt: now - day }],
    lists: [{ id: uuid(), title: 'Exam week', description: '', createdAt: now, updatedAt: now, archived: false, sortMode: 'manual', items: [{ bookId: 'b3', addedAt: now }] }],
    cards: [1, 2, 3, 4, 5, 6].map((n) => ({ id: uuid(), bookId: n < 4 ? 'b3' : null, position: n < 4 ? n : null, deck: n < 4 ? 'Reactions' : 'General', front: `What does SN${n} stand for?`, back: 'Substitution, nucleophilic', recall: '', dueAt: 0, intervalDays: 0, repetitions: 0, ease: 2.5 })),
    quizzes: [{ id: uuid(), title: 'Reaction types', bookId: 'b3', questions: [{ question: 'Which one is unimolecular?', options: ['SN1', 'SN2', 'E2', 'None'], answer: 'SN1', explanation: 'Its rate depends on one molecule.', page: 2 }, { question: 'What does SN2 need to happen?', options: ['A nucleophile that attacks from behind', 'A stable carbocation', 'Heat only'], answer: 'A nucleophile that attacks from behind', explanation: 'The bond forms while the other one breaks.' }], bestScore: 1, lastScore: 0, attempts: 2, createdAt: now, tries: [{ score: 1, total: 2, at: now - 2 * day }, { score: 0, total: 2, at: now - day }] }],
    notebooks: [{ id: uuid(), name: 'School', createdAt: now }],
    notes: [
      { id: uuid(), title: 'Essay plan', content: 'Open with the first sentence and its **irony**. Compare Mr Bennet and Mrs Bennet.', color: 'paper', pinned: true, isChecklist: false, labelIds: [], reminderAt: null, createdAt: now, updatedAt: now, deletedAt: null },
      { id: uuid(), title: 'Shopping', content: "- [ ] Milk\n- [x] Bread\n- [ ] Pens", color: 'amber', pinned: false, isChecklist: true, labelIds: [], reminderAt: null, createdAt: now, updatedAt: now - 3_600_000, deletedAt: null },
      { id: uuid(), title: 'Reaction types', content: 'SN1, SN2, E1, E2. Remember the solvent.', color: 'paper', pinned: false, isChecklist: false, labelIds: [], reminderAt: null, createdAt: now, updatedAt: now - 2 * day, deletedAt: null },
    ],
  };
  const sessions = [];
  const days = [];
  for (let n = 0; n < 70; n++) {
    if (n % 11 === 8) continue;
    const minutes = 6 + ((n * 37) % 41);
    days.push({ date: key(now - n * day), readingMs: minutes * 40_000, listeningMs: minutes * 20_000 });
    if (n < 25) sessions.push({ id: uuid(), bookId: n % 2 ? 'b1' : 'b2', title: n % 2 ? 'Pride and Prejudice' : 'Lecture 4 notes', mode: n % 3 ? 'reading' : 'listening', startedAt: now - n * day - ((n * 5) % 12) * 3_600_000, updatedAt: now - n * day, startPosition: 1, endPosition: 40, measuredMs: minutes * 60_000, correctedMs: null, excluded: false, manual: false, days: [{ date: key(now - n * day), milliseconds: minutes * 60_000 }] });
  }
  days.reverse();
  const find = (list, id) => list.find((one) => one.id === id);
  const drop = (name, id) => (state[name] = state[name].filter((one) => one.id !== id));
  const put = (name, value) => {
    const old = find(state[name], value.id);
    if (old) Object.assign(old, value);
    else state[name].unshift({ ...value, id: value.id || uuid() });
    return structuredClone(old ?? state[name][0]);
  };
  const remote = [{ key: 'r1', title: 'Things Fall Apart', author: 'Chinua Achebe', format: 'EPUB', cover: null, part: 4200, wanted: false }, { key: 'r2', title: 'Lecture 5 notes', author: '', format: 'PDF', cover: null, part: 0, wanted: true }];
  const commands = {
    list_books: () => books,
    get_book_text: ({ id }) => texts.get(id),
    save_book_layout: ({ id, layout }) => void (texts.get(id).layout = layout),
    get_source_info: ({ id }) => sources.get(id)?.info ?? null,
    get_source_bytes: ({ id }) => sources.get(id).bytes.slice().buffer,
    save_progress: ({ id, position }) => void (find(books, id).position = position),
    toggle_favorite: ({ id }) => void (find(books, id).favorite = !find(books, id).favorite),
    update_book: ({ id, ...patch }) => void Object.assign(find(books, id), patch),
    save_book_cover: ({ id, cover }) => void (find(books, id).cover = cover),
    delete_book: ({ id }) => void books.splice(books.findIndex((one) => one.id === id), 1),
    get_settings: () => state.settings,
    save_settings: ({ settings }) => void (state.settings = structuredClone(settings)),
    list_reading_lists: () => state.lists,
    save_reading_list: ({ input }) => put('lists', { id: input.id, title: input.title, description: input.description, archived: input.archived, sortMode: input.sortMode, updatedAt: now, createdAt: now, items: input.bookIds.map((bookId) => ({ bookId, addedAt: now })) }),
    delete_reading_list: ({ id }) => drop('lists', id),
    list_voices: () => [
      { id: 'windows_a', name: 'Microsoft Zira', family: 'Windows', engine: 'Windows', size: '', language: 'en-US', gender: 'Female', state: 'installed', downloaded: 0, total: 0, error: null },
      { id: 'piper_en_us_lessac', name: 'Lessac', family: 'Lite', engine: 'Piper', size: '~20 MB', language: 'en-US', state: 'available', downloaded: 0, total: 0, error: null },
      { id: 'kokoro_af_heart', name: 'Heart', family: 'Studio', engine: 'Kokoro', size: '~126 MB', language: 'en-US', gender: 'Female', state: 'available', downloaded: 0, total: 0, error: null },
    ],
    get_reading_activity: () => ({ today: key(now), days, books: [{ bookId: 'b1', title: 'Pride and Prejudice', readingMs: 5_400_000, listeningMs: 1_200_000, sessions: 12 }, { bookId: 'b2', title: 'Lecture 4 notes', readingMs: 2_400_000, listeningMs: 0, sessions: 5 }], sessions, totalSessions: sessions.length, currentStreak: 8, bestStreak: 20 }),
    list_all_annotations: () => state.annotations,
    list_annotations: ({ bookId }) => state.annotations.filter((one) => one.bookId === bookId),
    save_annotation: ({ annotation }) => put('annotations', annotation),
    delete_annotation: ({ id }) => drop('annotations', id),
    list_highlights: ({ bookId }) => state.highlights.filter((one) => !bookId || one.bookId === bookId),
    save_highlight: ({ input }) => put('highlights', { createdAt: now, updatedAt: now, ...input }),
    delete_highlight: ({ id }) => drop('highlights', id),
    list_flashcards: () => state.cards,
    save_flashcard: ({ input }) => void put('cards', { recall: '', dueAt: 0, intervalDays: 0, repetitions: 0, ease: 2.5, ...input }),
    import_flashcards: ({ cards }) => (cards.forEach((card) => put('cards', { recall: '', dueAt: 0, intervalDays: 0, repetitions: 0, ease: 2.5, ...card })), cards.length),
    review_flashcard: ({ id, rating }) => void Object.assign(find(state.cards, id), { recall: rating, dueAt: rating === 'again' ? now : now + day }),
    restore_flashcard: ({ card }) => void Object.assign(find(state.cards, card.id), card),
    delete_flashcard: ({ id }) => drop('cards', id),
    list_quizzes: () => state.quizzes,
    save_quiz: ({ input }) => put('quizzes', { bestScore: null, lastScore: null, attempts: 0, createdAt: now, tries: [], ...input }),
    submit_quiz: ({ id, answers }) => {
      const quiz = find(state.quizzes, id);
      const right = quiz.questions.filter((one, n) => one.options[answers[n]] === one.answer).length;
      quiz.lastScore = right;
      quiz.tries.push({ score: right, total: quiz.questions.length, at: Date.now() });
      quiz.bestScore = Math.max(quiz.bestScore ?? 0, quiz.lastScore);
      quiz.attempts++;
      return quiz;
    },
    delete_quiz: ({ id }) => drop('quizzes', id),
    list_personal_notes: () => state.notes,
    save_personal_note: ({ input }) => put('notes', { createdAt: now, deletedAt: null, ...input, updatedAt: Date.now() }),
    trash_personal_note: ({ id, trashed }) => void (find(state.notes, id).deletedAt = trashed ? Date.now() : null),
    delete_personal_note: ({ id }) => drop('notes', id),
    update_note_reminder: ({ id, reminderAt }) => Object.assign(find(state.notes, id), { reminderAt }),
    list_notebooks: () => state.notebooks,
    save_notebook: ({ id, name }) => void put('notebooks', { id, name, createdAt: now }),
    delete_notebook: ({ id }) => drop('notebooks', id),
    list_note_revisions: () => [],
    list_note_media: () => [],
    sync_status: () => ({ devices: window.__phone ? [{ id: 'p1', name: 'Pixel 8', pairedAt: now - day, lastAt: now - 600_000 }] : [], gone: window.__phone ? [{ key: 'card:1', kind: 'card', text: 'What does SN9 stand for?', at: now - day }] : [] }),
    start_pairing: () => ({ code: 'ABCDEFGH2345', until: Date.now() + 300_000, picture: Array.from({ length: 29 }, (_, y) => Array.from({ length: 29 }, (_, x) => ((x * 7 + y * 13 + x * y) % 3 ? '0' : '1')).join('')) }),
    list_remote_books: () => (window.__phone ? remote : []),
    want_remote_book: ({ key, wanted }) => void (remote.find((one) => one.key === key).wanted = wanted),
    list_arrived_books: () => [],
    list_opened_books: () => books.map((one, n) => ({ id: `o${n}`, bookId: one.id, title: one.title, format: one.format, openedAt: now - n * day, position: one.position, passages: one.sentences })),
    list_classics: async () => (await (await fetch('/src/data/classics.json')).json()).map((one) => ({ ...one, bookId: null })),
    list_auto_backups: () => ({ files: [{ name: 'vern-2026-12-20.zip', date: '2026-12-20', size: 3_400_000, modifiedAt: now - 6 * day }], lastStatus: 'ok', lastRunAt: now - 6 * day }),
    list_android_imports: () => [],
    storage_sizes: () => ({ library: 84_000_000, voices: 310_000_000, backups: 9_000_000, dictionary: 21_000_000, other: 12_000_000 }),
    get_dictionary_status: () => [{ id: 'wordnet', title: 'Open English WordNet', words: 150000, bytes: 9_000_000, source: '', license: 'CC BY 4.0', credit: '' }, { isDownloading: false, progress: 0, error: null }],
    lookup_dictionary_word: ({ word }) => ({ query: word, headword: word, senses: [{ partOfSpeech: 'verb', definition: 'to say that something is true', examples: ['She acknowledged the mistake.'], synonyms: ['admit', 'recognize'] }] }),
    suggest_dictionary_words: ({ input }) => ['acknowledge', 'acorn', 'acoustic'].filter((one) => one.startsWith(input)),
    browse_dictionary_words: ({ prefix }) => ({ words: ['acknowledge', 'acorn', 'acoustic', 'acquaint', 'acquire'].map((one) => (prefix && !one.startsWith(prefix) ? prefix + one : one)), hasMore: false }),
    get_cloud_voice_status: () => ({ config: { enabled: false, provider: 'ELEVENLABS', endpoint: 'https://api.elevenlabs.io/v1/text-to-speech', model: 'eleven_v4', voice: 'x', language: '', wifiOnly: true, fallbackToLocal: false, cacheAudio: false, timeoutSeconds: 30, retries: 0, pricePerMillion: 0, region: '' }, hasKey: false, usage: { characters: 0, requests: 0 } }),
    list_cloud_catalog_voices: () => [],
    get_ai_study_status: () => ({ config: { provider: 'gemini', model: '', endpoint: '' }, hasKey: !!window.__ai }),
    ai_generate: ({ jsonOutput }) => (jsonOutput ? JSON.stringify([{ front: 'Who is let Netherfield?', back: 'Mr. Bingley' }]) : 'The chapter opens with **irony**.\n\n- Mrs Bennet is excited\n- Mr Bennet teases her'),
    fetch_web_page: () => ({ url: 'https://example.com/a', kind: 'html', text: `<html><head><title>A walk</title></head><body><nav>Menu</nav><article><h1>A walk</h1>${'<p>We walked a long way through the <b>quiet</b> town and nobody spoke.</p>'.repeat(9)}</article></body></html>` }),
    synthesize: () => {
      const samples = 24000;
      const buffer = new ArrayBuffer(4 + samples * 4);
      new DataView(buffer).setInt32(0, 24000, true);
      return buffer;
    },
    save_book_with_source: async (piece, { headers }) => {
      pieces.push(piece);
      if (headers['x-rest'] !== '0') return null;
      const body = new Uint8Array(await new Blob(pieces.splice(0)).arrayBuffer());
      const length = new DataView(body.buffer, body.byteOffset).getUint32(0, true);
      const { book, name, pageStarts, layout } = JSON.parse(new TextDecoder().decode(body.subarray(4, 4 + length)));
      const id = `n${books.length}`;
      texts.set(id, { chunks: book.chunks, layout: layout ?? null });
      sources.set(id, { bytes: body.slice(4 + length), info: { name, format: book.format, pageStarts, page: 0, textAvailable: book.textAvailable } });
      books.unshift({ id, title: book.title, author: book.author, format: book.format, position: 0, favorite: false, updatedAt: Date.now(), collection: '', textAvailable: book.textAvailable, cover: book.cover ?? null, sentences: book.chunks.length, characters: book.chunks.join('').length, parts: pageStarts.length, hasSource: true });
      return id;
    },
  };
  const pieces = [];
  window.__mock = { state, books, texts, calls: [] };
  window.isTauri = true;
  window.__TAURI_EVENT_PLUGIN_INTERNALS__ = { unregisterListener: () => {} };
  window.__TAURI_INTERNALS__ = {
    metadata: { currentWindow: { label: 'main' }, currentWebview: { label: 'main', windowLabel: 'main' } },
    transformCallback: () => 0,
    invoke: async (command, args = {}, options) => {
      window.__mock.calls.push(command);
      const answer = commands[command];
      if (!answer) return null;
      const value = await answer(args, options);
      return value instanceof ArrayBuffer ? value : value === undefined ? null : structuredClone(value);
    },
  };
})();
