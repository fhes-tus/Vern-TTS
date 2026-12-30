import { all, archiveNames, archiveXml, attribute, child, children, decode, resolve, xml, type Element } from './archive';
import { Writer, type Run } from './model';
import { promote, tidy } from './outline';

type Files = Record<string, Uint8Array>;
const reader = (files: Files) => (path: string) => {
  if (!files[path]) throw new Error(`Document is missing ${path}.`);
  return xml(decode(files[path]));
};
function relations(files: Files, part: string) {
  const cut = part.lastIndexOf('/') + 1;
  const path = `${part.slice(0, cut)}_rels/${part.slice(cut)}.rels`;
  const found = new Map<string, string>();
  if (!files[path]) return found;
  for (const one of all(xml(decode(files[path])), 'Relationship')) {
    const target = one.getAttribute('Target') ?? '';
    if (one.getAttribute('TargetMode') === 'External' || !target) continue;
    found.set(
      one.getAttribute('Id') ?? '',
      target.startsWith('/') ? resolve('', target.slice(1)) : resolve(part.slice(0, cut), target),
    );
  }
  return found;
}
function properties(files: Files) {
  if (!files['docProps/core.xml']) return { title: '', author: '' };
  const core = xml(decode(files['docProps/core.xml']));
  return { title: all(core, 'title')[0]?.textContent ?? '', author: all(core, 'creator')[0]?.textContent ?? '' };
}
const on = (parent: Element | undefined, name: string) => {
  const found = child(parent, name);
  return !!found && !/^(0|false|none|off)$/.test(attribute(found, 'val'));
};
const letters = (n: number) => String.fromCharCode(97 + ((n - 1) % 26)).repeat(Math.ceil(n / 26));
function roman(n: number) {
  let text = '';
  for (const [value, sign] of [[1000, 'm'], [900, 'cm'], [500, 'd'], [400, 'cd'], [100, 'c'], [90, 'xc'], [50, 'l'], [40, 'xl'], [10, 'x'], [9, 'ix'], [5, 'v'], [4, 'iv'], [1, 'i']] as const)
    while (n >= value) [text, n] = [text + sign, n - value];
  return text;
}
const numeral = (n: number, format: string) =>
  format === 'lowerLetter' ? letters(n)
  : format === 'upperLetter' ? letters(n).toUpperCase()
  : format === 'lowerRoman' ? roman(n)
  : format === 'upperRoman' ? roman(n).toUpperCase()
  : String(n);

