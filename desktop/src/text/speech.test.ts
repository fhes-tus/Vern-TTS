import { describe, expect, it } from 'vitest';
import { goesOn, midway, pronounce, readable, roman, spoken } from './speech';

const own = (text: string) => spoken(text, { own: true, english: true });
const other = (text: string) => spoken(text, { own: false, english: true });
const foreign = (text: string) => spoken(text, { own: false, english: false });
const check = (say: (text: string) => string, cases: Record<string, string>) => {
  for (const [source, expected] of Object.entries(cases)) expect.soft(say(source), source).toBe(expected);
};

describe("Vern's own voices", () => {
  it('get one clean mark at a time and no quotation marks', () =>
    check(own, {
      'Kofi is a boy!.': 'Kofi is a boy!',
      'She is the girl who said "I am going to school."': 'She is the girl who said I am going to school.',
      'She asked, “Ready?!”.': 'She asked, Ready?',
      'Wait...?! Then he ran !!': 'Wait? Then he ran!',
      '"No," she said.': 'No, she said.',
      '‘Don\'t stop!’': "Don't stop!",
      'She whispered (ready?).': 'She whispered (ready)?',
      'She asked, “Are you sure?!”; I said, ‘Yes.’': 'She asked, Are you sure? I said, Yes.',
      'Listen: “Take a breath,” she said; “then begin.”': 'Listen: Take a breath, she said; then begin.',
      'First,, breathe; ; then wait…': 'First, breathe; then wait.',
      'Wait . . . for me.': 'Wait. for me.',
      '!?.': '',
      ' [ … ] — ': '',
      "'Twas the teachers' plan. Don't change it.": "'Twas the teachers' plan. Don't change it.",
      'In the nineties, the writers’ group met.': 'In the nineties, the writers’ group met.',
      'Use std::string and a threshold.': 'Use std::string and a threshold.',
      'co\u00ADoperate cafe\u0301': 'cooperate café',
      'IT IS A BOY, said NASA.': 'it is a boy, said NASA.',
      'He left the US today.': 'He left the U S today.',
      'CONTACT US NOW': 'CONTACT us now',
    }));
  it('get years as years', () =>
    check(own, {
      'He was born in 1990.': 'He was born in nineteen ninety.',
      'It began in 1066.': 'It began in ten sixty-six.',
      'It was built in 1905.': 'It was built in nineteen oh five.',
      'The King (1066) won.': 'The King (ten sixty-six) won.',
      'It ended in 2005.': 'It ended in two thousand five.',
      'On 12 August 1990 he left.': 'On twelfth of August, nineteen ninety he left.',
      'In 1200 BC it fell.': 'In twelve hundred BC it fell.',
      'The year 1000 passed.': 'The year one thousand passed.',
      '1984 was cold.': 'nineteen eighty-four was cold.',
      'the 1990s and the 2010s': 'the nineteen nineties and the twenty tens',
      'the 1900s': 'the nineteen hundreds',
      'In the ’90s he sang.': 'In the nineties he sang.',
      'She is in her 40s.': 'She is in her forties.',
      'The 1990-95 plan': 'The nineteen ninety to ninety-five plan',
      'the 2023/2024 year': 'the twenty twenty-three, twenty twenty-four year',
    }));
  it('get every other number in words', () =>
    check(own, {
      'There were 1984 people.': 'There were one thousand nine hundred and eighty-four people.',
      'It cost $1990.': 'It cost one thousand nine hundred and ninety dollars.',
      'Open page 1850.': 'Open page one thousand eight hundred and fifty.',
      'There were 12,500 seats and 3456 more.': 'There were twelve thousand five hundred seats and three thousand four hundred and fifty-six more.',
      '1,000,000 stars': 'one million stars',
      'It rose 3.75 points.': 'It rose three point seven five points.',
      'Call 0241990123.': 'Call zero two four, one nine nine, zero one two, three.',
      'the 26th and 2nd': 'the twenty-sixth and second',
      'Use version 1.2.3 now.': 'Use version one point two point three now.',
      'Add 1/2 cup and score 5/10.': 'Add one half cup and score five over ten.',
      'an mp3 in 3D': 'an mp three in three D',
      'Come at 5:30 pm.': 'Come at five thirty pm.',
      'Come at 7:00 a.m. today.': 'Come at seven a.m. today.',
      'at 17:05 or 9:00': "at seventeen oh five or nine o'clock",
      'a ratio of 3:1': 'a ratio of three to one',
      'John 3:16': 'John three verse sixteen',
      'Use a 6" screen and a 5\'11" shelf.': 'Use a six inch screen and a five foot eleven shelf.',
      'R&D paid $59 or £7 & saved 12.5%.': 'R and D paid fifty-nine dollars or seven pounds and saved twelve point five percent.',
      'On the 03/04/2026.': 'On the third of April, twenty twenty-six.',
      '03/04/06': 'third of April, oh six',
      '21st Nov 1982': 'twenty-first of November, nineteen eighty-two',
      'Try https://example.com/2024/a': 'Try https://example.com/2024/a',
    }));
});

