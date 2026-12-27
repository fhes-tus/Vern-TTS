import { useEffect, useRef, useState } from 'react';
import { api } from '../api';
import { classics, read, toggleFavorite } from '../app/books';
import { ago, minutesOf, progressOf, span, through } from '../app/format';
import { play, stop, toggle, usePlayer } from '../app/player';
import { app, fail, go, openText, place, refreshBooks, say, savesDone, useApp, useBook } from '../app/store';
import { Cover } from '../kit/cover';
import { Button, Empty, Field, Group, IconButton, MenuButton, MenuItem, Progress, Row, Sheet } from '../kit/kit';
import type { Book } from '../types';
import { AddToCollection } from './collections';
import { lengthOf } from './home';
import { DeleteBooks } from './library';

export function EditDetails({ book, onClose }: { book: Book; onClose: () => void }) {
  const [title, setTitle] = useState(book.title);
  const [author, setAuthor] = useState(book.author);
  const [cover, setCover] = useState<string | null>(null);
  const input = useRef<HTMLInputElement>(null);
  const save = async () => {
    try {
      await api.updateBook(book.id, title, author, book.collection ?? '');
      if (cover) await api.saveCover(book.id, cover);
      await refreshBooks();
      onClose();
    } catch (reason) {
      fail(reason);
    }
  };
  return (
    <Sheet title="Edit details" onClose={onClose} footer={<Button kind="main" disabled={!title.trim()} onClick={() => void save()}>Save</Button>}>
      <div className="edit-details">
        <Cover book={{ ...book, title, author, cover: cover ?? book.cover }} />
        <div className="stack">
          <Field label="Title" value={title} maxLength={1000} onChange={(event) => setTitle(event.target.value)} />
          <Field label="Author" value={author} maxLength={1000} onChange={(event) => setAuthor(event.target.value)} />
          <input ref={input} type="file" hidden accept="image/png,image/jpeg,image/webp" onChange={(event) => { const file = event.target.files?.[0]; if (file) void coverFrom(file).then(setCover).catch(fail); }} />
          <Button icon="image" onClick={() => input.current?.click()}>Choose a cover</Button>
        </div>
      </div>
    </Sheet>
  );
}
async function coverFrom(file: File) {
  const picture = await createImageBitmap(file);
  const scale = Math.min(1, 480 / picture.width, 720 / picture.height);
  const canvas = document.createElement('canvas');
  canvas.width = Math.max(1, Math.round(picture.width * scale));
  canvas.height = Math.max(1, Math.round(picture.height * scale));
  canvas.getContext('2d')!.drawImage(picture, 0, 0, canvas.width, canvas.height);
  picture.close();
  return canvas.toDataURL('image/jpeg', 0.86);
}

