/** Mono samples of one sentence. */
export type Sound = { samples: Float32Array<ArrayBuffer>; rate: number };
export type Speak = (index: number, generation: number) => Promise<Sound>;
type Watch = {
  /** Before a sentence is heard. */
  onSentence: (index: number) => void;
  /** What is heard now; null in the gaps. */
  onOutput: (index: number | null) => void;
  onPreparing: () => void;
};

/** Plays sentences one after another and prepares the next ones ahead, one at a time. */
export class Playback {
  private generation = Date.now() * 1000;
  private context: AudioContext | null = null;
  private source: AudioBufferSourceNode | null = null;
  /** When the words of the sentence that is heard begin and how long they take, in seconds. */
  private words = { from: 0, long: 1 };
  constructor(private cancel: (generation: number) => Promise<unknown>) {}

  /** How far the voice is in its sentence, from 0 to 1. */
  part() {
    if (!this.source || !this.context) return 0;
    return Math.max(0, Math.min(1, (this.context.currentTime - this.words.from) / this.words.long));
  }
  async stop() {
    const generation = ++this.generation;
    this.source?.stop();
    this.source = null;
    await this.cancel(generation);
  }
  /** True when every sentence was heard, false when something stopped it. */
  async start(speak: Speak, start: number, end: number, watch: Watch, ahead = 3): Promise<boolean> {
    await this.stop();
    const generation = this.generation;
    const current = () => generation === this.generation;
    this.context ??= new AudioContext();
    await this.context.resume();
    // A failure is kept beside the sound, so that one nobody waits for any more is not an unhandled error.
    type Made = { sound: Sound | null; error: unknown };
    let last: Promise<Made | null> = Promise.resolve(null);
    const prepare = (index: number) => {
      const made = last.then(async (): Promise<Made> => {
        try {
          return { sound: current() ? await speak(index, generation) : null, error: null };
        } catch (error) {
          return { sound: null, error };
        }
      });
      last = made;
      return made;
    };
    try {
      const ready: Promise<Made>[] = [];
      for (let index = start; index < end && current(); index++) {
        while (ready.length <= ahead && index + ready.length < end) ready.push(prepare(index + ready.length));
        watch.onPreparing();
        const { sound, error } = await ready.shift()!;
        if (!current()) return false;
        if (!sound) throw error;
        const buffer = this.context.createBuffer(1, Math.max(1, sound.samples.length), sound.rate);
        buffer.copyToChannel(sound.samples, 0);
        watch.onSentence(index);
        if (!current()) return false;
        await new Promise<void>((resolve) => {
          const context = this.context!;
          const source = context.createBufferSource();
          const heard = () => current() && watch.onOutput(context.state === 'running' ? index : null);
          this.source = source;
          source.buffer = buffer;
          source.connect(context.destination);
          source.onended = () => {
            source.disconnect();
            context.removeEventListener('statechange', heard);
            if (this.source === source) this.source = null;
            resolve();
          };
          context.addEventListener('statechange', heard);
          const loud = (sample: number) => Math.abs(sample) > 0.01; // Voices begin and end with silence.
          const first = Math.max(0, sound.samples.findIndex(loud));
          this.words = { from: context.currentTime + first / sound.rate, long: Math.max(0.05, (sound.samples.findLastIndex(loud) - first) / sound.rate) };
          source.start();
          heard();
        });
      }
      return current();
    } finally {
      if (current()) watch.onOutput(null);
    }
  }
}
