// First-visit tips, as in Vern for Android: each is shown once, the most useful of a page first.
import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { Button, Icon } from '../kit/kit';
import { player } from './player';
import { app, changeUi, useApp, type Route } from './store';

type Place = 'home' | 'library' | 'discover' | 'read' | 'original' | 'listen' | 'speed' | 'notes' | 'study' | 'insights' | 'settings';
/** `at`: the button it points to. A tip without one is a card in the corner. */
export type Tip = { id: string; on: Place; title: string; words: string; at?: string };
export const tips: Tip[] = [
  { id: 'goal', on: 'home', title: 'Daily goal', words: 'Choose how many minutes you want to read each day.', at: '[data-tip=goal]' },
  { id: 'add', on: 'home', title: 'Add a book', words: 'Drop a file anywhere on this window, or press Ctrl O.' },

  { id: 'library', on: 'library', title: 'Your library', words: 'Right-click a book for everything you can do with it. Ctrl F searches your books.' },
  { id: 'sort', on: 'library', title: 'Sort', words: 'Put your books in order by title, progress or when you last read them.', at: '[title=Sort]' },
  { id: 'covers', on: 'library', title: 'Covers or a list', words: 'See your books as covers or as a list.', at: '[aria-label="Show as a list"], [aria-label="Show as covers"]' },

  { id: 'discover', on: 'discover', title: 'Looking for a book?', words: 'Type the name of the book or its writer. If it is not here, websites with free books appear.', at: '.page-header [data-search]' },

  { id: 'reader', on: 'read', title: 'Turn pages with the keyboard', words: 'Use the arrow keys, or Page Up and Page Down. Space plays and pauses, and Esc goes back. Every key is under Settings, Keyboard.' },
  { id: 'select', on: 'read', title: 'Select some words', words: 'Drag over them to highlight, look up, translate, copy or hear them.' },
  { id: 'look', on: 'read', title: 'Make it yours', words: 'Text size, font, spacing, paper and how pages turn. The key is T.', at: '[aria-label="Look (T)"]' },
  { id: 'play', on: 'read', title: 'Play', words: 'Vern reads the page aloud and marks each sentence as it goes.', at: '.dock .play-key' },
  { id: 'listen-page', on: 'read', title: 'Listen', words: 'A player with the cover and the words.', at: '[aria-label="Open the Listen page"]' },
  { id: 'contents', on: 'read', title: 'Contents', words: 'See the chapters, your bookmarks and your notes, and click one to go there. The key is C.', at: '[aria-label^="Contents, bookmarks"]' },
  { id: 'search', on: 'read', title: 'Search', words: 'Find any word in this book with Ctrl F.', at: '.reader-top [data-search]' },
  { id: 'original-button', on: 'read', title: 'Original', words: 'See the real pages, with their pictures and layout.', at: '.reader-foot .segments button:last-child' },
  { id: 'more', on: 'read', title: 'More for this book', words: 'Speed reading, the sleep timer, translation and AI study help are in this menu.', at: '.reader-top [aria-label=More]' },

  { id: 'original', on: 'original', title: 'The original pages', words: 'Hold Ctrl and turn the wheel to zoom. Ctrl 0 goes back to the full width.' },

  { id: 'listen', on: 'listen', title: 'Listening', words: 'Click a sentence to play from it. The arrow keys move one sentence, Page Up and Page Down one section.' },
  { id: 'voices', on: 'listen', title: 'Voices', words: 'Try other voices and keep the one you like.', at: '.listen-tools button:first-child' },
  { id: 'sleep', on: 'listen', title: 'Sleep timer', words: 'Vern can stop by itself when you fall asleep.', at: '.listen-tools button:nth-child(3)' },
  { id: 'listen-look', on: 'listen', title: 'Look of this page', words: 'Change the background, the seek bar and the buttons in this menu.', at: '.reader-top [aria-label=More]' },

  { id: 'speed', on: 'speed', title: 'One word at a time', words: 'Space starts and stops. The up and down arrows change the speed.' },
  { id: 'speed-aloud', on: 'speed', title: 'Hear the words too', words: 'Choose Read aloud, and the words follow the voice.', at: '.speed-foot .segments button:last-child' },

  { id: 'notes', on: 'notes', title: 'Your notes', words: 'Right-click a note to pin, colour or share it. Set a reminder, and Vern brings it back at that time.' },
  { id: 'notebooks', on: 'notes', title: 'Notebooks', words: 'Keep notes that belong together in a notebook.', at: '[aria-label=Notebooks]' },

  { id: 'study', on: 'study', title: 'Study', words: 'Make flashcards from a book, and come back each day for the ones that are due.' },

  { id: 'streak', on: 'insights', title: 'Streak', words: 'One rest day a week does not break your streak.', at: '.ins-streak' },

  { id: 'backup', on: 'settings', title: 'Keep your books safe', words: 'Save a copy of your library in another place too, such as a USB stick.', at: '.settings-list [data-tab=backup]' },
  { id: 'pronunciation', on: 'settings', title: 'Pronunciation', words: 'Teach Vern how to say a name or a word.', at: '.settings-list [data-tab=pronunciation]' },
  { id: 'keys', on: 'settings', title: 'Keyboard', words: 'All the keys that work in Vern are listed here.', at: '.settings-list [data-tab=keys]' },
];
/** How many tips a page shows each time the app is opened. */
const EACH = 3;
/** The tip for this page: one that was not read, whose button is there, and not more than EACH since the app was opened. */
export function nextTip(place: Place | null, read: Record<string, number>, shown: ReadonlySet<string>, there: (selector: string) => boolean): Tip | undefined {
  if (!place || read.all) return undefined;
  const here = tips.filter((tip) => tip.on === place);
  const full = here.filter((tip) => shown.has(tip.id)).length >= EACH;
  return here.find((tip) => !read[tip.id] && (!full || shown.has(tip.id)) && (!tip.at || there(tip.at)));
}
function placeOf({ page, tab }: Route): Place | null {
  if (page === 'library') return tab === 'discover' ? 'discover' : 'library';
  if (page === 'read') return document.querySelector('.sheet-of-paper.desk') ? 'original' : document.querySelector('.sheet-of-paper') ? 'read' : null;
  return page === 'home' || page === 'listen' || page === 'speed' || page === 'notes' || page === 'study' || page === 'insights' || page === 'settings' ? page : null;
}
const find = (selector: string) => [...document.querySelectorAll<HTMLElement>(selector)].find((one) => one.offsetParent && !(one as HTMLButtonElement).disabled);
const shown = new Set<string>();
export const showTipsAgain = () => shown.clear();

