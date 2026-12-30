// The contents list. A list the publisher made is best; without one it is found in the text itself:
// a printed contents page, words such as "Chapter 3", bold lines and the size of the letters.
import type { TocEntry, Writer } from './model';
import type { PdfLine } from './pdf';

export type PageOutline = [title: string, page: number, level: number][];

const ONES = 'one|two|three|four|five|six|seven|eight|nine';
const NUMBER = `(?:\\d{1,3}|[ivxlc]{1,8}|(?:twenty|thirty|forty|fifty)(?:[ -](?:${ONES}))?|${ONES}|ten|eleven|twelve|(?:thir|four|fif|six|seven|eigh|nine)teen|the (?:first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|last))`;
const KINDS: [RegExp, level: number][] = [
  [new RegExp(`^(?:volume|part|book|act)\\s+${NUMBER}(?![\\p{L}\\d])`, 'iu'), 1],
  [new RegExp(`^(?:chapter|canto|letter|stave|lesson|unit|module|lecture|appendix)\\s+(?:${NUMBER}|[a-z])(?![\\p{L}\\d])`, 'iu'), 2],
  [new RegExp(`^(?:section|scene)\\s+${NUMBER}(?:\\.\\d{1,3})*(?![\\p{L}\\d])`, 'iu'), 3],
];
const ALONE =
  /^(?:prologue|epilogue|preface|introduction|foreword|afterword|interlude|postscript|abstract|conclusions?|acknowledge?ments?|dedication|glossary|bibliography|references|index|appendix|appendices|about the authors?|author[’']s note|a note on the text)\s*(?:[.:]?|[:—–]\s*\S.*)$/i;
const CONTENTS = /^(?:(?:the|brief|detailed|table of|summary of)\s+)*contents\s*[.:]?$/i;
/** Verbs that make "Chapter 3 is about ..." a sentence. */
const VERBS = /^(?:is|are|was|were|has|have|had|will|would|can|could|should|describes|discusses|explores|presents|provides|examines|shows|deals|covers|of|and|to|in|on)$/i;
/** "The River ........ 12", as on a printed contents page. */
const LISTED = /^(.*?[^\s.…·_].*?)(?:\s*[.…·_][\s.…·_]*|\s+)(\d{1,4}|[ivxlc]{1,8})$/;
const ROMAN = /^(?=.)(?:C{0,3})(?:XC|XL|L?X{0,3})(?:IX|IV|V?I{0,3})$/;
const BARE = /^(?:\p{L}+\s+)?(?:\d{1,3}|[ivxlc]{1,8}|\p{L}+(?:-\p{L}+)?)\s*[.:]?$/iu;

export const plain = (text: string) => text.toLowerCase().replace(/[^\p{L}\p{N}]/gu, '');
const tidyTitle = (text: string) => text.replace(/\s+/g, ' ').trim().slice(0, 200);

/** The level of a line that is a title by its own words, or 0: "Chapter 3" and "Part One: The River", but not "Part of me wanted to stay". */
export function titleLevel(line: string): number {
  const text = line.trim();
  if (!text || text.length > 90 || /[,;]$/.test(text)) return 0;
  if (ALONE.test(text)) return 2;
  if (ROMAN.test(text.replace(/\.$/, ''))) return 2;
  for (const [kind, level] of KINDS) {
    const found = kind.exec(text)?.[0];
    if (!found) continue;
    const rest = text.slice(found.length).trim();
    if (/^[.:]?$/.test(rest)) return level;
    const title = /^[.:—–-]+\s*(\S.*)$/.exec(rest)?.[1];
    // Without a mark between them, only "Chapter 4 The Long Road" is a title, not "Book 3 of the series".
    if (!title && (!/^[\p{Lu}\p{Lo}\d"“‘'(]/u.test(rest) || /\.$/.test(rest))) return 0;
    return (title ?? rest).split(/\s+/).slice(0, 3).some((word) => VERBS.test(word) && word === word.toLowerCase() && !/^(?:of|and|to|in|on)$/.test(word)) ? 0 : level;
  }
  return 0;
}
/** "2.1 Methods" and "3 Results": the depth of the number, or 0. */
export function numberedLevel(line: string): number {
  const found = /^(\d{1,2}(?:\.\d{1,2}){0,3})\.?\s+(\p{Lu}\S*(?:\s+\S+){0,11})$/u.exec(line.trim());
  return found && line.length <= 90 && !/[.,;:]$/.test(line.trim()) ? found[1].split('.').length : 0;
}

const headings = (out: Writer) =>
  out.blocks.flatMap((block) =>
    block.t === 'h' && !block.j ? [[tidyTitle(out.chunks.slice(block.s, block.e).join(' ')), block.s, block.l ?? 2] as TocEntry] : [],
  );
/** Makes headings of the lines that are one by their words or, with `bold`, by standing alone in bold, and lists them. */
export function promote(out: Writer, bold = false) {
  const strong = new Map<number, number>();
  if (bold) for (const [at, from, to, marks] of out.marks) if (marks.includes('b')) strong.set(at, (strong.get(at) ?? 0) + to - from);
  out.blocks.forEach((block, n) => {
    if (block.t !== 'p' || block.j) return;
    const text = out.chunks.slice(block.s, block.e).join(' ');
    const next = out.blocks[n + 1];
    if (!text || text.length > 90 || (next && 'j' in next && next.j)) return;
    const level = titleLevel(text);
    const before = out.blocks[n - 1];
    const ends = /[.,;:!?]$/.test(text);
    const isBold = bold && !ends && /\p{L}{2}/u.test(text) && block.e === block.s + 1 && (strong.get(block.s) ?? 0) >= text.length * 0.9;
    // The line under a bare "Chapter 3" is its name.
    const named =
      before?.t === 'h' && titleLevel(out.chunks[before.s]) > 0 && BARE.test(out.chunks.slice(before.s, before.e).join(' ')) &&
      !/[.,;:]$/.test(text) && text.length <= 70 && /^[\p{Lu}\d"“‘]/u.test(text) && next?.t === 'p' && next.s === block.e;
    if (level || isBold || named) Object.assign(block, { t: 'h', l: level || (named ? before.l : 3) });
  });
  out.toc = headings(out);
}

/** `given`: the list came with the book, so only what no reader needs is taken out. */
export function tidy(out: Writer, given = false) {
  const ends = new Map(out.blocks.flatMap((block) => (block.t === 'h' ? [[block.s, block.e]] : [])));
  let toc = out.toc
    .map(([title, at, level]): TocEntry => [tidyTitle(title), at, level])
    .filter(([title]) => /[\p{L}\p{N}]/u.test(title) && !CONTENTS.test(title) && !/project gutenberg.{0,3} licen[sc]e/i.test(title))
    .filter(([title, at], n, list) => !list.slice(Math.max(0, n - 4), n).some((one) => one[1] === at && plain(one[0]) === plain(title)));
  if (!given) {
    // First "Chapter 3" and the name under it become one entry, so that they compare with a printed list.
    const joined: TocEntry[] = [];
    for (const entry of toc) {
      const before = joined.at(-1);
      const follows = before && ends.get(before[1]) === entry[1] && titleLevel(entry[0]) === 0 && !numberedLevel(entry[0]);
      if (follows && BARE.test(before[0]) && (titleLevel(before[0]) > 0 || /^\d{1,3}\.?$/.test(before[0]))) {
        before[0] = `${before[0].replace(/\s*[.:]$/, '')}: ${entry[0]}`;
        ends.set(before[1], ends.get(entry[1]) ?? entry[1]);
      } else joined.push(entry);
    }
    toc = joined;
    const name = (title: string) => plain((!BARE.test(title) && LISTED.exec(title)?.[1]) || title);
    const last = new Map(toc.map(([title], n) => [name(title), n]));
    const times = new Map<string, number>();
    toc = toc.filter(([title, at], n) => {
      const bare = !toc[n + 1] || (ends.get(at) ?? at) >= toc[n + 1][1];
      // A contents page in the text: titles without a word under them that come again further on.
      if (bare && toc[n + 1] && last.get(name(title))! > n + 1) return false;
      const count = (times.get(name(title)) ?? 0) + 1;
      times.set(name(title), count);
      return count <= 3 || titleLevel(title) > 0; // More often than that, it is a running header.
    });
  }
  const numbers = toc.flatMap(([title]) => (/^\d{1,3}\.?$/.test(title) ? [parseInt(title)] : []));
  const counted = numbers.length > 2 && numbers.every((value, n) => !n || value === numbers[n - 1] + 1 || value === 1);
  const romans = toc.filter(([title]) => ROMAN.test(title.replace(/\.$/, ''))).length;
  toc = toc.flatMap(([title, at, level]): TocEntry[] => {
    if (/^\d{1,3}\.?$/.test(title)) return counted ? [[`Chapter ${parseInt(title)}`, at, level]] : given ? [[title, at, level]] : [];
    return !given && romans < 2 && ROMAN.test(title.replace(/\.$/, '')) ? [] : [[title, at, level]];
  });
  // The book's own title is often there again on its half title page.
  toc = toc.filter(([title], n) => !n || titleLevel(title) > 0 || plain(title) !== plain(toc[0][0]));
  const isPart = (title: string) => KINDS[0][0].test(title);
  if (toc.filter(([title]) => /^[IVXLC]{1,8}\.\s+\S/.test(title)).length > 1)
    for (const entry of toc) if (ROMAN.test(entry[0].replace(/\.$/, ''))) entry[2]++; // "I." inside "I. A Scandal in Bohemia".
  if (given && toc.filter(([title]) => isPart(title)).length > 1 && new Set(toc.map((entry) => entry[2])).size === 1) {
    // A flat list of parts and chapters.
    const first = toc.findIndex(([title]) => isPart(title));
    toc.forEach((entry, n) => n > first && !isPart(entry[0]) && !ALONE.test(entry[0]) && entry[2]++);
  }
  if (!given) {
    // A preface before the first part and an epilogue after the last one belong to the whole book.
    const parts = toc.flatMap((entry, n) => (isPart(entry[0]) ? [n] : []));
    if (parts.length > 1)
      toc.forEach((entry, n) => {
        const after = toc.slice(n + 1).some(([title]) => isPart(title) || KINDS[1][0].test(title));
        if (n < parts[0] || (n > parts.at(-1)! && !after && ALONE.test(entry[0]))) entry[2] = toc[parts[0]][2];
      });
  }
  const levels = [...new Set(toc.map((entry) => entry[2]))].sort((a, b) => a - b);
  out.toc = toc.map(([title, at, level]) => [title, at, levels.indexOf(level) + 1]);
}

/** The exact place of a title on its page, which it also makes a heading; `from` when it is not found there. */
export function placeTitle(out: Writer, title: string, from: number, to: number, level: number): number {
  const wanted = plain(title);
  const short = plain(title.replace(/^(?:\p{L}+\s+)?[\divxlc.]+[.:]?\s+/iu, '')) || wanted;
  let best: { block: (typeof out.blocks)[number]; score: number } | null = null;
  for (const block of out.blocks) {
    if (block.s < from || !('e' in block) || block.t === 'table') continue;
    if (block.s > to) break;
    const text = plain(out.chunks.slice(block.s, block.e).join(' ').slice(0, 260));
    if (!text) continue;
    const score =
      text === wanted ? 4 : text === short ? 3 : text.length > 3 && wanted.includes(text) ? (block.t === 'h' ? 3 : 1) : text.startsWith(wanted) ? 2 : 0;
    if (score > (best?.score ?? 0)) best = { block, score };
  }
  if (!best) return from;
  if (best.score > 2 && best.block.t === 'p' && !best.block.j) Object.assign(best.block, { t: 'h', l: level });
  return best.block.s;
}

/** Bookmarks that only number the pages or name the files the book was made from say nothing to a reader. */
export function usefulBookmarks(outline: PageOutline, pages: number): PageOutline {
  const noise = /^(?:page|p\.?|slide|sheet)?\s*\d+$|\.(?:indd|docx?|pdf|qxd|pmd|p65|tex|fm)$|^(?:untitled|blank page|_?(?:toc|hlk|ref|goback)\w*)$/i;
  const good = outline.filter(([title]) => !noise.test(title.trim()));
  const places = new Set(good.map((entry) => entry[1])).size;
  return good.length < outline.length * 0.3 || (pages > 12 && places < 2) ? [] : good;
}

/** Reads the printed contents page of a PDF and finds each title in the book. */
export function printedContents(pages: PdfLine[][]): { outline: PageOutline; pages: Set<number> } {
  const none = { outline: [], pages: new Set<number>() };
  const listed = (line: PdfLine) => (BARE.test(line.text.trim()) && titleLevel(line.text) ? null : LISTED.exec(line.text.trim()));
  const share = (page: PdfLine[]) => page.filter(listed).length / Math.max(1, page.length);
  const leaders = (page: PdfLine[]) => page.filter((line) => /[.…·_](?:\s*[.…·_]){3,}\s*(?:\d{1,4}|[ivxlc]{1,8})$/.test(line.text.trim())).length;
  const start = pages.slice(0, Math.max(30, Math.ceil(pages.length * 0.1))).findIndex((page) => page.slice(0, 6).some((line) => CONTENTS.test(line.text.trim())) || leaders(page) >= 5);
  if (start < 0) return none;
  const used = new Set([start]);
  for (let n = start + 1; n < pages.length && n < start + 20 && pages[n].length > 2 && (share(pages[n]) > 0.5 || leaders(pages[n]) >= 4); n++) used.add(n);
  const heading = pages[start].findIndex((line) => CONTENTS.test(line.text.trim()));
  const lines = [...used].flatMap((n) => (n === start ? pages[n].slice(heading + 1) : pages[n])).filter((line) => !CONTENTS.test(line.text.trim()));

  type Entry = { title: string; number: number; x: number; middle: boolean };
  const entries: Entry[] = [];
  const numbered = lines.filter(listed).length >= Math.max(3, lines.length * 0.4);
  let open: Entry | null = null;
  for (const line of lines) {
    const text = line.text.trim();
    if ((!/\p{L}{2}/u.test(text) && !listed(line)) || /^[ivxl]+$/.test(text)) continue; // The page's own number.
    const found = numbered ? listed(line) : null;
    const title = tidyTitle((found?.[1] ?? text).replace(/[\s.…·_]+$/, ''));
    const number = found && /^\d/.test(found[2]) ? Number(found[2]) : -1;
    if (open && found && !titleLevel(title) && !numberedLevel(title)) Object.assign(open, { title: `${open.title} ${title}`, number });
    else {
      // Lines that begin at different places around the same middle.
      const middle = !!line.h && lines.filter((one) => Math.abs(one.x + one.end - line.x - line.end) < 8 && Math.abs(one.x - line.x) > 4).length > 1;
      entries.push({ title, number, x: line.x, middle });
    }
    // A long title goes on in the next line, and only its last line has the number. A part may have none at all, but is short.
    const long = line.h ? line.end - line.x > (line.right - line.left) * 0.55 : text.length > 45;
    open = numbered && !found && long && !KINDS[0][0].test(title) ? entries.at(-1)! : null;
  }
  // Names of parts in the middle of the page, over a list of chapters at its left.
  const mixed = entries.some((entry) => entry.middle) && entries.some((entry) => !entry.middle);
  for (let n = entries.length - 1; mixed && n > 0; n--) {
    const [above, entry] = [entries[n - 1], entries[n]];
    if (!above.middle || !entry.middle || above.number > 0 || titleLevel(above.title) || titleLevel(entry.title)) continue;
    entries.splice(n - 1, 2, { ...above, title: `${above.title}: ${entry.title}`, number: entry.number });
  }
  if (entries.length < 3) return none;

  const places = new Map<string, number[]>();
  pages.forEach((page, n) => {
    if (used.has(n) || n < start) return;
    page.forEach((line, at) => {
      if (line.text.length > 120) return;
      // A title can be broken over two lines, or stand under "Chapter 3".
      for (const text of [line.text, `${line.text} ${page[at + 1]?.text ?? ''}`]) {
        const key = plain(text);
        if (key.length > 1 && key.length < 160) places.set(key, [...(places.get(key) ?? []), n]);
      }
    });
  });
  const without = (title: string) => title.replace(/^(?:\d{1,2}(?:\.\d{1,2})*|[ivxlc]{1,8})[.:]?\s+|^(?:chapter|part|section)\s+\S+?[.:—–]?\s+/iu, '');
  const found = entries.map((entry) => places.get(plain(entry.title)) ?? places.get(plain(without(entry.title))) ?? []);
  // Printed page 1 is seldom the first page of the file; most titles agree on the difference.
  const votes = new Map<number, number>();
  entries.forEach((entry, n) => {
    if (entry.number > 0) for (const page of new Set(found[n])) votes.set(page - entry.number, (votes.get(page - entry.number) ?? 0) + 1);
  });
  const [shift, agreed] = [...votes].sort((a, b) => b[1] - a[1])[0] ?? [0, 0];
  if (numbered && agreed < 2 && found.filter((one) => one.length).length < 3) return none;

  const columns = [...new Set(entries.flatMap((entry) => (entry.middle ? [] : [Math.round(entry.x / 8)])))].sort((a, b) => a - b);
  const isPart = (entry: Entry) => KINDS[0][0].test(entry.title) || (mixed && entry.middle);
  const parts = entries.some(isPart);
  const outline: PageOutline = [];
  let reached = start;
  const pageOf = (n: number): number => {
    const guess = entries[n].number > 0 && agreed >= 2 ? entries[n].number + shift : -1;
    // Without a number, a part begins at its name or, at the latest, with its first chapter.
    const latest = numbered && entries[n].number < 0 && n + 1 < entries.length ? pageOf(n + 1) : -1;
    const near = found[n].filter((page) => page >= reached).sort((a, b) => (guess < 0 ? a - b : Math.abs(a - guess) - Math.abs(b - guess)))[0];
    if (near !== undefined && (guess < 0 || Math.abs(near - guess) <= 3) && (latest < 0 || near <= latest)) return near;
    return guess < 0 ? latest : guess;
  };
  entries.forEach((entry, n) => {
    const page = pageOf(n);
    if (page < reached || page >= pages.length) return;
    reached = page;
    const depth = /^\d{1,2}((?:\.\d{1,2})+)/.exec(entry.title)?.[1].split('.').length;
    const part = isPart(entry);
    const level = depth ?? (part ? 1 : Math.max(0, columns.indexOf(Math.round(entry.x / 8))) + 1);
    outline.push([entry.title, page, (parts && !part ? 1 : 0) + Math.min(level, 4)]);
  });
  return outline.length < 3 || outline.length < entries.length * 0.5 ? none : { outline, pages: used };
}
