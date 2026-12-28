// What one book has to study from, as pages to print or keep as a PDF (StudyPdf.kt). Windows' own print window makes the file.
import { useState, type CSSProperties, type ReactNode } from 'react';
import { createPortal } from 'react-dom';
import { api } from '../api';
import { fail, openText, useApp } from '../app/store';
import { useLoaded } from '../app/use-loaded';
import { Cover } from '../kit/cover';
import { Button, Group, Segments, Sheet, SwitchRow } from '../kit/kit';
import { chapterAt, indexAt, pageStarts } from '../reader/paper';
import type { Book } from '../types';

const parts = { highlights: 'Highlights', notes: 'My notes', bookmarks: 'Bookmarks', words: 'Words', cards: 'Flashcards', quiz: 'Quiz, answers at the end' } as const;
type Part = keyof typeof parts;
type Layout = 'book' | 'plain' | 'cut';
type Mark = { text: string; note: string; page: number; chapter?: string; colour?: string };
const inks: Record<string, string> = { yellow: '#e0b021', sage: '#4f9d69', blue: '#4a7fc1', rose: '#c95b82' };

export function StudyPdf({ book, onClose }: { book: Book; onClose: () => void }) {
  const vocabulary = useApp((s) => s.settings.vocabulary);
  const [off, setOff] = useState<Part[]>(['bookmarks']);
  const [layout, setLayout] = useState<Layout>('book');
  const found = useLoaded(async () => {
    const [text, info, highlights, annotations, cards, quizzes] = await Promise.all([openText(book.id), api.sourceInfo(book.id).catch(() => null), api.highlights(book.id), api.annotations(book.id), api.flashcards(), api.quizzes()]);
    const starts = pageStarts(text, info);
    const mark = (from: number, to: number, note: string, colour?: string): Mark => ({ text: text.chunks.slice(from, to + 1).join(' '), note, page: indexAt(starts, from) + 1, chapter: chapterAt(text, from)?.[0], colour });
    const inOrder = <T extends { position: number }>(items: T[]) => [...items].sort((a, b) => a.position - b.position);
    return {
      highlights: inOrder(highlights).map((one) => mark(one.position, one.endPosition, one.note, inks[one.color] ?? one.color)),
      notes: inOrder(annotations.filter((one) => one.kind === 'note')).map((one) => mark(one.position, one.position, one.text)),
      bookmarks: inOrder(annotations.filter((one) => one.kind === 'bookmark')).map((one) => mark(one.position, one.position, '')),
      words: vocabulary.filter((one) => one.bookId === book.id).sort((a, b) => a.word.localeCompare(b.word)),
      cards: cards.filter((one) => one.bookId === book.id),
      quiz: [...new Map(quizzes.filter((one) => one.bookId === book.id).flatMap((one) => one.questions).map((q) => [q.question, q])).values()],
    };
  }, [book.id]);
  if (!found) return null;
  const chosen = (Object.keys(parts) as Part[]).filter((part) => found[part].length && !off.includes(part));
  const empty = layout === 'cut' ? !found.cards.length : !chosen.length;
  const print = () => {
    // The print window offers the page's title as the name of the file.
    const title = document.title;
    document.title = `${book.title} study guide`.replace(/[\\/:*?"<>|]/g, ' ');
    addEventListener('afterprint', () => { document.title = title; }, { once: true });
    void document.fonts.ready.then(() => window.print()).catch(fail);
  };
  const marks = (title: string, list: Mark[]) => (
    <Page key={title} title={title}>
      {list.map((one, at) => (
        <div key={at} className="pdf-mark">
          {one.chapter && one.chapter !== list[at - 1]?.chapter && <h3>{one.chapter}</h3>}
          <blockquote style={{ '--bar': one.colour ?? '#b8b2a7' } as CSSProperties}>{one.text}</blockquote>
          {one.note && <p className="pdf-note">{one.note}</p>}
          <small>Page {one.page}</small>
        </div>
      ))}
    </Page>
  );
  const pages = layout === 'cut' ? (
    Array.from({ length: Math.ceil(found.cards.length / 4) }, (_, n) => found.cards.slice(n * 4, n * 4 + 4)).map((four, n) => (
      <section key={n} className="pdf-page cut">{four.map((card) => <div key={card.id}><b style={fit(card.front)}>{card.front}</b><span style={fit(card.back)}>{card.back}</span></div>)}</section>
    ))
  ) : (
    <>
      <section className="pdf-page pdf-cover">
        {layout === 'book' && <Cover book={book} />}
        <h1>{book.title}</h1>
        <p className="pdf-by">{book.author}</p>
        {layout === 'book' && <ul>{chosen.map((part) => <li key={part}><b>{found[part].length}</b> {parts[part]}</li>)}</ul>}
      </section>
      {chosen.includes('highlights') && marks('Highlights', found.highlights)}
      {chosen.includes('notes') && marks('My notes', found.notes)}
      {chosen.includes('bookmarks') && marks('Bookmarks', found.bookmarks)}
      {chosen.includes('words') && <Page title="Words">{found.words.map((one) => <div key={one.id} className="pdf-pair"><b>{one.word}</b><p>{one.definition}</p></div>)}</Page>}
      {chosen.includes('cards') && <Page title="Flashcards">{found.cards.map((one) => <div key={one.id} className="pdf-pair"><b>{one.front}</b><p>{one.back}</p></div>)}</Page>}
      {chosen.includes('quiz') && <Page title="Quiz">{found.quiz.map((q, n) => <div key={n} className="pdf-pair"><b>{n + 1}. {q.question}</b><ol type="A">{q.options.map((option) => <li key={option}>{option}</li>)}</ol></div>)}</Page>}
      {chosen.includes('quiz') && <Page title="Answers" apart>{found.quiz.map((q, n) => <div key={n} className="pdf-pair"><b>{n + 1}. {'ABCDEFGH'[q.options.indexOf(q.answer)]}, {q.answer}</b>{q.explanation && <p className="pdf-note">{q.explanation}</p>}</div>)}</Page>}
    </>
  );
  return (
    <Sheet wide title="Study PDF" onClose={onClose} footer={<Button kind="main" icon="picture_as_pdf" disabled={empty} onClick={print}>Print or save as PDF</Button>}>
      <div className="pdf-maker">
        <div className={`pdf-preview pdf ${layout}`} tabIndex={0} aria-label="The pages">{empty ? <p className="quiet">{layout === 'cut' ? 'This book has no flashcards yet.' : 'Choose something to put in the PDF.'}</p> : pages}</div>
        <div className="stack">
          <Segments label="Look" value={layout} onChange={setLayout} options={[['book', 'Like the book'], ['plain', 'Plain'], ['cut', 'Cards to cut']]} />
          {layout === 'cut' ? <p className="note">Questions on the left and answers on the right. Fold down the middle, then cut along the lines.</p> : (
            <Group>{(Object.entries(parts) as [Part, string][]).filter(([part]) => found[part].length).map(([part, name]) => <SwitchRow key={part} title={name} detail={String(found[part].length)} checked={!off.includes(part)} onChange={(on) => setOff(on ? off.filter((one) => one !== part) : [...off, part])} />)}</Group>
          )}
          <p className="note">In the next window, choose your printer, or “Save as PDF” to keep a file.</p>
        </div>
      </div>
      {createPortal(<div className={`print-root pdf ${layout}`}>{pages}</div>, document.body)}
    </Sheet>
  );
}
/** Long answers get smaller letters, so that they stay on their card. */
const fit = (text: string): CSSProperties => ({ fontSize: `${text.length > 420 ? 0.55 : text.length > 220 ? 0.72 : 1}em` });
function Page({ title, apart, children }: { title: string; apart?: boolean; children: ReactNode }) {
  return <section className={`pdf-page ${apart ? 'apart' : ''}`}><h2>{title}</h2>{children}</section>;
}
