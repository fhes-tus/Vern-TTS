/** A port of QuoteSelection in QuoteSharing.kt: words may be left out of a quote, never added or changed. */
export const MOST_LINES = 5;
/** Sentences that follow each other run on, as in the book; "…" stands where some between them were not chosen. */
export function quoteOf(chunks: string[], chosen: number[]) {
  const order = [...chosen].sort((a, b) => a - b);
  return order.map((n, i) => (!i ? '' : order[i - 1] === n - 1 ? ' ' : ' … ') + chunks[n].trim()).join('');
}
const pieces = /[\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}]|[^\s\p{Script=Han}\p{Script=Hiragana}\p{Script=Katakana}]+/gu;
type Word = { before: string; text: string; key: string };
function words(text: string): Word[] {
  let end = 0;
  return [...text.matchAll(pieces)].map((found) => {
    const before = text.slice(end, found.index);
    end = found.index + found[0].length;
    return { before, text: found[0], key: found[0].replace(/[^\p{L}\p{N}]/gu, '') };
  });
}
const gapMark = (word: Word) => word.text === '…' || word.text === '...';
/** `edited` with "…" wherever words of `original` were left out, or null when it says something the book does not. */
export function shortened(original: string, edited: string): string | null {
  const said: Word[] = [];
  const gaps = new Set<number>();
  for (const word of words(original)) {
    if (word.key) said.push(word);
    else if (gapMark(word)) gaps.add(said.length);
  }
  const kept = words(edited).filter((word) => !gapMark(word));
  const keys = kept.filter((word) => word.key).map((word) => word.key);
  if (!keys.length) return null;
  // Words that stand together in the book are matched together, so a repeated word is not found too early.
  let next = Math.max(0, said.findIndex((_, from) => keys.every((key, at) => said[from + at]?.key === key)));
  let out = '';
  let last = -1;
  for (const word of kept) {
    if (!word.key) {
      out += word.before + word.text;
      continue;
    }
    while (next < said.length && said[next].key !== word.key) next++;
    if (next === said.length) return null;
    if (next !== last + 1 || (last >= 0 && gaps.has(next))) out += out.trim() ? ' … ' : '… ';
    else out += word.before;
    out += word.text;
    last = next++;
  }
  return (last === said.length - 1 ? out : `${out} …`).trim();
}
