// EPUB chapters as their publisher designed them: their own markup, styles, fonts and pictures, without scripts.
import { all, archiveXml, attribute, decode, resolve, xml } from '../text/archive';

export type Chapters = { count: number; html: (chapter: number) => string; at: (path: string) => number; close: () => void };
const types: Record<string, string> = { svg: 'image/svg+xml', jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png', gif: 'image/gif', webp: 'image/webp' };

export function openChapters(bytes: Uint8Array): Chapters {
  const files = archiveXml(bytes, 'fonts');
  const opfPath = all(xml(decode(files['META-INF/container.xml'])), 'rootfile')[0].getAttribute('full-path')!;
  const opf = xml(decode(files[opfPath]));
  const folder = (path: string) => path.slice(0, path.lastIndexOf('/') + 1);
  const manifest = new Map(all(opf, 'item').map((item) => [item.getAttribute('id'), item.getAttribute('href')]));
  const paths = all(opf, 'itemref')
    .filter((item) => item.getAttribute('linear') !== 'no')
    .map((item) => resolve(folder(opfPath), manifest.get(item.getAttribute('idref')) ?? ''));
  const urls = new Map<string, string>();
  const url = (base: string, href: string) => {
    if (/^(data|blob):/i.test(href)) return href;
    try {
      const path = resolve(base, href.split('#')[0]);
      if (!files[path]) return '';
      if (!urls.has(path)) {
        const type = types[path.split('.').pop()!.toLowerCase()] ?? '';
        urls.set(path, URL.createObjectURL(new Blob([files[path].slice()], { type })));
      }
      return urls.get(path)!;
    } catch {
      return '';
    }
  };
  const css = (text: string, base: string, depth = 0): string =>
    text
      .replace(/@import\s+(?:url\()?\s*["']?([^"')\s;]+)["']?\s*\)?[^;]*;/gi, (_, href: string) => {
        try {
          const path = resolve(base, href);
          return depth < 3 && files[path] ? css(decode(files[path]), folder(path), depth + 1) : '';
        } catch {
          return '';
        }
      })
      .replace(/url\(\s*(["']?)(.*?)\1\s*\)/gi, (_, _quote, href: string) => `url("${url(base, href)}")`);
  return {
    count: paths.length,
    at: (path) => paths.indexOf(path),
    close: () => urls.forEach((one) => URL.revokeObjectURL(one)),
    html(chapter) {
      const path = paths[chapter];
      const base = folder(path);
      let page = new DOMParser().parseFromString(decode(files[path]), 'application/xhtml+xml');
      if (page.querySelector('parsererror')) page = new DOMParser().parseFromString(decode(files[path]), 'text/html');
      page.querySelectorAll('script,iframe,object,embed,form,base,meta,noscript').forEach((one) => one.remove());
      let styles = '';
      page.querySelectorAll('link,style').forEach((one) => {
        if (one.localName === 'style') styles += css(one.textContent ?? '', base);
        else if (/stylesheet/i.test(one.getAttribute('rel') ?? '')) {
          try {
            const sheet = resolve(base, one.getAttribute('href') ?? '');
            if (files[sheet]) styles += css(decode(files[sheet]), folder(sheet));
          } catch {
            // A style outside of the book is left out.
          }
        }
        one.remove();
      });
      for (const one of page.querySelectorAll('*')) {
        for (const { name, value } of [...one.attributes]) {
          if (/^on/i.test(name)) one.removeAttribute(name);
          else if (name === 'style') one.setAttribute(name, css(value, base));
          else if (name === 'srcset') one.removeAttribute(name);
        }
        const source = /^(img|image|source|audio|video)$/i.test(one.localName) && (attribute(one as never, 'src') || attribute(one as never, 'href'));
        if (source) {
          one.removeAttributeNS('http://www.w3.org/1999/xlink', 'href');
          one.setAttribute(one.localName === 'image' ? 'href' : 'src', url(base, source));
        }
        if (one.localName === 'a') {
          const href = one.getAttribute('href') ?? '';
          one.removeAttribute('target');
          if (href && !/^[a-z]+:/i.test(href) && !href.startsWith('#')) {
            try {
              const [file, id] = href.split('#');
              one.setAttribute('data-book', `${resolve(base, file)}#${id ?? ''}`);
            } catch {
              // It leads nowhere in this book.
            }
          }
        }
      }
      const language = page.documentElement.getAttribute('lang') || page.documentElement.getAttribute('xml:lang') || '';
      const body = page.querySelector('body');
      const clean = (text: string | null | undefined) => (text ?? '').replace(/["<>&]/g, '');
      return `<!doctype html><html lang="${clean(language)}"><head><meta charset="utf-8"><style>${styles.replace(/<\/style/gi, '')}</style><style>
        html { background: #fff; color: #1e1c19; overflow: hidden; } body { margin: 0 !important; padding: 48px 8% !important; height: auto !important; overflow-wrap: anywhere; font-size: 18px; line-height: 1.6; }
        img, svg, video { max-width: 100%; height: auto; } a { cursor: pointer; }
        [data-dark] :is(img, video, svg:not(svg svg)) { background: #fff; filter: invert(1) hue-rotate(180deg); } /* The whole page is turned dark; this turns its pictures back. */
        ::highlight(vern-yellow) { background: #ffe58a; } ::highlight(vern-sage) { background: #c4e4bd; } ::highlight(vern-blue) { background: #bfdcf7; } ::highlight(vern-rose) { background: #fbcbd3; } ::highlight(vern-spoken) { background: #f6c66f; }
        </style></head><body class="${clean(body?.getAttribute('class'))}" id="${clean(body?.id)}">${body ? [...body.childNodes].map((one) => (one.nodeType === 1 ? (one as Element).outerHTML : clean(one.textContent))).join('') : ''}</body></html>`;
    },
  };
}
