// What goes on behind the pages: counting reading time, reminders, the weekly backup and the media keys.
import { useEffect, useMemo } from 'react';
import { api, native } from '../api';
import { registerMediaSessionHandlers, setupAudioOutputSafety, updateMediaMetadata, updatePlaybackState } from '../media-session';
import { useReadingActivity } from '../reading-activity';
import type { PersonalNote } from '../types';
import { play, player, skip, stop, toggle, usePlayer } from './player';
import { app, fail, go, refreshActivity, refreshVoices, say, useApp, useBook } from './store';

const every = (time: number, work: () => void) => {
  work();
  const timer = setInterval(work, time);
  return () => clearInterval(timer);
};
const told = new Set<string>();
/** Shows a reminder once; the note keeps its date until the reader changes it. */
async function remind() {
  const seen: Record<string, 1> = JSON.parse(localStorage.getItem('vern-reminded') ?? '{}');
  const due = (await api.personalNotes()).filter((note: PersonalNote) => !note.deletedAt && note.reminderAt && note.reminderAt <= Date.now());
  for (const note of due) {
    const key = `${note.id}:${note.reminderAt}`;
    if (seen[key] || told.has(key)) continue;
    told.add(key);
    const title = note.title || note.content.slice(0, 60) || 'Note';
    const open = () => go('notes', { id: note.id });
    say(`Reminder: ${title}`, { action: 'Open', onAction: open });
    if (typeof Notification !== 'undefined' && Notification.permission === 'granted') new Notification(title, { body: note.content.slice(0, 120) }).onclick = () => { window.focus(); open(); };
  }
  localStorage.setItem('vern-reminded', JSON.stringify(Object.fromEntries(due.map((note) => [`${note.id}:${note.reminderAt}`, 1]))));
}

export function useBackground() {
  const ready = useApp((s) => s.ready);
  const page = useApp((s) => s.route.page);
  const shown = useBook(useApp((s) => (page === 'read' || page === 'speed' ? s.route.id : undefined)));
  const bookId = usePlayer((s) => s.bookId);
  const playing = usePlayer((s) => s.playing);
  // Time counts while the voice is heard, not while it is being prepared.
  const spoken = usePlayer((s) => s.spoken);
  const heard = useBook(bookId ?? undefined);
  const reader = useMemo(() => (shown ? { bookId: shown.id, position: shown.position } : null), [shown?.id, shown?.position]);  
  const audio = useMemo(() => (playing && spoken !== null && bookId ? { bookId, position: spoken } : null), [playing, spoken, bookId]);
  useReadingActivity(reader, audio, playing, fail);

  const opened = shown?.id;
  useEffect(() => {
    if (native && ready && opened) void api.recordReadingOpen(opened).catch(fail);
  }, [ready, opened]);
  useEffect(() => {
    if (native && ready && playing && bookId && bookId !== opened) void api.recordReadingOpen(bookId).catch(fail);
     
  }, [ready, playing, bookId]);
  useEffect(() => {
    if (native && ready) return every(60_000, () => void refreshActivity().catch(() => {}));
  }, [ready, page]);
  useEffect(() => {
    if (native && ready) return every(30_000, () => void remind().catch(() => {}));
  }, [ready]);
  const weekly = useApp((s) => s.settings.autoBackupWeekly);
  useEffect(() => {
    if (native && ready && weekly) return every(3_600_000, () => void api.checkAutoBackupDue().catch((reason) => fail(`The weekly backup did not work: ${String(reason)}`)));
  }, [ready, weekly]);
  const loading = useApp((s) => s.voices.some((voice) => ['downloading', 'queued', 'validating', 'cancelling'].includes(voice.state)));
  useEffect(() => {
    if (loading) return every(1000, () => void refreshVoices().catch(() => {}));
  }, [loading]);

  const [title, author, cover] = [heard?.title, heard?.author, heard?.cover];
  useEffect(() => {
    updateMediaMetadata(title ? { title, artist: author || 'Vern', artwork: cover ? [{ src: cover }] : undefined } : null);
  }, [title, author, cover]);
  useEffect(() => updatePlaybackState(!bookId ? 'none' : playing ? 'playing' : 'paused'), [bookId, playing]);
  useEffect(() => {
    const keys = registerMediaSessionHandlers({
      onPlay: () => { const id = player().bookId; if (id) void play(id); else toggle(); },
      onPause: () => void stop(),
      onStop: () => void stop(),
      onPreviousTrack: () => skip(-1),
      onNextTrack: () => skip(1),
    });
    const device = setupAudioOutputSafety(() => player().playing, () => {
      if (!app().settings.pauseOnDeviceDisconnect) return;
      void stop();
      say('Paused: the sound device was disconnected');
    });
    return () => { keys(); device(); };
  }, []);
}
