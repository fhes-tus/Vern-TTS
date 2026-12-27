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

/** Plays sentences one after another and prepares only the next one ahead. */
export class Playback {
  private generation = Date.now() * 1000;
  private context: AudioContext | null = null;
  private source: AudioBufferSourceNode | null = null;
  constructor(private cancel: (generation: number) => Promise<unknown>) {}

  async stop() {
    const generation = ++this.generation;
    this.source?.stop();
    this.source = null;
    await this.cancel(generation);
  }
  /** True when every sentence was heard, false when something stopped it. */
  async start(speak: Speak, start: number, end: number, watch: Watch): Promise<boolean> {
    await this.stop();
    const generation = this.generation;
    const current = () => generation === this.generation;
    this.context ??= new AudioContext();
    await this.context.resume();
    // A failure is kept beside the sound, so that one nobody waits for any more is not an unhandled error.
    const prepare = (index: number) =>
      speak(index, generation).then(
        (sound) => ({ sound, error: null }),
        (error: unknown) => ({ sound: null, error }),
      );
    try {
      let next = prepare(start);
      for (let index = start; index < end && current(); index++) {
        watch.onPreparing();
        const { sound, error } = await next;
        if (!current()) return false;
        if (!sound) throw error;
        if (index + 1 < end) next = prepare(index + 1);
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
