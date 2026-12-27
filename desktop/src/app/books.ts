// Adding, opening and removing books.
import { api, type Classic } from '../api';
import classics from '../data/classics.json';
import { importInWorker, isImageImport, readImage } from '../import-client';
import { articleMarkdown } from '../text/web';
import { nameTitle, readText } from '../text/parse';
import type { Book } from '../types';
import { app, change, fail, findCovers, forgetText, go, message, place, refreshBooks, refreshLists, savesDone, say, set } from './store';
import { closePlayer, player } from './player';

export { classics };
export const ACCEPT = '.epub,.pdf,.docx,.pptx,.txt,.md,.log,.csv,.html,.htm,.png,.jpg,.jpeg,.webp,.bmp';
const safeName = (name: string) => name.replace(/[\\/:\p{Cc}]/gu, ' ').slice(0, 200).trim() || 'document';

async function addBytes(name: string, bytes: Uint8Array, about: { title?: string; author?: string } = {}): Promise<string> {
  const extension = name.split('.').pop()?.toLowerCase();
  if (extension === 'html' || extension === 'htm') {
    const { title, markdown } = articleMarkdown(readText(bytes), true);
    return addText(title || nameTitle(name), markdown, 'md');
  }
  const parsed = await importInWorker(name, bytes.slice(), app().settings.pdfImport);
  return api.importSource({ ...parsed, title: about.title || parsed.title, author: about.author || parsed.author }, name, bytes);
}
/** Text without a file still becomes one, so that its pages can always be built again. */
export async function addText(title: string, text: string, kind: 'txt' | 'md' = 'txt', author = ''): Promise<string> {
  return addBytes(`${safeName(title)}.${kind}`, new TextEncoder().encode(text), { title: title.trim(), author });
}
export async function addWebPage(address: string) {
  const url = /^https?:\/\//i.test(address.trim()) ? address.trim() : `https://${address.trim()}`;
  const page = await api.webPage(url);
  const site = new URL(page.url).hostname.replace(/^www\./, '');
  if (page.kind === 'text') return addText(site, page.text, 'txt', site);
  const { title, markdown } = articleMarkdown(page.text);
  if (markdown.replace(/\s/g, '').length < 80)
    throw new Error('Vern found no article on this page. It may need a sign-in, or build its text with scripts.');
  return addText(title || site, markdown, 'md', site);
}
export async function addPictures(files: File[], title: string) {
  const pages: string[] = [];
  for (const [at, file] of files.entries()) {
    set({ importing: { name: file.name, at: at + 1, total: files.length } });
    pages.push(await readImage(new Uint8Array(await file.arrayBuffer())));
  }
  if (!pages.some((page) => page.trim())) throw new Error('No readable text was detected in these pictures.');
  return addText(title.trim() || nameTitle(files[0].name), pages.join('\n\n'), 'txt');
}

/** Adds files one after another. One that fails does not stop the others and is named at the end. */
export async function addFiles(files: File[]) {
  if (!files.length || app().importing) return;
  const failed: string[] = [];
  let last = '';
  try {
    for (const [at, file] of files.entries()) {
      set({ importing: { name: file.name, at: at + 1, total: files.length } });
      try {
        if (file.size > 32 * 1024 * 1024) throw new Error('it is larger than 32 MB');
        const bytes = new Uint8Array(await file.arrayBuffer());
        last = isImageImport(file.name)
          ? await addText(nameTitle(file.name), await readImage(bytes))
          : await addBytes(safeName(file.name), bytes);
      } catch (reason) {
        failed.push(`${file.name}: ${message(reason)}`);
      }
    }
    await refreshBooks();
    void findCovers();
  } catch (reason) {
    fail(reason);
  } finally {
    set({ importing: null });
  }
  if (failed.length) fail(files.length === 1 ? failed[0] : `Could not add ${failed.length} of ${files.length} files. ${failed.join('  ')}`);
  else if (files.length > 1) say(`Added ${files.length} books`);
  else if (last) go('library', { id: last });
}
/** Runs one of the other ways to add something and opens what came of it. */
export async function adding(name: string, work: () => Promise<string>) {
  set({ importing: { name, at: 1, total: 1 } });
  try {
    const id = await work();
    await refreshBooks();
    go('library', { id });
  } finally {
    set({ importing: null });
  }
}
export async function addClassic(classic: Classic) {
  const file = await api.downloadClassic(classic.id);
  const parsed = await importInWorker(file.name, Uint8Array.from(file.bytes));
  const { layout, ...book } = parsed;
  const { id } = await api.saveClassic(classic.id, book, file);
  if (layout) await api.saveLayout(id, layout);
  await refreshBooks();
  return id;
}

export function read(book: Pick<Book, 'id'>, sentence?: number, tab?: string) {
  if (sentence !== undefined) place(book.id, sentence);
  go('read', { id: book.id, tab });
  if (app().settings.lastBook !== book.id) void change({ lastBook: book.id });
}
export async function toggleFavorite(book: Book) {
  set({ books: app().books.map((one) => (one.id === book.id ? { ...one, favorite: !one.favorite } : one)) });
  await api.favorite(book.id).catch(async (reason) => {
    fail(reason);
    await refreshBooks();
  });
}
export async function toggleQueue(book: Book) {
  const queue = app().settings.queue;
  const there = queue.includes(book.id);
  if (await change({ queue: there ? queue.filter((id) => id !== book.id) : [...queue, book.id] }))
    say(there ? 'Removed from the queue' : 'Added to the queue');
}
export async function removeBooks(ids: string[]) {
  if (player().bookId && ids.includes(player().bookId!)) await closePlayer();
  await savesDone();
  try {
    for (const id of ids) {
      await api.deleteBook(id);
      forgetText(id);
    }
    say(ids.length === 1 ? 'Book deleted' : `${ids.length} books deleted`);
  } finally {
    // Deleting also clears the book from the queue and the lists, which the database did itself.
    const settings = await api.settings();
    set({ settings });
    await Promise.all([refreshBooks(), refreshLists()]);
  }
}
