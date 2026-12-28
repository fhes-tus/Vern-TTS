import { describe, expect, it } from 'vitest';
import { parseCards, parseQuiz, pasteRequest, readPaste } from './study-import';
describe('pasted study replies', () => {
  it('accepts JSON wrappers, tables and multiline card markers', () => {
    expect(
      parseCards(
        'Here are cards:\n```json\n{"cards":[{"term":"Atom","definition":"A unit of matter"}]}\n```',
      ),
    ).toEqual([{ front: 'Atom', back: 'A unit of matter' }]);
    expect(parseCards('| Term | Definition |\n| --- | --- |\n| Atom | A unit |')).toHaveLength(1);
    expect(parseCards('Q: Atom?\nA: A unit\nof matter.\n\nQ: Recall?\nA: Retrieval')).toEqual([
      { front: 'Atom?', back: 'A unit\nof matter.' },
      { front: 'Recall?', back: 'Retrieval' },
    ]);
  });
  it('reads lists from Anki and spreadsheets', () => {
    expect(readPaste('#separator:tab\nCue\tWhat starts a <b>habit</b>\t41\nCraving\tThe wish').cards).toEqual([
      { front: 'Cue', back: 'What starts a habit', page: 41 },
      { front: 'Craving', back: 'The wish' },
    ]);
    expect(readPaste('front,back\n"One, two","a ""b"" "').cards).toEqual([{ front: 'One, two', back: 'a "b"' }]);
    expect(readPaste('Well, this is a sentence.\nAnd, one more.').cards).toEqual([]);
  });
  it('says what it could not read and what came twice', () => {
    const found = readPaste('Here are your cards:\n\nQ: One?\nA: 1\n\nQ: Two?\n\nQ: One?\nA: 1');
    expect(found.cards).toEqual([{ front: 'One?', back: '1' }]);
    expect(found.unread).toEqual([{ number: 6, text: 'Q: Two?' }]);
    expect(found.repeated).toBe(1);
    expect(readPaste(pasteRequest(true)).ownRequest).toBe(true);
  });
  it('knows a quiz by its choices, by true or false, and by answers at the end', () => {
    expect(readPaste('1. Is water wet?\nAnswer: True\n\n2. Is fire cold?\nAnswer: False').questions.map((q) => q.answer)).toEqual(['True', 'False']);
    expect(readPaste('Q: Is water wet?\nA: True\n\nQ: Who?\nA: Ama').cards).toHaveLength(2);
    const listed = readPaste('1. First?\nA) x\nB) y\n\n2. Second?\nA) v\nB) w\n\nAnswers\n1. B\n2. A').questions;
    expect(listed.map((q) => q.answer)).toEqual(['y', 'v']);
    expect(readPaste('Q: One?\nA) x\nB) y\nAnswer: B').cards).toEqual([]);
  });
  it('resolves full choice text before letter labels', () => {
    const q = parseQuiz(
      'Q: Element?\nA) Gold\nB) Water\nC) Carbon\nAnswer: Carbon\nExplanation: An element.',
    );
    expect(q[0].answer).toBe('Carbon');
    expect(q[0].explanation).toBe('An element.');
    expect(() => parseCards('Q: Element?\nA) Carbon\nB) Water\nAnswer: A')).toThrow('quiz');
    expect(() => parseQuiz('Q: Element?\nA) Carbon\nB) Water\nAnswer: Carbon dioxide')).toThrow(
      'No complete',
    );
  });
  it('accepts answerIndex and multiple questions and rejects ambiguous choices', () => {
    expect(
      parseQuiz(
        JSON.stringify({
          questions: [{ question: 'Element?', options: ['Carbon', 'Water'], answerIndex: 0 }],
        }),
      )[0].answer,
    ).toBe('Carbon');
    expect(
      parseQuiz(
        'Q: Element?\nA) Carbon\nB) Water\nAnswer: A\n\nQ: Compound?\nA) Carbon\nB) Water\nAnswer: B',
      ),
    ).toHaveLength(2);
    expect(() =>
      parseQuiz('[{"question":"Element?","options":["Carbon","carbon"],"answer":"Carbon"}]'),
    ).toThrow();
    expect(() => parseCards('x'.repeat(500001))).toThrow('500,000');
  });
});
