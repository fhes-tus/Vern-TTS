import {
  memo,
  useCallback,
  useEffect,
  useImperativeHandle,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
  type Ref,
} from 'react';
import { readAddress } from '../text/pdf-pictures';
import { PdfPicture } from './pdf-picture';
import type { Block, Layout, Range } from '../text/model';
import type { OpenText } from '../app/store';

export type Section = { blocks: Block[]; s: number; e: number };
/** Parts that are drawn at once. They begin where a chapter does, or after enough blocks. */
export function sectionsOf(layout: Layout, sentences: number): Section[] {
  const starts = new Set(layout.toc.filter((entry) => entry[2] <= 2).map((entry) => entry[1]));
  const sections: Section[] = [];
  let open: Block[] = [];
  let weight = 0;
  const close = () => {
    if (open.length) sections.push({ blocks: open, s: open[0].s, e: 0 });
    open = [];
    weight = 0;
  };
  for (const block of layout.blocks) {
    const size = 'e' in block ? block.e - block.s : 1;
    const chapter = block.t === 'h' && (starts.has(block.s) || (block.l ?? 2) <= 1);
    if (open.length && ((chapter && weight > 2) || weight + size > 420 || open.length >= 160)) close();
    open.push(block);
    weight += size;
  }
  close();
  if (!sections.length) sections.push({ blocks: [{ t: 'p', s: 0, e: sentences }], s: 0, e: sentences });
  sections[0].s = 0;
  sections.forEach((section, at) => (section.e = sections[at + 1]?.s ?? sentences));
  return sections;
}
export const sectionAt = (sections: Section[], sentence: number) => {
  let found = 0;
  for (let at = 0; at < sections.length && sections[at].s <= sentence; at++) found = at;
  return found;
};

type Look = { book: string; bionic: boolean; pictures: boolean; picture: (src: string) => string | undefined };
type Marks = Map<number, [number, number, string][]>;
const bionic = (text: string): ReactNode[] =>
  text.split(/(\p{L}+)/u).map((part, at) =>
    at % 2 ? (
      <span key={at}>
        <b>{part.slice(0, Math.ceil(part.length * 0.45))}</b>
        {part.slice(Math.ceil(part.length * 0.45))}
      </span>
    ) : (
      part
    ),
  );
