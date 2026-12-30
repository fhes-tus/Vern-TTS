import { useState } from 'react';
import { Button, Icon, IconButton } from '../kit/kit';
import { addDays, dayKey, dayMinutes, daysByDate, span, streaks, weekStart } from './format';
import { useApp } from './store';

export const Flame = ({ size = 18 }: { size?: number }) => (
  <span className="flame">
    <Icon name="local_fire_department_fill" size={size} />
  </span>
);
/** The week at a glance: a bar for each day, today in full colour. */
export function Rhythm({ onInsights }: { onInsights: () => void }) {
  const activity = useApp((s) => s.activity);
  const rest = useApp((s) => s.ui.restDay);
  const [weeksBack, setWeeksBack] = useState(0);
  const today = new Date();
  const start = addDays(weekStart(today), -7 * weeksBack);
  const byDate = daysByDate(activity);
  const week = Array.from({ length: 7 }, (_, n) => {
    const date = addDays(start, n);
    return { date, minutes: dayMinutes(byDate.get(dayKey(date))), today: dayKey(date) === dayKey(today) };
  });
  const total = week.reduce((sum, day) => sum + day.minutes, 0);
  const most = Math.max(10, ...week.map((day) => day.minutes));
  const streak = streaks(activity, rest).current;
  const name =
    weeksBack === 0 ? 'This week' : weeksBack === 1 ? 'Last week' : start.toLocaleDateString(undefined, { day: 'numeric', month: 'short' });
  return (
    <div className="card rhythm">
      <div className="rhythm-head">
        <h3>Reading Rhythm</h3>
        <Button kind="text" onClick={onInsights}>
          Insights
        </Button>
      </div>
      {streak >= 2 && (
        <p className="quiet small line">
          <Flame /> {streak}-day streak
        </p>
      )}
      <div className="rhythm-week">
        <IconButton icon="chevron_left" label="Week before" size={20} onClick={() => setWeeksBack(weeksBack + 1)} />
        <span>{name}</span>
        <IconButton icon="chevron_right" label="Week after" size={20} disabled={!weeksBack} onClick={() => setWeeksBack(weeksBack - 1)} />
        <span className="quiet small">Total: {span(total)}</span>
      </div>
      <div className="bars" role="img" aria-label={week.map((day) => `${day.date.toLocaleDateString(undefined, { weekday: 'long' })}: ${span(day.minutes)}`).join(', ')}>
        {week.map((day) => (
          <span key={day.date.getTime()} className={day.today ? 'today' : ''} title={`${day.date.toLocaleDateString()}: ${span(day.minutes)}`}>
            <span className="bar" style={{ height: `calc((100% - 26px) * ${Math.max(day.minutes ? 0.06 : 0.02, day.minutes / most)})` }} />
            <span>{day.date.toLocaleDateString(undefined, { weekday: 'narrow' })}</span>
          </span>
        ))}
      </div>
    </div>
  );
}
