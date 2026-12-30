import { useState } from 'react';
import { api } from '../api';
import { count } from '../app/format';
import { fail, refreshLists, say, useApp } from '../app/store';
import { Cover } from '../kit/cover';
import { Button, Confirm, Field, Group, Icon, Row, SearchField, Sheet } from '../kit/kit';
import type { Book, ReadingList } from '../types';

const save = (list: ReadingList, bookIds: string[]) =>
  api.saveReadingList({ id: list.id, title: list.title, description: list.description, archived: list.archived, sortMode: list.sortMode, bookIds });

export function AddToCollection({ books, onClose }: { books: Book[]; onClose: () => void }) {
  const lists = useApp((s) => s.lists).filter((one) => !one.archived);
  const [title, setTitle] = useState('');
  const ids = books.map((book) => book.id);
  const add = async (list: ReadingList | null) => {
    try {
      if (list) await save(list, [...new Set([...list.items.map((item) => item.bookId), ...ids])]);
      else await api.saveReadingList({ id: null, title: title.trim(), description: '', archived: false, sortMode: 'manual', bookIds: ids });
      await refreshLists();
      say(`Added to ${list?.title ?? title.trim()}`);
      onClose();
    } catch (reason) {
      fail(reason);
    }
  };
  return (
    <Sheet title="Add to a collection" onClose={onClose}>
      {lists.length > 0 && (
        <Group>
          {lists.map((list) => (
            <Row
              key={list.id}
              icon="folder"
              hue="blue"
              title={list.title}
              detail={count(list.items.length, 'book')}
              end={ids.every((id) => list.items.some((item) => item.bookId === id)) ? <Icon name="check" /> : undefined}
              onClick={() => void add(list)}
            />
          ))}
        </Group>
      )}
      <form className="inline" onSubmit={(event) => { event.preventDefault(); if (title.trim()) void add(null); }}>
        <Field label="New collection" value={title} maxLength={120} onChange={(event) => setTitle(event.target.value)} />
        <Button kind="main" type="submit" disabled={!title.trim()}>Create</Button>
      </form>
    </Sheet>
  );
}

/** Makes a collection, or changes its name, its books and their order. */
export function ListSheet({ id, onClose }: { id: string | null; onClose: () => void }) {
  const list = useApp((s) => s.lists.find((one) => one.id === id));
  const all = useApp((s) => s.books);
  const [title, setTitle] = useState(list?.title ?? '');
  const [ids, setIds] = useState(() => (list?.items ?? []).map((item) => item.bookId).filter((one) => all.some((book) => book.id === one)));
  const [query, setQuery] = useState('');
  const [deleting, setDeleting] = useState(false);
  const words = query.trim().toLowerCase();
  const rows = [
    ...ids.flatMap((one) => all.find((book) => book.id === one) ?? []),
    ...all.filter((book) => !ids.includes(book.id)),
  ].filter((book) => !words || `${book.title} ${book.author}`.toLowerCase().includes(words));
  const finish = async () => {
    try {
      await api.saveReadingList({ id, title: title.trim(), description: list?.description ?? '', archived: false, sortMode: list?.sortMode ?? 'manual', bookIds: ids });
      await refreshLists();
      onClose();
    } catch (reason) {
      fail(reason);
    }
  };
  return (
    <Sheet
      title={id ? 'Edit collection' : 'New collection'}
      onClose={onClose}
      footer={
        <>
          {id && <Button kind="text" className="bad" onClick={() => setDeleting(true)}>Delete collection</Button>}
          <span className="grow" />
          <Button kind="main" disabled={!title.trim()} onClick={() => void finish()}>Save</Button>
        </>
      }
    >
      <Field label="Name" autoFocus value={title} maxLength={120} onChange={(event) => setTitle(event.target.value)} />
      {all.length > 8 && <SearchField value={query} onChange={setQuery} placeholder="Find a book" />}
      <Group>
        {rows.map((book) => {
          const on = ids.includes(book.id);
          return (
            <button type="button" className="row" key={book.id} role="checkbox" aria-checked={on} onClick={() => setIds(on ? ids.filter((one) => one !== book.id) : [...ids, book.id])}>
              <Cover book={book} className="tiny" />
              <span className="row-text">
                <span className="book-title">{book.title}</span>
                <span className="row-detail">{book.author}</span>
              </span>
              <Icon name={on ? 'check_circle' : 'radio_button_unchecked'} className={on ? 'accent' : 'quiet'} />
            </button>
          );
        })}
      </Group>
      {deleting && id && (
        <Confirm title="Delete this collection?" text="The books stay in your library." action="Delete" onClose={() => setDeleting(false)} onConfirm={() => void api.deleteReadingList(id).then(onClose).catch(fail)} />
      )}
    </Sheet>
  );
}
