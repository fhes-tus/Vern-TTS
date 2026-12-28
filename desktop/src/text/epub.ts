import { all, archiveNames, archiveXml, attribute, children, decode, IMAGE, resolve, xml, type Element, type Node } from './archive';
import { placeTitle, plain, promote, tidy } from './outline';
import { Writer, type Align, type Run, type TextKind, type TocEntry } from './model';

type Style = { marks: string; align?: Align; hidden?: boolean };
const BLOCK =
  /^(address|article|aside|body|center|dd|details|div|dl|dt|figcaption|figure|footer|form|h[1-6]|header|hr|li|main|nav|ol|p|pre|section|summary|table|ul|blockquote|br)$/;
const MARKS: Record<string, string> = {
  b: 'b', strong: 'b', i: 'i', em: 'i', cite: 'i', dfn: 'i', u: 'u', s: 's', strike: 's', del: 's',
  sup: '^', sub: '_', code: 'c', tt: 'c', kbd: 'c', samp: 'c',
};

/** Only what changes how the text reads: bold, italic, centred, hidden, and only for plain class rules. */
export function classStyles(sheets: string[]) {
  const styles = new Map<string, Style>();
  for (const rule of sheets.join('\n').replace(/\/\*[\s\S]*?\*\//g, '').matchAll(/([^{}]+)\{([^{}]*)\}/g)) {
    const style = inlineStyle(rule[2]);
    if (!style.marks && !style.align && !style.hidden) continue;
    for (const selector of rule[1].split(',')) {
      const name = /^\s*(?:[a-z0-9]+)?\.([\w-]+)\s*$/i.exec(selector)?.[1];
      if (!name) continue;
      const before = styles.get(name);
      styles.set(name, { ...before, ...style, marks: (before?.marks ?? '') + style.marks });
    }
  }
  return styles;
}
function inlineStyle(css: string): Style {
  let marks = '';
  if (/font-weight\s*:\s*(bold|bolder|[6-9]00)/i.test(css)) marks += 'b';
  if (/font-style\s*:\s*(italic|oblique)/i.test(css)) marks += 'i';
  const align = /text-align\s*:\s*(center|right)/i.exec(css)?.[1].toLowerCase();
  return {
    marks,
    ...(align ? { align: align === 'center' ? ('c' as const) : ('r' as const) } : {}),
    ...(/display\s*:\s*none/i.test(css) ? { hidden: true } : {}),
  };
}

/** Writes an XHTML tree as blocks. `at` turns a picture's address into the one the reader will ask for. */
export function writeMarkup(
  out: Writer,
  root: Node,
  styles: Map<string, Style>,
  at: (src: string) => string | null,
  anchor: (id: string) => void = () => {},
) {
  let runs: Run[] = [];
  let kind: TextKind = 'p';
  let level = 0;
  let marker = '';
  let align: Align | undefined;
  let broken = false;
  const flush = () => {
    if (runs.some((run) => run.text.trim())) {
      const wrote = out.text(kind, runs, {
        ...(level ? { l: level } : {}),
        ...(align ? { a: align } : {}),
        ...(marker ? { m: marker } : {}),
        ...(broken ? { j: 1 as const } : {}),
      });
      if (wrote) marker = '';
    }
    runs = [];
    broken = false;
  };
  const collect = (node: Node, marks: string, found: Run[]) => {
    for (const child of Array.from(node.childNodes)) {
      if (child.nodeType === 3 || child.nodeType === 4) found.push({ text: child.nodeValue?.trim() ? child.nodeValue : ' ', marks });
      else if (child.nodeType === 1) {
        const name = (child as Element).localName?.toLowerCase() ?? '';
        if (/^(script|style|table)$/.test(name) && name !== 'table') continue;
        const next = marks + (MARKS[name] ?? '');
        collect(child, next, found);
        if (/^(p|div|br|li|tr|td)$/.test(name)) found.push({ text: '\n' });
      }
    }
    return found;
  };
  const walk = (node: Node, marks: string, depth: number) => {
    if (node.nodeType === 3 || node.nodeType === 4) {
      const text = node.nodeValue ?? '';
      if (kind === 'pre' && text.includes('\n')) {
        text.split('\n').forEach((line, n) => {
          if (n) {
            flush();
            broken = true;
          }
          if (line) runs.push({ text: line, marks });
        });
      } else if (text) runs.push({ text, marks });
      return;
    }
    if (node.nodeType !== 1) return;
    const element = node as Element;
    const name = element.localName?.toLowerCase() ?? '';
    if (/^(script|style|head|template|iframe|object|audio|video|button|input|select|math)$/.test(name)) {
      if (name === 'math') runs.push({ text: ` ${element.textContent ?? ''} `, marks });
      return;
    }
    const id = attribute(element, 'id') || (name === 'a' ? attribute(element, 'name') : '');
    if (id === 'pg-header' || id === 'pg-footer') return; // Project Gutenberg's notes and licence.
    const look = attribute(element, 'class').split(/\s+/).map((one) => styles.get(one));
    look.push(inlineStyle(attribute(element, 'style')));
    if (look.some((one) => one?.hidden) || attribute(element, 'hidden')) return;
    if (id) {
      if (!runs.some((run) => run.text.trim())) flush();
      anchor(id);
    }
    if (name === 'img' || name === 'image') {
      const src = at(attribute(element, 'src') || attribute(element, 'href'));
      if (src) {
        const kept = runs;
        runs = [];
        if (kept.some((run) => run.text.trim())) {
          runs = kept;
          flush();
        }
        out.image(src, attribute(element, 'alt'));
      }
      return;
    }
    if (name === 'br') {
      flush();
      broken = true;
      return;
    }
    if (name === 'hr') {
      flush();
      out.rule();
      return;
    }
    const own = marks + (MARKS[name] ?? '') + look.map((one) => one?.marks ?? '').join('');
    if (!BLOCK.test(name) && name !== 'html' && name !== 'svg') {
      for (const child of Array.from(element.childNodes)) walk(child, own, depth);
      return;
    }
    flush();
    if (name === 'table') {
      const rows = all(element, 'tr').map((row) =>
        children(row)
          .filter((cell) => /^t[dh]$/i.test(cell.localName ?? ''))
          .map((cell) => collect(cell, cell.localName?.toLowerCase() === 'th' ? 'b' : '', [])),
      );
      const width = Math.max(0, ...rows.map((row) => row.length));
      // A table of one column is only there to place something: read its content as the page.
      if (width > 1) out.table(rows);
      else for (const cell of rows.flat()) out.text('p', cell);
      for (const picture of all(element, 'img')) {
        const src = at(attribute(picture, 'src'));
        if (src) out.image(src, attribute(picture, 'alt'));
      }
      return;
    }
    const outer = { kind, level, align, marker };
    align = look.filter((one) => one?.align).at(-1)?.align ?? (name === 'center' ? 'c' : align);
    if (/^h[1-6]$/.test(name)) [kind, level, marker] = ['h', Number(name[1]), ''];
    else if (name === 'li') {
      const list = element.parentNode as Element | null;
      const numbered = list?.localName?.toLowerCase() === 'ol';
      const order = numbered
        ? children(list).filter((one) => one.localName?.toLowerCase() === 'li').indexOf(element) +
          (Number(attribute(list, 'start')) || 1)
        : 0;
      [kind, level, marker] = ['li', depth, numbered ? `${order}.` : '•'];
    } else if (name === 'blockquote') [kind, level] = ['q', 0];
    else if (name === 'figcaption') [kind, level] = ['cap', 0];
    else if (name === 'pre') [kind, level] = ['pre', 0];
    const deeper = depth + (name === 'ul' || name === 'ol' ? 1 : 0);
    for (const child of Array.from(element.childNodes)) walk(child, own, deeper);
    flush();
    ({ kind, level, align, marker } = outer);
  };
  walk(root, '', 0);
  flush();
}

export function readEpub(bytes: Uint8Array) {
  const files = archiveXml(bytes);
  const names = archiveNames(bytes);
  const read = (name: string) => {
    if (!files[name]) throw new Error(`EPUB is missing ${name}.`);
    return decode(files[name]);
  };
  const opfPath = all(xml(read('META-INF/container.xml')), 'rootfile')[0]?.getAttribute('full-path');
  if (!opfPath) throw new Error('EPUB has no package document.');
  const opf = xml(read(opfPath));
  const base = opfPath.slice(0, opfPath.lastIndexOf('/') + 1);
  const items = all(opf, 'item');
  const manifest = new Map(items.map((item) => [item.getAttribute('id'), item.getAttribute('href')]));
  const styles = classStyles(
    Object.keys(files).filter((name) => /\.css$/i.test(name)).map((name) => decode(files[name])),
  );
  const out = new Writer();
  const anchors = new Map<string, number>();
  const spine = all(opf, 'itemref').filter((item) => item.getAttribute('linear') !== 'no');
  if (!spine.length) throw new Error('EPUB has no chapters.');
  for (const item of spine) {
    const href = manifest.get(item.getAttribute('idref'));
    if (!href) throw new Error('EPUB spine references a missing chapter.');
    const path = resolve(base, href);
    const folder = path.slice(0, path.lastIndexOf('/') + 1);
    out.page();
    anchors.set(path, out.chunks.length);
    const chapter = xml(read(path));
    const styled = new Map([...styles, ...classStyles(all(chapter, 'style').map((one) => one.textContent ?? ''))]);
    writeMarkup(
      out,
      all(chapter, 'body')[0] ?? chapter.documentElement!,
      styled,
      (src) => {
        if (!src || /^[a-z]+:/i.test(src)) return null;
        try {
          const picture = resolve(folder, src);
          return IMAGE.test(picture) && names.has(picture) ? picture : null;
        } catch {
          return null;
        }
      },
      (id) => anchors.set(`${path}#${id}`, out.chunks.length),
    );
  }
  const contents = epubContents(files, opf, items, base, anchors, out);
  // Some books come with a list of one entry, such as "Start", over a text full of headings.
  if (contents.length < 2) promote(out, out.toc.length < 2);
  if (contents.length > 1 || (contents.length && out.toc.length < 2)) {
    // Many books mark chapter titles only by their look; the table of contents names them.
    const names = new Map(contents.map(([title, at, level]) => [at, [title, level] as const]));
    for (const block of out.blocks) {
      const entry = block.t === 'p' && names.get(block.s);
      if (!entry) continue;
      const text = plain(out.chunks.slice(block.s, block.e).join(''));
      if (text.length < 120 && text && (plain(entry[0]).includes(text) || text.includes(plain(entry[0]))))
        Object.assign(block, { t: 'h', l: entry[1] + 1 });
    }
    out.toc = contents;
    tidy(out, true);
  } else tidy(out);
  return out.finish(all(opf, 'title')[0]?.textContent ?? '', all(opf, 'creator')[0]?.textContent ?? '');
}

function epubContents(
  files: Record<string, Uint8Array>,
  opf: ReturnType<typeof xml>,
  items: Element[],
  base: string,
  anchors: Map<string, number>,
  out: Writer,
): TocEntry[] {
  const nav = items.find((item) => /\bnav\b/.test(item.getAttribute('properties') ?? ''));
  const ncx =
    items.find((item) => item.getAttribute('id') === all(opf, 'spine')[0]?.getAttribute('toc')) ??
    items.find((item) => item.getAttribute('media-type') === 'application/x-dtbncx+xml');
  const found: TocEntry[] = [];
  const add = (folder: string, href: string, title: string, level: number) => {
    const [file, id] = href.split('#');
    let path: string;
    try {
      path = resolve(folder, file);
    } catch {
      return;
    }
    const text = title.replace(/\s+/g, ' ').trim();
    let at = anchors.get(id ? `${path}#${decodeURIComponent(id)}` : path);
    const file0 = anchors.get(path);
    if (at === undefined && file0 !== undefined && text) {
      // The place it points to is not in the chapter: look for its title there.
      const next = Math.min(...[...anchors].flatMap(([key, value]) => (!key.includes('#') && value > file0 ? [value] : [])), out.chunks.length);
      at = placeTitle(out, text, file0, next - 1, level + 1);
    }
    if (at !== undefined && text) found.push([text.slice(0, 200), at, level]);
  };
  try {
    for (const [item, kind] of [[nav, 'nav'], [ncx, 'ncx']] as const) {
      const path = item?.getAttribute('href') && resolve(base, item.getAttribute('href')!);
      if (!path || !files[path] || found.length) continue;
      const folder = path.slice(0, path.lastIndexOf('/') + 1);
      const doc = xml(decode(files[path]));
      if (kind === 'nav') {
        const list = all(doc, 'nav').find((one) => attribute(one, 'type') === 'toc') ?? all(doc, 'nav')[0];
        const walk = (node: Element, level: number) => {
          for (const one of children(node)) {
            const name = one.localName?.toLowerCase();
            if (name === 'a') add(folder, one.getAttribute('href') ?? '', one.textContent ?? '', level);
            else walk(one, name === 'ol' ? level + 1 : level);
          }
        };
        if (list) walk(list, 0);
      } else {
        const walk = (node: Element, level: number) => {
          for (const one of children(node).filter((point) => point.localName === 'navPoint')) {
            const label = all(one, 'text')[0]?.textContent ?? '';
            add(folder, all(one, 'content')[0]?.getAttribute('src') ?? '', label, level);
            walk(one, level + 1);
          }
        };
        const map = all(doc, 'navMap')[0];
        if (map) walk(map, 1);
      }
    }
  } catch {
    return []; // A broken table of contents must not stop the book; the headings are used.
  }
  return found.sort((a, b) => a[1] - b[1]);
}