it('money, percent and references are said by name', () =>
  check(other, {
    '$1': '1 dollar', '$1.25': '1 dollar and 25 cents', '£1,234.01': '1234 pounds and 1 penny', '£0.50': '50 pence', '1.234,56 €': '1234 euros and 56 cents',
    '₵12.05': '12 cedis and 5 pesewas', 'GH₵1': '1 cedi', 'GHS 60': '60 cedis', '1 500 F CFA': '1500 CFA francs', 'XOF 1': '1 CFA franc',
    'John 4:2 - 3': 'John 4 verse 2 to 3', 'John 4:2\u202f—\u200b3': 'John 4 verse 2 to 3', 'Matthew 3 : 4 − 5': 'Matthew 3 verse 4 to 5', '1\u00A0Cor. 2:3-5': 'First Corinthians 2 verse 3 to 5',
    'Song of Solomon 2:3-5': 'Song of Solomon 2 verse 3 to 5', 'verse 2 - 3': 'verse 2 to 3', '2 - 3': '2 minus 3', '<u>John 4:2-3</u>': 'John 4 verse 2 to 3',
    'The answer is 3.5 today.': 'The answer is 3.5 today.', 'I am 5:30 late.': 'I am 5:30 late.',
  }));
it('dates, ranges, numerals and sums are told apart', () =>
  check(other, {
    'On 2026-10-01.': 'On October 1, 2026.', '31/12/2026': 'December 31, 2026', '12.31.2026': 'December 31, 2026', '31/02/2026': '31/02/2026', '192.168.1.2': '192.168.1.2', 'version 1.2.26': 'version 1.2.26',
    'Pages 10-12.': 'Pages 10 to 12.', '1930-1940': '1930 to 1940', '5 - 2': '5 minus 2', 'They won 3-2.': 'They won 3 to 2.', 'Call 555-1234.': 'Call 555, 1234.', 'Temperature -4': 'Temperature minus 4',
    'I mix CIVIL words. Chapter XIV, Part IV, Henry VIII.': 'I mix CIVIL words. Chapter 14, Part 4, Henry the 8th.', 'Chapter IIII': 'Chapter IIII',
    'H₂O and NaCl': 'hydrogen 2 oxygen and sodium chlorine', 'CO2': 'carbon oxygen 2', 'The element Fe is present.': 'The element iron is present.', 'He met us. I am IN the USA.': 'He met us. I am IN the USA.',
    'Vitamin B12 for PCs and UFOs on a PS5.': 'Vitamin B12 for PCs and UFOs on a PS5.',
    'e.g. birds, i.e. animals, Smith et al.': 'for example birds, that is animals, Smith and others', 'Dr. Smith vs. Mr. Bean at No. 5': 'Doctor Smith versus Mister Bean at number 5',
    '10⁻³ volts': '10 to the power of minus 3 volts', '1.5 × 10⁸ CFU': '1.5 times 10 to the power of 8 CFU', 'If α ≤ 3, x² + β = 9.': 'If alpha less than or equal to 3, x squared plus beta equals 9.',
  }));
