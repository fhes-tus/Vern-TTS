import { expect, it } from 'vitest';
import { DIALOGUE, NARRATOR, paragraphLines } from './narration';

it('separates the narrator from the speaker and finds the name', () => {
  expect(paragraphLines(['Alice opened the door.', '“Are you ready to begin?” she said.', '“Almost,” Tom replied.']).flat()).toEqual([
    { text: 'Alice opened the door.', who: NARRATOR },
    { text: '“Are you ready to begin?”', who: 'Tom' },
    { text: 'she said.', who: NARRATOR },
    { text: '“Almost,”', who: 'Tom' },
    { text: 'Tom replied.', who: NARRATOR },
  ]);
  expect(paragraphLines(['“One.', 'Two,” he said.'])).toEqual([
    [{ text: '“One.', who: DIALOGUE }],
    [{ text: 'Two,”', who: DIALOGUE }, { text: 'he said.', who: NARRATOR }],
  ]);
});
