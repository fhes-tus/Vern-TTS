import { useDeferredValue, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { change, changeUi, useApp, type OpenText } from '../app/store';
import { Button, Chips, IconButton, MenuButton, MenuItem, SearchField, Segments, Slider, SwitchRow, Tabs } from '../kit/kit';
import type { Book } from '../types';
import { deleteAnnotation, deleteHighlight, saveNote, type Marks } from './marks';
import { indexAt, readerFonts, fontFamily, toneOf, tones } from './paper';

export function Panel({ title, side, onClose, children, extra }: { title: string; side: 'left' | 'right'; onClose: () => void; children: ReactNode; extra?: ReactNode }) {
  return (
    <aside className={`reader-panel ${side}`} aria-label={title}>
      <div className="panel-head"><h2>{title}</h2>{extra}<IconButton icon="close" label={`Close ${title.toLowerCase()}`} onClick={onClose} /></div>
      <div className="panel-body">{children}</div>
    </aside>
  );
}

/** Contents, bookmarks and notes of the open book. */
export function Contents({ book, text, marks, pages, at, onGo, onClose }: { book: Book; text: OpenText; marks: Marks; pages: number[]; at: number; onGo: (sentence: number) => void; onClose: () => void }) {
  const [tab, setTab] = useState<'contents' | 'bookmarks' | 'notes'>('contents');
  const [editing, setEditing] = useState<{ id: string; text: string } | null>(null);
  const list = useRef<HTMLDivElement>(null);
  const toc = text.layout.toc;
  const here = toc.findLastIndex((entry) => entry[1] <= at);
  useEffect(() => {
    list.current?.querySelector('.here')?.scrollIntoView({ block: 'center' });
  }, [tab]);
  const page = (sentence: number) => indexAt(pages, sentence) + 1;
  const notes = [...marks.highlights.map((one) => ({ highlight: one, position: one.position })), ...marks.notes.filter((one) => one.kind === 'note').map((note) => ({ note, position: note.position }))].sort((a, b) => a.position - b.position) as ({ highlight?: Marks['highlights'][number]; note?: Marks['notes'][number]; position: number })[];
  return (
    <Panel title={book.title} side="left" onClose={onClose}>
      <Tabs value={tab} onChange={setTab} options={[['contents', 'Contents'], ['bookmarks', 'Bookmarks'], ['notes', 'Notes']]} />
      <div ref={list} className="panel-list">
        {tab === 'contents' && (toc.length ? toc.map(([title, sentence, level], n) => (
          <button type="button" key={n} className={`toc-item ${n === here ? 'here' : ''}`} aria-current={n === here || undefined} style={{ paddingLeft: 14 + Math.min(4, Math.max(0, level - 1)) * 18 }} onClick={() => onGo(sentence)}>
            <span>{title}</span><span className="quiet">{page(sentence)}</span>
          </button>
        )) : <p className="quiet">This text has no contents list. Use search, or the page line at the bottom.</p>)}
        {tab === 'bookmarks' && (marks.bookmarks.length ? marks.bookmarks.map((one) => (
          <div key={one.id} className="mark-item">
            <button type="button" onClick={() => onGo(one.position)}><span className="kicker">Page {page(one.position)}</span><span>{one.text || text.chunks[one.position]}</span></button>
            <IconButton icon="delete" size={19} label="Remove bookmark" onClick={() => void deleteAnnotation(one.id)} />
          </div>
        )) : <p className="quiet">No bookmarks yet. Press B, or the ribbon at the top, to keep a page.</p>)}
        {tab === 'notes' && (notes.length ? notes.map(({ highlight, note, position }) => {
          const id = (highlight ?? note)!.id;
          return (
            <div key={id} className="mark-item">
              {editing?.id === id && note ? (
                <form className="stack grow" onSubmit={(event) => { event.preventDefault(); if (editing.text.trim()) void saveNote(book.id, position, editing.text.trim(), id).then((kept) => kept && setEditing(null)); }}>
                  <label className="field"><span>Note</span><textarea autoFocus rows={4} maxLength={10_000} value={editing.text} onChange={(event) => setEditing({ id, text: event.target.value })} /></label>
                  <div className="inline"><Button type="submit" kind="main">Save</Button><Button kind="text" onClick={() => setEditing(null)}>Cancel</Button></div>
                </form>
              ) : (
                <>
                  <button type="button" onClick={() => onGo(position)}>
                    <span className="kicker">Page {page(position)}</span>
                    {highlight ? <span className="hl-line" data-hl={highlight.color.startsWith('#') ? 'own' : highlight.color} style={{ '--hl': highlight.color } as React.CSSProperties}>{text.chunks.slice(highlight.position, highlight.endPosition + 1).join(' ').slice(0, 260)}</span> : <span className="quiet">{text.chunks[position]?.slice(0, 120)}</span>}
                    {(highlight?.note || note?.text) && <span className="line-note">{highlight?.note || note?.text}</span>}
                  </button>
                  {note ? (
                    <MenuButton label="Note options"><MenuItem icon="edit" onClick={() => setEditing({ id, text: note.text })}>Edit</MenuItem><MenuItem icon="delete" danger onClick={() => void deleteAnnotation(id)}>Delete</MenuItem></MenuButton>
                  ) : <IconButton icon="delete" size={19} label="Remove highlight" onClick={() => void deleteHighlight(id)} />}
                </>
              )}
            </div>
          );
        }) : <p className="quiet">Select words in the text to highlight them or to write a note.</p>)}
      </div>
    </Panel>
  );
}

/** Search in the open book. */
export function Search({ text, pages, onGo, onQuery, onClose }: { text: OpenText; pages: number[]; onGo: (sentence: number) => void; onQuery: (query: string) => void; onClose: () => void }) {
  const [query, setQuery] = useState('');
  const wanted = useDeferredValue(query.trim().toLowerCase());
  useEffect(() => onQuery(wanted.length > 1 ? wanted : ''), [wanted, onQuery]);
  useEffect(() => () => onQuery(''), [onQuery]);
  const found = useMemo(() => {
    if (wanted.length < 2) return [];
    const out: { sentence: number; at: number }[] = [];
    for (let n = 0; n < text.chunks.length && out.length < 500; n++) {
      const at = text.chunks[n].toLowerCase().indexOf(wanted);
      if (at >= 0) out.push({ sentence: n, at });
    }
    return out;
  }, [text, wanted]);
  const [current, setCurrent] = useState(-1);
  const visit = (n: number) => {
    if (!found[n]) return;
    setCurrent(n);
    onGo(found[n].sentence);
  };
  return (
    <Panel title="Search" side="left" onClose={onClose}>
      <form onSubmit={(event) => { event.preventDefault(); visit((current + 1) % found.length); }}>
        <SearchField autoFocus placeholder="Search in this book" value={query} onChange={(next) => { setQuery(next); setCurrent(-1); }} />
      </form>
      <p className="note" aria-live="polite">{wanted.length < 2 ? 'Enter goes to the next match.' : found.length >= 500 ? 'The first 500 sentences' : `${found.length} ${found.length === 1 ? 'sentence' : 'sentences'}`}</p>
      <div className="panel-list">
        {found.map(({ sentence, at }, n) => {
          const chunk = text.chunks[sentence];
          const from = Math.max(0, at - 50);
          return (
            <button type="button" key={sentence} className={`toc-item found ${n === current ? 'here' : ''}`} onClick={() => visit(n)}>
              <span>{from ? '…' : ''}{chunk.slice(from, at)}<mark>{chunk.slice(at, at + wanted.length)}</mark>{chunk.slice(at + wanted.length, at + wanted.length + 90)}</span>
              <span className="quiet">{indexAt(pages, sentence) + 1}</span>
            </button>
          );
        })}
      </div>
    </Panel>
  );
}

/** How the text looks. It stands beside the page, so every change is seen at once. */
export function Look({ original, onClose }: { original: boolean; onClose: () => void }) {
  const settings = useApp((s) => s.settings);
  const ui = useApp((s) => s.ui);
  const tone = toneOf(settings.paperTone);
  return (
    <Panel title="Look" side="right" onClose={onClose}>
      <h3>Paper</h3>
      <div className="papers">
        {tones.map((one) => (
          <button type="button" key={one.id} className={`paper-choice ${one.id} ${tone === one.id ? 'on' : ''}`} aria-pressed={tone === one.id} onClick={() => void change({ paperTone: one.id })}>
            <span>Aa</span>{one.name}
          </button>
        ))}
      </div>
      {!original && (
        <>
          <h3>Layout</h3>
          <Segments label="Layout" value={settings.readerLayout} onChange={(readerLayout) => void change({ readerLayout })} options={[['single', 'One page'], ['double', 'Two'], ['scroll', 'Scroll']]} />
          {settings.readerLayout !== 'scroll' && (
            <>
              <h3>Page turn</h3>
              <Chips label="Page turn" value={ui.pageTurn} onChange={(pageTurn) => void changeUi({ pageTurn })} options={[['slide', 'Slide'], ['curl', 'Page curl'], ['flip', 'Light flip'], ['none', 'None']]} />
            </>
          )}
          <h3>Typeface</h3>
          <div className="fonts">
            {readerFonts.map(([id, name]) => (
              <button type="button" key={id} className={`chip ${settings.readerFont === id ? 'on' : ''}`} aria-pressed={settings.readerFont === id} style={{ fontFamily: fontFamily(id) }} onClick={() => void change({ readerFont: id })}>{name}</button>
            ))}
          </div>
          <div className="look-sliders">
            <Slider label="Text size" value={settings.fontSize} min={12} max={40} step={1} show={(value) => `${value}`} onChange={(fontSize) => void change({ fontSize })} />
            <Slider label="Line spacing" value={settings.lineSpacing} min={1.2} max={2.2} step={0.05} show={(value) => value.toFixed(2)} onChange={(lineSpacing) => void change({ lineSpacing })} />
          </div>
          <h3>Line width</h3>
          <Segments label="Line width" value={ui.width} onChange={(width) => void changeUi({ width })} options={[['narrow', 'Narrow'], ['normal', 'Normal'], ['wide', 'Wide']]} />
          <h3>Edges</h3>
          <Segments label="Edges" value={ui.align} onChange={(align) => void changeUi({ align })} options={[['left', 'Ragged'], ['justify', 'Straight']]} />
          <div className="card group">
            <SwitchRow title="Pictures" checked={ui.pictures} onChange={(pictures) => void changeUi({ pictures })} />
            <SwitchRow title="Bionic reading" detail="The start of each word is bold" checked={settings.bionicReading} onChange={(bionicReading) => void change({ bionicReading })} />
            <SwitchRow title="Section labels" detail="Numbers beside the paragraphs" checked={settings.showSectionNumbers} onChange={(showSectionNumbers) => void change({ showSectionNumbers })} />
            <SwitchRow title="Follow the voice" detail="Pages turn while you listen" checked={ui.followSpeech} onChange={(followSpeech) => void changeUi({ followSpeech })} />
          </div>
        </>
      )}
      {original && <p className="note">The original keeps its own letters and layout. A dark paper darkens its pages too. Hold Ctrl and turn the wheel to zoom.</p>}
    </Panel>
  );
}
