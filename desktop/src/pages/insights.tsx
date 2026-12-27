import { useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import { read } from '../app/books';
import { addDays, ago, count, dayKey, dayMinutes, daysByDate, progressOf, span, streaks, through, weekStart } from '../app/format';
import { Flame } from '../app/rhythm';
import { Screen } from '../app/shell';
import { app, change, changeUi, fail, go, place, refreshActivity, say, useApp } from '../app/store';
import { useLoaded } from '../app/use-loaded';
import { Cover } from '../kit/cover';
import { Button, Chip, Confirm, Empty, Field, Group, IconButton, MenuButton, MenuItem, PageHeader, Progress, Row, SearchField, Section, Segments, Select, Sheet, Slider, Tabs } from '../kit/kit';
import type { ReadingSession, Ui } from '../types';
import { GoalSheet } from './home';
import './insights.css';

const minutesIn = (one: ReadingSession) => (one.excluded ? 0 : (one.correctedMs ?? one.measuredMs)) / 60_000;
const dateOf = (key: string) => new Date(`${key}T12:00`);
const time = (at: number) => new Date(at).toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' });
export function dayTitle(key: string) {
  const today = new Date();
  if (key === dayKey(today)) return 'Today';
  if (key === dayKey(addDays(today, -1))) return 'Yesterday';
  return dateOf(key).toLocaleDateString(undefined, { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric' });
}
type Range = 'week' | 'month' | 'year';
/** The first day of a period and the first day after it. */
export function period(range: Range, back: number, today = new Date()): [Date, Date] {
  if (range === 'week') { const from = addDays(weekStart(today), -7 * back); return [from, addDays(from, 7)]; }
  if (range === 'month') return [new Date(today.getFullYear(), today.getMonth() - back, 1), new Date(today.getFullYear(), today.getMonth() - back + 1, 1)];
  return [new Date(today.getFullYear() - back, 0, 1), new Date(today.getFullYear() - back + 1, 0, 1)];
}
function daysIn([from, to]: [Date, Date]) {
  const all: Date[] = [];
  for (let date = from; date < to; date = addDays(date, 1)) all.push(date);
  return all;
}
const tabs = [['overview', 'Overview'], ['books', 'Books'], ['history', 'Sessions'], ['opened', 'Opened']] as const;
type Tab = (typeof tabs)[number][0];

export function Insights() {
  const tab = useApp((s) => (tabs.some(([id]) => id === s.route.tab) ? (s.route.tab as Tab) : 'overview'));
  const activity = useApp((s) => s.activity);
  useEffect(() => {
    void refreshActivity().catch(fail);
    const timer = setInterval(() => void refreshActivity().catch(() => {}), 30_000);
    return () => clearInterval(timer);
  }, []);
  return (
    <Screen className="insights">
      <PageHeader title="Reading Insights" onBack={() => go('home')} />
      <Tabs options={tabs} value={tab} onChange={(next) => go('insights', { tab: next, replace: true })} />
      {activity && (tab === 'overview' ? <Overview /> : tab === 'books' ? <Books /> : tab === 'history' ? <Sessions /> : <Opened />)}
    </Screen>
  );
}

function Overview() {
  const activity = useApp((s) => s.activity)!;
  const books = useApp((s) => s.books);
  const goal = useApp((s) => s.settings.dailyGoalMinutes);
  const rest = useApp((s) => s.ui.restDay);
  const [range, setRange] = useState<Range>('week');
  const [back, setBack] = useState(0);
  const [sheet, setSheet] = useState<'goal' | 'long' | null>(null);
  const byDate = useMemo(() => daysByDate(activity), [activity]);
  const today = new Date();
  const now = dayKey(today);
  const on = (date: Date) => dayMinutes(byDate.get(dayKey(date)));
  const sum = (dates: Date[]) => dates.reduce((all, date) => all + on(date), 0);
  const days = daysIn(period(range, back));
  const total = sum(days);
  // A period that is still running is compared with the same part of the one before.
  const passed = back ? days.length : days.filter((date) => dayKey(date) <= now).length;
  const before = sum(daysIn(period(range, back + 1)).slice(0, back ? undefined : passed));
  const difference = total - before;
  const from = days[0];
  const title = range === 'week' ? (back === 0 ? 'This week' : `${from.toLocaleDateString(undefined, { day: 'numeric', month: 'short' })} – ${days[6].toLocaleDateString(undefined, { day: 'numeric', month: 'short' })}`)
    : range === 'month' ? from.toLocaleDateString(undefined, { month: 'long', year: 'numeric' }) : String(from.getFullYear());
  const bars: { name: string; long: string; minutes: number; now: boolean }[] =
    range === 'week' ? days.map((date) => ({ name: date.toLocaleDateString(undefined, { weekday: 'short' }), long: date.toLocaleDateString(undefined, { weekday: 'long' }), minutes: on(date), now: dayKey(date) === now }))
    : range === 'month' ? Array.from({ length: Math.ceil(days.length / 7) }, (_, n) => days.slice(n * 7, n * 7 + 7)).map((some) => ({ name: `${some[0].getDate()}–${some.at(-1)!.getDate()}`, long: `Days ${some[0].getDate()} to ${some.at(-1)!.getDate()}`, minutes: sum(some), now: some.some((date) => dayKey(date) === now) }))
    : Array.from({ length: 12 }, (_, month) => ({ name: new Date(2026, month, 1).toLocaleDateString(undefined, { month: 'short' }), long: new Date(2026, month, 1).toLocaleDateString(undefined, { month: 'long' }), minutes: sum(days.filter((date) => date.getMonth() === month)), now: !back && month === today.getMonth() }));
  const first = dayKey(from);
  const last = dayKey(days.at(-1)!);
  const inside = useMemo(() => activity.sessions.filter((one) => one.days.some((day) => day.date >= first && day.date <= last) && minutesIn(one) > 0), [activity, first, last]);
  const hours = useMemo(() => {
    const all = Array<number>(24).fill(0);
    for (const one of inside) if (!one.manual) all[new Date(one.startedAt).getHours()] += minutesIn(one);
    return all;
  }, [inside]);
  const peak = hours.indexOf(Math.max(...hours));
  const read = useMemo(() => {
    const sums = new Map<string, number>();
    for (const one of inside) if (one.bookId) sums.set(one.bookId, (sums.get(one.bookId) ?? 0) + minutesIn(one));
    return [...sums].sort((a, b) => b[1] - a[1]).flatMap(([id, minutes]) => { const book = books.find((one) => one.id === id); return book ? [{ book, minutes }] : []; });
  }, [inside, books]);
  const streak = streaks(activity, rest);
  const best = activity.days.reduce<{ date: string; minutes: number } | null>((top, day) => (dayMinutes(day) > (top?.minutes ?? 0) ? { date: day.date, minutes: dayMinutes(day) } : top), null);
  const bestWeek = useMemo(() => {
    const weeks = new Map<string, number>();
    for (const day of activity.days) { const key = dayKey(weekStart(dateOf(day.date))); weeks.set(key, (weeks.get(key) ?? 0) + dayMinutes(day)); }
    return [...weeks].sort((a, b) => b[1] - a[1])[0];
  }, [activity]);
  const listened = days.reduce((all, date) => all + (byDate.get(dayKey(date))?.listeningMs ?? 0) / 60_000, 0);
  const readDays = days.filter((date) => on(date) >= 0.5).length;
  return (
    <div className="ins-grid">
      <div>
        <div className="ins-range">
          <Segments label="Period" value={range} onChange={(next) => { setRange(next); setBack(0); }} options={[['week', 'Week'], ['month', 'Month'], ['year', 'Year']]} />
          <span className="grow" />
          <IconButton icon="chevron_left" label="Earlier" onClick={() => setBack(back + 1)} />
          <strong>{title}</strong>
          <IconButton icon="chevron_right" label="Later" disabled={!back} onClick={() => setBack(back - 1)} />
        </div>
        <p className="ins-total">{span(total)}</p>
        <p className="quiet">read and heard{before > 0 && Math.abs(difference) >= 1 && <span className={difference > 0 ? 'accent' : 'bad'}> · {difference > 0 ? '▲' : '▼'} {span(Math.abs(difference))} on the {range} before{!back && passed < days.length ? ', up to the same day' : ''}</span>}</p>
        <Bars bars={bars} />
        <div className="ins-review">
          {[[span(total - listened), 'read'], [span(listened), 'heard'], [String(readDays), readDays === 1 ? 'day' : 'days'], [String(read.length), read.length === 1 ? 'book' : 'books']].map(([value, name]) => <div key={name}><strong>{value}</strong><span className="quiet small">{name}</span></div>)}
        </div>
        {Math.max(...hours) > 0 && (
          <Section title="When you read">
            <p className="quiet">You read most around {new Date(2026, 0, 1, peak).toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' })}</p>
            <div className="ins-hours" aria-hidden="true">{hours.map((minutes, hour) => <i key={hour} className={hour === peak ? 'peak' : minutes ? 'some' : ''} style={{ height: `${Math.max(4, (minutes / hours[peak]) * 100)}%` }} title={`${hour}:00 · ${span(minutes)}`} />)}</div>
            <div className="ins-hour-names small quiet" aria-hidden="true">{[0, 6, 12, 18].map((hour) => <span key={hour}>{new Date(2026, 0, 1, hour).toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' })}</span>)}</div>
          </Section>
        )}
        {read.length > 0 && (
          <Section title="Books in this period"><div className="ins-covers">{read.slice(0, 12).map(({ book, minutes }) => <div key={book.id}><Cover book={book} onClick={() => go('insights', { tab: 'books', id: book.id })} /><span>{span(minutes)}</span></div>)}</div></Section>
        )}
      </div>
      <div>
        <Section title="Goals" action="Edit" onAction={() => setSheet('goal')}>
          <div className="card ins-card">
            {goal > 0 ? <><div className="line"><strong className="grow">{span(on(today))} of {span(goal)} today</strong>{on(today) >= goal && <span className="accent">Reached</span>}</div><Progress value={on(today) / goal} /></> : <Button kind="text" onClick={() => setSheet('goal')}>Set a daily goal</Button>}
            <LongGoal onEdit={() => setSheet('long')} />
          </div>
        </Section>
        <Section title="Streak" note={rest ? 'One rest day a week does not break your streak.' : undefined}>
          <div className="card ins-card">
            <p className="line ins-streak">{streak.current >= 2 && <Flame size={26} />}<strong>{streak.current >= 2 ? `${streak.current}-day streak` : 'Read two days in a row to start a streak'}</strong>{streak.best > streak.current && streak.best >= 2 && <span className="quiet">best {streak.best} days</span>}</p>
            <Calendar byDate={byDate} rests={streak.rests} />
          </div>
        </Section>
        {best && (
          <Section title="Records">
            <Group>
              <Row icon="emoji_events" hue="orange" title="Best day" detail={dayTitle(best.date)} end={<strong>{span(best.minutes)}</strong>} />
              {bestWeek && <Row icon="calendar_month" hue="blue" title="Best week" detail={`From ${dateOf(bestWeek[0]).toLocaleDateString(undefined, { day: 'numeric', month: 'long', year: 'numeric' })}`} end={<strong>{span(bestWeek[1])}</strong>} />}
              {streak.best >= 2 && <Row icon="local_fire_department" hue="pink" title="Longest run" end={<strong>{count(streak.best, 'day')}</strong>} />}
            </Group>
          </Section>
        )}
      </div>
      {sheet === 'goal' && <GoalSheet onClose={() => setSheet(null)} />}
      {sheet === 'long' && <LongGoalSheet onClose={() => setSheet(null)} />}
    </div>
  );
}
function Bars({ bars }: { bars: { name: string; long: string; minutes: number; now: boolean }[] }) {
  const most = Math.max(1, ...bars.map((one) => one.minutes));
  return (
    <ol className="ins-bars">
      {bars.map((one) => (
        <li key={one.long} className={one.now ? 'now' : ''} aria-label={`${one.long}: ${span(one.minutes)}`} title={`${one.long}: ${span(one.minutes)}`}>
          <span className="small quiet" aria-hidden="true">{one.minutes >= 0.5 ? span(one.minutes) : ''}</span>
          <i style={{ height: `${Math.max(2, (one.minutes / most) * 100)}%` }} className={one.minutes ? '' : 'none'} />
          <span className="small" aria-hidden="true">{one.name}</span>
        </li>
      ))}
    </ol>
  );
}
const goalNames = { year: 'Books this year', month: 'Books this month', week: 'Minutes this week' } as const;
/** Books are finished when their last sentence was reached; the day is the last time they were open. */
const finishedSince = (from: Date) => app().books.filter((book) => progressOf(book) >= 0.995 && book.updatedAt >= from.getTime()).length;
function LongGoal({ onEdit }: { onEdit: () => void }) {
  const goal = useApp((s) => s.ui.longGoal);
  const activity = useApp((s) => s.activity);
  if (!goal) return <Button kind="text" onClick={onEdit}>Set a long-term goal</Button>;
  const [from, to] = period(goal.kind, 0);
  const byDate = daysByDate(activity);
  const done = goal.kind === 'week' ? Math.round(daysIn([from, to]).reduce((sum, date) => sum + dayMinutes(byDate.get(dayKey(date))), 0)) : finishedSince(from);
  const due = goal.target * Math.min(1, (Date.now() - from.getTime()) / (to.getTime() - from.getTime()));
  const well = done >= goal.target || done + 1 > due;
  return (
    <button type="button" className="ins-long" onClick={onEdit}>
      <span className="line"><strong className="grow">{done} of {goal.target} · {goalNames[goal.kind].toLowerCase()}</strong><span className={well ? 'accent' : 'bad'}>{done >= goal.target ? 'Reached' : well ? 'On track' : 'Behind'}</span></span>
      <Progress value={done / goal.target} />
    </button>
  );
}
function LongGoalSheet({ onClose }: { onClose: () => void }) {
  const goal = useApp((s) => s.ui.longGoal);
  const [kind, setKind] = useState<NonNullable<Ui['longGoal']>['kind']>(goal?.kind ?? 'year');
  const [target, setTarget] = useState(goal?.target ?? 12);
  const save = (next: Ui['longGoal']) => { void changeUi({ longGoal: next }); onClose(); };
  return (
    <Sheet title="Long-term goal" onClose={onClose} footer={<>{goal && <Button onClick={() => save(null)}>Remove</Button>}<Button kind="main" disabled={!(target >= 1)} onClick={() => save({ kind, target: Math.min(10_000, Math.round(target)) })}>Save</Button></>}>
      <div className="chips">{(['year', 'month', 'week'] as const).map((one) => <Chip key={one} on={kind === one} onClick={() => { setKind(one); setTarget(one === 'year' ? 12 : one === 'month' ? 2 : 120); }}>{goalNames[one]}</Chip>)}</div>
      <Field label={kind === 'week' ? 'Minutes' : 'Books'} type="number" min={1} max={10_000} value={target || ''} onChange={(event) => setTarget(Number(event.target.value))} />
    </Sheet>
  );
}
function Calendar({ byDate, rests }: { byDate: ReturnType<typeof daysByDate>; rests: Set<string> }) {
  const sessions = useApp((s) => s.activity!.sessions);
  const [back, setBack] = useState(0);
  const [picked, setPicked] = useState('');
  const [from, to] = period('month', back);
  const days = daysIn([from, to]);
  const most = Math.max(20, ...days.map((date) => dayMinutes(byDate.get(dayKey(date)))));
  const today = dayKey(new Date());
  const own = sessions.filter((one) => one.days.some((day) => day.date === picked) && !one.excluded);
  return (
    <>
      <div className="line"><strong className="grow">{from.toLocaleDateString(undefined, { month: 'long', year: 'numeric' })}</strong><IconButton icon="chevron_left" size={20} label="Month before" onClick={() => setBack(back + 1)} /><IconButton icon="chevron_right" size={20} label="Month after" disabled={!back} onClick={() => setBack(back - 1)} /></div>
      <div className="ins-month">
        {Array.from({ length: 7 }, (_, n) => <span key={n} className="small quiet" aria-hidden="true">{addDays(weekStart(new Date()), n).toLocaleDateString(undefined, { weekday: 'narrow' })}</span>)}
        {days.map((date, n) => {
          const key = dayKey(date);
          const minutes = dayMinutes(byDate.get(key));
          return <button type="button" key={key} disabled={key > today} aria-pressed={picked === key} className={`${key === today ? 'today' : ''} ${rests.has(key) ? 'rest' : ''}`} aria-label={`${date.toLocaleDateString(undefined, { day: 'numeric', month: 'long' })}: ${rests.has(key) ? 'rest day, streak kept' : span(minutes)}`} title={rests.has(key) ? 'Rest day, streak kept' : span(minutes)} style={{ gridColumn: n ? undefined : ((date.getDay() + 6) % 7) + 1, '--part': minutes >= 0.5 ? 0.18 + 0.82 * Math.min(1, minutes / most) : 0 } as React.CSSProperties} onClick={() => setPicked(picked === key ? '' : key)}>{date.getDate()}</button>;
        })}
      </div>
      {picked && <div className="ins-day"><div className="line"><strong className="grow">{dayTitle(picked)}</strong><span>{span(dayMinutes(byDate.get(picked)))}</span></div>{own.map((one) => <p key={one.id} className="small quiet">{one.title} · {one.mode === 'reading' ? 'Reading' : 'Listening'} · {span(minutesIn(one))}</p>)}</div>}
    </>
  );
}

function Books() {
  const books = useApp((s) => s.books);
  const activity = useApp((s) => s.activity)!;
  const picked = useApp((s) => s.route.id);
  const [sort, setSort] = useState<'recent' | 'time' | 'finished'>('recent');
  const [query, setQuery] = useState('');
  const own = useMemo(() => {
    const all = new Map<string, { minutes: number; last: number; reading: number; listening: number }>();
    const of = (id: string) => all.get(id) ?? all.set(id, { minutes: 0, last: 0, reading: 0, listening: 0 }).get(id)!;
    for (const one of activity.books) if (one.bookId) { const sum = of(one.bookId); sum.reading += one.readingMs / 60_000; sum.listening += one.listeningMs / 60_000; }
    for (const one of activity.legacyBookTimes ?? []) if (one.bookId) of(one.bookId).reading += one.milliseconds / 60_000;
    for (const one of activity.sessions) if (one.bookId) of(one.bookId).last = Math.max(of(one.bookId).last, one.updatedAt);
    for (const sum of all.values()) sum.minutes = sum.reading + sum.listening;
    return all;
  }, [activity]);
  const finished = books.filter((book) => progressOf(book) >= 0.995);
  const shown = (sort === 'finished' ? finished : [...books]).filter((book) => `${book.title} ${book.author}`.toLowerCase().includes(query.toLowerCase()))
    .sort((a, b) => (sort === 'time' ? (own.get(b.id)?.minutes ?? 0) - (own.get(a.id)?.minutes ?? 0) : (own.get(b.id)?.last || b.updatedAt) - (own.get(a.id)?.last || a.updatedAt)));
  const timed = shown.filter((book) => (own.get(book.id)?.minutes ?? 0) >= 1).slice(0, 24);
  const most = Math.max(1, ...timed.map((book) => own.get(book.id)!.minutes));
  const book = books.find((one) => one.id === picked);
  const close = () => go('insights', { tab: 'books', replace: true });
  const time = book && own.get(book.id);
  const latest = book ? activity.sessions.filter((one) => one.bookId === book.id).slice(0, 4) : [];
  const [editing, setEditing] = useState<ReadingSession | null>(null);
  return (
    <>
      <p className="ins-count">{count(books.length, 'book')} · {finished.length} finished</p>
      <div className="ins-filters"><SearchField placeholder="Search your books" value={query} onChange={setQuery} /><Segments label="Order" value={sort} onChange={setSort} options={[['recent', 'Read recently'], ['time', 'Most time'], ['finished', 'Finished']]} /></div>
      {timed.length > 1 && <Section title="Your shelf" note="The taller the book, the more time you gave it."><div className="ins-shelf">{timed.map((one, n) => { const minutes = own.get(one.id)!.minutes; return <button type="button" key={one.id} className={`spine s${n % 6}`} style={{ height: `${44 + 56 * Math.sqrt(minutes / most)}%` }} title={`${one.title}: ${span(minutes)}`} aria-label={`${one.title}: ${span(minutes)}`} onClick={() => go('insights', { tab: 'books', id: one.id })}><span>{one.title}</span></button>; })}</div></Section>}
      {!shown.length ? <Empty title="No books here" text={sort === 'finished' ? 'Books you read to the end are shown here.' : 'Try another name.'} /> : (
        <div className="card group">
          {shown.map((one) => { const sum = own.get(one.id); return <button type="button" key={one.id} className="row ins-book" onClick={() => go('insights', { tab: 'books', id: one.id })}><Cover book={one} /><span className="row-text"><span className="row-title book-title">{one.title}</span><span className="row-detail">{through(one)}{sum?.last ? ` · last read ${ago(sum.last).toLowerCase()}` : ''}</span><Progress value={progressOf(one)} /></span><strong>{sum ? span(sum.minutes) : ''}</strong></button>; })}
        </div>
      )}
      {book && !editing && (
        <Sheet title={book.title} onClose={close} footer={<Button kind="main" icon="menu_book" onClick={() => read(book)}>{book.position ? 'Continue' : 'Read'}</Button>}>
          <div className="line"><span className="grow quiet">{through(book)}</span></div><Progress value={progressOf(book)} />
          <Group><Row icon="menu_book" hue="blue" title="Read" end={<strong>{span(time?.reading ?? 0)}</strong>} /><Row icon="headphones" hue="teal" title="Heard" end={<strong>{span(time?.listening ?? 0)}</strong>} /></Group>
          <Group>{progressOf(book) >= 0.995 ? <Row icon="undo" title="Mark as not finished" detail="Goes back to the start" end={null} onClick={() => place(book.id, 0)} /> : <Row icon="check_circle" title="Mark as finished" end={null} onClick={() => { const was = book.position; place(book.id, book.sentences - 1); say('Marked as finished', { action: 'Undo', onAction: () => place(book.id, was) }); }} />}</Group>
          {latest.length > 0 && <Section title="Latest sessions"><Group>{latest.map((one) => <SessionRow key={one.id} one={one} onClick={() => setEditing(one)} />)}</Group></Section>}
        </Sheet>
      )}
      {editing && <SessionSheet session={editing} onClose={() => setEditing(null)} />}
    </>
  );
}

const sessionDetail = (one: ReadingSession) => [one.mode === 'reading' ? 'Reading' : 'Listening', one.manual ? 'added by hand' : `${time(one.startedAt)} – ${time(one.updatedAt)}`, one.correctedMs !== null && !one.manual && !one.excluded && 'edited', one.excluded && 'not counted'].filter(Boolean).join(' · ');
const SessionRow = ({ one, named, onClick }: { one: ReadingSession; named?: boolean; onClick: () => void }) => <Row title={named ? one.title : dayTitle(dayKey(new Date(one.startedAt)))} detail={sessionDetail(one)} end={<strong className={one.excluded ? 'quiet' : ''}>{span((one.correctedMs ?? one.measuredMs) / 60_000)}</strong>} onClick={onClick} />;
function Sessions() {
  const activity = useApp((s) => s.activity)!;
  const books = useApp((s) => s.books);
  const idle = useApp((s) => s.settings.readingIdleSeconds);
  const [mode, setMode] = useState<'all' | 'reading' | 'listening'>('all');
  const [book, setBook] = useState('');
  const [most, setMost] = useState(60);
  const [sheet, setSheet] = useState<ReadingSession | 'new' | 'timer' | null>(null);
  const shown = activity.sessions.filter((one) => (mode === 'all' || one.mode === mode) && (!book || one.bookId === book));
  const days = useMemo(() => {
    const all = new Map<string, ReadingSession[]>();
    for (const one of shown.slice(0, most)) { const key = dayKey(new Date(one.startedAt)); all.set(key, [...(all.get(key) ?? []), one]); }
    return [...all];
     
  }, [activity, mode, book, most]);
  return (
    <>
      <div className="ins-filters">
        <Segments label="Kind" value={mode} onChange={setMode} options={[['all', 'All'], ['reading', 'Reading'], ['listening', 'Listening']]} />
        <Select label="Book" value={book} onChange={setBook} options={[['', 'All books'], ...books.map((one) => [one.id, one.title] as [string, string])]} />
        <MenuButton label="More">
          <MenuItem icon="timer" onClick={() => setSheet('timer')}>Timer settings</MenuItem>
          <MenuItem icon="add" disabled={!books.length} onClick={() => setSheet('new')}>Add a session</MenuItem>
          <MenuItem icon="file_export" disabled={!activity.totalSessions} onClick={() => void api.exportSessions().then((done) => done && say('Reading history saved'), fail)}>Export reading history</MenuItem>
        </MenuButton>
      </div>
      {!days.length && <Empty title="Nothing here yet" text="Reading and listening show up after a minute. You can also add time you read elsewhere." action="Add a session" onAction={() => setSheet('new')} />}
      {days.map(([key, some]) => (
        <section key={key} className="ins-date"><div className="line"><h3 className="grow">{dayTitle(key)}</h3><span className="quiet">{span(some.reduce((sum, one) => sum + minutesIn(one), 0))}</span></div>
          <Group>{some.map((one) => <SessionRow key={one.id} one={one} named onClick={() => setSheet(one)} />)}</Group></section>
      ))}
      {shown.length > most && <Button onClick={() => setMost(most + 100)}>Show more</Button>}
      {sheet === 'timer' ? (
        <Sheet title="Timer settings" onClose={() => setSheet(null)}>
          <Group><Slider label="Stop counting after" value={Math.round(idle / 60)} min={1} max={15} step={1} show={(value) => `${value} min`} onChange={(value) => void change({ readingIdleSeconds: value * 60 })} /></Group>
          <p className="note">This is how long a page can stay open without a key, click or scroll. Choose more if your pages are long. Listening always counts while the voice speaks.</p>
        </Sheet>
      ) : sheet && <SessionSheet session={sheet === 'new' ? null : sheet} onClose={() => setSheet(null)} />}
    </>
  );
}
function SessionSheet({ session, onClose }: { session: ReadingSession | null; onClose: () => void }) {
  const books = useApp((s) => s.books);
  const last = useApp((s) => s.settings.lastBook);
  const [minutes, setMinutes] = useState(session ? Math.max(1, Math.round((session.correctedMs ?? session.measuredMs) / 60_000)) : 20);
  const [mode, setMode] = useState<'reading' | 'listening'>('reading');
  const [day, setDay] = useState(dayKey(new Date()));
  const [bookId, setBookId] = useState(books.some((one) => one.id === last) ? last : (books[0]?.id ?? ''));
  const [busy, setBusy] = useState(false);
  const fine = minutes >= 1 && minutes <= 1440;
  const act = async (work: () => Promise<unknown>) => {
    setBusy(true);
    try { await work(); await refreshActivity(); onClose(); } catch (reason) { fail(reason); setBusy(false); }
  };
  const save = () => {
    if (session) return api.correctSession(session.id, minutes * 60_000, false);
    // Noon keeps the day right when the time zone changes; today ends now.
    const end = day === dayKey(new Date()) ? Date.now() : dateOf(day).getTime();
    return api.addSession({ bookId, position: books.find((one) => one.id === bookId)?.position ?? 0 }, mode, end - minutes * 60_000, minutes * 60_000);
  };
  return (
    <Sheet title={session ? 'Change the time' : 'Add a session'} onClose={onClose} footer={<Button kind="main" disabled={busy || !fine || (!session && !bookId)} onClick={() => void act(save)}>Save</Button>}>
      {session ? <p className="quiet">{session.title} · {sessionDetail(session)}</p> : (
        <><Segments label="Kind" value={mode} onChange={setMode} options={[['reading', 'Reading'], ['listening', 'Listening']]} />
          <Select label="Book" value={bookId} onChange={setBookId} options={books.map((one) => [one.id, one.title] as [string, string])} />
          <Field label="Day" type="date" max={dayKey(new Date())} value={day} onChange={(event) => event.target.value && setDay(event.target.value)} /></>
      )}
      <Field label="Minutes" type="number" min={1} max={1440} value={minutes || ''} onChange={(event) => setMinutes(Math.round(Number(event.target.value)))} />
      {session && <Group>
        {!session.excluded && <Row icon="close" title="Leave out of totals" end={null} disabled={busy} onClick={() => void act(() => api.correctSession(session.id, session.correctedMs, true))} />}
        {(session.excluded || session.correctedMs !== null) && <Row icon="undo" title={`Use the measured time again: ${span(session.measuredMs / 60_000)}`} end={null} disabled={busy} onClick={() => void act(() => api.correctSession(session.id, null, false))} />}
      </Group>}
    </Sheet>
  );
}

function Opened() {
  const books = useApp((s) => s.books);
  const [again, setAgain] = useState(0);
  const all = useLoaded(() => api.openedBooks(), [again]);
  const [query, setQuery] = useState('');
  const [clearing, setClearing] = useState(false);
  const act = (work: Promise<unknown>) => void work.then(() => setAgain((now) => now + 1), fail);
  const shown = all?.filter((one) => one.title.toLowerCase().includes(query.toLowerCase()));
  if (all && !all.length) return <Empty title="Nothing opened yet" text="Every book you open is remembered here, also when you remove it from the library." />;
  return (
    <>
      <div className="ins-filters"><SearchField placeholder="Search opened books" value={query} onChange={setQuery} /><Button kind="text" onClick={() => setClearing(true)}>Clear</Button></div>
      <Group>{shown?.map((one) => {
        const book = books.find((own) => own.id === one.bookId);
        return <div key={one.id} className="row ins-book">{<Cover book={book ?? { id: one.id, title: one.title, format: one.format }} />}<button type="button" className="row-text" disabled={!book} onClick={() => book && read(book)}><span className="row-title book-title">{one.title}</span><span className="row-detail">{ago(one.openedAt)}{book ? ` · ${through(book)}` : ' · no longer in your library'}</span></button><IconButton icon="close" size={20} label={`Remove ${one.title} from this list`} onClick={() => act(api.removeOpenedBook(one.id))} /></div>;
      })}</Group>
      {clearing && <Confirm title="Clear this list?" text="Your books and the time you read stay." action="Clear" onClose={() => setClearing(false)} onConfirm={() => act(api.clearOpenedBooks())} />}
    </>
  );
}
