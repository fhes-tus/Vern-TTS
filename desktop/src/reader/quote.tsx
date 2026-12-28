// A picture of lines from a book, to save or paste somewhere (QuoteShareDialog.kt and QuoteCardRenderer).
import { useEffect, useRef, useState } from 'react';
import { fail, say } from '../app/store';
import { Cover } from '../kit/cover';
import { Button, Segments, Sheet, SwitchRow } from '../kit/kit';
import { logo } from '../kit/logo';
import type { Book } from '../types';
import { shortened } from './shorten';

type Palette = [id: string, name: string, background: string, ink: string];
const palettes: Palette[] = [
  ['cover', 'Cover', '#1d1b20', '#ffffff'],
  ['cream', 'Cream', '#f6f0e6', '#292925'],
  ['ink', 'Ink', '#142034', '#f7f0e7'],
  ['charcoal', 'Charcoal', '#1f1f24', '#f8f5ea'],
  ['sage', 'Sage', '#dce8dd', '#20352b'],
  ['rose', 'Rose', '#f3e0e5', '#4c2633'],
  ['sky', 'Sky', '#dceaf7', '#213a53'],
  ['terracotta', 'Terracotta', '#914b38', '#fff0dc'],
  ['snow', 'Snow', '#fafaf8', '#25282c'],
];
const shapes = { story: [1080, 1920], square: [1080, 1080], wide: [1800, 945] } as const;
type Shape = keyof typeof shapes;
let lastShape: Shape = 'square';
let lastStyle = 0;

