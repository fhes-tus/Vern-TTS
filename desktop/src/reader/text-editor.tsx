import { useState } from 'react';
import { api } from '../api';
import { count } from '../app/format';
import { player, stop } from '../app/player';
import { fail, say, textChanged, type OpenText } from '../app/store';
import { Button, Confirm, Sheet } from '../kit/kit';
import type { Book } from '../types';

/** Corrects what was read wrongly from a file. The file itself stays as it is. */
export function TextEditor({ book, text, at, onClose }: { book: Book; text: OpenText; at: number; onClose: () => void }) {
  const [from, setFrom] = useState(Math.max(0, at - 2));
  const [edits, setEdits] = useState<Record<number, string>>({});
  const [saving, setSaving] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const to = Math.min(text.chunks.length, from + 25);
  const changed = Object.entries(edits).filter(([n, value]) => value.trim() !== text.chunks[Number(n)]);
  const save = async () => {
    setSaving(true);
    try {
      if (player().bookId === book.id) await stop();
      for (const [n, value] of changed) await api.updateBookPassage(book.id, Number(n), value);
      // Bold and other marks count letters, so they no longer fit a sentence that was changed.
      const touched = new Set(changed.map(([n]) => Number(n)));
      await api.saveLayout(book.id, { ...text.layout, marks: text.layout.marks.filter(([n]) => !touched.has(n)) });
      say(`${count(changed.length, 'sentence')} corrected`);
      onClose();
    } catch (reason) {
      fail(reason);
      setSaving(false);
    } finally {
      textChanged(book.id);
    }
  };
  return (
    <Sheet wide title="Correct the text" onClose={() => (changed.length ? setLeaving(true) : onClose())} footer={<Button kind="main" disabled={saving || !changed.length || changed.some(([, value]) => !value.trim())} onClick={() => void save()}>Save{changed.length ? ` ${count(changed.length, 'change')}` : ''}</Button>}>
      <p className="note">Each box is one sentence. Notes and highlights keep their places, and your file is not changed.</p>
      <div className="inline"><Button disabled={!from} onClick={() => setFrom(Math.max(0, from - 25))}>Earlier</Button><span className="quiet grow">Sentences {(from + 1).toLocaleString()} to {to.toLocaleString()} of {text.chunks.length.toLocaleString()}</span><Button disabled={to >= text.chunks.length} onClick={() => setFrom(to)}>Later</Button></div>
      <div className="editor-lines">
        {text.chunks.slice(from, to).map((chunk, index) => {
          const n = from + index;
          return <textarea key={n} aria-label={`Sentence ${n + 1}`} className={edits[n] !== undefined && edits[n].trim() !== chunk ? 'changed' : ''} rows={Math.max(1, Math.ceil(chunk.length / 85))} maxLength={4000} value={edits[n] ?? chunk} onChange={(event) => setEdits({ ...edits, [n]: event.target.value.replace(/\n/g, ' ') })} />;
        })}
      </div>
      {leaving && <Confirm title="Leave without saving?" text={`${count(changed.length, 'change')} will be lost.`} action="Leave" onConfirm={onClose} onClose={() => setLeaving(false)} />}
    </Sheet>
  );
}
