import { useEffect, useRef, useState } from 'react';
import { api } from '../api';
import { ago, count } from '../app/format';
import { stop } from '../app/player';
import { change, fail, findCovers, load, savesDone, say, useApp } from '../app/store';
import { useLoaded } from '../app/use-loaded';
import { inspectBackup } from '../backup-conversion';
import { Button, Confirm, Group, Icon, MenuButton, MenuItem, Row, Section, Select, Sheet, SwitchRow } from '../kit/kit';
import type { BackupPreview } from '../types';

export const size = (bytes: number) => (bytes < 1024 ? `${bytes} B` : bytes < 1048576 ? `${Math.round(bytes / 1024)} KB` : bytes < 1073741824 ? `${(bytes / 1048576).toFixed(1)} MB` : `${(bytes / 1073741824).toFixed(2)} GB`);
const things: [keyof BackupPreview, string, string?][] = [
  ['books', 'book'], ['sourceFiles', 'original file'], ['highlights', 'highlight'], ['annotations', 'book note or bookmark', 'book notes and bookmarks'], ['notes', 'note'], ['notebooks', 'notebook'], ['noteMedia', 'attachment'], ['flashcards', 'flashcard'],
  ['quizzes', 'quiz', 'quizzes'], ['readingLists', 'collection'], ['sessions', 'reading session'], ['legacyDays', 'earlier reading day'], ['vocabulary', 'word'], ['pronunciationRules', 'pronunciation rule'],
];
export function BackupSettings() {
  const weekly = useApp((s) => s.settings.autoBackupWeekly);
  const books = useApp((s) => s.books);
  const [again, setAgain] = useState(0);
  const auto = useLoaded(() => api.listAutoBackups(), [again]);
  const kept = useLoaded(() => api.androidImports(), [again]) ?? [];
  const [busy, setBusy] = useState('');
  const [preview, setPreview] = useState<BackupPreview | null>(null);
  const [withSettings, setWithSettings] = useState(false);
  const [deleting, setDeleting] = useState('');
  const [bookId, setBookId] = useState('');
  const conversion = useRef<AbortController | null>(null);
  useEffect(() => () => conversion.current?.abort(), []);
  // A backup that was looked at and not restored is let go.
  const token = useRef('');
  useEffect(() => () => { if (token.current) void api.discardBackup(token.current).catch(() => {}); }, []);
  const show = (next: BackupPreview | null) => { token.current = next?.token ?? ''; setWithSettings(false); setPreview(next); };
  const run = async (what: string, work: () => Promise<string | void>) => {
    setBusy(what);
    try {
      await stop();
      await savesDone();
      const text = await work();
      if (text) say(text);
    } catch (reason) { fail(reason); } finally { setBusy(''); setAgain((now) => now + 1); }
  };
  const restore = () => run('Restoring', async () => {
    try {
      token.current = '';
      await api.restoreBackup(preview!.token, withSettings);
      await load();
      void findCovers();
      return 'Backup added to your library';
    } finally { setPreview(null); }
  });
  const files = Array.isArray(auto?.files) ? auto.files : [];
  const last = files[0];
  const old = !!last && Date.now() - last.modifiedAt > 14 * 86_400_000;
  const state = auto?.lastStatus === 'failed' ? 'The last backup didn’t work' : !last ? 'No backup yet' : old ? 'Your last backup is old' : 'Backed up on this PC';
  return (
    <>
      <div className={`card backup-state ${!last || old || auto?.lastStatus === 'failed' ? 'warn' : ''}`}>
        <Icon name={!last || old || auto?.lastStatus === 'failed' ? 'warning' : 'check_circle'} size={34} />
        <div className="grow"><p className="book-title">{state}</p><p className="quiet small">{last ? `Last backup: ${ago(last.modifiedAt)}, ${size(last.size)}` : 'Back up now so your books and notes are safe.'}</p></div>
        <Button kind="main" disabled={!!busy} onClick={() => void run('Backing up', async () => { await api.runAutoBackup(); return 'Backed up on this PC'; })}>Back up now</Button>
      </div>
      {busy && <p className="line" role="status"><span className="spinner" /> {busy}{conversion.current && <Button kind="text" onClick={() => conversion.current?.abort()}>Cancel</Button>}</p>}
      <Group>
        <SwitchRow title="Every week, by itself" detail="Keeps the last 4 on this PC, without the original files" checked={weekly} onChange={(autoBackupWeekly) => void change({ autoBackupWeekly })} />
        {files.map((one) => <Row key={one.name} title={new Date(`${one.date}T12:00`).toLocaleDateString(undefined, { day: 'numeric', month: 'long', year: 'numeric' })} detail={size(one.size)} end={<MenuButton label={`Backup of ${one.date}`}><MenuItem icon="undo" onClick={() => void run('Opening the backup', async () => show(await api.previewAutoBackup(one.name)))}>Restore</MenuItem><MenuItem icon="file_export" onClick={() => void run('Saving', async () => ((await api.exportAutoBackup(one.name)) ? 'Copy saved' : undefined))}>Save a copy</MenuItem></MenuButton>} />)}
      </Group>
      <Section title="Save or restore" note="If you remove Vern, the backups above can go with it. A saved copy stays.">
        <Group>
          <Row icon="cloud_upload" hue="blue" title="Save everything to a file" detail="Books, original files, notes, cards, progress and settings" disabled={!!busy} onClick={() => void run('Saving', async () => ((await api.exportBackup()) ? 'Backup saved' : undefined))} />
          <Row icon="cloud_download" hue="teal" title="Restore a backup file" detail="From this PC or from Vern on Android" disabled={!!busy} onClick={() => void run('Reading the backup', async () => {
            const controller = new AbortController();
            conversion.current = controller;
            try { show(await inspectBackup(controller.signal, (done, total) => setBusy(`Preparing the books: ${done} of ${total}`))); } finally { conversion.current = null; }
          })} />
          <Row icon="sync" hue="pink" title="Take this library to your phone" detail="Makes a file that Vern on Android can restore" disabled={!!busy} onClick={() => void run('Saving', async () => ((await api.exportAndroidSyncPack()) ? 'Saved. Open it in Vern on your phone under Backup & sync.' : undefined))} />
        </Group>
      </Section>
      {books.length > 0 && <Section title="One book">
        <div className="card stack"><Select label="Book" value={bookId} onChange={setBookId} options={[['', 'Choose a book'], ...books.map((book) => [book.id, book.title] as [string, string])]} />
          <div className="inline wrap">{(['text', 'notes'] as const).map((kind) => <Button key={kind} disabled={!!busy || !bookId} onClick={() => void run('Saving', async () => ((await api.exportBook(bookId, kind)) ? 'Saved' : undefined))}>{kind === 'text' ? 'Save its text' : 'Save its notes and highlights'}</Button>)}</div></div>
      </Section>}
      {kept.length > 0 && <Section title="Backups from your phone" note="Vern keeps the file you restored from, with everything in it."><Group>{kept.map((one) => <Row key={one.id} title={one.createdAt ? new Date(one.createdAt).toLocaleDateString(undefined, { day: 'numeric', month: 'long', year: 'numeric' }) : 'Android backup'} detail={`${count(one.readings, 'book')} · ${count(one.assets, 'file')}`} end={<MenuButton label="Options"><MenuItem icon="file_export" onClick={() => void run('Saving', async () => ((await api.exportAndroidImport(one.id)) ? 'Copy saved' : undefined))}>Save a copy</MenuItem><MenuItem icon="delete" danger onClick={() => setDeleting(one.id)}>Delete</MenuItem></MenuButton>} />)}</Group></Section>}
      {preview && (
        <Sheet title="Restore this backup?" onClose={() => { if (busy) return; void api.discardBackup(preview.token).catch(() => {}); show(null); }} footer={<Button kind="main" disabled={!!busy} onClick={() => void restore()}>{busy ? 'Restoring' : 'Add to my library'}</Button>}>
          <ul className="things">{things.filter(([key]) => preview[key]).map(([key, one, many]) => <li key={key}>{count(preview[key] as number, one, many)}</li>)}</ul>
          {preview.warnings?.map((text) => <p key={text} className="note">{text}</p>)}
          <Group><SwitchRow title="Use its voice and look settings" checked={withSettings} onChange={setWithSettings} /></Group>
          <p className="note">Nothing on this PC is deleted. What is already here keeps its text, place and dates.</p>
        </Sheet>
      )}
      {deleting && <Confirm title="Delete this phone backup?" text="The books and notes that came from it stay. The file itself goes, with anything in it Vern on PC does not show." action="Delete" onClose={() => setDeleting('')} onConfirm={() => void run('Deleting', () => api.deleteAndroidImport(deleting))} />}
    </>
  );
}
