import { useEffect, useState } from 'react';
import { api, type PairingCode } from '../api';
import { ago } from '../app/format';
import { fail, go, refreshBooks, refreshLists, notesChanged, say, useApp } from '../app/store';
import { syncReady } from '../app/sync';
import { useLoaded } from '../app/use-loaded';
import { Button, Confirm, Group, Icon, Row, Section } from '../kit/kit';

const kinds: Record<string, string> = { book: 'Book', mark: 'Mark', booknote: 'Book note', card: 'Card', quiz: 'Quiz', note: 'Note', notebook: 'Notebook', list: 'Collection', word: 'Word', session: 'Reading time' };

/** The code as a picture. It stays dark on white in every theme, which is what a camera reads best. */
function CodePicture({ rows }: { rows: string[] }) {
  const size = rows.length + 8;
  const dark = rows.flatMap((row, y) => [...row].map((one, x) => (one === '1' ? `M${x + 4} ${y + 4}h1v1h-1z` : ''))).join('');
  return (
    <svg className="code-picture" viewBox={`0 0 ${size} ${size}`} shapeRendering="crispEdges" role="img" aria-label="Code for your phone to scan">
      <rect width={size} height={size} fill="#fff" />
      <path d={dark} fill="#000" />
    </svg>
  );
}
function Pairing({ code, onEnd }: { code: PairingCode; onEnd: () => void }) {
  useEffect(() => {
    const over = setTimeout(onEnd, Math.max(0, code.until - Date.now()));
    return () => clearTimeout(over);
  }, [code, onEnd]);
  return (
    <div className="card pairing">
      <CodePicture rows={code.picture} />
      <div>
        <ol>
          <li>Open Vern on your phone.</li>
          <li>Go to Settings, Backup &amp; sync, then Vern on your PC.</li>
          <li>Scan this picture, or type the code.</li>
        </ol>
        <output className="pairing-code" aria-label="Code">{code.code.match(/.{1,4}/g)!.join(' ')}</output>
        <p className="quiet small">It works once, until {new Date(code.until).toLocaleTimeString(undefined, { hour: '2-digit', minute: '2-digit' })}.</p>
        <Button onClick={onEnd}>Cancel</Button>
      </div>
    </div>
  );
}
export function PhoneSettings() {
  const version = useApp((s) => s.syncVersion);
  const [again, setAgain] = useState(0);
  const status = useLoaded(() => api.syncStatus(), [version, again]);
  const [code, setCode] = useState<PairingCode | null>(null);
  const [removing, setRemoving] = useState<string | null>(null);
  const [showGone, setShowGone] = useState(false);
  const devices = status?.devices ?? [];
  const gone = status?.gone ?? [];
  const [paired] = devices;
  const [ended] = useState(() => () => { setCode(null); void api.stopPairing().catch(fail); });
  // The code is of no use any more once a phone has used it, or this page was left.
  useEffect(() => { if (paired) setCode(null); }, [paired?.id]);
  useEffect(() => () => void api.stopPairing().catch(() => {}), []);
  if (!status) return null;
  const putBack = async (key: string) => {
    try {
      await api.restoreSyncRemoved(key);
      await Promise.all([refreshBooks(), refreshLists()]);
      notesChanged();
      setAgain((n) => n + 1);
      say('Put back');
    } catch (reason) { fail(reason); }
  };
  return (
    <>
      {!syncReady ? (
        <div className="card stack phone-start">
          <p className="book-title">Coming in a later update</p>
          <p>Sync between Vern on your phone and on this PC is not ready yet. Until then you can move your library with a backup file.</p>
          <Button kind="main" onClick={() => go('settings', { tab: 'backup' })}>Open Backup</Button>
        </div>
      ) : paired ? (
        <div className="card backup-state">
          <Icon name="check_circle" size={34} />
          <div className="grow"><p className="book-title">{paired.name}</p><p className="quiet small">{paired.lastAt ? `Last synced ${ago(paired.lastAt)}` : 'Not synced yet. Finish on your phone.'}</p></div>
          <Button onClick={() => setRemoving(paired.id)}>Stop syncing</Button>
        </div>
      ) : code ? (
        <Pairing code={code} onEnd={ended} />
      ) : (
        <div className="card stack phone-start">
          <p className="book-title">Read on from one device to the other</p>
          <p>Your place, marks, notes, cards, quizzes and collections are joined on both. Look, sound and AI keys stay separate.</p>
          <Button kind="main" onClick={() => void api.startPairing().then(setCode, fail)}>Show the code</Button>
        </div>
      )}
      {syncReady && <Section title="How it works">
        <ul className="plain">
          {paired && <li>Your phone starts the sync when you open Vern there, close a book or press Sync now. Keep Vern open on this PC.</li>}
          <li>Everything goes straight between your phone and this PC over your own Wi-Fi, locked with a key only the two of them have.</li>
          <li>If Windows asks about Vern, choose Allow access.</li>
          <li>Campus and hotel Wi-Fi often keeps devices apart. Connecting this PC to your phone’s hotspot works there.</li>
          <li>Pictures and recordings in notes stay on the device you added them on.</li>
        </ul>
      </Section>}
      {gone.length > 0 && (
        <Section title="Removed by sync" note="Kept for 30 days." action={gone.length > 5 ? (showGone ? 'Show fewer' : `Show all ${gone.length}`) : undefined} onAction={() => setShowGone(!showGone)}>
          <Group>{(showGone ? gone : gone.slice(0, 5)).map((one) => <Row key={one.key} title={one.text || kinds[one.kind] || 'Item'} detail={`${kinds[one.kind] ?? 'Item'} · ${ago(one.at)}`} end={<Button kind="text" onClick={() => void putBack(one.key)}>Put back</Button>} />)}</Group>
        </Section>
      )}
      {removing && <Confirm title="Stop syncing with this phone?" text="What was joined stays on both devices. To sync again, show a new code." action="Stop syncing" onClose={() => setRemoving(null)} onConfirm={() => void api.removeSyncDevice(removing).then(() => setAgain((n) => n + 1), fail)} />}
    </>
  );
}
