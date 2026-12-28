// What a voice is given for a sentence: signs, numbers, dates and marks as a reader would say them.
// The book itself is never changed. Follows Vern for Android (ReadingSymbols, SpeechSanitizer, NeuralSpeechText).
import type { PronunciationRule } from '../types';

export type Speaker = {
  /** One of Vern's own voices, which need numbers in words and no quotation marks. */
  own: boolean;
  english: boolean;
  rules?: PronunciationRule[];
};
type Match = RegExpMatchArray & { index: number };
type Span = [start: number, end: number];

const W = String.raw`[\p{L}\p{N}_]`;
const START = `(?<!${W})`;
const END = `(?!${W})`;
const letter = (sign?: string) => !!sign && /\p{L}/u.test(sign);
const word = (sign?: string) => !!sign && /[\p{L}\p{N}]/u.test(sign);
const digit = (sign?: string) => !!sign && /\d/.test(sign);
const space = (sign?: string) => !!sign && /\s/.test(sign);
/** Anything to say at all: "* * *" is not. */
export const speakable = (text: string) => /[\p{L}\p{N}]/u.test(text);

/** Replaces every match; undefined leaves it as it is. */
function edit(text: string, pattern: RegExp, value: (match: Match, text: string) => string | undefined): string {
  return text.replace(pattern, (...found) => {
    const at = found.findIndex((one, index) => index > 0 && typeof one === 'number');
    const match = Object.assign(found.slice(0, at), { index: found[at] as number }) as unknown as Match;
    return value(match, text) ?? match[0];
  });
}
const ADDRESS = new RegExp(`${START}(?:https?://|www\\.)[^\\s<>"“”]+`, 'giu');
function codeSpans(text: string): Span[] {
  const spans: Span[] = [];
  for (let at = text.indexOf('`'); at >= 0; ) {
    let end = at;
    while (text[end] === '`') end++;
    const close = text.indexOf(text.slice(at, end), end);
    const stop = close < 0 ? text.length : close + end - at;
    spans.push([at, stop]);
    at = text.indexOf('`', stop);
  }
  return spans;
}
const literals = (text: string): Span[] => [
  ...codeSpans(text),
  ...[...text.matchAll(ADDRESS)].map((found): Span => [found.index, found.index + found[0].length]),
];
const touches = (spans: Span[], from: number, to: number) => spans.some(([a, b]) => a < to && from < b);
/** As `edit`, but code and web addresses stay as they are. */
function editProse(text: string, pattern: RegExp, value: (match: Match, text: string) => string | undefined): string {
  if (text.search(pattern) < 0) return text;
  const kept = literals(text);
  return edit(text, pattern, (match, whole) => (touches(kept, match.index, match.index + match[0].length) ? undefined : value(match, whole)));
}

/** The reader's own rules: whole words in any case, the longest first, each place changed once. */
export function pronounce(text: string, rules: PronunciationRule[] = []): string {
  const active = rules.filter((rule) => rule.enabled && rule.find.trim()).sort((a, b) => b.find.trim().length - a.find.trim().length);
  if (!active.length) return text;
  const inside = String.raw`[\p{L}\p{M}\p{N}_'’]`;
  const pattern = active.map(({ find }) => {
    const wanted = find.trim();
    const body = wanted.split(/\s+/).map((part) => part.replace(/[\\^$.*+?()[\]{}|/-]/g, '\\$&')).join('[\\p{Zs}\\t]+');
    return `(${/^[\p{L}\p{N}_]/u.test(wanted) ? `(?<!${inside})` : ''}${body}${/[\p{L}\p{N}_]$/u.test(wanted) ? `(?!${inside})` : ''})`;
  });
  return edit(text, new RegExp(pattern.join('|'), 'giu'), (match) => active[match.slice(1).findIndex((one) => one !== undefined)]?.replaceWith);
}

// Signs that are seen on the page and not said.
const RAISED = '⁰¹²³⁴⁵⁶⁷⁸⁹';
const LOWERED = '₀₁₂₃₄₅₆₇₈₉';
const STYLED = /[\u{1D400}-\u{1D7FF}\u{2460}-\u{24FF}\u{1F110}-\u{1F169}\u{FF21}-\u{FF5A}]/gu;
const LINE_MARK = /^[ \t]*(?:[¶»]|§(?![ \t]*[0-9])|>(?=[ \t]+\p{L}))[ \t]+/gmu;
const LETTER_BULLET = /^[ \t]*o[ \t]+(?=\S)/gm;
const BLANK = `(?:${START}_{2,}${END}|_{4,})(?:[ \\t]*/[ \\t]*_{2,})*`;
const LOUD = /([!?])(?:[ \t]*\1){2,}/g;
const padded = (mark: string) => new RegExp(`[ \\t]*(?:${mark})[ \\t]*`, 'gu');
const RUN = padded(String.raw`([^\p{L}\p{M}\p{N}\s\p{Cc}\p{Cf}!?.…*#|\x60_,;:'"()\[\]\{\}\p{Pd}\p{Pi}\p{Pf}。、，．])(?:[ \t]*\1){2,}`);
const TYPED_ARROW = padded('<?(?:-{1,3}|={1,3})>');
const ARROW = padded('[\\u2190-\\u21FF]');
const NOTE_NUMBER = new RegExp(`[${RAISED}]+(?:[⁻,–-][${RAISED}]+)*`, 'gu');
const MATHS = new RegExp(`[=+×÷≤≥≠√∑∫]|${START}[0-9]+\\s*-\\s*[0-9]+${END}`, 'u');
const mathematical = (text: string) => MATHS.test(text) && speakable(text);

