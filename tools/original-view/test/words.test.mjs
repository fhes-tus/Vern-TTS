import assert from 'node:assert/strict';
import test from 'node:test';
import { splitWords } from '../../../app/src/main/assets/original/words.js';

const measure = (text) => text.length * 7; // any scale: only the shares count
const near = (actual, expected) => actual.forEach((value, index) => assert.ok(Math.abs(value - expected[index]) < 1e-6, `${actual} is not ${expected}`));

test('a run of three words gives three places', () => {
  const words = splitWords({ text: 'Hello big world', x: 10, y: 20, w: 150, h: 12 }, measure);
  assert.deepEqual(words.map((word) => word[0]), ['Hello', 'big', 'world']);
  near(words[0].slice(1), [10, 20, 50, 12]);
  near(words[1].slice(1), [70, 20, 30, 12]);
  near(words[2].slice(1), [110, 20, 50, 12]);
});
test('a turned run gives its outer box', () => {
  const [word] = splitWords({ text: 'Up', x: 0, y: 0, w: 20, h: 10, matrix: [0, 1, -1, 0, 0, 0], cx: 10, cy: 5 }, measure);
  near(word.slice(1), [5, -5, 10, 20]);
});
test('right to left starts at the right', () => {
  const words = splitWords({ text: 'שלום עולם', x: 0, y: 0, w: 90, h: 10 }, measure);
  near(words[0].slice(1), [50, 0, 40, 10]);
  near(words[1].slice(1), [0, 0, 40, 10]);
});
test('the places the renderer knows are used', () => {
  const clusterBoxes = [{ start: 0, end: 1, x: 3, width: 9 }, { start: 1, end: 2, x: 12, width: 1 }];
  near(splitWords({ text: 'Wi', x: 100, y: 0, w: 14, h: 10, clusterBoxes }, measure)[0].slice(1), [103, 0, 10, 10]);
});
test('Chinese signs stand alone', () => assert.deepEqual(splitWords({ text: '你好 ok', x: 0, y: 0, w: 5, h: 1 }, measure).map((word) => word[0]), ['你', '好', 'ok']));
test('tabs, objects and spaces have no words', () => {
  assert.deepEqual(splitWords({ text: '\t', inlineContent: 'tab', x: 0, y: 0, w: 5, h: 1 }, measure), []);
  assert.deepEqual(splitWords({ text: '  ', x: 0, y: 0, w: 5, h: 1 }, measure), []);
});