export function QuoteSheet({ text: first, book, onClose }: { text: string; book: Book; onClose: () => void }) {
  const [said] = useState(() => first.replace(/\s+/g, ' ').trim().slice(0, 2400));
  const [text, setText] = useState(said);
  const [style, setStyle] = useState(lastStyle);
  const [shape, setShape] = useState<Shape>(lastShape);
  const [source, setSource] = useState(true);
  const [cover, setCover] = useState<HTMLImageElement | null>(null);
  const canvas = useRef<HTMLCanvasElement>(null);
  const jacket = useRef<HTMLDivElement>(null);
  const words = shortened(said, text);
  const [width, height] = shapes[shape];
  useEffect(() => { lastShape = shape; lastStyle = style; }, [shape, style]);
  // The jacket Vern draws for a book without a cover is a picture made of shapes: it goes on the card the same way.
  useEffect(() => {
    let live = true;
    const drawn = jacket.current?.querySelector('svg');
    const picture = new Image();
    picture.onload = () => live && setCover(picture);
    if (book.cover) picture.src = book.cover;
    else if (drawn) {
      const copy = drawn.cloneNode(true) as SVGElement;
      copy.setAttribute('width', '400');
      copy.setAttribute('height', '600');
      picture.src = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(new XMLSerializer().serializeToString(copy))}`;
    }
    return () => { live = false; };
  }, [book]);
  useEffect(() => {
    let live = true;
    void Promise.all(['500 60px Literata', '400 30px Outfit', '600 30px Outfit'].map((font) => document.fonts.load(font))).then(() => {
      if (live && canvas.current && words) draw(canvas.current, words, source ? book.title : '', source ? book.author : '', palettes[style], cover, shape);
    });
    return () => { live = false; };
  }, [words, style, source, book, cover, shape]);
  const picture = () => new Promise<Blob>((resolve, reject) => canvas.current!.toBlob((blob) => (blob ? resolve(blob) : reject(new Error('The picture could not be made.'))), 'image/png'));
  const copy = () => void navigator.clipboard.write([new ClipboardItem({ 'image/png': picture() })]).then(() => say('Picture copied'), fail);
  const save = async () => {
    try {
      const url = URL.createObjectURL(await picture());
      Object.assign(document.createElement('a'), { href: url, download: `Lines from ${book.title.replace(/[\\/:*?"<>|]/g, ' ').slice(0, 80)}.png` }).click();
      setTimeout(() => URL.revokeObjectURL(url), 30_000);
      say('Saved to your Downloads');
    } catch (reason) { fail(reason); }
  };
  return (
    <Sheet wide title="Share lines" onClose={onClose} footer={<><Button icon="download" disabled={!words} onClick={() => void save()}>Save</Button><Button kind="main" icon="content_copy" disabled={!words} onClick={copy}>Copy picture</Button></>}>
      <div className="quote-maker">
        <div className="quote-stage"><canvas ref={canvas} className={shape} width={width} height={height} role="img" aria-label={`Lines: ${words ?? text}`} /></div>
        <div className="stack">
          <Segments label="Shape" value={shape} onChange={setShape} options={[['story', 'Story'], ['square', 'Square'], ['wide', 'Wide']]} />
          <div className="palettes" role="group" aria-label="Colours">
            {palettes.map(([id, name, back, ink], at) => (
              <button type="button" key={id} title={name} aria-label={name} aria-pressed={at === style} style={{ background: back, color: ink }} onClick={() => setStyle(at)}>{id === 'cover' ? <Cover book={book} /> : 'Aa'}</button>
            ))}
          </div>
          <label className="field"><span>Words</span><textarea rows={7} maxLength={2600} value={text} aria-invalid={!words} onChange={(event) => setText(event.target.value)} /></label>
          <p className={words ? 'note' : 'problem'}>{words ? 'You can leave words out. Vern marks the gap with “…”.' : 'These words are not in the book. You can leave words out, not change them.'} {text !== said && <button type="button" className="link" onClick={() => setText(said)}>Put all words back</button>}</p>
          <div className="card group"><SwitchRow title="Title and author" checked={source} onChange={setSource} /></div>
        </div>
      </div>
      <div ref={jacket} hidden><Cover book={{ ...book, cover: null }} /></div>
    </Sheet>
  );
}
function draw(canvas: HTMLCanvasElement, text: string, title: string, author: string, [id, , back, ink]: Palette, cover: HTMLImageElement | null, shape: Shape) {
  const [width, height] = shapes[shape];
  const pen = canvas.getContext('2d')!;
  const wide = shape === 'wide';
  const edge = 96;
  pen.setTransform(1, 0, 0, 1, 0, 0);
  pen.textAlign = 'left';
  pen.textBaseline = 'alphabetic';
  pen.fillStyle = back;
  pen.fillRect(0, 0, width, height);
  if (id === 'cover' && cover) {
    // The book's own colours behind the words, out of focus and dark enough to read on.
    const scale = Math.max(width / cover.width, height / cover.height) * 1.3;
    pen.save();
    pen.filter = 'blur(70px) saturate(1.15)';
    pen.drawImage(cover, (width - cover.width * scale) / 2, (height - cover.height * scale) / 2, cover.width * scale, cover.height * scale);
    pen.restore();
    pen.fillStyle = 'rgb(14 12 18 / .56)';
    pen.fillRect(0, 0, width, height);
  }
  const story = shape === 'story';
  const ratio = cover ? cover.width / cover.height : 0;
  const coverWide = Math.min((story ? 180 : wide ? height - edge * 2 : 132) * ratio, width / 3);
  const coverHigh = ratio ? coverWide / ratio : 0;
  const foot = height - (story ? 190 : edge);
  const coverTop = wide ? (height - coverHigh) / 2 : foot - coverHigh;
  if (cover) pen.drawImage(cover, edge, coverTop, coverWide, coverHigh);
  const left = wide && cover ? edge + coverWide + 80 : edge;
  const across = width - edge - left;
  const top = story ? 210 : edge;
  const lay = (words: string, font: string, room: number, most = Infinity) => {
    pen.font = font;
    const lines: string[] = [];
    let line = '';
    for (const word of words.match(/\S+\s*/g)?.flatMap((one) => (pen.measureText(one).width > room ? [...one] : [one])) ?? []) {
      if (line && pen.measureText((line + word).trimEnd()).width > room) { lines.push(line.trimEnd()); line = word; } else line += word;
    }
    if (line) lines.push(line.trimEnd());
    if (lines.length <= most) return lines;
    let last = `${lines[most - 1]}…`;
    while (last.length > 2 && pen.measureText(last).width > room) last = `${last.slice(0, -2)}…`;
    return [...lines.slice(0, most - 1), last];
  };
  const brandFont = '600 32px Outfit, sans-serif';
  pen.font = brandFont;
  const brandWide = pen.measureText('Vern').width + 58;
  const creditRoom = wide ? across : width - edge * 2 - coverWide - 64 - brandWide;
  const nameFont = '600 34px Outfit, sans-serif';
  const smallFont = '400 30px Outfit, sans-serif';
  const name = title ? lay(title, nameFont, creditRoom, 2) : [];
  const by = author ? lay(author, smallFont, creditRoom, 1) : [];
  const creditHigh = name.length * 42 + by.length * 42;
  // The words shrink until all of them fit; nothing is ever cut.
  const room = wide ? height - edge * 2 - creditHigh - 44 : foot - Math.max(coverHigh, 60) - 72 - top;
  let size = story ? 84 : wide ? 66 : 72;
  const font = () => `500 ${size}px Literata, Georgia, serif`;
  let lines = lay(text, font(), across);
  while (lines.length * size * 1.36 > room && size > 12) { size -= 1.5; lines = lay(text, font(), across); }
  const high = lines.length * size * 1.36;
  const wordsTop = wide ? (height - high - 44 - creditHigh) / 2 : top + (room - high) / 2;
  pen.fillStyle = ink;
  pen.font = font();
  lines.forEach((line, at) => pen.fillText(line, left, wordsTop + size * 1.02 + at * size * 1.36));
  const creditLeft = wide ? left : edge + (cover ? coverWide + 32 : 0);
  let y = wide ? wordsTop + high + 44 : foot - Math.max(coverHigh, creditHigh) / 2 - creditHigh / 2;
  pen.font = nameFont;
  for (const line of name) pen.fillText(line, creditLeft, (y += 42) - 9);
  pen.font = smallFont;
  pen.globalAlpha = 0.84;
  for (const line of by) pen.fillText(line, creditLeft, (y += 42) - 9);
  pen.globalAlpha = 1;
  const line = wide ? height - 44 : foot - Math.max(coverHigh, 60) / 2 + 11;
  const brandLeft = width - edge - brandWide;
  pen.font = brandFont;
  pen.fillText('Vern', brandLeft + 58, line);
  drawLogo(pen, brandLeft, line - 32);
}
function drawLogo(pen: CanvasRenderingContext2D, x: number, y: number) {
  pen.save();
  pen.translate(x, y);
  pen.scale(46 / 966, 46 / 966);
  pen.fill(new Path2D(logo), 'evenodd');
  pen.restore();
}