/** A short pause between two words, otherwise nothing. */
const silence = ({ 0: all, index }: Match, text: string) => (word(text[index - 1]) && word(text[index + all.length]) ? ', ' : ' ');
/** "The capital is ____." asks for a word; "Name: ____" is a line to write on. */
function missingWord({ 0: all, index }: Match, text: string): boolean {
  const before = text.slice(0, index).trimEnd();
  const after = text.slice(index + all.length).trimStart();
  if (all.includes('/') || /[:/]$/.test(before) || after.startsWith('/')) return false;
  const small = (part: string) => /^[^\p{L}]*\p{Ll}/u.test(part);
  return small(before.match(/\S*$/)![0]) || small(after.match(/^\S*/)![0]) || /^[.,?!]/.test(after);
}
function undecorated(input: string, english: boolean): string {
  let text = editProse(input, STYLED, ({ 0: sign }) => {
    const point = sign.codePointAt(0)!;
    return point >= 0x1f150 && point <= 0x1f169 ? String.fromCharCode(65 + point - 0x1f150) : sign.normalize('NFKC');
  });
  text = editProse(text, LINE_MARK, () => ' ');
  if (english) text = editProse(text, LETTER_BULLET, () => ' ');
  if (text.includes('_')) {
    if (english)
      text = editProse(text, new RegExp(BLANK, 'gu'), (match, whole) =>
        missingWord(match, whole) ? `${word(whole[match.index - 1]) ? ' ' : ''}blank${word(whole[match.index + match[0].length]) ? ' ' : ''}` : undefined);
    text = editProse(text, padded(BLANK), silence);
  }
  text = editProse(text, LOUD, (match) => match[1]);
  text = editProse(text, RUN, silence);
  text = editProse(text, TYPED_ARROW, silence);
  if (!mathematical(text)) text = editProse(text, ARROW, silence);
  return editProse(text, NOTE_NUMBER, ({ index }, whole) => {
    const before = whole.slice(0, index);
    return /(?:\p{L}\p{L}|[.,;:!?"”’])$/u.test(before) && !hasExponentBase(before) ? '' : undefined;
  });
}
const UNITS = new Set('m dm cm mm km nm µm μm ft in yd mi sin cos tan sec cot log ln'.split(' '));
function hasExponentBase(before: string): boolean {
  const base = before.match(/[\p{L}\p{N}.]*$/u)![0];
  if (/^\d+(?:\.\d+)?$/.test(base) || /^\p{L}$/u.test(base) || UNITS.has(base)) return true;
  // A short product after a sign, as in E=mc².
  return /^[a-z]{2,3}$/.test(base) && '=+-×÷*/('.includes(before[before.length - base.length - 1] ?? ' ');
}

// Dates. Ambiguous ones are taken day first.
const MONTH = String.raw`(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\.?`;
const NUMERIC_DATE = /(?<![\p{L}\p{N}_/.-])([0-9]{1,4})[ \t]*([/.-])[ \t]*([0-9]{1,2})[ \t]*\2[ \t]*([0-9]{1,4})(?![\p{L}\p{N}_/-]|\.[0-9])/gu;
const DAY_FIRST = new RegExp(`${START}([0-9]{1,2})(?:st|nd|rd|th)?[ \\t]*(?:of[ \\t]+)?(${MONTH})(?:[ \\t,]*([0-9]{4}|[0-9]{2}))?${END}`, 'giu');
const MONTH_FIRST = new RegExp(`${START}(${MONTH})[ \\t]*([0-9]{1,2})(?:st|nd|rd|th)?(?:(?:[ \\t]*,[ \\t]*|[ \\t]+)([0-9]{4}|[0-9]{2}))?${END}`, 'giu');
const MONTHS = 'January February March April May June July August September October November December'.split(' ');
const monthOf = (name: string) => MONTHS.findIndex((month) => month.slice(0, 3).toLowerCase() === name.slice(0, 3).toLowerCase()) + 1;
/** `words`: "third of April, twenty twenty-six" instead of "April 3, 2026". */
export function dates(input: string, words: boolean): string {
  const say = (day: number, month: number, year?: string) => {
    if (month < 1 || month > 12 || day < 1 || year === '0000' || (year === '00' && month === 2 && day === 29)) return undefined;
    // The century only checks the day; it is never said.
    const full = !year ? 2000 : year.length === 2 ? 2000 + Number(year) : Number(year);
    if (day > new Date(Date.UTC(full, month, 0)).getUTCDate()) return undefined;
    if (!words) return `${MONTHS[month - 1]} ${day}${year ? `, ${year}` : ''}`;
    const said = !year ? '' : year.length === 2 && year[0] === '0' ? (year === '00' ? 'zero zero' : `oh ${SMALL[Number(year)]}`) : yearWords(Number(year));
    return `${ordinalOf(cardinal(day))} of ${MONTHS[month - 1]}${said && `, ${said}`}`;
  };
  const rewrite = (text: string, pattern: RegExp, read: (match: Match) => string | undefined) => {
    const code = codeSpans(text);
    return edit(text, pattern, (match) =>
      touches(code, match.index, match.index + 1) || /\b(?:version|build|release|v)[ \t]*$/i.test(text.slice(Math.max(0, match.index - 32), match.index)) ? undefined : read(match));
  };
  const text = rewrite(input, NUMERIC_DATE, ([, first, , middle, last]) => {
    if (first.length === 4 && last.length <= 2) return say(Number(last), Number(middle), first);
    if (first.length > 2 || ![2, 4].includes(last.length)) return undefined;
    return Number(middle) > 12 ? say(Number(middle), Number(first), last) : say(Number(first), Number(middle), last);
  });
  // Other voices say "3rd of March" well by themselves.
  if (!words) return text;
  return rewrite(rewrite(text, DAY_FIRST, ([, day, month, year]) => say(Number(day), monthOf(month), year)),
    MONTH_FIRST, ([, month, day, year]) => say(Number(day), monthOf(month), year));
}

// Money, percent and "&".
const GAP = '[ \\t\\u00A0\\u2007\\u202F]';
const AMOUNT = `[+\\-−]?(?:\\d{1,3}(?:(?:[.,]|${GAP})\\d{3})+|\\d+)(?:[.,]\\d+)?`;
const MARK = `(?:US\\$|GH${GAP}*[₵¢]|USD|GBP|EUR|GHS|F${GAP}*CFA|CFA|XOF|XAF|[$£€₵])`;
const MONEY = new RegExp(`${START}(?:(${MARK})${GAP}*(${AMOUNT})|(${AMOUNT})${GAP}*(${MARK}))${END}`, 'giu');
const LONE_MONEY = new RegExp(`${START}[$£€₵]${END}`, 'gu');
const CURRENCIES: Record<string, string[]> = {
  dollar: ['dollar', 'dollars', 'cent', 'cents'], pound: ['pound', 'pounds', 'penny', 'pence'], euro: ['euro', 'euros', 'cent', 'cents'],
  cedi: ['cedi', 'cedis', 'pesewa', 'pesewas'], cfa: ['CFA franc', 'CFA francs'],
};
function currency(mark: string) {
  const sign = mark.replace(/\s/g, '').toUpperCase();
  return CURRENCIES[/^(?:US)?\$$|^USD$/.test(sign) ? 'dollar' : /^(?:£|GBP)$/.test(sign) ? 'pound' : /^(?:€|EUR)$/.test(sign) ? 'euro' : /^(?:₵|GH.*)$/.test(sign) ? 'cedi' : 'cfa'];
}
function money(amount: string, [one, many, coin, coins]: string[]): string {
  const plain = amount.replace(/\s/g, '');
  const cut = Math.max(plain.lastIndexOf('.'), plain.lastIndexOf(','));
  const part = cut >= 0 && !/^[+\-−]?\d{1,3}([.,])\d{3}(?:\1\d{3})*$/.test(plain) ? plain.slice(cut + 1) : '';
  const whole = (part ? plain.slice(0, cut) : plain).replace(/[.,]/g, '');
  const value = whole.replace(/^[+\-−]*0*/, '');
  if (part.length > 2) return `${whole}.${part} ${many}`;
  const small = Number(part.padEnd(2, '0'));
  if (!small) return `${whole} ${value === '1' ? one : many}`;
  if (!coin) return `${whole}.${part} ${many}`;
  if (!value) return `${/^[+\-−]/.test(whole) ? whole[0] : ''}${small} ${small === 1 ? coin : coins}`;
  return `${whole} ${value === '1' ? one : many} and ${small} ${small === 1 ? coin : coins}`;
}
function amounts(input: string): string {
  const text = edit(edit(input, MONEY, (match) => money(match[2] ?? match[3], currency(match[1] ?? match[4]))), LONE_MONEY, ({ 0: sign }) => currency(sign)[0]);
  const named = (from: string, pattern: string, name: string) =>
    edit(from, new RegExp(`${GAP}*${pattern}${GAP}*`, 'giu'), ({ 0: all, index }, whole) => {
      const [before, after] = [whole[index - 1], whole[index + all.length]];
      return `${before && !space(before) && !'(['.includes(before) ? ' ' : ''}${name}${after && (word(after) || '(["“‘'.includes(after)) ? ' ' : ''}`;
    });
  return named(named(text, '%', 'percent'), '&(?:amp;)?', 'and');
}

// Bible references. Short forms that are also English words ("is 3.5", "am 5:30") are left out.
const BOOKS: Record<string, string> = Object.fromEntries(
  ('Genesis:gen,ge|Exodus:ex,exod|Leviticus:lev|Numbers:num,nu|Deuteronomy:deut|Joshua:josh,jos|Judges:judg,jdg|Ruth:ru|Ezra:ezr|Nehemiah:neh|Esther:esth|Job:jb|Psalm:ps,psa|Psalms:|' +
    'Proverbs:prov,pr|Ecclesiastes:eccles,eccl|Song of Solomon:song|Isaiah:isa|Jeremiah:jer|Lamentations:lam|Ezekiel:ezek,eze|Daniel:dan|Hosea:hos|Joel:|Amos:|Obadiah:obad|Jonah:jon|Micah:mic|' +
    'Nahum:nah|Habakkuk:hab|Zephaniah:zeph|Haggai:hag|Zechariah:zech|Malachi:mal|Matthew:matt,mat,mt|Mark:mk|Luke:lk|John:jn|Acts:ac|Romans:rom,ro|Galatians:gal,ga|Ephesians:eph|' +
    'Philippians:phil,php|Colossians:col|Titus:tit|Philemon:philem,phm|Hebrews:heb|James:jas,jm|Jude:jud|Revelation:rev,revelations')
    .split('|').flatMap((entry) => { const [name, short] = entry.split(':'); return [name.toLowerCase(), ...short.split(',').filter(Boolean)].map((one) => [one, name]); }),
);
const NUMBERED: Record<string, string> = Object.fromEntries(
  'Samuel:sam|Kings:kgs,ki|Chronicles:chron,chr,ch|Corinthians:cor|Thessalonians:thess,th|Timothy:tim,ti|Peter:pet,pe|John:jn'
    .split('|').flatMap((entry) => { const [name, short] = entry.split(':'); return [name.toLowerCase(), ...short.split(',')].map((one) => [one, name]); }),
);
const S = '[ \\t\\u00A0\\u2007\\u202F\\u200B\\u2060\\uFEFF]';
const any = (books: Record<string, string>) => Object.keys(books).sort((a, b) => b.length - a.length).map((name) => name.replace(/ /g, `${S}+`)).join('|');
const VERSE = new RegExp(`${START}(?:(1|2|3|I{1,3})${S}*(${any(NUMBERED)})|(${any(BOOKS)}))\\.?${S}+(\\d+)(?:${S}*([:：.])${S}*|${S}+verses?${S}+)(\\d+)(?:${S}*[-‐‑‒–—−－]${S}*(\\d+))?${END}`, 'giu');
const verses = (text: string) =>
  edit(text, VERSE, ([, order, numbered, plain, chapter, sign, from, to]) => {
    const found = (numbered ?? plain).replace(/\s+/g, ' ');
    if (!/^\p{Lu}/u.test(found) || (sign === '.' && found.length < 4)) return undefined;
    const name = numbered ? `${{ '1': 'First', I: 'First', '2': 'Second', II: 'Second' }[order.toUpperCase()] ?? 'Third'} ${NUMBERED[numbered.toLowerCase()]}` : BOOKS[found.toLowerCase()];
    return `${name} ${chapter} verse ${from}${to ? ` to ${to}` : ''}`;
  });

// Roman numbers, formulas and mathematics.
const ROMAN = /^M{0,3}(CM|CD|D?C{0,3})(XC|XL|L?X{0,3})(IX|IV|V?I{0,3})$/;
export function roman(value: string): number | null {
  if (!value || !ROMAN.test(value)) return null;
  const signs: Record<string, number> = { I: 1, V: 5, X: 10, L: 50, C: 100, D: 500, M: 1000 };
  return [...value].reduce((sum, sign, at) => sum + (signs[sign] < (signs[value[at + 1]] ?? 0) ? -signs[sign] : signs[sign]), 0);
}
const ending = (number: number) => (number % 100 > 10 && number % 100 < 14 ? 'th' : (['th', 'st', 'nd', 'rd'][number % 10] ?? 'th'));
const ELEMENTS: Record<string, string> = Object.fromEntries(
  ('H:hydrogen He:helium Li:lithium Be:beryllium B:boron C:carbon N:nitrogen O:oxygen F:fluorine Ne:neon Na:sodium Mg:magnesium Al:aluminium Si:silicon P:phosphorus S:sulfur Cl:chlorine Ar:argon K:potassium Ca:calcium Sc:scandium Ti:titanium V:vanadium Cr:chromium Mn:manganese Fe:iron Co:cobalt Ni:nickel Cu:copper Zn:zinc Ga:gallium Ge:germanium As:arsenic Se:selenium Br:bromine Kr:krypton Rb:rubidium Sr:strontium Y:yttrium Zr:zirconium Nb:niobium Mo:molybdenum Tc:technetium Ru:ruthenium Rh:rhodium Pd:palladium Ag:silver Cd:cadmium In:indium Sn:tin Sb:antimony Te:tellurium I:iodine Xe:xenon Cs:caesium Ba:barium La:lanthanum Ce:cerium Pr:praseodymium Nd:neodymium Pm:promethium Sm:samarium Eu:europium Gd:gadolinium Tb:terbium Dy:dysprosium Ho:holmium Er:erbium Tm:thulium Yb:ytterbium Lu:lutetium Hf:hafnium Ta:tantalum W:tungsten Re:rhenium Os:osmium Ir:iridium Pt:platinum Au:gold Hg:mercury Tl:thallium Pb:lead Bi:bismuth Po:polonium At:astatine Rn:radon Fr:francium Ra:radium Ac:actinium Th:thorium Pa:protactinium U:uranium Np:neptunium Pu:plutonium Am:americium Cm:curium Bk:berkelium Cf:californium Es:einsteinium Fm:fermium Md:mendelevium No:nobelium Lr:lawrencium').split(' ').map((one) => one.split(':')),
);
const FORMULA = new RegExp(`${START}(?:[A-Z][a-z]?[0-9₀-₉]*)+${END}`, 'gu');
const plainDigits = (text: string, from: string) => [...text].map((sign) => (from.includes(sign) ? from.indexOf(sign) : sign)).join('');
const formulas = (text: string) =>
  edit(text, FORMULA, ({ 0: formula, index }, whole) => {
    const parts = [...formula.matchAll(/([A-Z][a-z]?)([0-9₀-₉]*)/g)];
    if (parts.some(([, element]) => !ELEMENTS[element])) return undefined;
    const named = /\b(?:element|(?:chemical |atomic )?symbol|formula)\s+(?:is\s+)?$/i.test(whole.slice(0, index));
    // "vitamin B12", "PS5" and "PCs" are no chemistry; "O2", "CO2" and "NaCl" are.
    const chemical = /[₀-₉]/.test(formula) || (/\d/.test(formula)
      ? parts.length > 1 ? parts.some(([, element]) => ['H', 'C', 'N', 'O', 'Cl'].includes(element)) : /^(?:[HNOFI]|Cl|Br)2$|^O3$/.test(formula)
      : parts.length > 1 && /[a-z]/.test(formula) && !/^[A-Z]+s$/.test(formula));
    return named || chemical ? parts.map(([, element, count]) => ELEMENTS[element] + (count && ` ${plainDigits(count, LOWERED)}`)).join(' ') : undefined;
  });
const GREEK = 'alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu nu xi omicron pi rho sigma tau upsilon phi chi psi omega'.split(' ');
const GREEK_LETTERS = 'αβγδεζηθικλμνξοπρστυφχψω';
const SIGNS: Record<string, string> = {
  '−': 'minus', '×': 'times', '÷': 'divided by', '±': 'plus or minus', '∓': 'minus or plus', '≤': 'less than or equal to', '≥': 'greater than or equal to', '≠': 'not equal to',
  '≈': 'approximately equal to', '≡': 'equivalent to', '∞': 'infinity', '√': 'square root of', '∑': 'sum of', '∏': 'product of', '∫': 'integral of', '∂': 'partial derivative', '∇': 'nabla',
  '∝': 'proportional to', '∈': 'is an element of', '∉': 'is not an element of', '∪': 'union', '∩': 'intersection', '⊂': 'is a subset of', '⊆': 'is a subset of or equal to', '∀': 'for all', '∃': 'there exists',
  '∠': 'angle', '⊥': 'perpendicular to', '∥': 'parallel to', '°': 'degrees', '‰': 'per mille', '⁄': 'over', 'µ': 'micro', 'Ω': 'ohms', 'ℏ': 'h bar',
};
const SIGN = new RegExp(`[α-ωΑ-Ωϑϕς]|[${Object.keys(SIGNS).join('')}]`, 'gu');
const PLAIN_SIGNS: Record<string, string> = { '=': 'equals', '+': 'plus', '<': 'less than', '>': 'greater than', '→': 'goes to', '⇒': 'implies', '↔': 'if and only if' };
const TITLES: Record<string, string> = {
  Mr: 'Mister', Mrs: 'Missus', Ms: 'Miz', Dr: 'Doctor', Prof: 'Professor', Sr: 'Senior', Jr: 'Junior', Gen: 'General', Col: 'Colonel', Capt: 'Captain', Lt: 'Lieutenant', Sgt: 'Sergeant',
  Rev: 'Reverend', Hon: 'Honorable', Gov: 'Governor', Sen: 'Senator', Rep: 'Representative', St: 'Saint',
};
const TITLE = new RegExp(`\\b(${Object.keys(TITLES).join('|')})\\.\\s*(?=\\p{Lu})`, 'gu');
/** Signs, dates, sums, numbers with a meaning and short forms in English words. */
function inEnglish(input: string, own: boolean): string {
  const maths = mathematical(input);
  let text = dates(input, own);
  text = edit(text, /\b((?:chapter|part|book|section|volume|act|world war)\s+)([IVXLCDM]+)\b/gi, ([, name, number]) => { const value = roman(number.toUpperCase()); return value ? name + value : undefined; });
  text = edit(text, /\b((?:Henry|Edward|Louis|George|Elizabeth|Charles|Pope [A-Z][a-z]+)\s+)([IVXLCDM]+)\b/g, ([, name, number]) => { const value = roman(number); return value ? `${name}the ${value}${ending(value)}` : undefined; });
  text = formulas(text);
  text = edit(text, new RegExp(`⁻?[${RAISED}]+`, 'gu'), ({ 0: all, index }, whole) => {
    if (!hasExponentBase(whole.slice(0, index))) return undefined;
    const power = plainDigits(all.replace('⁻', ''), RAISED);
    return all[0] === '⁻' ? ` to the power of minus ${power} ` : power === '2' ? ' squared ' : power === '3' ? ' cubed ' : ` to the power of ${power} `;
  });
  text = edit(text, new RegExp(`[${LOWERED}]+`, 'gu'), ({ 0: all }) => ` subscript ${plainDigits(all, LOWERED)} `);
  text = amounts(verses(text));
  const range = /\b(?:pages?|pp?\.|years?|between|from|range|aged?|ages?|through|dates?|chapters?|verses?)(?![\p{L}\p{N}])/iu.test(input);
  const sum = /[=+×÷]/.test(text);
  text = edit(text, /(?<=\d)\s*[-–]\s*(?=\d)/g, ({ 0: all, index }, whole) => {
    const before = whole.slice(0, index).match(/\d+$/)![0];
    const after = whole.slice(index + all.length).match(/^\d+/)![0];
    if (whole[index - before.length - 1] === '-' || whole[index + all.length + after.length] === '-') return undefined;
    if (before.length === 3 && after.length === 4 && all === '-' && !range) return ', '; // a telephone number
    return all.includes('–') || range || (!/\s/.test(all) && !sum) ? ' to ' : ' minus ';
  });
  text = edit(text, /(?<![\p{L}\p{N}])-(?=\d)/gu, () => 'minus ');
  text = edit(text, SIGN, ({ 0: sign, index }, whole) => {
    const greek = (one?: string) => !!one && /[\u0370-\u03ff\u1f00-\u1fff]/.test(one);
    if (greek(sign) && (greek(whole[index - 1]) || greek(whole[index + 1]))) return undefined;
    const at = GREEK_LETTERS.indexOf({ ϑ: 'θ', ϕ: 'φ', ς: 'σ' }[sign] ?? sign.toLowerCase());
    return ` ${sign !== 'Ω' && at >= 0 ? GREEK[at] : SIGNS[sign] ?? GREEK[at]} `;
  });
  if (maths) text = edit(text, /[=+<>→⇒↔·]|(?<=\d)\s*[x*]\s*(?=\d)/g, ({ 0: sign }) => ` ${PLAIN_SIGNS[sign.trim()] ?? 'times'} `);
  text = edit(text, /\b(?:e\.g\.|i\.e\.|et al\.)(?=\s|[,;:]|$)/gi, ({ 0: short }) => (/^e\.g/i.test(short) ? 'for example' : /^i\.e/i.test(short) ? 'that is' : 'and others'));
  text = edit(text, TITLE, ([, title]) => `${TITLES[title]} `);
  text = text.replace(/\bvs\.?(?=\s)/gi, 'versus').replace(/\bNos?\.\s*(?=\d)/g, 'number ');
  return text.replace(/\bpp\.\s*(?=\d)/g, 'pages ').replace(/\bp\.\s*(?=\d)/g, 'page ');
}

// Page markup, and what is left once nothing unspoken remains.
const EMPHASIS = [
  /(?<![\p{L}\p{N}\p{M}_\\])(_{1,3})(?=\S)([^_\r\n]+)(?<![\s\\])\1(?![\p{L}\p{N}\p{M}_])/gu,
  /(?<![\p{L}\p{N}\p{M}*\\])(\*{1,3})(?=\S)([^*\r\n]+)(?<![\s\\])\1(?![\p{L}\p{N}\p{M}*])/gu,
];
const DIVIDER = /^[ \t]{0,3}(?:(?:-[ \t]*){3,}|(?:\*[ \t]*){3,}|(?:_[ \t]*){3,})\r?$/gm;
const HEADING = /^[ \t]{0,3}#{1,6}(?:[ \t]+(.*?)(?:[ \t]+#+[ \t]*)?)?$/gm;
const REFERENCE = /[ \t]*(?<![\\[])\[[1-9][0-9]{0,2}\](?![\]:(])/g;
const SUM_LINE = /[=+×÷^<>]|\b(?:equals|squared|cubed|matrix|vector|array|indices|index|subscript)\b|\b(?:plus|minus|times)\s+[0-9]/i;
const VALUE_BEFORE = /(?:(?<![\p{L}\p{N}_])\p{L}|[\p{L}\p{N}]*_[\p{L}\p{N}_]*|\b(?:values?|items?|list|dimensions?|number|count|age|temperature|figure|equation|question|exercise|example|page|chapter|volume|element|entry|is|are|was|were|becomes?|contains?|holds?|has|have))\s*$/iu;
const QUANTITY_AFTER = /^\s*(?:people|participants|patients|subjects|items?|books?|pages?|chapters?|days?|hours?|minutes?|seconds?|years?|months?|degrees?|percent|kg|cm|mm|km)\b|^\s*%/i;
/** Numbers that point to a source, such as "[12]". */
const withoutReferences = (text: string) =>
  editProse(text, REFERENCE, ({ 0: all, index }, whole) => {
    const from = whole.lastIndexOf('\n', index) + 1;
    const stop = whole.indexOf('\n', index);
    const [before, after] = [whole.slice(from, index), whole.slice(index + all.length, stop < 0 ? undefined : stop)];
    const line = before + all + after;
    if (tableRow(line) || SUM_LINE.test(line) || VALUE_BEFORE.test(before) || QUANTITY_AFTER.test(after)) return undefined;
    if (/^\[(?![1-9][0-9]{0,2}\])/.test(after) || (!before.trim() && speakable(after))) return undefined;
    return !after || /^[\s.,;:!?)]/.test(after) ? '' : ' ';
  });
const tableRow = (text: string) => { const row = text.trim(); return row.includes('|') && (/^\||\|$/.test(row) || row.split('|').length > 2); };
const SAME_MARKS: Record<string, string> = { '？': '?', '﹖': '?', '؟': '?', '‽': '?', '！': '!', '﹗': '!', '。': '.', '．': '.', '｡': '.', '…': '.', '，': ',', '﹐': ',', '،': ',', '；': ';', '﹔': ';', '؛': ';', '：': ':', '﹕': ':' };
const sameMarks = (text: string) => text.replace(/[？﹖؟‽！﹗。．｡…，﹐،；﹔؛：﹕]/g, (sign) => SAME_MARKS[sign]);
/** Without markup, note numbers and signs that have no place in speech. */
export function readable(input: string): string {
  let text = input.replace(/\[\[VERITAS_[^\]]+\]\]/g, '');
  text = editProse(text, DIVIDER, () => '');
  text = editProse(text, HEADING, (match) => match[1] ?? '');
  for (const pattern of EMPHASIS) text = editProse(text, pattern, (match) => match[2]);
  text = withoutReferences(text).replace(/(?<!\.)\.[ \t\u00A0\u202F]+\.[ \t\u00A0\u202F]+\.(?!\.)/g, '…');
  if (/^[\s.…]*$/.test(text)) return '';
  if (tableRow(text)) {
    const cells = text.trim().replace(/^\||\|$/g, '').split('|').map((cell) => cell.trim());
    if (cells.every((cell) => /^:?[- ]*-[- ]*:?$/.test(cell))) return '';
    return cells.map((cell) => sameMarks(silent(cell)).trim()).filter(Boolean).map((cell) => (/[.!?:][\s"'”’»›)\]}]*$/.test(cell) ? cell : `${cell}.`)).join(' ');
  }
  // "Page 12" lines come from old imports; the dots of a contents list are one pause.
  return sameMarks(silent(text.replace(/^Page \d+[ \t]*$/gm, '')).replace(/\.{3,}/g, '. '));
}
function silent(text: string): string {
  if (/^[\p{L}\p{N} .,']*$/u.test(text)) return text;
  const code = codeSpans(text);
  const links = literals(text).slice(code.length);
  let out = '';
  let at = 0;
  for (const sign of text) {
    const inCode = sign < '\u0080' && !'#|'.includes(sign) && touches(code, at, at + 1);
    out += inCode || touches(links, at, at + 1) || said(text, at, sign) ? sign : ' ';
    at += sign.length;
  }
  return out;
}
const SILENT_KIND = /[\p{Co}\p{Cs}\p{Cn}\p{Sk}\p{Pc}]/u;
/** Whether the sign is said, or shapes how the words around it are said. */
function said(text: string, at: number, sign: string): boolean {
  if (/[\p{L}\p{N}\s]/u.test(sign) && !/[\u20e3]/.test(sign)) return true;
  const point = sign.codePointAt(0)!;
  const before = text[at - 1];
  const after = text[at + sign.length];
  const partOfWord = (one?: string) => !!one && /[\p{L}\p{Mn}\p{Mc}]/u.test(one);
  const valued = (one?: string) => !!one && /[\p{L}\p{Mn}\p{Mc}\p{Nd}\p{No}\p{Sc}()[\]{}%°∞]/u.test(one);
  const left = () => valued(text.slice(0, at).match(/[^\s=<>!](?=[\s=<>!]*$)/)?.[0]);
  const right = () => { const next = text.slice(at + sign.length).match(/[^\s=<>]/)?.[0]; return valued(next) || (!!next && '-−+±√∑∏∫'.includes(next)); };
  const between = () => left() && right();
  const evenly = (!before || space(before)) === (!after || space(after));
  if ('`%‰&@°'.includes(sign)) return true;
  if (sign === '+') return word(before) || (before === '+' && said(text, at - 1, '+')) || digit(after) || between();
  if ('−±√≈≤≥'.includes(sign)) return digit(after) || between();
  if (sign === '~') return digit(after) || (evenly && !!before && !space(before) && between());
  if ('*^'.includes(sign)) return evenly && between();
  if ('=<>/'.includes(sign)) return between();
  if (sign === '§') return /^\s*\d/.test(text.slice(at + 1));
  if (sign === '\\') return word(after) || (!!after && '()[]{}'.includes(after));
  if ('\u200C\u200D·´'.includes(sign)) return partOfWord(before) && partOfWord(after);
  if ('′″'.includes(sign)) return word(before);
  if ('#|_†‡•¶©®™℠\uFFFD'.includes(sign)) return false;
  if ((point >= 0xfe00 && point <= 0xfe0f) || point === 0x20e3 || (point >= 0xe0000 && point <= 0xe007f) || SILENT_KIND.test(sign)) return false;
  if (/\p{So}/u.test(sign)) return (point >= 0x2100 && point <= 0x214f) || (point >= 0x3200 && point <= 0x33ff);
  if (/\p{Sm}/u.test(sign)) return !/[\u2190-\u21ff\u2300-\u27bf\u2900-\u297f\u2b00-\u2bff]/.test(sign) && (between() || ('∞∑∏∫∂∇∀∃'.includes(sign) && (left() || right())));
  if (/\p{Po}/u.test(sign)) return '.,;:!?\'"…¿¡'.includes(sign) || (point > 0xff && !(point >= 0x2010 && point <= 0x205e));
  return true;
}

// Numbers in words, for Vern's own voices: Kitten swallows the start of a number it is given in digits.
const SMALL = 'zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen'.split(' ');
const TENS = ['', 'ten', 'twenty', 'thirty', 'forty', 'fifty', 'sixty', 'seventy', 'eighty', 'ninety'];
const ORDINALS: Record<string, string> = { one: 'first', two: 'second', three: 'third', five: 'fifth', eight: 'eighth', nine: 'ninth', twelve: 'twelfth' };
function cardinal(value: number): string {
  if (value < 20) return SMALL[value];
  if (value < 100) return TENS[Math.floor(value / 10)] + (value % 10 ? `-${SMALL[value % 10]}` : '');
  if (value < 1000) return `${SMALL[Math.floor(value / 100)]} hundred${value % 100 ? ` and ${cardinal(value % 100)}` : ''}`;
  const [size, name] = ([[1e12, 'trillion'], [1e9, 'billion'], [1e6, 'million'], [1000, 'thousand']] as const).find(([least]) => value >= least)!;
  const rest = value % size;
  return `${cardinal(Math.floor(value / size))} ${name}${!rest ? '' : rest < 100 ? ` and ${cardinal(rest)}` : ` ${cardinal(rest)}`}`;
}
const digits = (value: string) => [...value].map((one) => SMALL[Number(one)]).join(' ');
/** Telephone and account numbers are said digit by digit. */
function numberWords(value: string): string {
  const plain = value.replace(/,/g, '');
  const long = plain.length > 7 && !value.includes(',') && !plain.endsWith('000');
  if (plain.length > 15 || long || (plain.length > 1 && plain[0] === '0')) return plain.match(/.{1,3}/g)!.map(digits).join(plain.length > 5 ? ', ' : ' ');
  return cardinal(Number(plain));
}
const plural = (ten: string) => (ten.endsWith('y') ? `${ten.slice(0, -1)}ies` : `${ten}s`);
const ordinalOf = (words: string) => words.replace(/[a-z]+$/, (last) => ORDINALS[last] ?? (last.endsWith('y') ? `${last.slice(0, -1)}ieth` : `${last}th`));
function yearWords(value: number): string {
  const rest = value % 100;
  if (value < 1000 || value > 2099 || (value >= 2000 && value < 2010) || value === 1000) return cardinal(value).replaceAll(' and ', ' ');
  const century = cardinal(Math.floor(value / 100));
  return !rest ? `${century} hundred` : rest < 10 ? `${century} oh ${SMALL[rest]}` : `${century} ${cardinal(rest)}`;
}
const YEAR_BEFORE = /(?:\b(?:in|since|until|till|during|circa|ca?\.|year|early|mid|late|born|died|spring|summer|autumn|fall|winter|AD|A\.D\.|January|February|March|April|May|June|July|August|September|October|November|December),?\s*)$/i;
const COUNT_BEFORE = /(?:\b(?:pages?|pp?\.|rooms?|numbers?|nos?\.|lines?|figures?|tables?|plus|minus|times|equals|over|than|nearly|almost)\s+)$/i;
const COUNT_AFTER = /^\s*(?:%|°|(?:dollars?|cents?|pounds?|euros?|cedis?|CFA|percent|degrees|times|plus|minus|equals|divided|kg|g|mg|km|m|cm|mm|ml|l|kb|mb|gb|hz|rpm|kilo\w*|gram\w*|met(?:re|er)s?|lit(?:re|er)s?|miles?|feet|foot|inch(?:es)?|acres?|tons?|tonnes?|watts?|volts?|calories|people|persons?|men|women|children|students?|pupils?|members?|workers?|soldiers?|patients?|users?|voters?|votes?|copies|words?|pages?|books?|houses?|homes?|items?|units?|points?|years?|months?|weeks?|days?|hours?|minutes?|seconds?)(?![\p{L}\p{N}_]))/iu;
function isYear(number: string, text: string, at: number): boolean {
  if (!/^(?:1\d|20)\d\d$/.test(number)) return false;
  const before = text.slice(Math.max(0, at - 24), at);
  const after = text.slice(at + 4, at + 29);
  if (/^\s*(?:AD|BC|BCE|CE|A\.D|B\.C)\b/.test(after)) return true;
  if (COUNT_AFTER.test(after) || COUNT_BEFORE.test(before)) return false;
  return YEAR_BEFORE.test(before) || (before.endsWith('(') && after.startsWith(')')) || Number(number) >= 1500;
}
const HEIGHT = new RegExp(`${START}(\\d{1,2})'(\\d{1,2})"`, 'gu');
const CLOCK = /(?<![\p{L}\p{N}_:.])([01]?\d|2[0-3]):([0-5]\d)(?![\p{L}\p{N}_:]|\.\d)(?=(\s*[ap]\.?\s?m\b)?)/giu;
const RATIO = /(?<![\p{L}\p{N}_:.])(\d{1,3}):(\d)(?![\p{L}\p{N}_:]|\.\d)/gu;
const ORDINAL = new RegExp(`${START}(\\d{1,3}(?:,\\d{3})+|\\d{1,9})(?:st|nd|rd|th)${END}`, 'giu');
const DECADE = new RegExp(`${START}(1\\d|20)(\\d)0['’]?s${END}`, 'gu');
const SHORT_DECADE = new RegExp(`${START}(['’])?([1-9])0['’]?s${END}`, 'gu');
const YEARS = new RegExp(`${START}(1\\d{3}|20\\d{2})(\\s+to\\s+|\\s*[/–-]\\s*)(\\d{4}|\\d{2})${END}(?!\\.\\d|,\\d|[/–-]\\d)`, 'gu');
const FRACTION = /(?<![\p{L}\p{N}_/.,])(\d{1,3})\/(\d{1,3})(?![\p{L}\p{N}_/]|[.,]\d)/gu;
const DOTTED = /(?<![\p{N}_])\d+(?:\.\d+){2,}(?![\p{N}_])/gu;
const NUMBER = /(?<![\p{N}_])(\d{1,3}(?:,\d{3})+|\d+)(?:\.(\d+))?(?![\p{N}_])/gu;
const FRACTIONS: Record<string, string> = { '1/2': 'one half', '1/3': 'one third', '2/3': 'two thirds', '1/4': 'one quarter', '3/4': 'three quarters' };
function numbers(input: string): string {
  if (!/\d/.test(input)) return input;
  let text = editProse(input, HEIGHT, ([, feet, inches]) => `${numberWords(feet)} foot ${numberWords(inches)}`);
  text = editProse(text, /(?<=\d)"/g, () => ' inch');
  text = editProse(text, CLOCK, ([, hours, minutes, half]) => {
    const [hour, minute] = [Number(hours), Number(minutes)];
    return cardinal(hour) + (minute > 9 ? ` ${cardinal(minute)}` : minute ? ` oh ${SMALL[minute]}` : half ? '' : hour >= 1 && hour <= 12 ? " o'clock" : ' hundred');
  });
  text = editProse(text, RATIO, ([, a, b]) => `${numberWords(a)} to ${numberWords(b)}`);
  text = editProse(text, ORDINAL, ([, number]) => ordinalOf(numberWords(number)));
  text = editProse(text, DECADE, ([, century, ten]) =>
    ten === '0' ? (century === '20' ? 'two thousands' : `${cardinal(Number(century))} hundreds`) : `${cardinal(Number(century))} ${plural(TENS[Number(ten)])}`);
  text = editProse(text, SHORT_DECADE, ({ 1: tick, 2: ten, index }, whole) =>
    tick || /\b(?:in|the|his|her|their|my|our|your|early|mid|late)[\s-]+$/i.test(whole.slice(0, index)) ? plural(TENS[Number(ten)]) : undefined);
  text = editProse(text, YEARS, ([, first, between, second]) => {
    const later = second.length === 2 ? Math.floor(Number(first) / 100) * 100 + Number(second) : Number(second);
    if (later <= Number(first) || later > 2099) return undefined;
    const last = second.length === 4 ? yearWords(later) : second[0] === '0' ? `oh ${SMALL[Number(second)]}` : cardinal(Number(second));
    return `${yearWords(Number(first))}${between.includes('/') ? ', ' : ' to '}${last}`;
  });
  text = editProse(text, FRACTION, ([all, a, b]) => FRACTIONS[all] ?? `${numberWords(a)} ${all === '24/7' ? '' : 'over '}${numberWords(b)}`);
  text = editProse(text, DOTTED, ([all]) => all.split('.').map(numberWords).join(' point '));
  return editProse(text, NUMBER, ({ 0: all, 1: whole, 2: decimals, index }, from) => {
    const words = decimals ? `${numberWords(whole)} point ${digits(decimals)}` : isYear(whole, from, index) ? yearWords(Number(whole)) : numberWords(whole);
    return `${letter(from[index - 1]) ? ' ' : ''}${words}${letter(from[index + all.length]) ? ' ' : ''}`; // "mp3", "3D"
  });
}

// The last touches for Vern's own voices.
const QUOTES = /["“”„‟«»‹›'‘’]/g;
const ELISION = /^(?:tis|twas|twere|em|cause|cos|til|till|round|bout|n|[0-9]{2}s?)(?![\p{L}\p{N}])/iu;
const MARKS = /[.!?,;:](?:[ \t]*[.!?,;:]|[ \t]*[)\]}]+[ \t]*[.!?])+/g;
const ACRONYMS = new Set('NASA FBI CIA USA UK UN NATO EU HTML CSS PDF API URL SDK UI UX TTS AI GPS CPU RAM ROM USB DVD CD TV FM AM CEO CFO CTO HR PR VIP IQ EQ ID PIN ATM SOS RIP DIY FAQ ASAP HIV AIDS COVID WHO IMF BBC CNN'.split(' '));
const COMMON = new Set(('IT IS A AN THE IN ON AT TO FOR OF WITH BY FROM UP ABOUT INTO OVER AFTER BENEATH UNDER ABOVE AND BUT OR NOR SO YET IF WHILE AS THAT THIS THESE THOSE THEN THAN BE ARE WAS WERE BEEN BEING HAVE HAS HAD DO DOES DID ' +
  'WILL WOULD SHALL SHOULD CAN COULD MAY MIGHT MUST HE SHE THEY WE YOU ME HIM HER US THEM MY YOUR HIS ITS OUR THEIR MINE YOURS HERS OURS THEIRS WHOM WHOSE WHICH WHAT WHERE WHEN WHY HOW ALL ANY BOTH EACH FEW MORE MOST OTHER SOME SUCH NO NOT ' +
  'ONLY OWN SAME TOO VERY JUST NOW BOY GIRL MAN MEN WOMAN WOMEN CHILD CHILDREN DAY NIGHT TIME YEAR GOOD BAD NEW OLD FIRST LAST LONG GREAT LITTLE RIGHT BIG HIGH SMALL LARGE NEXT EARLY YOUNG IMPORTANT PUBLIC ABLE CHAPTER BOOK PAGE ' +
  'ONE TWO THREE FOUR FIVE SIX SEVEN EIGHT NINE TEN').split(' '));
/** Quotation marks change nothing in the sound, but the voice stumbles over them. Apostrophes stay. */
function withoutQuotes(text: string): string {
  let single = false;
  let double = false;
  const kept = literals(text);
  return edit(text, QUOTES, ({ 0: quote, index }) => {
    if (touches(kept, index, index + 1)) return undefined;
    const [before, after] = [text[index - 1], text[index + 1]];
    if ("'‘’".includes(quote)) {
      if ((word(before) && word(after)) || (!word(before) && ELISION.test(text.slice(index + 1))) || (!single && before?.toLowerCase() === 's' && !word(after)) || (quote === "'" && !single && digit(before))) return undefined;
      single = quote === '‘' || (quote === "'" && !single && word(after));
    } else {
      if (quote === '"' && !double && digit(before)) return undefined;
      double = '“„«‹'.includes(quote) || (quote === '"' && !double);
    }
    return word(after) && (word(before) || (!!before && '.!?'.includes(before))) ? ' ' : '';
  });
}
function forOwnVoice(input: string): string {
  let text = withoutQuotes(input.replace(/[\s\u00A0\u202F]+/g, ' ').trim());
  text = editProse(text, MARKS, ({ 0: marks, index }, whole) => {
    if (marks === '::' && word(whole[index - 1]) && word(whole[index + 2])) return undefined;
    return marks.replace(/[^)\]}]/g, '') + [...'?!.;:,'].find((mark) => marks.includes(mark))!;
  });
  text = editProse(text, /(?<=[\p{L}\p{N}%)\]}])[ \t]+(?=[.!?,;:](?![\p{L}\p{N}]))/gu, () => '');
  text = edit(text, /\b[A-Z]{1,10}\b/g, ({ 0: name, index }, whole) => {
    if (ACRONYMS.has(name)) return undefined;
    if (name === 'US') {
      const loud = (part?: string) => !!part && part.length > 1 && /^\p{Lu}+$/u.test(part) && !ACRONYMS.has(part);
      if (!loud(whole.slice(0, index).trimEnd().match(/\p{L}+$/u)?.[0]) && !loud(whole.slice(index + 2).trimStart().match(/^\p{L}+/u)?.[0])) return 'U S'; // the country
    }
    return COMMON.has(name) ? name.toLowerCase() : undefined;
  });
  return numbers(text);
}

