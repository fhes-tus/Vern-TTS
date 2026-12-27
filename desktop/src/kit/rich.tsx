import { memo, type ReactNode } from 'react';

const INLINE = /(\*\*[^*]+\*\*|__[^_]+__|==[^=]+==|~~[^~]+~~|`[^`]+`|\*[^*\n]+\*|_[^_\n]+_)/;
export function inlineMarks(text: string): ReactNode[] {
  return text.split(INLINE).map((part, at) => {
    if (at % 2 === 0) return part;
    if (part.startsWith('**')) return <b key={at}>{part.slice(2, -2)}</b>;
    if (part.startsWith('__')) return <u key={at}>{part.slice(2, -2)}</u>;
    if (part.startsWith('==')) return <mark key={at}>{part.slice(2, -2)}</mark>;
    if (part.startsWith('~~')) return <s key={at}>{part.slice(2, -2)}</s>;
    if (part.startsWith('`')) return <code key={at}>{part.slice(1, -1)}</code>;
    return <i key={at}>{part.slice(1, -1)}</i>;
  });
}
/** Notes and AI answers: headings, lists, quotations and the usual marks. */
export const Rich = memo(function Rich({ text }: { text: string }) {
  const out: ReactNode[] = [];
  let table: string[][] = [];
  const flush = () => {
    if (table.length)
      out.push(
        <table key={out.length}>
          <tbody>{table.map((row, r) => <tr key={r}>{row.map((cell, c) => <td key={c}>{inlineMarks(cell)}</td>)}</tr>)}</tbody>
        </table>,
      );
    table = [];
  };
  for (const line of text.split('\n')) {
    const at = out.length;
    if (/^\s*\|.*\|\s*$/.test(line)) {
      if (!/^[\s|:-]+$/.test(line)) table.push(line.trim().slice(1, -1).split('|').map((cell) => cell.trim()));
      continue;
    }
    flush();
    const heading = /^(#{1,6})\s+(.*)$/.exec(line);
    const item = /^(\s*)(?:[-*•]|(\d+)[.)])\s+(.*)$/.exec(line);
    if (heading) out.push(<h3 key={at} className={`l${heading[1].length}`}>{inlineMarks(heading[2])}</h3>);
    else if (item) out.push(<p key={at} className="li" data-marker={item[2] ? `${item[2]}.` : '•'} style={{ marginLeft: `${item[1].length * 0.5}em` }}>{inlineMarks(item[3])}</p>);
    else if (/^>\s?/.test(line)) out.push(<blockquote key={at}>{inlineMarks(line.replace(/^>\s?/, ''))}</blockquote>);
    else if (/^\s*([-*_])\1{2,}\s*$/.test(line)) out.push(<hr key={at} />);
    else out.push(line.trim() ? <p key={at}>{inlineMarks(line)}</p> : <br key={at} />);
  }
  flush();
  return <div className="rich">{out}</div>;
});