export function readDocx(bytes: Uint8Array) {
  const files = archiveXml(bytes);
  const names = archiveNames(bytes);
  const read = reader(files);
  const main = 'word/document.xml';
  const links = relations(files, main);
  const styles = new Map<string, Element>();
  if (files['word/styles.xml'])
    for (const style of all(read('word/styles.xml'), 'style')) styles.set(attribute(style, 'styleId'), style);
  /** The style and those it builds on, nearest first. */
  const chain = (id: string) => {
    const found: Element[] = [];
    for (let style = styles.get(id); style && found.length < 12; style = styles.get(attribute(child(style, 'basedOn'), 'val')))
      found.push(style);
    return found;
  };
  const headingLevel = (id: string, own?: Element) => {
    const direct = attribute(child(own, 'outlineLvl'), 'val');
    if (direct && Number(direct) < 9) return Number(direct) + 1;
    for (const style of chain(id)) {
      const name = attribute(child(style, 'name'), 'val');
      if (/^title$/i.test(name)) return 1;
      const level = /^heading (\d)/i.exec(name)?.[1];
      if (level) return Number(level);
      const outline = attribute(child(child(style, 'pPr'), 'outlineLvl'), 'val');
      if (outline && Number(outline) < 9) return Number(outline) + 1;
    }
    return 0;
  };
  const levels = new Map<string, { format: string; text: string; start: number }[]>();
  if (files['word/numbering.xml']) {
    const numbering = read('word/numbering.xml');
    const shapes = new Map(
      all(numbering, 'abstractNum').map((one) => [
        attribute(one, 'abstractNumId'),
        children(one)
          .filter((level) => level.localName === 'lvl')
          .map((level) => ({
            format: attribute(child(level, 'numFmt'), 'val'),
            text: attribute(child(level, 'lvlText'), 'val'),
            start: Number(attribute(child(level, 'start'), 'val')) || 1,
          })),
      ]),
    );
    for (const one of all(numbering, 'num'))
      levels.set(attribute(one, 'numId'), shapes.get(attribute(child(one, 'abstractNumId'), 'val')) ?? []);
  }
  const counts = new Map<string, number[]>();
  const marker = (list: string, depth: number) => {
    const shape = levels.get(list);
    const level = shape?.[depth];
    if (!level || level.format === 'bullet' || level.format === 'none') return '•';
    const count = counts.get(list) ?? [];
    count[depth] = (count[depth] ?? level.start - 1) + 1;
    count.length = depth + 1;
    counts.set(list, count);
    return level.text.replace(/%(\d)/g, (_, n) =>
      numeral(count[Number(n) - 1] ?? shape![Number(n) - 1]?.start ?? 1, shape![Number(n) - 1]?.format ?? ''),
    );
  };
  const out = new Writer();
  out.page();
  type Piece = Run | 'line' | 'page' | { image: string; alt: string } | { box: Element };
  const pieces = (node: Element, found: Piece[] = [], marks = ''): Piece[] => {
    for (const one of children(node)) {
      const name = one.localName;
      if (name === 'del' || name === 'moveFrom' || name === 'Fallback' || name === 'pPr' || name === 'rPr') continue;
      if (name === 'r') {
        const look = child(one, 'rPr');
        if (on(look, 'vanish')) continue;
        const raised = attribute(child(look, 'vertAlign'), 'val');
        pieces(
          one,
          found,
          (on(look, 'b') ? 'b' : '') +
            (on(look, 'i') ? 'i' : '') +
            (on(look, 'u') ? 'u' : '') +
            (on(look, 'strike') ? 's' : '') +
            (raised === 'superscript' ? '^' : raised === 'subscript' ? '_' : ''),
        );
      } else if (name === 't') found.push({ text: one.textContent ?? '', marks });
      else if (name === 'tab' || name === 'ptab') found.push({ text: ' ' });
      else if (name === 'noBreakHyphen') found.push({ text: '-' });
      else if (name === 'br' || name === 'cr') found.push(attribute(one, 'type') === 'page' ? 'page' : 'line');
      else if (name === 'lastRenderedPageBreak') found.push('page');
      else if (name === 'txbxContent') found.push({ box: one });
      else if (name === 'blip' || name === 'imagedata') {
        const image = links.get(attribute(one, 'embed') || attribute(one, 'id'));
        if (image && names.has(image)) found.push({ image, alt: '' });
      } else pieces(one, found, marks);
    }
    return found;
  };
  const listOf = (looks: (Element | undefined)[]) => {
    const numbered = looks.map((one) => child(one, 'numPr')).find(Boolean);
    return { list: attribute(child(numbered, 'numId'), 'val'), depth: Number(attribute(child(numbered, 'ilvl'), 'val')) || 0 };
  };
  const paragraph = (p: Element) => {
    const look = child(p, 'pPr');
    const style = attribute(child(look, 'pStyle'), 'val');
    const inherited = chain(style).map((one) => child(one, 'pPr'));
    const level = headingLevel(style, look);
    const { list, depth } = listOf([look, ...inherited]);
    const side = [look, ...inherited].map((one) => attribute(child(one, 'jc'), 'val')).find(Boolean);
    const place = side === 'center' ? { a: 'c' as const } : side === 'right' || side === 'end' ? { a: 'r' as const } : {};
    const named = chain(style).map((one) => attribute(child(one, 'name'), 'val')).join(' ').toLowerCase();
    let runs: Run[] = [];
    let later = false;
    let sign = list && list !== '0' ? marker(list, depth) : '';
    const flush = () => {
      const wrote = level
        ? out.text('h', sign && sign !== '•' ? [{ text: `${sign} ` }, ...runs] : runs, { l: level, ...place, ...(later ? { j: 1 } : {}) })
        : sign || (later && list && list !== '0')
          ? out.text('li', runs, { l: depth + 1, ...(sign ? { m: sign } : {}), ...(later ? { j: 1 } : {}) })
          : out.text(/quote/.test(named) ? 'q' : /caption/.test(named) ? 'cap' : 'p', runs, { ...place, ...(later ? { j: 1 } : {}) });
      runs = [];
      if (wrote) [later, sign] = [true, ''];
    };
    for (const piece of pieces(p)) {
      if (piece === 'line') flush();
      else if (piece === 'page') {
        // Word leaves these where its own pages began, which gives real page numbers.
        if (out.chunks.length > (out.pageStarts.at(-1) ?? 0)) out.page();
      } else if ('text' in piece) runs.push(piece);
      else if ('image' in piece) {
        flush();
        out.image(piece.image, piece.alt);
        later = false;
      } else {
        flush();
        body(piece.box);
        later = false;
      }
    }
    flush();
  };
  const cell = (node: Element): Run[] =>
    all(node, 'p').flatMap((p) => {
      const look = child(p, 'pPr');
      const { list, depth } = listOf([look, ...chain(attribute(child(look, 'pStyle'), 'val')).map((one) => child(one, 'pPr'))]);
      const found = pieces(p).flatMap((piece): Run[] => (piece === 'line' ? [{ text: '\n' }] : typeof piece === 'object' && 'text' in piece ? [piece] : []));
      const sign = list && list !== '0' && found.some((run) => run.text.trim()) ? marker(list, depth) : '';
      return [...(sign ? [{ text: `${sign} ` }] : []), ...found, { text: '\n' }];
    });
  const body = (node: Element) => {
    for (const one of children(node)) {
      if (one.localName === 'p') paragraph(one);
      else if (one.localName === 'tbl') {
        const rows = children(one)
          .filter((row) => row.localName === 'tr')
          .map((row) => children(row).filter((item) => item.localName === 'tc'));
        if (Math.max(0, ...rows.map((row) => row.length)) > 1) out.table(rows.map((row) => row.map(cell)));
        else for (const item of rows.flat()) body(item);
      } else if (one.localName !== 'sectPr') body(one);
    }
  };
  body(all(read(main), 'body')[0]);
  // Many documents make their headings bold by hand instead of with Word's heading styles.
  if (out.toc.length < 2) promote(out, true);
  tidy(out);
  const about = properties(files);
  return out.finish(about.title, about.author);
}