/** The words a voice is given for `source`; empty when there is nothing to say. */
export function spoken(source: string, { own, english, rules }: Speaker): string {
  let text = pronounce(source, rules).replace(/(?![\t\n\r])\p{Cc}|[\u00AD\u200B\u2060\uFEFF]/gu, '').normalize('NFC');
  text = editProse(text, /<\/?u>/g, () => '').replace(/[ﬁﬂﬀﬃﬄ]/g, (sign) => sign.normalize('NFKC'));
  text = undecorated(text, english);
  if (english) text = inEnglish(text, own);
  text = readable(text);
  if (own) text = forOwnVoice(text);
  text = text.replace(/`/g, ' ').replace(/[\s\u00A0\u202F]+/g, ' ').trim();
  return speakable(text) ? text : '';
}

/** True when `text` stops inside a sentence that goes on in `next`, as at the foot of a page. */
export function goesOn(text: string, next = ''): boolean {
  const last = text.trimEnd().replace(/["'”’»›)\]}]+$/, '').at(-1);
  const first = next.trimStart().replace(/^["'“‘«‹([{]+/, '')[0];
  return !!last && !!first && !'.!?…:'.includes(last) && (/\p{Ll}/u.test(first) || ',;—–-'.includes(last));
}
/** A part that stops inside a sentence gets a comma, so the voice does not end it like a full stop. */
export const midway = (text: string) => (text && !/[.,;:!?…—]["'”’»›)\]}]*$/.test(text) ? `${text},` : text);
