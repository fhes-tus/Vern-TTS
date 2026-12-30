// Web pages become Markdown, which is then kept as the book's file: readable, small, and safe to open again.
const SKIP = 'script,style,noscript,template,iframe,object,svg,form,button,input,nav,aside,footer,[hidden],[aria-hidden=true],[role=navigation],[role=complementary],[role=banner],.advertisement,.ad,.share,.social,.comments,.related,.newsletter,.cookie';

const escape = (text: string) => text.replace(/([\\`*_[\]<>|])/g, '\\$1');
function inline(node: Node): string {
  let out = '';
  for (const one of node.childNodes) {
    if (one.nodeType === 3) out += escape((one.nodeValue ?? '').replace(/\s+/g, ' '));
    else if (one instanceof Element) {
      const name = one.localName;
      const inside = inline(one);
      const bare = inside.trim();
      const wrap = (mark: string) => inside.replace(bare, () => `${mark}${bare}${mark}`);
      if (name === 'br') out += '  \n';
      else if (!bare) out += inside;
      else if (name === 'b' || name === 'strong') out += wrap('**');
      else if (name === 'i' || name === 'em' || name === 'cite') out += wrap('*');
      else if (name === 'code') out += `\`${one.textContent?.replace(/`/g, "'")}\``;
      else out += inside;
    }
  }
  return out;
}
function blocks(node: Element, out: string[], depth = 0) {
  let loose = '';
  const flush = () => {
    if (loose.trim()) out.push(loose.trim());
    loose = '';
  };
  for (const one of node.childNodes) {
    if (!(one instanceof Element)) {
      if (one.nodeType === 3) loose += escape((one.nodeValue ?? '').replace(/\s+/g, ' '));
      continue;
    }
    const name = one.localName;
    if (/^(a|abbr|b|strong|i|em|cite|code|span|sup|sub|small|mark|q|u|s|time|br|img|font|label|kbd|var|bdi|wbr)$/.test(name) && !one.querySelector('p,div,h1,h2,h3,ul,ol')) {
      const holder = document.createElement('p');
      holder.append(one.cloneNode(true));
      loose += inline(holder);
      continue;
    }
    flush();
    if (/^h[1-6]$/.test(name)) {
      const text = inline(one).trim();
      if (text) out.push(`${'#'.repeat(Number(name[1]))} ${text.replace(/\s*\n/g, ' ')}`);
    } else if (name === 'p' || name === 'figcaption' || name === 'dt' || name === 'dd') {
      const text = inline(one).trim();
      if (text) out.push(text);
    } else if (name === 'ul' || name === 'ol') {
      const items: string[] = [];
      [...one.children].forEach((item, n) => {
        const nested = [...item.children].filter((child) => /^[uo]l$/.test(child.localName));
        nested.forEach((child) => child.remove());
        const text = inline(item).replace(/\s*\n\s*/g, ' ').trim();
        if (text) items.push(`${'  '.repeat(depth)}${name === 'ol' ? `${n + 1}.` : '-'} ${text}`);
        for (const child of nested) {
          const holder = document.createElement('div');
          holder.append(child);
          blocks(holder, items, depth + 1);
        }
      });
      if (items.length) out.push(items.join('\n'));
    } else if (name === 'blockquote') {
      const inside: string[] = [];
      blocks(one, inside);
      if (inside.length) out.push(inside.join('\n\n').split('\n').map((line) => `> ${line}`).join('\n'));
    } else if (name === 'pre') out.push(`\`\`\`\n${one.textContent?.replace(/```/g, "'''") ?? ''}\n\`\`\``);
    else if (name === 'hr') out.push('---');
    else if (name === 'table') {
      const rows = [...one.querySelectorAll('tr')].map((row) => [...row.children].map((cell) => inline(cell).replace(/\s*\n\s*/g, ' ').trim()));
      const width = Math.max(0, ...rows.map((row) => row.length));
      if (width > 1) {
        const line = (row: string[]) => `| ${[...row, ...Array<string>(width - row.length).fill('')].join(' | ')} |`;
        out.push([line(rows[0]), line(Array<string>(width).fill('---')), ...rows.slice(1).map(line)].join('\n'));
      } else blocks(one, out);
    } else blocks(one, out, depth);
  }
  flush();
}

/** The article of a page: the part with the most writing in it, without menus and side matter. */
export function articleMarkdown(html: string, whole = false): { title: string; markdown: string } {
  const page = new DOMParser().parseFromString(html, 'text/html');
  const title = (
    page.querySelector('meta[property="og:title"]')?.getAttribute('content') ||
    page.title ||
    page.querySelector('h1')?.textContent ||
    ''
  )
    .replace(/\s+/g, ' ')
    .trim();
  page.querySelectorAll(SKIP).forEach((one) => one.remove());
  let root: Element = page.body;
  if (!whole) {
    const weight = (node: Element) =>
      [...node.querySelectorAll('p')].reduce((sum, p) => sum + (p.textContent ?? '').trim().length, 0);
    const total = weight(page.body);
    const named = [...page.querySelectorAll('article,main,[role=main],[itemprop=articleBody]')].sort((a, b) => weight(b) - weight(a))[0];
    if (named && weight(named) > total * 0.4) root = named;
    // Then the smallest part that still holds nearly all of it.
    for (;;) {
      const inner = [...root.children].find((child) => weight(child) > weight(root) * 0.85 && weight(child) > 200);
      if (!inner || inner.localName === 'p') break;
      root = inner;
    }
  }
  const out: string[] = [];
  blocks(root, out);
  let markdown = out.join('\n\n').trim();
  if (title && !/^# /m.test(markdown.slice(0, 400))) markdown = `# ${escape(title)}\n\n${markdown}`;
  return { title, markdown };
}
