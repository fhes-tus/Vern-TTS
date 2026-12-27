import type { CSSProperties } from 'react';
import type { OpenText } from '../app/store';
import type { Settings, SourceInfo, Ui } from '../types';

export const readerFonts = [
  ['Literata', 'Literata'],
  ['Bitter', 'Bitter'],
  ['Georgia', 'Georgia'],
  ['Times New Roman', 'Times'],
  ['Outfit', 'Outfit'],
  ['Atkinson', 'Atkinson'],
  ['System', 'System'],
] as const;
export const fontFamily = (name: string) =>
  name === 'System' ? "'Segoe UI', system-ui, sans-serif" : `'${name}', ${/Outfit|Atkinson/.test(name) ? 'sans-serif' : 'Georgia, serif'}`;

export type Tone = Exclude<Settings['paperTone'], 'white' | 'dark'>;
export const tones: { id: Tone; name: string }[] = [
  { id: 'theme', name: 'Theme' },
  { id: 'bone', name: 'White' },
  { id: 'sepia', name: 'Sepia' },
  { id: 'aged', name: 'Aged' },
  { id: 'slate', name: 'Dark' },
];
export const toneOf = (tone: Settings['paperTone']): Tone => (tone === 'white' ? 'bone' : tone === 'dark' ? 'slate' : tone);
/** Android's book palettes: never pure white on black or black on white. */
export function paper(tone: Tone, dark: boolean): { dark: boolean; style: CSSProperties } {
  const [sheet, ink, card, deep] = {
    theme: ['var(--page-face)', 'var(--on-surface)', 'var(--card-solid)', dark],
    bone: ['#faf8f3', '#1e1c19', '#f0ede5', false],
    sepia: ['#f5ecd7', '#4b3a28', '#efe4cc', false],
    aged: dark
      ? ["url('/art/vern_aged_paper.webp') center / 900px, #2a2219", '#dccba6', '#382e22', true]
      : ["url('/art/vern_aged_paper.webp') center / 900px, #e9dab8", '#34261a', '#e0cea6', false],
    slate: ['#161513', '#d9d4ca', '#22252a', true],
  }[tone] as [string, string, string, boolean];
  return { dark: deep, style: { '--sheet-paper': sheet, '--ink': ink, '--paper-card': card } as CSSProperties };
}
export const inkStyle = (settings: Settings, ui: Ui) =>
  ({
    '--reader-font': fontFamily(settings.readerFont),
    '--reader-size': `${settings.fontSize}px`,
    '--reader-line': settings.lineSpacing,
    '--measure': { narrow: '31em', normal: '38em', wide: '50em' }[ui.width],
    '--text-align': ui.align === 'justify' ? 'justify' : 'start',
  }) as CSSProperties;

/** First sentence of every page: the file's own pages where it has them, otherwise about 1,800 letters. */
export function pageStarts(text: OpenText, info: SourceInfo | null): number[] {
  if (info && info.format !== 'EPUB' && info.pageStarts.length > 1) return info.pageStarts;
  const starts = [0];
  let letters = 0;
  text.chunks.forEach((chunk, at) => {
    if (letters > 1800) {
      starts.push(at);
      letters = 0;
    }
    letters += chunk.length;
  });
  return starts;
}
/** The last start that is not after this sentence. */
export function indexAt(starts: readonly number[], sentence: number) {
  let low = 0;
  let high = starts.length - 1;
  while (low < high) {
    const middle = (low + high + 1) >> 1;
    if (starts[middle] <= sentence) low = middle;
    else high = middle - 1;
  }
  return low;
}
export const chapterAt = (text: OpenText, sentence: number) => text.layout.toc.findLast((entry) => entry[1] <= sentence);
