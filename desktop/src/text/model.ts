// A book's text is its sentences, in order: speech, notes, highlights and the saved place all count in them.
// The layout says how those sentences sit on a page. It can be rebuilt from the file at any time.

/** One character per mark, so a run can carry several: 'bi' is bold italic. */
export type Mark = 'b' | 'i' | 'u' | 's' | '^' | '_' | 'c';
export type Align = 'c' | 'r';
export type Range = [start: number, end: number];
export type Block =
  | {
      t: 'p' | 'h' | 'li' | 'q' | 'pre' | 'cap';
      s: number;
      e: number;
      /** Heading level, or how deep a list item sits. */
      l?: number;
      a?: Align;
      /** What stands before a list item: a bullet or "3.". */
      m?: string;
      /** A new line of the same paragraph, as in a verse. */
      j?: 1;
    }
  /** `w` and `h`: its size on the page where the file tells it, so its room is kept before it is drawn. */
  | { t: 'img'; src: string; alt?: string; s: number; w?: number; h?: number }
  /** `lines`: sentences that begin a new line inside their cell. */
  | { t: 'table'; s: number; e: number; rows: Range[][]; lines?: number[] }
  | { t: 'hr'; s: number };
export type TextKind = Exclude<Block, { t: 'img' | 'table' | 'hr' }>['t'];
export type TocEntry = [title: string, sentence: number, level: number];
/** How the contents list was made. Books whose list is older than this are read again once for a better one. */
export const OUTLINE = 2;
export type Layout = {
  v: 1;
  o?: number;
  /** The pictures of a PDF were looked for. */
  p?: 1;
  blocks: Block[];
  marks: [sentence: number, from: number, to: number, marks: string][];
  toc: TocEntry[];
};
export type Run = { text: string; marks?: string };
export type Draft = {
  title: string;
  author: string;
  chunks: string[];
  layout: Layout;
  pageStarts: number[];
};