export function readPptx(bytes: Uint8Array) {
  const files = archiveXml(bytes);
  const names = archiveNames(bytes);
  const read = reader(files);
  const links = relations(files, 'ppt/presentation.xml');
  const slides = all(read('ppt/presentation.xml'), 'sldId');
  if (slides.length > 3000) throw new Error('Presentation exceeds the 3,000-slide import limit.');
  const out = new Writer();
  const runsOf = (p: Element): Run[] =>
    children(p).flatMap((one) => {
      if (one.localName === 'br') return [{ text: ' ' }];
      if (one.localName !== 'r' && one.localName !== 'fld') return [];
      const look = child(one, 'rPr');
      const marks = (attribute(look, 'b') === '1' ? 'b' : '') + (attribute(look, 'i') === '1' ? 'i' : '');
      return [{ text: child(one, 't')?.textContent ?? '', marks }];
    });
  for (const slide of slides) {
    // A slide's own id and its relation are both called "id"; the relation is the prefixed one.
    const id = Array.from(slide.attributes).find((one) => one.prefix && one.localName === 'id')?.value ?? '';
    const path = links.get(id);
    if (!path) throw new Error('Presentation references a missing or external slide.');
    const pictures = relations(files, path);
    out.page();
    const shapes = (node: Element) => {
      for (const one of children(node)) {
        if (one.localName === 'grpSp') shapes(one);
        else if (one.localName === 'pic') {
          const image = pictures.get(attribute(all(one, 'blip')[0], 'embed'));
          if (image && names.has(image)) out.image(image, attribute(all(one, 'cNvPr')[0], 'descr'));
        } else if (one.localName === 'graphicFrame') {
          const table = all(one, 'tbl')[0];
          if (table)
            out.table(
              children(table)
                .filter((row) => row.localName === 'tr')
                .map((row) =>
                  children(row)
                    .filter((item) => item.localName === 'tc')
                    .map((item) => all(item, 'p').flatMap((p) => [...runsOf(p), { text: '\n' }])),
                ),
            );
        } else if (one.localName === 'sp') {
          const place = attribute(all(one, 'ph')[0], 'type');
          if (/^(sldNum|dt|ftr)$/.test(place)) continue;
          const lines = all(one, 'p').filter((p) => p.parentNode?.localName === 'txBody');
          if (/^(title|ctrTitle)$/.test(place)) {
            out.text('h', lines.flatMap((p) => [...runsOf(p), { text: ' ' }]), { l: 2 });
            continue;
          }
          for (const p of lines) {
            const look = child(p, 'pPr');
            const plain = !all(one, 'ph')[0] || place === 'subTitle' ? !child(look, 'buChar') && !child(look, 'buAutoNum') : !!child(look, 'buNone');
            if (plain) out.text('p', runsOf(p));
            else out.text('li', runsOf(p), { l: (Number(attribute(look, 'lvl')) || 0) + 1, m: '•' });
          }
        }
      }
    };
    shapes(all(read(path), 'spTree')[0]);
  }
  const about = properties(files);
  return out.finish(about.title, about.author);
}
