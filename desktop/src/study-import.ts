import type { QuizQuestion } from './types';
export type Pair = { front: string; back: string; page?: number };
type Row = Record<string, unknown>;
const clean = (s: string) => s.replace(/\*\*|__|`/g, '').trim();
function bounded(text: string) {
  if (text.length > 500_000) throw new Error('Paste up to 500,000 characters at a time.');
}
function jsonRows(text: string, keys: string[]): Row[] | null {
  const start = text.search(/[[{]/);
  if (start < 0) return null;
  const end = Math.max(text.lastIndexOf(']'), text.lastIndexOf('}'));
  try {
    const parsed = JSON.parse(text.slice(start, end + 1));
    const rows = Array.isArray(parsed) ? parsed : keys.map((k) => parsed[k]).find(Array.isArray);
    return Array.isArray(rows) ? rows.filter((r): r is Row => !!r && typeof r === 'object') : null;
  } catch {
    return null;
  }
}
function value(row: Row, ...keys: string[]) {
  return (
    keys
      .map((k) => row[k])
      .find((s): s is string => typeof s === 'string' && !!s.trim())
      ?.trim() ?? ''
  );
}
function limit<T>(items: T[]): T[] {
  if (items.length > 200) throw new Error('Import up to 200 items at a time.');
  if (!items.length) throw new Error('No complete items found. Check the format below.');
  return items;
}
function answer(raw: string, options: Map<string, string>): string {
  const whole = [...options.values()].find((v) => v.toLowerCase() === raw.toLowerCase());
  if (whole) return whole;
  const label = raw.match(/^([a-z0-9])(?:[).:-]\s*(.*))?$/i);
  const resolved = label ? options.get(label[1].toUpperCase()) : '';
  return resolved && (!label?.[2] || label[2].toLowerCase() === resolved.toLowerCase())
    ? resolved
    : '';
}
const headings = new Set(['front', 'back', 'term', 'definition', 'question', 'answer', 'word', 'meaning', 'translation']);
const plain = (cell: string) =>
  cell
    .replace(/<br\s*\/?>|<\/(?:div|p|li)>/gi, '\n')
    .replace(/<[a-z/][^>]*>/gi, '')
    .replace(/&nbsp;/g, ' ').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&amp;/g, '&')
    .trim();
/** Rows of a spreadsheet: cells in quotes may hold the separator, new lines and doubled quotes. */
function split(text: string, separator: string): string[][] {
  const rows: string[][] = [];
  let row: string[] = [];
  let cell = '';
  let quoted = false;
  for (let at = 0; at < text.length; at++) {
    const c = text[at];
    if (quoted && c === '"' && text[at + 1] === '"') { cell += '"'; at++; }
    else if (quoted && c === '"') quoted = false;
    else if (quoted) cell += c;
    else if (c === '"' && !cell.trim()) { cell = ''; quoted = true; }
    else if (c === separator) { row.push(cell); cell = ''; }
    else if (c === '\n') { rows.push([...row, cell]); row = []; cell = ''; }
    else if (c !== '\r') cell += c;
  }
  if (cell || row.length) rows.push([...row, cell]);
  return rows;
}
/** Two columns of text: what Anki, Quizlet and spreadsheets give when they are copied or saved. */
function columns(text: string, separator: string): Pair[] | null {
  const rows = split(text.replace(/^#.*(?:\n|$)/gm, ''), separator).filter((row) => row.some((cell) => cell.trim()));
  // Two columns on nearly every row; a stray tab in ordinary writing is not a table.
  const pairs = rows.filter((row) => row.length >= 2 && row[0].trim() && row[1].trim());
  if (!pairs.length || pairs.length * 10 < rows.length * 8) return null;
  return pairs
    .filter((row, at) => at > 0 || !(headings.has(row[0].trim().toLowerCase()) && headings.has(row[1].trim().toLowerCase())))
    .map((row) => paged({ front: plain(row[0]), back: plain(row[1]) }, Number(row[2]?.trim().replace(/^p\./, ''))));
}
const paged = (pair: Pair, page: unknown): Pair => (Number.isInteger(page) && Number(page) > 0 ? { ...pair, page: Number(page) } : pair);
/** Commas are in ordinary sentences too, so a comma table must say so with a heading row. */
const headed = (text: string, separator: string) => {
  const cells = text.split('\n').find((line) => line.trim() && !line.startsWith('#'))?.split(separator).map((cell) => cell.trim().replace(/^"|"$/g, '').toLowerCase()) ?? [];
  return cells.length >= 2 && headings.has(cells[0]) && headings.has(cells[1]);
};
const looksLikeQuiz = (text: string) => /^\s*[B-D][).:-]\s*\S/m.test(text);
function cardsIn(text: string): Pair[] {
  const rows = jsonRows(text, ['flashcards', 'cards', 'deck']);
  if (rows)
    return rows
      .filter((r) => !('options' in r))
      .map((r) => paged({ front: value(r, 'front', 'question', 'term'), back: value(r, 'back', 'answer', 'definition') }, r.page))
      .filter((c) => c.front && c.back);
  const table = columns(text, '\t') ?? [',', ';'].map((mark) => headed(text, mark) && columns(text, mark)).find(Boolean);
  if (table) return table;
  if (looksLikeQuiz(text)) return [];
  const lines = text.split('\n');
  const drawn = lines
    .filter((l) => l.trim().startsWith('|') && !l.includes('---'))
    .map((l) => l.split('|').slice(1, -1).map(clean))
    .filter((c) => c.length >= 2 && c[0] && c[1] && !(/^#$|^concept$/i.test(c[0]) || (headings.has(c[0].toLowerCase()) && headings.has(c[1].toLowerCase()))))
    .map((c) => ({ front: c[0], back: c[1] }));
  if (drawn.length) return drawn;
  const definitions = [...text.matchAll(/^\s*(?:\d+[.)]|[-*•])\s*\*\*([^*]+)\*\*[:\s—–-]+(.+)$/gm)]
    .map((m) => ({ front: clean(m[1]), back: clean(m[2]) }));
  if (definitions.length) return definitions;
  const cards: Pair[] = [];
  let front = '';
  let back = '';
  let page = 0;
  let inBack = false;
  const flush = () => {
    if (front.trim() && back.trim()) cards.push(paged({ front: front.trim(), back: back.trim() }, page));
    front = back = '';
    page = 0;
    inBack = false;
  };
  lines.forEach((raw, at) => {
    const line = clean(raw).replace(/^\s*(?:[-*•]|\d+[.)])\s*/, '');
    const q = line.match(/^(?:q|front|question|term|concept|prompt):\s*(.*)$/i);
    const a = line.match(/^(?:a|back|answer|definition|meaning|explanation):\s*(.*)$/i);
    const from = line.match(/^\(?(?:page|p\.)\s*:?\s*(\d{1,5})\)?$/i);
    if (q) {
      flush();
      front = q[1];
    } else if (a && front) {
      back += `${back ? '\n' : ''}${a[1]}`;
      inBack = true;
    } else if (!line) {
      // A list inside an answer may have empty lines around it; prose after one is the assistant talking.
      const next = lines.slice(at + 1).find((one) => one.trim())?.trim() ?? '';
      if (inBack && !/^(?:[-*•]|\d+[.)])\s+(?!\*\*Q|Q:)./.test(next)) flush();
    } else if (inBack && from) page = Number(from[1]);
    else if (inBack) back += `\n${clean(raw)}`;
    else if (front) front += ` ${line}`;
  });
  flush();
  return cards;
}
export function parseCards(text: string): Pair[] {
  bounded(text);
  const cards = cardsIn(text);
  if (!cards.length && looksLikeQuiz(text)) throw new Error('This looks like a quiz. Choose Quiz instead.');
  return limit(cards);
}
export function parseQuiz(text: string): QuizQuestion[] {
  bounded(text);
  return limit(questionsIn(text));
}
function questionsIn(text: string): QuizQuestion[] {
  const rows = jsonRows(text, ['quiz', 'questions', 'items']);
  if (rows)
    return rows
      .map((r) => {
        const options = new Map<string, string>();
        if (Array.isArray(r.options))
          r.options.forEach((o, i) => {
            if (typeof o === 'string') options.set(String.fromCharCode(65 + i), o.trim());
          });
        else if (r.options && typeof r.options === 'object')
          for (const [k, v] of Object.entries(r.options)) if (typeof v === 'string') options.set(k.toUpperCase(), v.trim());
        const values = [...options.values()];
        const resolved =
          Number.isInteger(r.answerIndex) && Number(r.answerIndex) >= 0
            ? values[Number(r.answerIndex)]
            : answer(value(r, 'answer', 'correct'), options);
        const page = Number.isInteger(r.page) && Number(r.page) > 0 ? { page: Number(r.page) } : {};
        return { question: value(r, 'question', 'q'), options: values, answer: resolved ?? '', explanation: value(r, 'explanation', 'reason'), ...page };
      })
      .filter(valid);
  // The answers may stand in a list of their own at the end.
  const all = text.trim().split('\n');
  const inList = /(?:^|[\s,;])(\d{1,3})\s*[.):\-–]?\s*\(?([A-H]|true|false)\b\)?/gi;
  const heading = all.findLastIndex((line) => /^\W*(?:answers?|answer key|correct answers|key|solutions)\W*$/i.test(line));
  const last = all.at(-1) ?? '';
  const list = heading > 0 ? all.slice(heading + 1).join('\n') : [...last.matchAll(inList)].length > 1 ? last.slice(last.indexOf(':') + 1) : '';
  const key = new Map([...list.matchAll(inList)].map((found) => [Number(found[1]), found[2]]));
  const lines = key.size ? all.slice(0, heading > 0 ? heading : -1) : all;
  const questions: QuizQuestion[] = [];
  let question = '';
  let options = new Map<string, string>();
  let given = '';
  let explanation = '';
  let number = 0;
  let asked = 0;
  // True or false is a quiz only when the whole text is one; a deck may well have a card answered "True".
  let trueOrFalse = 0;
  let open = 0;
  const flush = () => {
    if (question) {
      asked++;
      const raw = (given || key.get(number || asked) || '').trim();
      if (!options.size) {
        if (/^(true|false)\.?$/i.test(raw)) {
          trueOrFalse++;
          options = new Map([['T', 'True'], ['F', 'False']]);
        } else open++;
      }
      const q = { question, options: [...options.values()], answer: answer(raw, options) || answer(raw.replace(/\.$/, ''), options), explanation };
      if (valid(q)) questions.push(q);
    }
    question = given = explanation = '';
    options = new Map();
    number = 0;
  };
  lines.forEach((raw, at) => {
    const line = clean(raw).replace(/^[-*•]\s*/, '');
    if (!line) return;
    const a = line.match(/^(?:correct\s*)?answer(?:\s*key)?\s*[:-]\s*(.+)$/i);
    const why = line.match(/^(?:explanation|reason|why)\s*[:-]\s*(.+)$/i);
    const named = line.match(/^(?:Q(?:uestion)?\s*(\d*)\s*[:.)-])\s*(.+)$/i);
    const counted = line.match(/^(\d{1,3})[.):]\s+(.+)$/);
    const next = lines.slice(at + 1).find((one) => one.trim()) ?? '';
    const asks = counted && (line.endsWith('?') || /^\(?a[).:]\s*./i.test(clean(next).replace(/^[-*•]\s*/, '')) || (key.has(Number(counted[1])) && !options.size));
    const choice = line.match(/^\(?([a-h0-9])[).:-]\s*(.+)$/i);
    if (a) given = a[1];
    else if (why) explanation = why[1];
    else if (named || (asks && (!question || given || options.size || key.size))) {
      flush();
      number = Number(named ? named[1] : counted![1]) || 0;
      question = named ? named[2] : counted![2];
    } else if (choice && question && (!given || !options.size)) options.set(choice[1].toUpperCase(), choice[2]);
    else if (explanation && lines[at - 1]?.trim()) explanation += ` ${line}`;
    else {
      if (options.size) flush();
      question += (question ? ' ' : '') + line;
    }
  });
  flush();
  return open && trueOrFalse ? questions.filter((q) => q.options.join() !== 'True,False') : questions;
}

/** What a pasted text or an opened file holds. */
export type Paste = {
  cards: Pair[];
  questions: QuizQuestion[];
  /** Lines that look like part of a card and ended up in none. */
  unread: { number: number; text: string }[];
  repeated: number;
  /** The text is the request Vern wrote for an assistant, not its reply. */
  ownRequest: boolean;
};
const REQUEST = 'You are helping me study with Vern.';
/** `asQuiz` is the reader's own choice; without it Vern decides by what it finds. */
export function readPaste(raw: string, asQuiz?: boolean): Paste {
  bounded(raw);
  const text = raw.replace(/\r/g, '').trim();
  const nothing: Paste = { cards: [], questions: [], unread: [], repeated: 0, ownRequest: false };
  if (!text) return nothing;
  if (text.startsWith(REQUEST) || text.startsWith('You are a study tutor. Work with the text from')) return { ...nothing, ownRequest: true };
  const questions = asQuiz === false ? [] : questionsIn(text);
  const cards = questions.length || asQuiz ? [] : cardsIn(text);
  const once = <T,>(items: T[], name: (item: T) => string) => [...new Map([...items].reverse().map((item) => [name(item).toLowerCase(), item])).values()].reverse();
  const freshCards = once(cards, (card) => `${card.front}\n${card.back}`);
  const freshQuestions = once(questions, (q) => q.question);
  const found = [...cards.map((c) => `${c.front} ${c.back}`), ...questions.map((q) => [q.question, q.explanation, ...q.options].join(' '))];
  return { ...nothing, cards: freshCards, questions: freshQuestions, unread: unread(text, found), repeated: cards.length - freshCards.length + questions.length - freshQuestions.length };
}
const letters = (text: string) => text.toLowerCase().replace(/[^\p{L}\p{N}]/gu, '');
/**
 * An assistant's greeting is not worth a warning, so a line counts only when it carries a mark: a label, a number, a table edge.
 * shortcut: works on lines, so an unread row inside JSON is not listed.
 */
function unread(text: string, found: string[]) {
  if (!found.length || /^[[{]/.test(text) || text.includes('```')) return [];
  const known = letters(found.join(' '));
  const label = /^\W*(?:q|a|front|back|question|answer|term|definition|concept|meaning|prompt|explanation|reason|why)?\s*\d*\W*[:.)]\s*/i;
  return text.split('\n').flatMap((line, at) => {
    const short = line.trim();
    const marked = label.test(line) || short.startsWith('|') || line.includes('\t');
    const body = letters(line.replace(label, ''));
    const lost = marked && body && !known.includes(letters(line)) && !known.includes(body) && !line.includes('---') &&
      !/^\W*(?:(?:correct\s*)?answers?(?:\s*key)?|page|p\.)(?!\p{L})/iu.test(line) && !/\b(cards|flashcards|quiz|questions|concepts|table):?$/i.test(short) &&
      line.split(/[|\t]/).some((cell) => { const one = letters(cell); return one && !known.includes(one) && !headings.has(one); });
    return lost ? [{ number: at + 1, text: short }] : [];
  });
}
/** What to send with a text to any assistant, so its reply can be read back here. */
export const pasteRequest = (quiz: boolean) =>
  `${REQUEST}\n\n${
    quiz
      ? 'Write a quiz of 10 questions from the text I give you. Use only what the text says. Write every question exactly like this, with an empty line between them:\n\nQ: the question\nA) first choice\nB) second choice\nC) third choice\nD) fourth choice\nAnswer: the letter\nExplanation: one short sentence saying why'
      : 'Make 15 flash cards from the text I give you. Use only what the text says. Write every card exactly like this, with an empty line between them:\n\nQ: a short question\nA: the answer, as short as it can be\nPage: the page number, if the text shows it'
  }`;
function valid(q: QuizQuestion) {
  return (
    !!q.question &&
    q.options.length >= 2 &&
    q.options.length <= 8 &&
    q.options.every(Boolean) &&
    new Set(q.options.map((o) => o.toLowerCase())).size === q.options.length &&
    q.options.includes(q.answer)
  );
}
