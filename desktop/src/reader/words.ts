const pause = (word: string) => (/[.!?…]["”’)]*$/.test(word) ? 7 : /[,;:—]["”’)]*$/.test(word) ? 4 : 1);
/** Which word a voice is at when it said `part` (0 to 1) of these words: a long word and a stop take longer. */
export function wordAt(words: readonly string[], part: number) {
  const long = words.map((word) => word.length + pause(word));
  let left = part * long.reduce((sum, one) => sum + one, 0);
  const at = long.findIndex((one) => (left -= one) < 0);
  return at < 0 ? Math.max(0, words.length - 1) : at;
}
