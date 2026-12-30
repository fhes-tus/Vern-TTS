import { afterEach, expect, it, vi } from 'vitest';
import { Playback, type Sound } from './playback';

afterEach(() => vi.unstubAllGlobals());
const sound: Sound = { samples: new Float32Array(2), rate: 24000 };
function audio() {
  const made: { onended?: () => void }[] = [];
  class Context extends EventTarget {
    state = 'running';
    destination = {};
    resume = async () => {};
    createBuffer = () => ({ copyToChannel: () => {} });
    createBufferSource = () => {
      const source = { connect: () => {}, disconnect: () => {}, start: () => {}, stop: () => source.onended?.(), onended: undefined as (() => void) | undefined };
      made.push(source);
      return source;
    };
  }
  vi.stubGlobal('AudioContext', Context);
  return made;
}
const watch = () => ({ onSentence: vi.fn(), onOutput: vi.fn(), onPreparing: vi.fn() });

it('plays in order, prepares a few ahead and says when it is done', async () => {
  const made = audio();
  const player = new Playback(async () => {});
  const seen = watch();
  const speak = vi.fn(async () => sound);
  const run = player.start(speak, 0, 6, seen);
  for (let n = 0; n < 6; n++) {
    await vi.waitFor(() => expect(made).toHaveLength(n + 1));
    await vi.waitFor(() => expect(speak).toHaveBeenCalledTimes(Math.min(6, n + 4)));
    made[n].onended!();
  }
  expect(await run).toBe(true);
  expect(seen.onSentence.mock.calls.flat()).toEqual([0, 1, 2, 3, 4, 5]);
});
it('drops a sentence that was still being made when the reader moved on', async () => {
  const made = audio();
  let finish!: (value: Sound) => void;
  const player = new Playback(async () => {});
  const seen = watch();
  const run = player.start(() => new Promise((resolve) => (finish = resolve)), 0, 1, seen);
  await vi.waitFor(() => expect(finish).toBeTypeOf('function'));
  await player.stop();
  finish(sound);
  expect(await run).toBe(false);
  expect(made).toHaveLength(0);
  expect(seen.onSentence).not.toHaveBeenCalled();
});
