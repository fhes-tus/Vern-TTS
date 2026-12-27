// Who speaks: splits sentences into the narrator's words and what characters say.
import type { Layout } from '../text/model';

export const NARRATOR = '*narrator';
export const DIALOGUE = '*dialogue';
export type Line = { text: string; who: string };

const SAY =
  'said|says|asked|asks|replied|replies|cried|answered|whispered|shouted|called|added|continued|muttered|murmured|exclaimed|remarked|observed|returned|began|went on|demanded|growled|laughed|sighed|thought|repeated|interrupted|inquired|enquired|declared|suggested|explained|insisted|agreed|snapped|yelled|screamed|sobbed|gasped';
const NAME = "(?:(?:Mr|Mrs|Miss|Ms|Dr|Sir|Lady|Lord|Aunt|Uncle|Captain|Professor)\\.? )?\\p{Lu}[\\p{Ll}'’-]+(?: \\p{Lu}[\\p{Ll}'’-]+)?";
const AFTER = new RegExp(`\\b(?:${SAY}) (?:the )?(${NAME})`, 'u');
const BEFORE = new RegExp(`(${NAME}) (?:\\p{Ll}+ly )?(?:${SAY})\\b`, 'u');
const NOT_NAMES = /^(He|She|They|It|I|We|You|The|And|But|Then|So|When|As|What|That|This|There|Now|If|At|In|On|One|No|Yes|Oh|Well|His|Her|My|Some|Everyone|Nobody|Someone)$/;

/** The lines of one paragraph, sentence by sentence. */
export function paragraphLines(sentences: string[]): Line[][] {
  let open = '';
  const lines = sentences.map((sentence) => {
    const parts: Line[] = [];
    let text = '';
    const push = (who: string) => {
      if (/[\p{L}\p{N}]/u.test(text)) parts.push({ text: text.trim(), who });
      else if (parts.length && text.trim()) parts.at(-1)!.text += text.trim();
      text = '';
    };
    for (let at = 0; at < sentence.length; at++) {
      const sign = sentence[at];
      if (!open && (sign === '“' || sign === '"' || sign === '«')) {
        push(NARRATOR);
        open = sign === '“' ? '”' : sign === '«' ? '»' : '"';
        text = sign;
      } else if (open && sign === open) {
        text += sign;
        push(DIALOGUE);
        open = '';
      } else text += sign;
    }
    push(open ? DIALOGUE : NARRATOR);
    return parts.length ? parts : [{ text: sentence, who: NARRATOR }];
  });
  // One paragraph is nearly always one speaker, named in the words around the quotation.
  const told = lines.flat().filter((line) => line.who === NARRATOR).map((line) => line.text).join(' ');
  const name = [AFTER, BEFORE].map((rule) => rule.exec(told)?.[1]).find((found) => found && !NOT_NAMES.test(found));
  if (name) for (const line of lines.flat()) if (line.who === DIALOGUE) line.who = name;
  return lines;
}
export function linesAt(chunks: string[], layout: Layout, sentence: number): Line[] {
  const block = layout.blocks.find((one) => 'e' in one && one.s <= sentence && one.e > sentence);
  if (!block || !('e' in block) || block.t === 'table') return [{ text: chunks[sentence], who: NARRATOR }];
  return paragraphLines(chunks.slice(block.s, block.e))[sentence - block.s];
}
/** Everyone who is named as speaking, the most talkative first. */
export function speakers(chunks: string[], layout: Layout): { name: string; lines: number }[] {
  const count = new Map<string, number>();
  for (const block of layout.blocks) {
    if (block.t !== 'p' && block.t !== 'q') continue;
    const who = new Set(paragraphLines(chunks.slice(block.s, block.e)).flat().map((line) => line.who));
    for (const name of who) if (!name.startsWith('*')) count.set(name, (count.get(name) ?? 0) + 1);
  }
  return [...count].map(([name, lines]) => ({ name, lines })).sort((a, b) => b.lines - a.lines);
}
