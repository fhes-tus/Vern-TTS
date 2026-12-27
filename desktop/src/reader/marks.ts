import { useCallback, useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import { app, change, fail, notesChanged, say, useApp } from '../app/store';
import type { Annotation, HighlightInput, ReadingHighlight } from '../types';

export const colours: [string, string][] = [
  ['yellow', 'Yellow'],
  ['sage', 'Green'],
  ['blue', 'Blue'],
  ['rose', 'Pink'],
];
export const uid = () => crypto.randomUUID();
/** Highlights, bookmarks and notes of one book. */
export function useMarks(bookId: string) {
  const version = useApp((s) => s.notesVersion);
  const [marks, setMarks] = useState<{ highlights: ReadingHighlight[]; notes: Annotation[] }>({ highlights: [], notes: [] });
  useEffect(() => {
    let live = true;
    Promise.all([api.highlights(bookId), api.annotations(bookId)])
      .then(([highlights, notes]) => live && setMarks({ highlights, notes: notes.sort((a, b) => a.position - b.position) }))
      .catch(fail);
    return () => {
      live = false;
    };
  }, [bookId, version]);
  return useMemo(() => {
    // Where two overlap, the newer one is on top.
    const at = new Map<number, ReadingHighlight>();
    for (const one of [...marks.highlights].sort((a, b) => a.updatedAt - b.updatedAt))
      for (let n = one.position; n <= one.endPosition; n++) at.set(n, one);
    return {
      ...marks,
      at,
      paint: new Map([...at].map(([n, one]) => [n, one.color as string])),
      bookmarks: marks.notes.filter((one) => one.kind === 'bookmark'),
      bookmarked: new Set(marks.notes.filter((one) => one.kind === 'bookmark').map((one) => one.position)),
    };
  }, [marks]);
}
export type Marks = ReturnType<typeof useMarks>;

async function saved(work: Promise<unknown>) {
  try {
    await work;
    notesChanged();
    return true;
  } catch (reason) {
    fail(reason);
    return false;
  }
}
export const saveHighlight = (input: HighlightInput) => saved(api.saveHighlight(input));
export const deleteHighlight = (id: string) => saved(api.deleteHighlight(id));
export const deleteAnnotation = (id: string) => saved(api.deleteAnnotation(id));
export const saveNote = (bookId: string, position: number, text: string, id: string = uid()) =>
  saved(api.annotate({ id, bookId, position, text, kind: 'note' }));
export function useBookmark(bookId: string, marks: Marks) {
  return useCallback(
    (from: number, to: number, text: string) => {
      const there = marks.bookmarks.filter((one) => one.position >= from && one.position <= to);
      return there.length
        ? saved(Promise.all(there.map((one) => api.deleteAnnotation(one.id))))
        : saved(api.annotate({ id: uid(), bookId, position: from, text: text.slice(0, 300), kind: 'bookmark' }));
    },
    [bookId, marks],
  );
}
export async function addWord(word: string, definition: string, bookId: string | null, position: number | null) {
  const { vocabulary } = app().settings;
  if (vocabulary.some((one) => one.word.toLowerCase() === word.toLowerCase())) return say(`“${word}” is already in your vocabulary`);
  if (await change({ vocabulary: [{ id: uid(), word: word.slice(0, 100), definition: definition.slice(0, 1000), bookId, position }, ...vocabulary] })) {
    notesChanged();
    say(`“${word}” added to your vocabulary`);
  }
}
