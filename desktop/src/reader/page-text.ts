// Finds the sentences of a book in the letters of an original page, so that the voice, highlights
// and selections mean the same thing in the Text view and on the page.
const compact = (text: string) => text.normalize('NFKC').toLowerCase().replace(/[^\p{L}\p{N}]/gu, '');

export class PageText {
  private value = '';
  private nodes: Text[] = [];
  private at: number[] = [];
  private offsets: number[] = [];
  /** Where each sentence begins and ends in the letters of the page. */
  private spots = new Map<number, [number, number]>();

  constructor(
    private root: Node,
    chunks: string[],
    from: number,
    to: number,
  ) {
    const walker = root.ownerDocument!.createTreeWalker(root, 4);
    const parts: string[] = [];
    for (let node = walker.nextNode() as Text | null; node; node = walker.nextNode() as Text | null) {
      const index = this.nodes.push(node) - 1;
      for (let offset = 0; offset < node.length; offset++) {
        for (const letter of compact(node.data[offset])) {
          parts.push(letter);
          this.at.push(index);
          this.offsets.push(offset);
        }
      }
    }
    this.value = parts.join('');
    let cursor = 0;
    for (let n = from; n < to; n++) {
      const words = compact(chunks[n]);
      if (words.length < 2) continue;
      let start = this.value.indexOf(words, cursor);
      let length = words.length;
      if (start < 0 && words.length > 24) {
        // A sentence that runs over the edge of the page: its beginning or its end is here.
        const head = words.slice(0, 24);
        start = this.value.indexOf(head, cursor);
        if (start >= 0) length = Math.min(words.length, this.value.length - start);
        else if (n === from) {
          const end = this.value.indexOf(words.slice(-24));
          if (end >= 0) [start, length] = [0, end + 24];
        }
      }
      if (start < 0) continue;
      this.spots.set(n, [start, start + length]);
      cursor = start + length;
    }
  }
  range(sentence: number): Range | null {
    const spot = this.spots.get(sentence);
    if (!spot || !this.nodes[this.at[spot[0]]]?.isConnected) return null;
    const range = this.root.ownerDocument!.createRange();
    range.setStart(this.nodes[this.at[spot[0]]], this.offsets[spot[0]]);
    range.setEnd(this.nodes[this.at[spot[1] - 1]], this.offsets[spot[1] - 1] + 1);
    return range;
  }
  /** The first and last sentence that a selection touches. */
  touched(selection: Range): [number, number] | null {
    const find = (node: Node, offset: number) => {
      const probe = this.root.ownerDocument!.createRange();
      probe.setStart(node, offset);
      let low = 0;
      let high = this.at.length;
      while (low < high) {
        const middle = (low + high) >> 1;
        if (probe.comparePoint(this.nodes[this.at[middle]], this.offsets[middle]) < 0) low = middle + 1;
        else high = middle;
      }
      return low;
    };
    const from = find(selection.startContainer, selection.startOffset);
    const to = Math.max(from + 1, find(selection.endContainer, selection.endOffset));
    const found = [...this.spots].filter(([, [a, b]]) => a < to && b > from).map(([n]) => n);
    return found.length ? [found[0], found.at(-1)!] : null;
  }
}

/** The sentence each page begins with, from the words that stand on the pages. */
export function pagesFromWords(chunks: string[], pages: string[]): number[] {
  const starts: number[] = [];
  let all = '';
  for (const chunk of chunks) {
    starts.push(all.length);
    all += compact(chunk);
  }
  let cursor = 0;
  let sentence = 0;
  return pages.map((page) => {
    const words = compact(page);
    // A running header is not in the text, so later letters of the page are tried too.
    for (let skip = 0; skip < Math.min(words.length, 600); skip += 15) {
      const probe = words.slice(skip, skip + 30);
      if (probe.length < 12) break;
      const found = all.indexOf(probe, cursor);
      if (found < 0 || found - cursor > words.length * 3 + 20_000) continue;
      let back = 0;
      while (back < skip && found - back > cursor && all[found - back - 1] === words[skip - back - 1]) back++;
      cursor = found - back;
      while (sentence < starts.length - 1 && starts[sentence + 1] <= cursor) sentence++;
      const here = sentence;
      cursor = found + probe.length;
      return here;
    }
    return sentence;
  });
}
