// Vern's own jackets (GeneratedBookCover.kt), for books without a cover of their own.
import { useId } from 'react';

const palettes = [
  ['#e6c958', '#242c2a', '#2b5550', '#f4e6af'],
  ['#264b55', '#f7eee0', '#e5aa70', '#89b5b9'],
  ['#e9e3d7', '#2b3935', '#567e65', '#acc4af'],
  ['#a74537', '#fff2d6', '#efb76d', '#6d302e'],
  ['#303c70', '#f4ead5', '#b9c3d9', '#dc9b7b'],
  ['#e6b9b2', '#422d35', '#78516a', '#f6dbbd'],
  ['#2b4536', '#f2e7c8', '#a7b784', '#e4b96d'],
  ['#ddd9eb', '#373449', '#7c779e', '#b0bed3'],
];
/** Java's String.hashCode, so a book has the same jacket on the phone and here. */
export function hash(text: string) {
  let value = 0;
  for (let at = 0; at < text.length; at++) value = (Math.imul(31, value) + text.charCodeAt(at)) | 0;
  return value;
}
export type CoverBook = { id: string; title: string; author?: string; format?: string; cover?: string | null };

function lines(title: string, size: number) {
  const words = title.split(' ');
  const found: string[] = [];
  let line = '';
  for (const word of words) {
    const next = line ? `${line} ${word}` : word;
    if (line && next.length * size * 0.53 > 328) {
      found.push(line);
      line = word;
    } else line = next;
  }
  return line ? [...found, line] : found;
}
function Jacket({ book }: { book: CoverBook }) {
  const clip = useId();
  const seed = hash(book.id || book.title) >>> 1;
  const [paper, ink, field, fold] = palettes[seed % palettes.length];
  const title =
    book.title
      .trim()
      .replace(/\.(pdf|epub|docx|pptx|ppt|txt|md|html?|csv|json|jpe?g|png|webp)$/i, '')
      .replace(/_/g, ' ')
      .replace(/\s+/g, ' ')
      .slice(0, 280) || 'Untitled document';
  let size = 52;
  let rows = lines(title, size);
  while (rows.length * size * 1.22 > 262 && size > 30) rows = lines(title, (size -= 2));
  if (rows.length > 6) rows = [...rows.slice(0, 5), `${rows[5]}…`];
  const author = (book.author ?? '').trim();
  const end = 38 + rows.length * size * 1.22;
  return (
    <svg viewBox="0 0 400 600" preserveAspectRatio="xMidYMid slice" role="img" aria-label={`Cover of ${title}`}>
      <rect width="400" height="600" fill={paper} />
      <clipPath id={clip}>
        <rect x="36" y="382" width="328" height="144" />
      </clipPath>
      <g clipPath={`url(#${clip})`}>
        {seed % 3 === 0 ? (
          <>
            <rect x="36" y="382" width="204" height="144" fill={field} />
            <ellipse cx="254" cy="526" rx="110" ry="144" fill={field} />
            <rect x="240" y="382" width="124" height="144" fill={fold} />
            <ellipse cx="240" cy="526" rx="60" ry="144" fill={paper} />
          </>
        ) : seed % 3 === 1 ? (
          <>
            <ellipse cx="180" cy="454" rx="144" ry="72" fill={field} />
            <rect x="200" y="382" width="164" height="144" fill={fold} />
            <rect x="200" y="382" width="8" height="144" fill={paper} />
          </>
        ) : (
          <>
            <rect x="36" y="382" width="328" height="144" fill={field} />
            <path d="M36 526L364 382V526Z" fill={fold} />
            <rect x="192" y="382" width="8" height="144" fill={paper} />
          </>
        )}
      </g>
      <g fill={ink} fontFamily="Outfit, sans-serif">
        <text fontSize={size} fontWeight="400">
          {rows.map((row, at) => (
            <tspan key={at} x="36" y={38 + size * 0.92 + at * size * 1.22}>
              {row}
            </tspan>
          ))}
        </text>
        {author && end < 340 && (
          <text x="36" y={end + 30} fontSize="23">
            {author.length > 28 ? `${author.slice(0, 27)}…` : author}
          </text>
        )}
        <text x="36" y="566" fontSize="17" fontWeight="500">
          {(book.format ?? '').toUpperCase()}
        </text>
        <text x="364" y="566" fontSize="17" fontWeight="500" textAnchor="end">
          Vern
        </text>
      </g>
    </svg>
  );
}
/** A book standing on the page: spine crease, soft shadow. */
export function Cover({ book, onClick, className = '' }: { book: CoverBook; onClick?: () => void; className?: string }) {
  const face = book.cover ? <img src={book.cover} alt={`Cover of ${book.title}`} draggable={false} /> : <Jacket book={book} />;
  return onClick ? (
    <button type="button" className={`cover ${className}`} onClick={onClick} aria-label={`About ${book.title}`}>
      {face}
    </button>
  ) : (
    <span className={`cover ${className}`}>{face}</span>
  );
}