export function Tips() {
  const read = useApp((s) => s.ui.tips);
  const page = useApp((s) => s.route.key);
  const [tip, setTip] = useState<Tip | null>(null);
  const [box, setBox] = useState<DOMRect | null>(null);
  const done = !!read.all || tips.every((one) => read[one.id]);
  useEffect(() => {
    setTip(null);
    if (done) return;
    // A tip waits until the page stands still, and never lies over a menu, a sheet or a book that is being read aloud.
    const look = () => {
      const busy = player().playing || document.hidden || document.querySelector('dialog[open], .menu, .passage-bar, .drop, .speed-context.off');
      const next = busy ? undefined : nextTip(placeOf(app().route), app().ui.tips, shown, (selector) => !!find(selector));
      setTip(next ?? null);
      setBox((old) => {
        const now = next?.at ? find(next.at)!.getBoundingClientRect() : null;
        return old && now && old.x === now.x && old.y === now.y && old.width === now.width ? old : now;
      });
      if (next) shown.add(next.id);
    };
    const timer = setInterval(look, 700);
    return () => clearInterval(timer);
  }, [page, done, read]);
  useEffect(() => {
    if (!tip?.at) return;
    // Using the button is as good as reading about it.
    const use = (event: Event) => (event.target as Element).closest?.(tip.at!) && learned(tip.id);
    addEventListener('click', use, true);
    return () => removeEventListener('click', use, true);
  }, [tip]);
  return tip && (!tip.at || box) ? <Bubble key={tip.id} tip={tip} box={tip.at ? box : null} /> : null;
}
const learned = (id: string) => void changeUi({ tips: { ...app().ui.tips, [id]: 1 } });

function Bubble({ tip, box }: { tip: Tip; box: DOMRect | null }) {
  const own = useRef<HTMLDivElement>(null);
  const [place, setPlace] = useState<React.CSSProperties>({ visibility: 'hidden' });
  const [side, setSide] = useState('');
  useLayoutEffect(() => {
    if (!box) return setPlace({});
    const { offsetWidth: wide, offsetHeight: tall } = own.current!;
    const below = box.bottom + tall + 24 < innerHeight;
    const left = Math.max(12, Math.min(innerWidth - wide - 12, box.x + box.width / 2 - wide / 2));
    setSide(below ? 'below' : 'above');
    setPlace({ left, top: below ? box.bottom + 14 : box.y - tall - 14, '--point': `${Math.max(22, Math.min(wide - 22, box.x + box.width / 2 - left))}px` } as React.CSSProperties);
  }, [box]);
  return (
    <div ref={own} className={`tip ${box ? side : 'corner'}`} style={place} role="status">
      <Icon name="lightbulb" size={22} className="accent" />
      <div><strong>{tip.title}</strong><p>{tip.words}</p></div>
      <Button kind="text" onClick={() => learned(tip.id)}>Got it</Button>
    </div>
  );
}
