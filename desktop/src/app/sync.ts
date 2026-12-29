// What the window does while a phone joins with this PC. The joining itself is in sync.rs and sync_link.rs.
import { api, native, type SyncNews } from '../api';
import { addBytes, read } from './books';
import { player } from './player';
import { app, fail, load, message, refreshBooks, savesDone, say, set } from './store';

/** Sync is not finished: the owner holds it back until a later version. SYNC_READY in lib.rs goes with it. */
export const syncReady: boolean = false;

let bringing = false;
/** Files that came from the phone become books here, one after another. */
async function bringArrived() {
  if (bringing || app().importing) return;
  bringing = true;
  try {
    for (;;) {
      const waiting = await api.arrivedBooks();
      if (!waiting.length) return;
      const [one] = waiting;
      set({ importing: { name: one.title, at: 1, total: waiting.length } });
      try {
        const id = await addBytes(one.name, await api.takeArrivedBook(one.key), one);
        await api.settleArrivedBook(one.key, id);
        await refreshBooks();
        say(`“${one.title}” came over from your phone`, { action: 'Read', onAction: () => read({ id }) });
      } catch (reason) {
        await api.settleArrivedBook(one.key, '');
        fail(`“${one.title}” could not be opened here. ${message(reason)}`);
      }
    }
  } finally {
    bringing = false;
    set({ importing: null });
  }
}
async function joined() {
  await savesDone();
  const before = new Map(app().books.map((book) => [book.id, book.position]));
  await load();
  const { route, books, syncVersion } = app();
  set({ syncVersion: syncVersion + 1 });
  // An open book would otherwise stay at the old place and save it again over the newer one.
  const open = route.page === 'read' && !player().playing && books.find((book) => book.id === route.id);
  if (!open || before.get(open.id) === open.position) return;
  set({ route: { ...route, key: route.key + 0.001 } });
  say('Moved to where you stopped on your phone');
}
async function hear(news: SyncNews) {
  if (news === 'joined') await joined();
  else if (news === 'book') await bringArrived();
  else set({ syncVersion: app().syncVersion + 1 });
}
export function followSync() {
  if (!native) return;
  const listening = api.onSync((news) => void hear(news).catch(fail));
  void bringArrived().catch(fail);
  return () => void listening.then((stop) => stop());
}