const tags: Record<string, 'b' | 'i' | 'u' | 's' | 'sup' | 'sub' | 'code'> = { b: 'b', i: 'i', u: 'u', s: 's', '^': 'sup', _: 'sub', c: 'code' };
function sentence(text: string, marks: [number, number, string][] | undefined, look: Look): ReactNode {
  const plain = (part: string) => (look.bionic ? bionic(part) : part);
  if (!marks) return plain(text);
  const out: ReactNode[] = [];
  let at = 0;
  for (const [from, to, kinds] of marks) {
    if (from < at) continue;
    if (from > at) out.push(<span key={at}>{plain(text.slice(at, from))}</span>);
    let part: ReactNode = plain(text.slice(from, to));
    for (const kind of new Set(kinds)) {
      const Tag = tags[kind];
      if (Tag) part = <Tag>{part}</Tag>;
    }
    out.push(<span key={`m${from}`}>{part}</span>);
    at = to;
  }
  if (at < text.length) out.push(<span key={at}>{plain(text.slice(at))}</span>);
  return out;
}
const SectionView = memo(function SectionView({ section, chunks, marks, look }: { section: Section; chunks: string[]; marks: Marks; look: Look }) {
  const spans = ([s, e]: Range, lines?: number[]) => {
    const out: ReactNode[] = [];
    for (let n = s; n < e; n++) {
      out.push(
        <span key={n} data-s={n}>
          {sentence(chunks[n], marks.get(n), look)}
        </span>,
      );
      if (n < e - 1) out.push(lines?.includes(n + 1) ? <br key={`br${n}`} /> : ' ');
    }
    return out;
  };
  return (
    <>
      {section.blocks.map((block, at) => {
        switch (block.t) {
          case 'hr':
            return <hr key={at} />;
          case 'img': {
            if (readAddress(block.src))
              return look.pictures ? <figure key={at} data-at={block.s}><PdfPicture book={look.book} src={block.src} w={block.w} h={block.h} /></figure> : null;
            const src = look.pictures ? look.picture(block.src) : undefined;
            return src ? (
              <figure key={at} data-at={block.s}>
                <img src={src} alt={block.alt ?? ''} loading="lazy" />
              </figure>
            ) : null;
          }
          case 'table': {
            const columns = Math.max(...block.rows.map((row) => row.length));
            return (
              <div key={at} className="table">
                <table>
                  <tbody>
                    {block.rows.map((row, r) => (
                      <tr key={r}>
                        {row.map((cell, c) => (
                          <td key={c} className={chunks.slice(...cell).some((text) => /\S{25}/.test(text)) ? 'long' : undefined} colSpan={c === row.length - 1 ? columns - c : 1}>{spans(cell, block.lines)}</td>
                        ))}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            );
          }
          default: {
            const content = spans([block.s, block.e]);
            const className = `${block.t} ${block.a ? `a-${block.a}` : ''} ${block.j ? 'joined' : ''}`;
            if (block.t === 'h') {
              const Tag = `h${Math.min(6, Math.max(1, block.l ?? 2))}` as 'h1';
              return <Tag key={at} className={className} data-n={block.s + 1}>{content}</Tag>;
            }
            if (block.t === 'li')
              return (
                <p key={at} className={className} style={{ '--level': block.l ?? 1 } as React.CSSProperties} data-marker={block.m}>
                  {content}
                </p>
              );
            return block.t === 'pre' ? <pre key={at} className={className}>{content}</pre> : <p key={at} className={className} data-n={block.s + 1}>{content}</p>;
          }
        }
      })}
    </>
  );
});

export type TextHandle = {
  turn: (step: 1 | -1) => void;
  /** Shows a sentence. `smooth` is for following the voice. */
  show: (sentence: number, smooth?: boolean) => void;
  root: () => HTMLElement | null;
};
export type TextLook = Look & {
  mode: 'pages' | 'scroll';
  double: boolean;
  turn: 'slide' | 'curl' | 'flip' | 'none';
  /** Changes when anything about the letters changes, so pages are measured again. */
  stamp: string;
};
type Props = {
  ref: Ref<TextHandle>;
  text: OpenText;
  start: number;
  look: TextLook;
  /** Colour names by sentence. */
  highlights: Map<number, string>;
  bookmarks: Set<number>;
  spoken: number | null;
  /** The place, the last sentence that can be seen, and whether the reader went there by hand. */
  onPlace: (sentence: number, last: number, turned: boolean) => void;
  onEnd: () => void;
};

export function TextView(props: Props) {
  const { text, look } = props;
  const sections = useMemo(() => sectionsOf(text.layout, text.chunks.length), [text]);
  const marks = useMemo(() => {
    const found: Marks = new Map();
    for (const [at, from, to, kinds] of text.layout.marks) {
      const list = found.get(at);
      if (list) list.push([from, to, kinds]);
      else found.set(at, [[from, to, kinds]]);
    }
    for (const list of found.values()) list.sort((a, b) => a[0] - b[0]);
    return found;
  }, [text]);
  const shared = { ...props, sections, marks };
  return look.mode === 'scroll' ? <Scrolled {...shared} /> : <Paged {...shared} />;
}
type Shared = Props & { sections: Section[]; marks: Marks };

/** Paints what changes often (voice, highlights, bookmarks) straight on the sentences, without drawing the text again. */
function usePaint(root: React.RefObject<HTMLElement | null>, { highlights, bookmarks, spoken }: Props, drawn: unknown) {
  useLayoutEffect(() => {
    for (const span of root.current?.querySelectorAll<HTMLElement>('[data-s]') ?? []) {
      const at = Number(span.dataset.s);
      const colour = highlights.get(at);
      if (colour) {
        span.dataset.hl = colour.startsWith('#') ? 'own' : colour;
        if (colour.startsWith('#')) span.style.setProperty('--hl', colour);
      } else if (span.dataset.hl) delete span.dataset.hl;
      span.classList.toggle('kept', bookmarks.has(at));
    }
  }, [root, highlights, bookmarks, drawn]);
  useLayoutEffect(() => {
    const spans = root.current?.querySelectorAll(`[data-s="${spoken}"]`) ?? [];
    spans.forEach((span) => span.classList.add('spoken'));
    return () => spans.forEach((span) => span.classList.remove('spoken'));
  }, [root, spoken, drawn]);
}

function Paged(props: Shared) {
  const { ref, text, start, look, sections, marks, onPlace, onEnd } = props;
  const [at, setAt] = useState(() => sectionAt(sections, start));
  const frame = useRef<HTMLDivElement>(null);
  const flow = useRef<HTMLDivElement>(null);
  const page = useRef(0);
  const pages = useRef(1);
  /** What the next measuring should show: a sentence, or the last page after turning back. */
  const goal = useRef<number | 'last'>(start);
  const anchor = useRef(start);
  const [size, setSize] = useState('');
  usePaint(flow, props, `${at}${look.stamp}`);

  const move = useCallback((animate: boolean) => {
    const element = flow.current!;
    const stride = frame.current!.clientWidth + parseFloat(getComputedStyle(element).columnGap || '0');
    element.style.transition = animate ? '' : 'none';
    element.style.transform = `translateX(${-page.current * stride}px)`;
  }, []);
  const report = useCallback((keep?: number) => {
    const element = flow.current!;
    const box = frame.current!;
    const gap = parseFloat(getComputedStyle(element).columnGap || '0');
    const left = page.current * (box.clientWidth + gap);
    const origin = element.getBoundingClientRect().left;
    let first = -1;
    let last = -1;
    for (const span of element.querySelectorAll<HTMLElement>('[data-s]')) {
      const rects = span.getClientRects();
      if (!rects.length) continue;
      const from = rects[0].left - origin;
      const to = rects[rects.length - 1].left - origin;
      if (first < 0 && from >= left - 2 && from < left + box.clientWidth) first = Number(span.dataset.s);
      if (to >= left - 2 && to < left + box.clientWidth) last = Number(span.dataset.s);
      if (from >= left + box.clientWidth) break;
    }
    // A page inside one long sentence belongs to that sentence.
    if (first < 0) first = last >= 0 ? last : anchor.current;
    last = Math.max(first, last);
    // The exact sentence stays the place while its page is only drawn again, so the place never creeps back.
    anchor.current = keep !== undefined && keep >= first && keep <= last ? keep : first;
    onPlace(anchor.current, last, keep === undefined);
  }, [onPlace]);
  const pageOf = useCallback((sentence: number) => {
    const element = flow.current!;
    const span = element.querySelector(`[data-s="${sentence}"]`);
    if (!span) return 0;
    const gap = parseFloat(getComputedStyle(element).columnGap || '0');
    const x = span.getClientRects()[0].left - element.getBoundingClientRect().left;
    return Math.max(0, Math.floor((x + 2) / (frame.current!.clientWidth + gap)));
  }, []);
  const measure = useCallback(() => {
    const element = flow.current;
    const box = frame.current;
    if (!element || !box || !box.clientWidth) return;
    const gap = parseFloat(getComputedStyle(element).columnGap || '0');
    // The last spread may hold one column only, so this rounds up.
    pages.current = Math.max(1, Math.ceil((element.scrollWidth + gap) / (box.clientWidth + gap) - 0.04));
    page.current = goal.current === 'last' ? pages.current - 1 : Math.min(pages.current - 1, pageOf(goal.current));
    move(false);
    report(goal.current === 'last' ? undefined : goal.current);
  }, [move, pageOf, report]);
  // Letters, window size or section changed: find the place again.
  useLayoutEffect(() => {
    let live = true;
    measure();
    goal.current = goal.current === 'last' ? anchor.current : goal.current;
    const again = () => {
      if (!live) return;
      goal.current = anchor.current;
      measure();
    };
    void document.fonts.ready.then(again);
    const pictures = [...(flow.current?.querySelectorAll('img') ?? [])].filter((one) => !one.complete);
    pictures.forEach((one) => one.addEventListener('load', again, { once: true }));
    return () => {
      live = false;
      pictures.forEach((one) => one.removeEventListener('load', again));
    };
  }, [at, look.stamp, look.double, look.pictures, look.picture, size, measure]);
  useEffect(() => {
    const observer = new ResizeObserver(() => {
      goal.current = anchor.current;
      setSize(`${frame.current?.clientWidth}x${frame.current?.clientHeight}`);
    });
    observer.observe(frame.current!);
    return () => observer.disconnect();
  }, []);

  /** Leaves a picture of this page on top and lets it go, so the new page is already there below. */
  const leave = useCallback(
    (step: 1 | -1) => {
      const box = frame.current!;
      if ((look.turn !== 'curl' && look.turn !== 'flip') || matchMedia('(prefers-reduced-motion: reduce)').matches) return;
      if (document.documentElement.hasAttribute('data-still')) return;
      box.parentElement!.querySelectorAll('.leaving').forEach((one) => one.remove());
      const copy = box.cloneNode(true) as HTMLElement;
      copy.setAttribute('aria-hidden', 'true');
      copy.className = `${box.className} leaving ${look.turn} ${step > 0 ? 'on' : 'back'}`;
      copy.querySelectorAll('[data-s]').forEach((one) => one.removeAttribute('data-s'));
      Object.assign(copy.style, { left: `${box.offsetLeft}px`, width: `${box.offsetWidth}px` });
      box.after(copy);
      copy.addEventListener('animationend', (event) => event.target === copy && copy.remove());
      setTimeout(() => copy.remove(), 900);
    },
    [look.turn],
  );
  const turn = useCallback(
    (step: 1 | -1) => {
      const next = page.current + step;
      if (next >= 0 && next < pages.current) {
        leave(step);
        page.current = next;
        move(look.turn === 'slide');
        report();
        return;
      }
      if (at + step < 0) return;
      if (at + step >= sections.length) return onEnd();
      leave(step);
      goal.current = step > 0 ? sections[at + 1].s : 'last';
      setAt(at + step);
    },
    [at, sections, leave, move, report, look.turn, onEnd],
  );
  const show = useCallback(
    (sentence: number) => {
      const target = sectionAt(sections, sentence);
      goal.current = sentence;
      anchor.current = sentence;
      if (target !== at) return setAt(target);
      const next = Math.min(pages.current - 1, pageOf(sentence));
      if (next !== page.current) {
        page.current = next;
        move(look.turn === 'slide');
      }
      report(sentence);
    },
    [at, sections, move, pageOf, report, look.turn],
  );
  useImperativeHandle(ref, () => ({ turn, show, root: () => flow.current }), [turn, show]);
  const wheel = useRef(0);
  return (
    <div
      className={`text paged ${look.double ? 'double' : ''}`}
      onWheel={(event) => {
        const now = performance.now();
        if (event.ctrlKey || Math.abs(event.deltaY) < 8 || now - wheel.current < 260) return;
        wheel.current = now;
        turn(event.deltaY > 0 ? 1 : -1);
      }}
    >
      <div className="frame" ref={frame}>
        <div className="flow" ref={flow}>
          <SectionView section={sections[at]} chunks={text.chunks} marks={marks} look={look} />
        </div>
      </div>
      <button type="button" className="edge left" aria-label="Previous page" tabIndex={-1} onClick={() => turn(-1)} />
      <button type="button" className="edge right" aria-label="Next page" tabIndex={-1} onClick={() => turn(1)} />
    </div>
  );
}

function Scrolled(props: Shared) {
  const { ref, text, start, look, sections, marks, onPlace } = props;
  const root = useRef<HTMLDivElement>(null);
  const [near, setNear] = useState<[number, number]>(() => {
    const at = sectionAt(sections, start);
    return [Math.max(0, at - 1), Math.min(sections.length - 1, at + 1)];
  });
  const wanted = useRef<number | null>(start);
  usePaint(root, props, `${near}${look.stamp}`);
  // Height of what is not drawn, from its letters; the browser keeps the view still when the real one differs.
  const guess = useCallback(
    (section: Section) => {
      let letters = 0;
      for (let n = section.s; n < section.e; n++) letters += text.chunks[n].length;
      return Math.round(letters * 0.42 + section.blocks.length * 14);
    },
    [text],
  );
  const heights = useRef(new Map<number, number>());
  useLayoutEffect(() => heights.current.clear(), [look.stamp]);
  const scroll = useCallback(() => {
    const box = root.current!;
    const top = box.getBoundingClientRect().top;
    const parts = [...box.querySelectorAll<HTMLElement>('[data-section]')];
    let current = 0;
    for (const part of parts) {
      const rect = part.getBoundingClientRect();
      if (rect.top <= top + 60) current = Number(part.dataset.section);
      if (part.childElementCount) heights.current.set(Number(part.dataset.section), rect.height);
    }
    setNear((now) => {
      const next: [number, number] = [Math.max(0, current - 1), Math.min(sections.length - 1, current + 2)];
      return next[0] === now[0] && next[1] === now[1] ? now : next;
    });
    let first = -1;
    let last = -1;
    const bottom = top + box.clientHeight;
    for (const span of parts[current].querySelectorAll<HTMLElement>('[data-s]')) {
      const rect = span.getBoundingClientRect();
      if (first < 0 && rect.top >= top + 24) first = Number(span.dataset.s);
      if (rect.bottom > bottom) break;
      last = Number(span.dataset.s);
    }
    if (first >= 0) onPlace(first, box.scrollTop + box.clientHeight >= box.scrollHeight - 4 ? sections.at(-1)!.e - 1 : Math.max(first, last), true);
  }, [onPlace, sections]);
  const show = useCallback(
    (sentence: number, smooth = false) => {
      const box = root.current!;
      const span = box.querySelector(`[data-s="${sentence}"]`);
      if (!span) {
        wanted.current = sentence;
        const at = sectionAt(sections, sentence);
        setNear([Math.max(0, at - 1), Math.min(sections.length - 1, at + 1)]);
        return;
      }
      const rect = span.getBoundingClientRect();
      const frame = box.getBoundingClientRect();
      // Following the voice moves only when the sentence is about to leave the window.
      if (smooth && rect.top > frame.top + 70 && rect.bottom < frame.bottom - frame.height * 0.22) return;
      box.scrollBy({ top: rect.top - frame.top - (smooth ? frame.height * 0.28 : 60), behavior: smooth ? 'smooth' : 'instant' });
    },
    [sections],
  );
  useLayoutEffect(() => {
    if (wanted.current === null) return;
    const sentence = wanted.current;
    wanted.current = null;
    show(sentence);
    void document.fonts.ready.then(() => root.current && show(sentence));
  }, [near, show]);
  useImperativeHandle(
    ref,
    () => ({
      show,
      root: () => root.current,
      turn: (step) => root.current?.scrollBy({ top: step * (root.current.clientHeight - 90), behavior: 'smooth' }),
    }),
    [show],
  );
  const timer = useRef(0);
  return (
    <div
      ref={root}
      className="text scrolled"
      tabIndex={-1}
      onScroll={() => {
        cancelAnimationFrame(timer.current);
        timer.current = requestAnimationFrame(scroll);
      }}
    >
      {sections.map((section, at) => {
        const drawn = at >= near[0] && at <= near[1];
        return (
          <section key={at} data-section={at} style={drawn ? undefined : { height: heights.current.get(at) ?? guess(section) }}>
            {drawn && <SectionView section={section} chunks={text.chunks} marks={marks} look={look} />}
          </section>
        );
      })}
    </div>
  );
}
