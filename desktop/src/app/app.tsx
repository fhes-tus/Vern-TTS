import { Component, useEffect, type ReactNode } from 'react';
import { Empty } from '../kit/kit';
import { Bookmarks, Cards, Dictionary, Quizzes, Study, StudyBook, VocabularyPage } from '../pages/study';
import { Insights } from '../pages/insights';
import { Settings } from '../pages/settings';
import { Notes } from '../pages/notes';
import { Home } from '../pages/home';
import { Library } from '../pages/library';
import { SitePage } from '../pages/site';
import { Listen } from '../reader/listen';
import { Read } from '../reader/reader';
import { Speed } from '../reader/speed';
import { Shell } from './shell';
import { fail, findCovers, go, load, message, useApp, type Route } from './store';
import { followSync } from './sync';
import { useTheme } from './theme';
import { useBackground } from './background';
import { Welcome } from '../pages/welcome';

function Page({ route }: { route: Route }) {
  const id = route.id ?? '';
  switch (route.page) {
    case 'library':
      return <Library key={route.tab} />;
    case 'site':
      return <SitePage key={`${id} ${route.tab}`} id={id} query={route.tab ?? ''} />;
    case 'read':
      return <Read key={`${id} ${route.key % 1}`} id={id} />;
    case 'listen':
      return <Listen id={id} />;
    case 'speed':
      return <Speed id={id} />;
    case 'study':
      return <Study />;
    case 'cards':
      return <Cards />;
    case 'quizzes':
      return <Quizzes />;
    case 'bookmarks':
      return <Bookmarks />;
    case 'vocabulary':
      return <VocabularyPage />;
    case 'dictionary':
      return <Dictionary />;
    case 'studybook':
      return <StudyBook id={id} />;
    case 'notes':
      return <Notes />;
    case 'insights':
      return <Insights />;
    case 'settings':
      return <Settings />;
    default:
      return <Home />;
  }
}
/** A page that breaks leaves the rest of the window working. */
class Guard extends Component<{ children: ReactNode }, { problem: string }> {
  state = { problem: '' };
  static getDerivedStateFromError = (reason: unknown) => ({ problem: message(reason) });
  render() {
    if (!this.state.problem) return this.props.children;
    return (
      <div className="reader-empty">
        <Empty title="This page stopped working" text={`${this.state.problem}. Your books and notes are safe.`} action="Go Home" onAction={() => go('home')} />
      </div>
    );
  }
}
export function App() {
  useTheme();
  useBackground();
  const welcomed = useApp((s) => s.ui.welcomed);
  const ready = useApp((s) => s.ready);
  const route = useApp((s) => s.route);
  useEffect(() => {
    void load().then(findCovers).catch(fail);
  }, []);
  useEffect(() => (ready ? followSync() : undefined), [ready]);
  if (ready && !welcomed) return <Welcome />;
  return <Shell>{ready && <Guard key={route.page}><Page route={route} /></Guard>}</Shell>;
}
