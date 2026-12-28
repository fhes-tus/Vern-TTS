import { Writer, type Run } from './model';
import { promote, tidy, titleLevel } from './outline';

/** Project Gutenberg's notes and licence around the text of its books. */
function withoutFrame(text: string) {
  const start = /\*\*\*\s*START OF (?:THE|THIS) PROJECT GUTENBERG[^\n]*\n/i.exec(text);
  const from = start ? start.index + start[0].length : 0;
  const end = text.slice(from).search(/\*\*\*\s*END OF (?:THE|THIS) PROJECT GUTENBERG/i);
  const body = end < 0 ? text.slice(from) : text.slice(from, from + end);
  return body.trim() ? body : text;
}

export function writeText(text: string) {
  const out = new Writer();
  const lines = withoutFrame(text.replace(/\r\n?/g, '\n')).split('\n');
  const filled = lines.filter((line) => line.trim());
  const longest = filled.map((line) => line.trimEnd().length).sort((a, b) => a - b)[Math.floor(filled.length * 0.9)] ?? 0;
  // Old text files break every line near the same width; elsewhere each line is a paragraph of its own.
  const wrapped = longest >= 40 && longest <= 100 && filled.length > 8;
  let open: string[] = [];
  const flush = () => {
    if (!open.length) return;
    const first = open[0].trim();
    if (open.length === 1 && (titleLevel(first) || (first.length < 60 && /\p{Lu}{3}/u.test(first) && first === first.toUpperCase() && !/^["“‘']|[,;:]$|^\p{L}+\.$|^the end\b/iu.test(first))))
      out.text('h', first, { l: titleLevel(first) || 2 });
    else {
      const short = open.filter((line, n) => n < open.length - 1 && line.trim().length < longest * 0.7).length;
      const verse = !wrapped || (open.length > 2 && short > open.length * 0.6);
      if (verse) open.forEach((line, n) => out.text('p', line, n ? { j: 1 } : {}));
      else out.text('p', open.join(' '));
    }
    open = [];
  };
  for (const line of lines) {
    if (!line.trim()) flush();
    else if (/^\s*([*_-]\s*){3,}$/.test(line)) {
      flush();
      out.rule();
    } else {
      if (!wrapped) flush();
      else if (/^(\t| {2,8})\S/.test(line) && open.length && !/^\s/.test(open[0])) flush();
      open.push(line);
      if (open.length === 1 && titleLevel(line)) flush();
    }
  }
  flush();
  promote(out);
  tidy(out);
  return out;
}

/** Bold, italic, code and links inside a line of Markdown. */
export function inlineMarks(text: string, marks = ''): Run[] {
  const runs: Run[] = [];
  const rule = /`([^`]+)`|!\[([^\]]*)\]\([^)]*\)|\[([^\]]+)\]\([^)\s]*(?:\s+"[^"]*")?\)|(\*\*|__)(?=\S)([\s\S]+?\S)\4|(?<![\w*])([*_])(?=\S)([^*_]*?\S)\6(?!\w)|~~(\S[\s\S]*?)~~|<(https?:[^>]+)>|\\([\\`*_{}[\]()#+.!~|>-])/;
  let rest = text;
  for (let found = rule.exec(rest); found; found = rule.exec(rest)) {
    if (found.index) runs.push({ text: rest.slice(0, found.index), marks });
    const [, code, alt, link, , bold, , italic, struck, address, escaped] = found;
    if (code !== undefined) runs.push({ text: code, marks: marks + 'c' });
    else if (alt !== undefined) runs.push({ text: alt, marks });
    else if (link !== undefined) runs.push(...inlineMarks(link, marks));
    else if (bold !== undefined) runs.push(...inlineMarks(bold, marks + 'b'));
    else if (italic !== undefined) runs.push(...inlineMarks(italic, marks + 'i'));
    else if (struck !== undefined) runs.push(...inlineMarks(struck, marks + 's'));
    else runs.push({ text: address ?? escaped, marks });
    rest = rest.slice(found.index + found[0].length);
  }
  if (rest) runs.push({ text: rest, marks });
  return runs;
}
const cells = (line: string) =>
  line.trim().replace(/^\||\|$/g, '').split(/(?<!\\)\|/).map((cell) => inlineMarks(cell.trim().replace(/\\\|/g, '|')));

export function writeMarkdown(text: string) {
  const out = new Writer();
  const lines = text.replace(/\r\n?/g, '\n').replace(/^---\n[\s\S]*?\n---\n/, '').split('\n');
  let open: string[] = [];
  let quote = false;
  const flush = () => {
    const parts = open.join('\n').split(/ {2,}\n|\\\n/);
    parts.forEach((part, n) => out.text(quote ? 'q' : 'p', inlineMarks(part), n ? { j: 1 } : {}));
    open = [];
    quote = false;
  };
  for (let at = 0; at < lines.length; at++) {
    const line = lines[at];
    const fence = /^\s*(```|~~~)/.exec(line);
    const heading = /^ {0,3}(#{1,6})\s+(.+?)\s*#*$/.exec(line);
    const item = /^(\s*)([-*+]|\d{1,9}[.)])\s+(\[[ xX]\]\s+)?(.+)$/.exec(line);
    if (fence) {
      flush();
      for (at++; at < lines.length && !lines[at].trim().startsWith(fence[1]); at++)
        out.text('pre', lines[at], { j: 1 });
    } else if (!line.trim()) flush();
    else if (heading) {
      flush();
      out.text('h', inlineMarks(heading[2]), { l: heading[1].length });
    } else if (/^ {0,3}([-*_])(\s*\1){2,}\s*$/.test(line)) {
      flush();
      out.rule();
    } else if (/^\s*={3,}\s*$/.test(line) && open.length === 1) {
      const title = open[0];
      open = [];
      out.text('h', inlineMarks(title), { l: 1 });
    } else if (line.includes('|') && /^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$/.test(lines[at + 1] ?? '')) {
      flush();
      const rows: Run[][][] = [cells(line).map((cell) => cell.map((run) => ({ ...run, marks: `${run.marks ?? ''}b` })))];
      for (at += 2; at < lines.length && lines[at].includes('|') && lines[at].trim(); at++) rows.push(cells(lines[at]));
      at--;
      out.table(rows);
    } else if (item) {
      flush();
      const box = item[3] ? (/x/i.test(item[3]) ? '☑' : '☐') : '';
      let body = item[4];
      while (/^\s{2,}\S/.test(lines[at + 1] ?? '') && !/^\s*([-*+]|\d+[.)])\s/.test(lines[at + 1])) body += ` ${lines[++at].trim()}`;
      out.text('li', inlineMarks(body), {
        l: Math.floor(item[1].replace(/\t/g, '    ').length / 2) + 1,
        m: box || (/\d/.test(item[2]) ? item[2] : '•'),
      });
    } else {
      const quoted = /^\s*>\s?/.exec(line);
      if (!!quoted !== quote && open.length) flush();
      quote = !!quoted;
      const inside = quoted ? line.slice(quoted[0].length) : line;
      if (!inside.trim()) {
        flush();
        continue;
      }
      open.push(inside);
    }
  }
  flush();
  tidy(out);
  return out;
}

export function writeCsv(text: string) {
  const out = new Writer();
  const separator = [',', ';', '\t'].map((sign) => [text.split('\n', 1)[0].split(sign).length, sign] as const).sort((a, b) => b[0] - a[0])[0][1];
  const rows: Run[][][] = [];
  let row: Run[][] = [];
  let value = '';
  let quoted = false;
  const cell = () => {
    row.push([{ text: value, marks: rows.length ? '' : 'b' }]);
    value = '';
  };
  for (let at = 0; at < text.length; at++) {
    const sign = text[at];
    if (quoted) {
      if (sign === '"' && text[at + 1] === '"') value += text[++at];
      else if (sign === '"') quoted = false;
      else value += sign;
    } else if (sign === '"' && !value) quoted = true;
    else if (sign === separator) cell();
    else if (sign === '\n') {
      cell();
      rows.push(row);
      row = [];
    } else if (sign !== '\r') value += sign;
  }
  if (value || row.length) {
    cell();
    rows.push(row);
  }
  // In parts, so that a page never has to hold one endless table.
  for (let at = 0; at < rows.length; at += 40) out.table(rows.slice(at, at + 40));
  return out;
}