it('a language other than English keeps its words', () => {
  check(foreign, { 'α ≤ 3': 'α ≤ 3', '03/04/2026': '03/04/2026', 'o primeiro capítulo': 'o primeiro capítulo', 'Le résultat¹² est utile.': 'Le résultat est utile.', 'sin² x, 5 µm²': 'sin² x, 5 µm²' });
  check(readable, { 'हिन्दी में पढ़ें।': 'हिन्दी में पढ़ें।', 'क्\u200Dष': 'क्\u200Dष', '这是一本书。': '这是一本书.', '¿Qué tal?': '¿Qué tal?' });
});
it('decoration is silent and signs with a meaning stay', () => {
  check(other, {
    '~~~~~~ Chapter One ~~~~~~': 'Chapter One', '====================': '', '<<< Introduction >>>': 'Introduction', '= = = Scene two = = =': 'Scene two', '> A quoted line.': 'A quoted line.', '* * *': '', '`a cat`': 'a cat',
    'Wait!!!': 'Wait!', 'o First sub point': 'First sub point', '§ Next sub point': 'Next sub point', 'See § 12 of the Act.': 'See § 12 of the Act.',
    'The capital is ____.': 'The capital is blank.', '____ is the capital of Ghana.': 'blank is the capital of Ghana.', 'Name: ______________ Date: ____/____/____': 'Name: Date:', 'Signature ______ Date ______': 'Signature, Date',
    'A __bold__ word': 'A bold word', '→ Heat → Pump → Bottle': 'Heat, Pump, Bottle', 'Done. → Next step': 'Done. Next step', 'ⓥⓔⓡⓝ': 'vern', '① First ② Second': '1 First 2 Second',
    '\uF0B7 Wingdings bullet': 'Wingdings bullet', '☑ Done and ☐ not done': 'Done and not done', '🚀 Launch day 🎉🎉': 'Launch day', 'I ❤\uFE0F Ghana': 'I Ghana', 'Smith‡ and Jones*': 'Smith and Jones', '© 2026 Vern™ ®': '2026 Vern',
    '| ☑ Done | ★ |': 'Done.', 'The result¹ was useful.': 'The result was useful.', 'Both results¹,² agree.': 'Both results agree.', 'It is known [12] to work [3].': 'It is known to work.',
    '| Quarter | Revenue | Notes |': 'Quarter. Revenue. Notes.', '| --- | :---: |': '', 'Chapter 1......Page 9': 'Chapter 1. Page 9', '## A heading ##': 'A heading',
  });
  for (const text of ['Dr. Smith said: "It works!" (12.5% up).', 'kofi@example.com', 'https://example.com/a_b/#c', 'and/or', 'km/h', 'C++', '3 > 2', 'x <= -3', '½ cup', '25 ℃', 'Read [sic] and {this}.', 'a..b', '0% 25% 50%'])
    expect.soft(readable(text), text).toBe(text);
});
it("the reader's own rules come first", () => {
  const rule = (find: string, replaceWith: string) => ({ id: find, find, replaceWith, enabled: true });
  const rules = [rule('Dr.', 'Driver'), rule('Ann', 'Anne'), rule('Ann Lee', 'Annalee'), rule('★', 'star')];
  expect(pronounce("ann lee and ANN, not Annie or Ann's", rules)).toBe("Annalee and Anne, not Annie or Ann's");
  expect(spoken('Dr. Rated ★', { own: false, english: true, rules })).toBe('Driver Rated star');
});
it('a sentence over a page edge goes on', () => {
  expect(goesOn('the old', 'house fell.')).toBe(true);
  expect(goesOn('He left.', 'then')).toBe(false);
  expect(goesOn('Chapter One', 'The house')).toBe(false);
  expect([midway('the old'), midway('the old,'), midway('')]).toEqual(['the old,', 'the old,', '']);
  expect([roman('XIV'), roman('IC')]).toEqual([14, null]);
});
