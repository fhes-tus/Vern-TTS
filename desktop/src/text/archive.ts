import { unzipSync } from 'fflate';
import { DOMParser, type Element, type Node } from '@xmldom/xmldom';

export type { Element, Node };
export const LIMIT = 32 * 1024 * 1024;
/** The largest book file, as in Vern for Android and in FILE_LIMIT of documents.rs. */
export const FILE_LIMIT = 64 * 1024 * 1024;
const decoder = new TextDecoder('utf-8');

export function xml(source: string) {
  if (/<!DOCTYPE|<!ENTITY/i.test(source)) {
    // EPUB commonly declares a standard XHTML doctype; strip declarations, never resolve entities.
    source = source.replace(/<!DOCTYPE[^>[]*(\[[\s\S]*?\]\s*)?>/gi, '');
    if (/<!ENTITY/i.test(source)) throw new Error('EPUB entity declarations are unsupported.');
  }
  const named: Record<string, string> = {
    nbsp: '\u00a0', mdash: '—', ndash: '–', lsquo: '‘', rsquo: '’', ldquo: '“', rdquo: '”',
    hellip: '…', copy: '©', reg: '®', trade: '™', bull: '•', middot: '·', deg: '°', eacute: 'é',
    egrave: 'è', agrave: 'à', ccedil: 'ç', uuml: 'ü', ouml: 'ö', auml: 'ä', shy: '', ensp: ' ', emsp: ' ',
    thinsp: ' ', zwnj: '', times: '×', frac12: '½', pound: '£', euro: '€', sect: '§', para: '¶', laquo: '«', raquo: '»',
  };
  source = source.replace(/&([a-z]+\d*);/gi, (all, name: string) => named[name] ?? all);
  return new DOMParser({
    onError: (level, message) => {
      if (level === 'fatalError') throw new Error(message);
    },
  }).parseFromString(source, 'application/xml');
}

export function resolve(base: string, href: string) {
  const parts: string[] = [];
  for (const part of (base + decodeURIComponent(href.split('#')[0])).split('/')) {
    if (part === '..') {
      if (!parts.length) throw new Error('Unsafe EPUB path.');
      parts.pop();
    } else if (part && part !== '.') parts.push(part);
  }
  return parts.join('/');
}

export const IMAGE = /\.(png|jpe?g|gif|webp|bmp|svg)$/i;
/** What is in the archive, without unpacking it. */
export function archiveNames(bytes: Uint8Array) {
  const names = new Set<string>();
  unzipSync(bytes, { filter: (entry) => (names.add(entry.name), false) });
  return names;
}
/** `images`: true for pictures too, only pictures when 'only', also the book's fonts when 'fonts', or one picture by its path. */
export function archiveXml(bytes: Uint8Array, images: boolean | 'only' | 'fonts' | { path: string } = false) {
  let total = 0;
  let count = 0;
  return unzipSync(bytes, {
    filter: (entry) => {
      if (
        entry.name.startsWith('/') ||
        entry.name.includes('\\') ||
        entry.name.includes(':') ||
        entry.name.includes('\0') ||
        entry.name.split('/').includes('..')
      )
        throw new Error('Unsafe document archive path.');
      const wanted =
        (images !== 'only' && typeof images !== 'object' && /\.(xml|rels|opf|ncx|css|xhtml|html|htm)$/i.test(entry.name)) ||
        (typeof images === 'object' ? entry.name === images.path : !!images && IMAGE.test(entry.name)) ||
        (images === 'fonts' && /\.(ttf|otf|woff2?)$/i.test(entry.name));
      if (++count > 10_000) throw new Error('Document archive has too many files.');
      if (!wanted) return false;
      if (entry.originalSize > LIMIT || (total += entry.originalSize) > 128 * 1024 * 1024)
        throw new Error('Document archive expands beyond the safe import limit.');
      return true;
    },
  });
}
export const decode = (bytes: Uint8Array) => decoder.decode(bytes);

export const children = (node: Node | null) =>
  Array.from(node?.childNodes ?? []).filter((child) => child.nodeType === 1) as Element[];
export const all = (node: { getElementsByTagNameNS(ns: string, name: string): ArrayLike<Element> }, name: string) =>
  Array.from(node.getElementsByTagNameNS('*', name));
export const child = (node: Node | null | undefined, name: string) =>
  children(node ?? null).find((one) => one.localName === name);
/** An attribute whatever its prefix is. */
export function attribute(node: Element | null | undefined, name: string): string {
  for (const one of Array.from(node?.attributes ?? []))
    if (one.localName === name || one.nodeName === name) return one.value;
  return '';
}