/** Everything about one book, beside the shelf it stands on. */
export function BookPane({ id }: { id: string }) {
  const book = useBook(id);
  const page = useApp((s) => s.route.page);
  const tab = useApp((s) => s.route.tab);
  const playing = usePlayer((s) => s.playing && s.bookId === id);
  const activity = useApp((s) => s.activity);
  const [opening, setOpening] = useState('');
  const [sheet, setSheet] = useState<'edit' | 'delete' | 'collect' | null>(null);
  const classic = book && classics.find((one) => one.title === book.title && one.author === book.author);
  const available = book?.textAvailable;
  useEffect(() => {
    if (classic || !available) return;
    let gone = false;
    void openText(id)
      .then(({ chunks, layout }) => {
        // The first real paragraph says more than a title page or a contents list.
        const block = layout.blocks.find((one) => one.t === 'p' && chunks.slice(one.s, one.e).join(' ').length > 180);
        const text = block && 'e' in block ? chunks.slice(block.s, block.e).join(' ') : chunks.slice(0, 4).join(' ');
        if (!gone) setOpening(text.length > 420 ? `${text.slice(0, 420).replace(/\s+\S*$/, '')}…` : text);
      })
      .catch(() => {});
    return () => {
      gone = true;
    };
  }, [id, classic, available]);
  if (!book) return <Empty title="This book is no longer in your library" text="Choose another one from the shelf." />;
  const close = () => go(page, { tab });
  const time = activity?.books.find((one) => one.bookId === id);
  const left = book.characters * (1 - progressOf(book));
  const save = async (kind: 'text' | 'notes') => {
    try {
      if (await api.exportBook(id, kind)) say(kind === 'text' ? 'Text saved' : 'Notes saved');
    } catch (reason) {
      fail(reason);
    }
  };
  const audio = async (fromHere: boolean) => {
    try {
      await stop();
      await savesDone();
      say('Recording. This can take a while; keep Vern open.');
      if (await api.exportBookAudio(id, app().settings.voice, app().settings.rate, fromHere)) say('Sound file saved');
    } catch (reason) {
      fail(reason);
    }
  };
  return (
    <div className="book-pane">
      <div className="pane-top">
        <IconButton icon="arrow_back" label="Close details" onClick={close} />
        <span className="grow" />
        <MenuButton label="More">
          <MenuItem icon="edit" onClick={() => setSheet('edit')}>Edit details</MenuItem>
          <MenuItem icon="folder" onClick={() => setSheet('collect')}>Add to a collection</MenuItem>
          <hr />
          <MenuItem icon="description" onClick={() => void save('text')}>Save as a text file</MenuItem>
          <MenuItem icon="file_export" onClick={() => void save('notes')}>Save notes and highlights</MenuItem>
          <MenuItem icon="graphic_eq" onClick={() => void audio(false)}>Record the whole book</MenuItem>
          <MenuItem icon="graphic_eq" onClick={() => void audio(true)}>Record from my place</MenuItem>
          <hr />
          <MenuItem icon="undo" disabled={!book.position} onClick={() => place(id, 0)}>Start again from the beginning</MenuItem>
          <MenuItem icon="delete" danger onClick={() => setSheet('delete')}>Delete</MenuItem>
        </MenuButton>
      </div>
      <div className="pane-cover">
        <Cover book={book} onClick={() => read(book)} />
      </div>
      <p className="kicker">
        {book.format} · {lengthOf(book)} · {span(minutesOf(book.characters))}
      </p>
      <h2 className="pane-title">{book.title}</h2>
      {book.author && <p><b>By {book.author}</b></p>}
      <div className="pane-actions">
        <Button kind="main" icon="menu_book" onClick={() => read(book)}>{book.position ? 'Continue' : 'Read'}</Button>
        <Button icon={playing ? 'pause_fill' : 'headphones'} onClick={() => (playing ? toggle(id) : void play(id))}>{playing ? 'Pause' : 'Listen'}</Button>
        <IconButton raised on={book.favorite} icon={book.favorite ? 'favorite_fill' : 'favorite'} label="Favourite" onClick={() => void toggleFavorite(book)} />
      </div>
      <div className="pane-progress">
        <div className="line"><span>Reading progress</span><span className="grow" /><b>{through(book)}</b></div>
        <Progress value={progressOf(book)} />
        <span className="quiet small">
          {progressOf(book) >= 0.995 ? 'You reached the end' : `About ${span(minutesOf(left))} left`} · opened {ago(book.updatedAt).toLowerCase()}
          {time ? ` · ${span((time.readingMs + time.listeningMs) / 60_000)} spent with it` : ''}
        </span>
      </div>
      {(classic || opening) && (
        <div>
          <h3>{classic ? 'About this book' : 'From the text'}</h3>
          <p className="pane-words">{classic ? classic.description : opening}</p>
        </div>
      )}
      {!book.textAvailable && <p className="note">The pages of this file are pictures. You can read them in the Original view. To hear them, add the file again with “Read every page as a picture” turned on in PDF & import tools.</p>}
      <Group>
        <Row icon="school" hue="violet" title="Study this book" detail="Cards, quizzes, bookmarks and notes" onClick={() => go('studybook', { id })} />
        <Row icon="bolt" hue="orange" title="Speed read" onClick={() => go('speed', { id })} />
      </Group>
      {sheet === 'edit' && <EditDetails book={book} onClose={() => setSheet(null)} />}
      {sheet === 'collect' && <AddToCollection books={[book]} onClose={() => setSheet(null)} />}
      {sheet === 'delete' && <DeleteBooks books={[book]} onClose={() => { setSheet(null); if (!app().books.some((one) => one.id === id)) close(); }} />}
    </div>
  );
}
