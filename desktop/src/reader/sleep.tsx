import { useEffect, useState } from 'react';
import { player, sleepIn, usePlayer, type PlayerState } from '../app/player';
import { openText, say } from '../app/store';
import { useLoaded } from '../app/use-loaded';
import { Button, Chip, Field, Sheet } from '../kit/kit';

export const sleepText = (s: PlayerState) =>
  s.sleepAtSection ? 'end of section' : s.sleepAt ? new Date(s.sleepAt).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' }) : '';
export function SleepSheet({ bookId, onClose }: { bookId: string; onClose: () => void }) {
  const at = usePlayer((s) => s.sleepAt);
  const section = usePlayer((s) => s.sleepAtSection);
  const [own, setOwn] = useState('');
  const [now, setNow] = useState(Date.now());
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, []);
  const sections = useLoaded(async () => (await openText(bookId)).layout.toc.length, [bookId]);
  const start = (minutes: number) => {
    sleepIn(minutes);
    say(`Vern stops in ${minutes} min`);
    onClose();
  };
  const left = at ? Math.max(0, Math.round((at - now) / 1000)) : 0;
  const custom = Math.round(Number(own));
  return (
    <Sheet title="Sleep timer" onClose={onClose} footer={(at || section) && <Button onClick={() => { sleepIn(null); onClose(); }}>Turn off</Button>}>
      <p className="quiet">{at ? `Stops in ${Math.floor(left / 60)}:${String(left % 60).padStart(2, '0')}` : section ? 'Stops at the end of this section' : player().playing ? 'Vern stops reading aloud when the time is over.' : 'The time starts now. Vern stops reading aloud when it is over.'}</p>
      <h3>Countdown</h3>
      <div className="chips">{[5, 10, 15, 30, 45, 60, 90].map((minutes) => <Chip key={minutes} onClick={() => start(minutes)}>{minutes} min</Chip>)}</div>
      <form className="inline" onSubmit={(event) => { event.preventDefault(); if (custom >= 1 && custom <= 720) start(custom); }}>
        <Field label="Minutes (1 to 720)" inputMode="numeric" value={own} onChange={(event) => setOwn(event.target.value)} />
        <Button type="submit" disabled={!(custom >= 1 && custom <= 720)}>Start</Button>
      </form>
      {!!sections && <Chip on={section} onClick={() => { sleepIn(null, !section); onClose(); }}>End of section</Chip>}
    </Sheet>
  );
}
