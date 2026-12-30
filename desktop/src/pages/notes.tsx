import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api';
import { ago, count } from '../app/format';
import { addText, adding } from '../app/books';
import { speakText } from '../app/player';
import { Screen, SettingsButton } from '../app/shell';
import { app, change, fail, go, notesChanged, say, useApp } from '../app/store';
import { useLoaded } from '../app/use-loaded';
import { Button, Chip, Chips, Confirm, Empty, Field, Group, Icon, IconButton, MenuButton, MenuItem, PageHeader, Row, SearchField, Segments, Sheet, Slider, SwitchRow } from '../kit/kit';
import { Rich } from '../kit/rich';
import type { NoteInput, NoteMedia, NoteRevision, NotesSettings, PersonalNote } from '../types';
import './notes.css';

const TASK = /^\s*-\s*\[([ x])\]\s?/i;
export const noteColours: [string, string, string][] = [
  ['paper', 'Default', ''], ['rose', 'Red', '#ffcdd2'], ['#ffe0b2', 'Orange', '#ffe0b2'], ['amber', 'Yellow', '#fff9c4'], ['sage', 'Green', '#c8e6c9'],
  ['#b2dfdb', 'Teal', '#b2dfdb'], ['blue', 'Blue', '#b3e5fc'], ['#c5cae9', 'Indigo', '#c5cae9'], ['#d1c4e9', 'Purple', '#d1c4e9'], ['#f8bbd0', 'Pink', '#f8bbd0'], ['#d7ccc8', 'Brown', '#d7ccc8'],
];
const tint = (color: string) => ({ '--note': noteColours.find(([id]) => id === color)?.[2] || (color.startsWith('#') ? color : undefined) }) as React.CSSProperties;
const inputOf = ({ id, title, content, color, pinned, isChecklist, labelIds, reminderAt }: PersonalNote): NoteInput => ({ id, title, content, color, pinned, isChecklist, labelIds, reminderAt });
const when = (time: number) => new Date(time).toLocaleString(undefined, { weekday: 'short', day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' });
const lines = (content: string, toBottom: boolean) => {
  const all = content.split('\n').filter((line) => line.trim()).map((line, at) => ({ at, done: /x/i.test(TASK.exec(line)?.[1] ?? ''), text: line.replace(TASK, '') }));
  return toBottom ? [...all.filter((one) => !one.done), ...all.filter((one) => one.done)] : all;
};
/** The newest version of notes that were just saved, until the list was read again. */
const fresh = new Map<string, PersonalNote>();
async function store(input: NoteInput) {
  const note = await api.savePersonalNote(input);
  fresh.set(note.id, note);
  notesChanged();
  return note;
}

export function Notes() {
  const id = useApp((s) => s.route.id);
  const version = useApp((s) => s.notesVersion);
  const settings = useApp((s) => s.settings.notes);
  const notes = useLoaded(async () => { const all = await api.personalNotes(); all.forEach((note) => { if ((fresh.get(note.id)?.updatedAt ?? 0) <= note.updatedAt) fresh.delete(note.id); }); return all; }, [version]);
  const books = useLoaded(() => api.notebooks(), [version]) ?? [];
  const [query, setQuery] = useState('');
  const [book, setBook] = useState<string>('');
  const [sheet, setSheet] = useState<'settings' | 'notebooks' | null>(null);
  const [emptying, setEmptying] = useState(false);
  const flush = useRef<() => Promise<unknown>>(async () => {});
  const trash = book === 'trash';
  const open = async (next: string) => { await flush.current(); go('notes', { id: next }); };
  const shown = useMemo(() => (notes ?? [])
    .filter((note) => !!note.deletedAt === trash && (!book || trash || (book === 'reminders' ? !!note.reminderAt : note.labelIds.includes(book))) && `${note.title} ${note.content}`.toLowerCase().includes(query.toLowerCase()))
    .sort((a, b) => Number(b.pinned) - Number(a.pinned) || (settings.sort === 'title' ? a.title.localeCompare(b.title) : settings.sort === 'created' ? b.createdAt - a.createdAt : b.updatedAt - a.updatedAt)), [notes, trash, book, query, settings.sort]);
  const current = id && id !== 'new' ? (fresh.get(id) ?? notes?.find((note) => note.id === id)) : undefined;
  const act = async (work: Promise<unknown>, text?: string) => { try { await work; notesChanged(); if (text) say(text); } catch (reason) { fail(reason); } };
  const toTrash = async (note: PersonalNote) => {
    if (id === note.id) go('notes');
    try {
      await api.trashPersonalNote(note.id, true);
      notesChanged();
      say('Moved to the trash', { action: 'Undo', onAction: () => void act(api.trashPersonalNote(note.id, false)) });
    } catch (reason) { fail(reason); }
  };
  const showing = id === 'new' || (current && !current.deletedAt);
  const cards = (some: PersonalNote[]) => (
    <div className={settings.grid ? 'note-grid' : 'note-rows'}>
      {some.map((note) => (
        <NoteCard key={note.id} note={note} lines={settings.previewLines} open={note.id === id} notebook={books.filter((one) => note.labelIds.includes(one.id)).map((one) => one.name).join(', ')} onOpen={() => (trash ? undefined : void open(note.id))} toBottom={settings.checkedToBottom}
          menu={trash ? <><MenuItem icon="undo" onClick={() => void act(api.trashPersonalNote(note.id, false), 'Note restored')}>Restore</MenuItem><MenuItem icon="delete" danger onClick={() => void act(api.deletePersonalNote(note.id))}>Delete for good</MenuItem></>
            : <><MenuItem icon={note.pinned ? 'push_pin_fill' : 'push_pin'} onClick={() => void act(store({ ...inputOf(note), pinned: !note.pinned }))}>{note.pinned ? 'Unpin' : 'Pin to the top'}</MenuItem><MenuItem icon="content_copy" onClick={() => void navigator.clipboard.writeText([note.title, note.content].filter(Boolean).join('\n\n')).then(() => say('Copied'), fail)}>Copy</MenuItem><MenuItem icon="delete" danger onClick={() => void toTrash(note)}>Move to the trash</MenuItem></>} />
      ))}
    </div>
  );
  const pinned = shown.filter((note) => note.pinned && !trash);
  return (
    <Screen className="notes" pane={showing ? <NoteEditor key={id} note={current ?? null} notebooks={books} startIn={book && !trash && book !== 'reminders' ? book : ''} flush={flush} onTrash={toTrash} /> : undefined}
      floating={!trash && !showing && <Button kind="main" icon="add" onClick={() => void open('new')}>New note</Button>}>
      <PageHeader title="Notes">
        <IconButton icon={settings.grid ? 'view_list' : 'grid_view'} label={settings.grid ? 'Show as a list' : 'Show as cards'} onClick={() => void change({ notes: { ...settings, grid: !settings.grid } })} />
        <IconButton icon="tune" label="Notes settings" onClick={() => setSheet('settings')} />
        <SettingsButton />
      </PageHeader>
      <SearchField placeholder="Search your notes" value={query} onChange={setQuery} />
      <div className="chips scroll note-filters">
        <Chip on={!book} onClick={() => setBook('')}>All</Chip>
        {books.map((one) => <Chip key={one.id} on={book === one.id} onClick={() => setBook(one.id)}>{one.name}</Chip>)}
        {notes?.some((note) => note.reminderAt && !note.deletedAt) && <Chip on={book === 'reminders'} onClick={() => setBook('reminders')}>Reminders</Chip>}
        <Chip onClick={() => go('bookmarks')}>Booknotes</Chip>
        <Chip on={trash} onClick={() => setBook(trash ? '' : 'trash')}>Trash</Chip>
        <Chip className="plus" aria-label="Notebooks" title="Notebooks" onClick={() => setSheet('notebooks')}><Icon name="folder" size={18} /></Chip>
      </div>
      {trash && shown.length > 0 && <div className="line"><p className="note grow">Notes stay here until you delete them.</p><Button kind="text" className="bad" onClick={() => setEmptying(true)}>Empty the trash</Button></div>}
      {notes && !shown.length ? (
        query ? <Empty title="No match" text={`Nothing in your notes says “${query}”.`} /> : trash ? <Empty title="The trash is empty" text="Notes you delete wait here, in case you change your mind." /> : <Empty title="Write something down" text="Ideas, essay plans, shopping lists. Notes save themselves as you type." action="New note" onAction={() => void open('new')} />
      ) : pinned.length && pinned.length < shown.length ? <><h2 className="note-part">Pinned</h2>{cards(pinned)}<h2 className="note-part">Others</h2>{cards(shown.filter((note) => !note.pinned))}</> : cards(shown)}
      {sheet === 'settings' && <NotesSettingsSheet onClose={() => setSheet(null)} />}
      {sheet === 'notebooks' && <Notebooks onClose={() => setSheet(null)} />}
      {emptying && <Confirm title="Empty the trash?" text={`${count(shown.length, 'note')} will be deleted for good.`} action="Delete" onClose={() => setEmptying(false)} onConfirm={() => void act(Promise.all(shown.map((note) => api.deletePersonalNote(note.id))))} />}
    </Screen>
  );
}
function NoteCard({ note, lines: preview, open, notebook, menu, onOpen, toBottom }: { note: PersonalNote; lines: number; open: boolean; notebook: string; menu: React.ReactNode; onOpen: () => void; toBottom: boolean }) {
  return (
    <article className={`card note-card ${note.color !== 'paper' ? 'tinted' : ''} ${open ? 'open' : ''}`} style={tint(note.color)}>
      <button type="button" className="note-open" aria-label={`Open ${note.title || 'note'}`} onClick={onOpen} />
      {(note.title || note.pinned) && <h3 className="book-title">{note.title}{note.pinned && <Icon name="push_pin_fill" size={16} className="quiet" />}</h3>}
      {preview > 0 && (note.isChecklist ? (
        <div className="note-preview">{lines(note.content, toBottom).slice(0, preview).map((one) => <span key={one.at} className={one.done ? 'done' : ''}><Icon name={one.done ? 'check_circle' : 'radio_button_unchecked'} size={17} />{one.text}</span>)}</div>
      ) : <div className="note-preview words" style={{ WebkitLineClamp: preview }}><Rich text={note.content.slice(0, 900)} /></div>)}
      <div className="note-foot small quiet"><span className="grow">{note.reminderAt ? <><Icon name="notifications" size={14} /> {when(note.reminderAt)}</> : ago(note.updatedAt)}{notebook && ` · ${notebook}`}</span><MenuButton label="Note options">{menu}</MenuButton></div>
    </article>
  );
}

const marks: [Parameters<typeof Icon>[0]['name'], string, string, string][] = [['format_bold', 'Bold', '**', 'b'], ['format_italic', 'Italic', '*', 'i'], ['format_underlined', 'Underline', '__', 'u'], ['format_ink_highlighter', 'Highlight', '==', 'h']];
function NoteEditor({ note, notebooks, startIn, flush, onTrash }: { note: PersonalNote | null; notebooks: { id: string; name: string }[]; startIn: string; flush: React.RefObject<() => Promise<unknown>>; onTrash: (note: PersonalNote) => void }) {
  const settings = useApp((s) => s.settings.notes);
  const [draft, setDraft] = useState<NoteInput>(() => (note ? inputOf(note) : { title: '', content: '', color: 'paper', pinned: false, isChecklist: settings.newChecklist, labelIds: startIn ? [startIn] : [], reminderAt: null }));
  const [state, setState] = useState<'saved' | 'saving' | 'failed' | ''>('');
  const [reading, setReading] = useState(false);
  const [sheet, setSheet] = useState<'reminder' | 'history' | 'notebooks' | null>(null);
  const [media, setMedia] = useState(0);
  const latest = useRef(draft);
  const saved = useRef(JSON.stringify(draft));
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  const queue = useRef<Promise<unknown>>(Promise.resolve());
  const area = useRef<HTMLTextAreaElement>(null);
  const save = useCallback(() => {
    clearTimeout(timer.current);
    queue.current = queue.current.then(async () => {
      const now = latest.current;
      const text = JSON.stringify(now);
      if (text === saved.current || (!now.title.trim() && !now.content.replace(/-\s*\[[ x]\]/gi, '').trim())) return;
      setState('saving');
      try {
        const done = await store(now);
        saved.current = JSON.stringify({ ...now, id: done.id });
        if (!now.id) { latest.current = { ...latest.current, id: done.id }; setDraft((old) => ({ ...old, id: done.id })); }
        setState('saved');
      } catch (reason) {
        setState('failed');
        fail(reason);
      }
    });
    return queue.current;
  }, []);
  const edit = (patch: Partial<NoteInput>) => {
    latest.current = { ...latest.current, ...patch };
    setDraft(latest.current);
    clearTimeout(timer.current);
    timer.current = setTimeout(() => void save(), 700);
  };
  // Leaving the note in any way saves it first.
  useEffect(() => {
    flush.current = save;
    const hide = () => void save();
    addEventListener('blur', hide);
    return () => { removeEventListener('blur', hide); flush.current = async () => {}; void save(); };
  }, [save, flush]);
  const close = () => void save().then(() => go('notes'));
  const wrap = (mark: string) => {
    const box = area.current;
    if (!box) return;
    const [from, to] = [box.selectionStart, box.selectionEnd];
    const inside = box.value.slice(from, to);
    const off = inside.startsWith(mark) && inside.endsWith(mark) && inside.length > mark.length * 2;
    box.focus();
    // insertText keeps the browser's own undo.
    document.execCommand('insertText', false, off ? inside.slice(mark.length, -mark.length) : `${mark}${inside}${mark}`);
    if (!inside) box.setSelectionRange(from + mark.length, from + mark.length);
  };
  const bullet = (sign: string) => {
    const box = area.current!;
    const start = box.value.lastIndexOf('\n', box.selectionStart - 1) + 1;
    const end = box.selectionEnd;
    box.focus();
    box.setSelectionRange(start, end);
    document.execCommand('insertText', false, box.value.slice(start, end).split('\n').map((line) => (line.startsWith(sign) ? line.slice(sign.length) : sign + line)).join('\n'));
  };
  const setChecklist = (isChecklist: boolean) => edit({ isChecklist, content: isChecklist ? draft.content.split('\n').filter((line) => line.trim()).map((line) => (TASK.test(line) ? line : `- [ ] ${line}`)).join('\n') : draft.content.split('\n').map((line) => line.replace(TASK, '')).join('\n') });
  const attach = async () => {
    await save();
    const id = latest.current.id;
    if (!id) return say('Write something first');
    try { if (await api.attachNoteMedia(id)) setMedia((now) => now + 1); } catch (reason) { fail(reason); }
  };
  const words = draft.content.trim() ? draft.content.trim().split(/\s+/).length : 0;
  return (
    <div className={`note-editor paper-${settings.paper} ${draft.color !== 'paper' ? 'tinted' : ''}`} style={{ ...tint(draft.color), '--note-size': `${16 * settings.fontScale}px`, '--note-line': settings.lineSpacing } as React.CSSProperties}
      onKeyDown={(event) => {
        if (event.key === 'Escape' && !document.querySelector('dialog[open], .menu')) { event.stopPropagation(); close(); }
        if (!event.ctrlKey || event.altKey) return;
        const mark = marks.find(([, , , key]) => key === event.key.toLowerCase());
        if (mark && !draft.isChecklist) { event.preventDefault(); wrap(mark[2]); }
        if (event.key.toLowerCase() === 's') { event.preventDefault(); void save(); }
      }}>
      <div className="pane-top">
        <IconButton icon="arrow_back" label="Close the note" onClick={close} />
        <span className="grow" />
        <IconButton icon={draft.pinned ? 'push_pin_fill' : 'push_pin'} label={draft.pinned ? 'Unpin' : 'Pin to the top'} on={draft.pinned} onClick={() => edit({ pinned: !draft.pinned })} />
        <IconButton icon="notifications" label="Reminder" on={!!draft.reminderAt} onClick={() => setSheet('reminder')} />
        {!draft.isChecklist && <IconButton icon={reading ? 'edit' : 'visibility'} label={reading ? 'Write' : 'Read'} on={reading} onClick={() => setReading(!reading)} />}
        <MenuButton label="More">
          <MenuItem icon={draft.isChecklist ? 'text_fields' : 'checklist'} onClick={() => setChecklist(!draft.isChecklist)}>{draft.isChecklist ? 'Turn into text' : 'Turn into a checklist'}</MenuItem>
          <MenuItem icon="folder" onClick={() => setSheet('notebooks')}>Notebooks</MenuItem>
          <MenuItem icon="attach_file" onClick={() => void attach()}>Attach a picture or sound</MenuItem>
          <hr />
          <MenuItem icon="volume_up" disabled={!words} onClick={() => void speakText(`${draft.title}. ${draft.content.replace(/[*_=~`#]|\[[ x]\]/gi, '')}`)}>Listen</MenuItem>
          <MenuItem icon="menu_book" disabled={!words} onClick={() => void save().then(() => adding(draft.title || 'Note', () => addText(draft.title || 'Note', draft.content, 'md'))).catch(fail)}>Read as a book</MenuItem>
          <MenuItem icon="content_copy" onClick={() => void navigator.clipboard.writeText([draft.title, draft.content].filter(Boolean).join('\n\n')).then(() => say('Copied'), fail)}>Copy</MenuItem>
          {draft.id && <MenuItem icon="history" onClick={() => void save().then(() => setSheet('history'))}>Earlier versions</MenuItem>}
          <hr />
          {draft.id && <MenuItem icon="delete" danger onClick={() => void save().then(() => onTrash({ ...draft, id: draft.id!, createdAt: 0, updatedAt: 0, deletedAt: null }))}>Move to the trash</MenuItem>}
        </MenuButton>
      </div>
      <input className="note-title" aria-label="Title" placeholder="Title" value={draft.title} maxLength={500} autoFocus={!note} onChange={(event) => edit({ title: event.target.value })} onKeyDown={(event) => { if (event.key === 'Enter') { event.preventDefault(); area.current?.focus(); } }} />
      {draft.isChecklist ? <Checklist content={draft.content} toBottom={settings.checkedToBottom} onChange={(content) => edit({ content })} />
        : reading ? <div className="note-body"><Rich text={draft.content} /></div>
        : <textarea ref={area} className="note-body" aria-label="Note" placeholder="Start writing" value={draft.content} maxLength={200_000} onChange={(event) => edit({ content: event.target.value })} />}
      {draft.id && <Attachments id={draft.id} version={media} />}
      <div className="note-tools">
        {!draft.isChecklist && !reading && <>{marks.map(([icon, name, mark, key]) => <IconButton key={name} icon={icon} label={`${name} (Ctrl+${key.toUpperCase()})`} size={21} onMouseDown={(event) => event.preventDefault()} onClick={() => wrap(mark)} />)}<IconButton icon="format_size" label="Heading" size={21} onClick={() => bullet('# ')} /><IconButton icon="format_list_bulleted" label="List" size={21} onClick={() => bullet('- ')} /><IconButton icon="format_quote" label="Quotation" size={21} onClick={() => bullet('> ')} /></>}
        <MenuButton icon="palette" label="Colour" up>
          <div className="note-colours">{noteColours.map(([id, name, colour]) => <button type="button" key={id} aria-label={name} title={name} aria-pressed={draft.color === id} style={{ background: colour || 'var(--card-solid)' }} onClick={() => edit({ color: id })}>{draft.color === id && <Icon name="check" size={18} />}</button>)}</div>
        </MenuButton>
        <span className="grow" />
        <span className="small quiet" role="status">{state === 'saving' ? 'Saving' : state === 'failed' ? 'Not saved' : state === 'saved' ? 'Saved' : ''}{state && ' · '}{count(words, 'word')}</span>
      </div>
      {sheet === 'reminder' && <Reminder at={draft.reminderAt ?? null} onSet={(reminderAt) => { edit({ reminderAt }); void save(); setSheet(null); }} onClose={() => setSheet(null)} />}
      {sheet === 'history' && draft.id && <History id={draft.id} onRestore={(old) => { edit({ title: old.note.title, content: old.note.content, isChecklist: old.note.isChecklist, color: old.note.color }); setSheet(null); say('Earlier version restored'); }} onClose={() => setSheet(null)} />}
      {sheet === 'notebooks' && <Sheet title="Notebooks" onClose={() => setSheet(null)} footer={<Button kind="main" onClick={() => setSheet(null)}>Done</Button>}>
        {notebooks.length ? <div className="chips">{notebooks.map((one) => <Chip key={one.id} on={draft.labelIds.includes(one.id)} onClick={() => edit({ labelIds: draft.labelIds.includes(one.id) ? draft.labelIds.filter((id) => id !== one.id) : [...draft.labelIds, one.id].slice(0, 20) })}>{one.name}</Chip>)}</div> : <p className="quiet">You have no notebooks yet.</p>}
        <NewNotebook />
      </Sheet>}
    </div>
  );
}
function Checklist({ content, toBottom, onChange }: { content: string; toBottom: boolean; onChange: (content: string) => void }) {
  const items = content.split('\n').filter((line, at, all) => line.trim() || all.length === 1).map((line) => ({ done: /x/i.test(TASK.exec(line)?.[1] ?? ''), text: line.replace(TASK, '') }));
  const box = useRef<HTMLDivElement>(null);
  const focus = useRef<number | null>(null);
  useEffect(() => { if (focus.current !== null) { box.current?.querySelector<HTMLInputElement>(`[data-item="${focus.current}"]`)?.focus(); focus.current = null; } });
  const put = (next: typeof items) => onChange(next.map((one) => `- [${one.done ? 'x' : ' '}] ${one.text}`).join('\n'));
  const order = items.map((one, at) => ({ ...one, at }));
  const shown = toBottom ? [...order.filter((one) => !one.done), ...order.filter((one) => one.done)] : order;
  return (
    <div ref={box} className="note-body checklist">
      {shown.map(({ done, text, at }) => (
        <div key={at} className={done ? 'done' : ''}>
          <button type="button" role="checkbox" aria-checked={done} aria-label={text || 'Item'} onClick={() => put(items.map((one, n) => (n === at ? { ...one, done: !done } : one)))}><Icon name={done ? 'check_circle' : 'radio_button_unchecked'} size={22} /></button>
          <input data-item={at} value={text} aria-label={`Item ${at + 1}`} onChange={(event) => put(items.map((one, n) => (n === at ? { ...one, text: event.target.value } : one)))}
            onKeyDown={(event) => {
              if (event.key === 'Enter') { event.preventDefault(); const from = event.currentTarget.selectionStart ?? text.length; focus.current = at + 1; put([...items.slice(0, at), { done, text: text.slice(0, from) }, { done: false, text: text.slice(from) }, ...items.slice(at + 1)]); }
              if (event.key === 'Backspace' && !text && items.length > 1) { event.preventDefault(); focus.current = Math.max(0, at - 1); put(items.filter((_, n) => n !== at)); }
            }} />
          <IconButton icon="close" size={18} label="Remove this item" onClick={() => put(items.filter((_, n) => n !== at))} />
        </div>
      ))}
      <Button kind="text" icon="add" onClick={() => { focus.current = items.length; put([...items, { done: false, text: '' }]); }}>Add an item</Button>
    </div>
  );
}
function Attachments({ id, version }: { id: string; version: number }) {
  const [again, setAgain] = useState(0);
  const items = useLoaded(async () => Promise.all((await api.noteMedia(id)).map(async (one) => ({ ...one, url: await blobUrl(await api.noteMediaUrl(one.id)) }))), [id, version, again]);
  useEffect(() => () => items?.forEach((one) => URL.revokeObjectURL(one.url)), [items]);
  const [removing, setRemoving] = useState<NoteMedia | null>(null);
  if (!items?.length) return null;
  return (
    <div className="attachments">
      {items.map((one) => (
        <figure key={one.id}>{one.mime.startsWith('image/') ? <img src={one.url} alt={one.name} /> : <audio controls src={one.url} />}<figcaption className="small quiet"><span className="grow">{one.name}</span><IconButton icon="delete" size={18} label={`Remove ${one.name}`} onClick={() => setRemoving(one)} /></figcaption></figure>
      ))}
      {removing && <Confirm title="Remove this attachment?" text={`“${removing.name}” will be deleted from this note. The file you added it from stays.`} action="Remove" onClose={() => setRemoving(null)} onConfirm={() => void api.deleteNoteMedia(removing.id).then(() => setAgain(again + 1), fail)} />}
    </div>
  );
}
const blobUrl = async (data: string) => {
  const match = /^data:(image\/(?:jpeg|png)|audio\/(?:wav|mpeg|ogg));base64,([A-Za-z0-9+/=]+)$/.exec(data);
  if (!match) throw new Error('This attachment cannot be shown.');
  return URL.createObjectURL(new Blob([Uint8Array.from(atob(match[2]), (letter) => letter.charCodeAt(0))], { type: match[1] }));
};
const local = (time: number) => { const date = new Date(time - new Date(time).getTimezoneOffset() * 60_000); return date.toISOString().slice(0, 16); };
function Reminder({ at, onSet, onClose }: { at: number | null; onSet: (at: number | null) => void; onClose: () => void }) {
  const day = (days: number, hour: number) => { const date = new Date(); date.setDate(date.getDate() + days); date.setHours(hour, 0, 0, 0); return date.getTime(); };
  const [value, setValue] = useState(local(at ?? day(1, 9)));
  const time = new Date(value).getTime();
  const quick: [string, number][] = [['This evening', day(0, 19)], ['Tomorrow morning', day(1, 9)], ['Next week', day(7, 9)]];
  return (
    <Sheet title="Reminder" onClose={onClose} footer={<>{at && <Button onClick={() => onSet(null)}>Remove</Button>}<Button kind="main" disabled={!(time > Date.now())} onClick={() => onSet(time)}>Set</Button></>}>
      <div className="chips">{quick.filter(([, one]) => one > Date.now()).map(([name, one]) => <Chip key={name} onClick={() => onSet(one)}>{name}</Chip>)}</div>
      <Field label="Day and time" type="datetime-local" value={value} min={local(Date.now())} onChange={(event) => setValue(event.target.value)} />
      <p className="note">Vern shows the reminder while it is open, also when its window is behind others.</p>
    </Sheet>
  );
}
function History({ id, onRestore, onClose }: { id: string; onRestore: (old: NoteRevision) => void; onClose: () => void }) {
  const all = useLoaded(() => api.noteRevisions(id), [id]);
  return <Sheet title="Earlier versions" onClose={onClose}>{all && !all.length ? <p className="quiet">Vern keeps the last 30 versions of a note as you change it. This one has only this version so far.</p> : <Group>{all?.map((one) => <Row key={one.id} title={one.note.title || one.note.content.slice(0, 60) || 'Empty note'} detail={`${when(one.note.updatedAt)} · ${one.note.content.slice(0, 120)}`} end={<Icon name="undo" />} onClick={() => onRestore(one)} />)}</Group>}</Sheet>;
}
function NewNotebook() {
  const [name, setName] = useState('');
  const add = async () => { try { await api.saveNotebook(null, name.trim()); setName(''); notesChanged(); } catch (reason) { fail(reason); } };
  return <form className="inline" onSubmit={(event) => { event.preventDefault(); if (name.trim()) void add(); }}><Field label="New notebook" value={name} maxLength={200} onChange={(event) => setName(event.target.value)} /><Button type="submit" disabled={!name.trim()}>Create</Button></form>;
}
function Notebooks({ onClose }: { onClose: () => void }) {
  const version = useApp((s) => s.notesVersion);
  const all = useLoaded(() => api.notebooks(), [version]) ?? [];
  const [names, setNames] = useState<Record<string, string>>({});
  const [removing, setRemoving] = useState<{ id: string; name: string } | null>(null);
  const rename = async (id: string, old: string) => { const name = names[id]?.trim(); if (!name || name === old) return; try { await api.saveNotebook(id, name); notesChanged(); } catch (reason) { fail(reason); } };
  return (
    <Sheet title="Notebooks" onClose={onClose}>
      {all.map((one) => <div key={one.id} className="inline"><Field label="Name" value={names[one.id] ?? one.name} maxLength={200} onChange={(event) => setNames({ ...names, [one.id]: event.target.value })} onBlur={() => void rename(one.id, one.name)} /><IconButton icon="delete" label={`Delete ${one.name}`} onClick={() => setRemoving(one)} /></div>)}
      <NewNotebook />
      {removing && <Confirm title={`Delete “${removing.name}”?`} text="The notes in it are kept." action="Delete" onClose={() => setRemoving(null)} onConfirm={() => void api.deleteNotebook(removing.id).then(notesChanged, fail)} />}
    </Sheet>
  );
}
export function NotesOptions() {
  const settings = useApp((s) => s.settings.notes);
  const set = (patch: Partial<NotesSettings>) => void change({ notes: { ...app().settings.notes, ...patch } });
  return (
    <>
      <h3>Show as</h3>
      <Segments label="Show as" value={settings.grid ? 'grid' : 'list'} onChange={(value) => set({ grid: value === 'grid' })} options={[['grid', 'Cards'], ['list', 'List']]} />
      <h3>Order</h3>
      <Chips label="Order" value={settings.sort} onChange={(sort) => set({ sort })} options={[['updated', 'Last edited'], ['created', 'Newest'], ['title', 'Title']]} />
      <h3>Previews</h3>
      <Chips label="Previews" value={String(settings.previewLines)} onChange={(value) => set({ previewLines: Number(value) })} options={[['0', 'Hidden'], ['2', 'Short'], ['5', 'Standard'], ['10', 'Long']]} />
      <h3>Paper</h3>
      <Chips label="Paper" value={settings.paper} onChange={(paper) => set({ paper })} options={[['blank', 'Blank'], ['ruled', 'Ruled'], ['grid', 'Grid'], ['dots', 'Dots']]} />
      <div className="card group">
        <Slider label="Text size" value={settings.fontScale} min={0.85} max={1.5} step={0.05} show={(value) => `${Math.round(value * 100)}%`} onChange={(fontScale) => set({ fontScale })} />
        <Slider label="Line spacing" value={settings.lineSpacing} min={1} max={2} step={0.1} show={(value) => value.toFixed(1)} onChange={(lineSpacing) => set({ lineSpacing })} />
      </div>
      <div className="card group">
        <SwitchRow title="New notes are checklists" checked={settings.newChecklist} onChange={(newChecklist) => set({ newChecklist })} />
        <SwitchRow title="Completed items at the bottom" checked={settings.checkedToBottom} onChange={(checkedToBottom) => set({ checkedToBottom })} />
      </div>
    </>
  );
}
const NotesSettingsSheet = ({ onClose }: { onClose: () => void }) => <Sheet title="Notes settings" onClose={onClose}><NotesOptions /></Sheet>;