const segmenter = new Intl.Segmenter('en', { granularity: 'sentence' });
const ABBREVIATION =
  /(?:^|[\s("“‘[])(?:\p{Lu}|Mr|Mrs|Ms|Dr|Prof|St|Sr|Jr|Rev|Fr|Hon|Gen|Col|Capt|Lt|Sgt|Maj|Gov|Sen|Rep|Messrs|Mme|Mlle|vs|etc|cf|al|viz|approx|ca|fig|figs|no|nos|vol|vols|pp|p|ch|sec|ed|eds|trans|e\.g|i\.e|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sept|Sep|Oct|Nov|Dec|Inc|Ltd|Co|Corp|Dept|Univ|Ave|Blvd|Rd|Mt)\.\s*$/u;
const LONGEST = 600;

/** Sentences of one paragraph as [from, to) in it. A very long one is cut so that speech can start soon. */
export function sentences(text: string): Range[] {
  const found: Range[] = [];
  for (const part of segmenter.segment(text)) {
    const last = found.at(-1);
    const from = part.index;
    const to = from + part.segment.length;
    const before = last ? text.slice(last[0], last[1]) : '';
    if (last && (ABBREVIATION.test(before) || /^\p{Ll}/u.test(part.segment))) last[1] = to;
    else found.push([from, to]);
  }
  return found.flatMap(([start, end]) => {
    const parts: Range[] = [];
    let from = start;
    while (from < end && /\s/.test(text[from])) from++;
    while (end > from && /\s/.test(text[end - 1])) end--;
    while (end - from > LONGEST) {
      const space = text.lastIndexOf(' ', from + LONGEST);
      const to = space - from < 100 ? from + LONGEST : space;
      parts.push([from, to]);
      from = to;
      while (from < end && text[from] === ' ') from++;
    }
    if (from < end) parts.push([from, end]);
    return parts;
  });
}

const clean = (text: string) => text.replace(/[\0\u00ad\ufeff\u200b]/g, '').normalize('NFC');

/** Every importer writes through this, so all formats end in the same shape. */
export class Writer {
  chunks: string[] = [];
  blocks: Block[] = [];
  marks: Layout['marks'] = [];
  toc: TocEntry[] = [];
  pageStarts: number[] = [];

  page() {
    this.pageStarts.push(this.chunks.length);
  }
  /** Adds the sentences of these runs and says which they are. */
  private sentences(runs: Run[]): Range {
    let text = '';
    const marked: [number, number, string][] = [];
    for (const run of runs) {
      const from = text.length;
      for (const part of clean(run.text).split(/(\s+)/)) {
        if (!part) continue;
        if (/^\s/.test(part)) {
          if (text && !text.endsWith(' ')) text += ' ';
        } else text += part;
      }
      if (run.marks && text.length > from) marked.push([from, text.length, run.marks]);
    }
    const start = this.chunks.length;
    for (const [from, to] of sentences(text)) {
      const at = this.chunks.length;
      this.chunks.push(text.slice(from, to));
      for (const [a, b, kind] of marked) {
        const [first, last] = [Math.max(a, from) - from, Math.min(b, to) - from];
        if (last > first) this.marks.push([at, first, last, kind]);
      }
    }
    if (this.chunks.length > 100_000) throw new Error('This book exceeds the 100,000-sentence limit.');
    return [start, this.chunks.length];
  }
  text(
    t: TextKind,
    runs: Run[] | string,
    more: { l?: number; a?: Align; m?: string; j?: 1 } = {},
  ): boolean {
    const [s, e] = this.sentences(typeof runs === 'string' ? [{ text: runs }] : runs);
    if (s === e) return false;
    this.blocks.push({ t, s, e, ...more });
    if (t === 'h' && !more.j) this.toc.push([this.chunks.slice(s, e).join(' ').slice(0, 200), s, more.l ?? 2]);
    return true;
  }
  image(src: string, alt = '', size: { w?: number; h?: number } = {}) {
    this.blocks.push({ t: 'img', src, s: this.chunks.length, ...(alt ? { alt: alt.slice(0, 300) } : {}), ...size });
  }
  rule() {
    if (this.blocks.length && this.blocks.at(-1)!.t !== 'hr') this.blocks.push({ t: 'hr', s: this.chunks.length });
  }
  table(rows: Run[][][]) {
    const s = this.chunks.length;
    const lines: number[] = [];
    const cells = rows.map((row) =>
      row.map((cell): Range => {
        const start = this.chunks.length;
        // A run that is only "\n" ends a line of the cell.
        for (let from = 0; from < cell.length; ) {
          const end = cell.findIndex((run, at) => at >= from && run.text === '\n');
          const [first, last] = this.sentences(cell.slice(from, end < 0 ? undefined : end));
          if (last > first && first > start) lines.push(first);
          from = end < 0 ? cell.length : end + 1;
        }
        return [start, this.chunks.length];
      }),
    );
    if (this.chunks.length > s) this.blocks.push({ t: 'table', s, e: this.chunks.length, rows: cells, ...(lines.length ? { lines } : {}) });
  }
  finish(title: string, author: string): Draft {
    return {
      title: clean(title).replace(/^Microsoft (Word|PowerPoint|Excel) - /, '').trim(),
      author: clean(author).trim(),
      chunks: this.chunks,
      pageStarts: this.pageStarts.map((at) => Math.min(at, Math.max(0, this.chunks.length - 1))),
      layout: { v: 1, o: OUTLINE, blocks: this.blocks, marks: this.marks, toc: this.toc },
    };
  }
}

/** For text that came without a file: short lines without a full stop stand alone, the rest is grouped. */
export function plainLayout(chunks: string[]): Layout {
  const blocks: Block[] = [];
  const toc: TocEntry[] = [];
  let open: { t: 'p'; s: number; e: number } | null = null;
  let length = 0;
  for (const [at, chunk] of chunks.entries()) {
    if (chunk.length < 70 && /^(chapter|part|book|prologue|epilogue|introduction|preface)\b/i.test(chunk)) {
      blocks.push({ t: 'h', l: 2, s: at, e: at + 1 });
      toc.push([chunk, at, 2]);
      open = null;
      continue;
    }
    if (!open || length > 420) {
      const next = { t: 'p' as const, s: at, e: at + 1 };
      open = next;
      blocks.push(next);
      length = chunk.length;
    } else {
      open.e = at + 1;
      length += chunk.length;
    }
  }
  return { v: 1, o: OUTLINE, blocks, marks: [], toc };
}

/** The blocks with these pictures between them; one that stands inside a paragraph comes after it. */
export function withPictures(blocks: Block[], pictures: Block[]): Block[] {
  const out: Block[] = [];
  let next = 0;
  for (const block of blocks) {
    while (next < pictures.length && pictures[next].s <= block.s) out.push(pictures[next++]);
    out.push(block);
  }
  return [...out, ...pictures.slice(next)];
}

/**
 * Puts a freshly read layout under sentences that were saved earlier, whose numbers must not change.
 * Null when the saved text is not the text of this file any more, for example after editing.
 * shortcut: bold and italic are left out here, add them if older books are missed in that.
 */
export function align(saved: string[], fresh: Pick<Draft, 'chunks' | 'layout'>): Layout | null {
  const squeeze = (text: string) => text.normalize('NFC').replace(/[\s\u00ad-]+/g, '');
  const starts: number[] = [];
  let whole = '';
  for (const chunk of fresh.chunks) {
    starts.push(whole.length);
    whole += squeeze(chunk);
  }
  starts.push(whole.length);
  // Which new sentence holds the middle of each saved one.
  const home: number[] = [];
  let cursor = 0;
  let sentence = 0;
  let missed = 0;
  for (const chunk of saved) {
    const text = squeeze(chunk);
    const needle = text.slice(0, 48);
    const window = whole.slice(cursor, cursor + 6000 + text.length);
    const found = needle ? window.indexOf(needle) : -1;
    if (found < 0) {
      missed++;
      home.push(home.at(-1) ?? 0);
      continue;
    }
    const middle = cursor + found + text.length / 2;
    while (sentence + 1 < fresh.chunks.length && starts[sentence + 1] <= middle) sentence++;
    home.push(sentence);
    cursor += found + text.length;
  }
  if (missed > saved.length * 0.08) return null;
  const first = (at: number) => {
    let [low, high] = [0, home.length];
    while (low < high) {
      const middle = (low + high) >> 1;
      if (home[middle] < at) low = middle + 1;
      else high = middle;
    }
    return low;
  };
  const blocks: Block[] = [];
  for (const block of fresh.layout.blocks) {
    const s = first(block.s);
    if (block.t === 'img' || block.t === 'hr') blocks.push({ ...block, s });
    else {
      const e = first(block.e);
      if (e <= s) continue;
      if (block.t === 'table')
        blocks.push({ ...block, s, e, rows: block.rows.map((row) => row.map(([a, b]) => [first(a), first(b)])), ...(block.lines ? { lines: block.lines.map(first) } : {}) });
      else blocks.push({ ...block, s, e });
    }
  }
  const last = Math.max(0, saved.length - 1);
  return {
    v: 1,
    o: OUTLINE,
    blocks,
    marks: [],
    toc: fresh.layout.toc.map(([title, at, level]) => [title, Math.min(first(at), last), level]),
  };
}
