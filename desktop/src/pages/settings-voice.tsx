import { useState } from 'react';
import { api } from '../api';
import { count } from '../app/format';
import { record, speakText, stop, usePlayer } from '../app/player';
import { app, change, fail, refreshVoices, say, useApp } from '../app/store';
import { useLoaded } from '../app/use-loaded';
import { Button, Chips, Confirm, Empty, Field, Group, Icon, IconButton, Progress, Row, SearchField, Section, Select, Sheet, Slider, Switch, SwitchRow } from '../kit/kit';
import type { CatalogVoice, CloudVoiceConfig, CloudVoiceProvider, Voice } from '../types';

const SAMPLE = 'A quiet page, a familiar voice. Take your time. The next chapter is waiting.';
const working = (voice: Voice) => ['downloading', 'queued', 'validating', 'cancelling'].includes(voice.state);
const accent = (language?: string) => (language === 'en-GB' ? 'British English' : !language || language === 'en-US' ? 'American English' : (new Intl.DisplayNames(undefined, { type: 'language' }).of(language) ?? language));
const shared = (voice: Voice) => voice.family !== 'Lite';
const act = async (work: Promise<unknown>, text?: string) => { try { await work; await refreshVoices(); if (text) say(text); } catch (reason) { fail(reason); } };
const presets: [string, string, number, number][] = [
  ['Balanced', 'The voice’s standard speed and pitch.', 1, 1], ['Study focus', 'Slower, with the original pitch.', 0.9, 1], ['Quick scan', 'Faster, with the original pitch.', 1.35, 1],
  ['Storyteller', 'A little slower and lower.', 0.95, 0.95], ['Lecture bright', 'A little quicker and higher.', 1.05, 1.05], ['Bedtime calm', 'Slow and low, for quiet listening.', 0.8, 0.9],
];

export function VoiceSettings() {
  const settings = useApp((s) => s.settings);
  const voices = useApp((s) => s.voices);
  const preview = usePlayer((s) => s.preview);
  const [sample, setSample] = useState(SAMPLE);
  const [query, setQuery] = useState('');
  const [deleting, setDeleting] = useState<Voice | null>(null);
  const now = voices.find((voice) => voice.id === settings.voice);
  const match = (voice: Voice) => `${voice.name} ${accent(voice.language)} ${voice.gender ?? ''} ${voice.family}`.toLowerCase().includes(query.toLowerCase());
  const hear = (id: string) => void (preview === id ? stop() : speakText(sample.trim() || SAMPLE, id));
  const row = (voice: Voice, packed = false) => {
    const here = voice.state === 'installed';
    return (
      <div key={voice.id} className={`row voice ${voice.id === settings.voice ? 'chosen' : ''}`}>
        <button type="button" className="row-text" disabled={!here} aria-pressed={voice.id === settings.voice} onClick={() => void change({ voice: voice.id })}>
          <span className="row-title">{voice.name}{voice.id === settings.voice && <Icon name="check" size={18} className="accent" />}</span>
          <span className="row-detail">{accent(voice.language)}{voice.gender ? ` · ${voice.gender}` : ''}{!packed && voice.size && !here ? ` · ${voice.size}` : ''}</span>
          {!packed && <Download voice={voice} />}
          {voice.state === 'unavailable' && voice.error && <span className="small problem">{voice.error}</span>}
        </button>
        {here && <IconButton icon={preview === voice.id ? 'stop_fill' : 'volume_up'} label={preview === voice.id ? 'Stop' : `Hear ${voice.name}`} onClick={() => hear(voice.id)} />}
        {!packed && !here && voice.family !== 'Windows' && (working(voice) ? <Button kind="text" onClick={() => void act(api.cancelVoiceDownload(voice.id))}>Cancel</Button> : <Button kind="text" icon="download" onClick={() => void act(api.downloadVoice(voice.id))}>{voice.state === 'failed' ? 'Retry' : 'Get'}</Button>)}
        {voice.better && <Button kind="text" icon="download" title={`A clearer ${voice.name}, ${voice.size}`} onClick={() => void act(api.downloadVoice(voice.id))}>Better sound</Button>}
        {!packed && here && voice.family === 'Lite' && <IconButton icon="delete" label={`Delete ${voice.name}`} onClick={() => setDeleting(voice)} />}
      </div>
    );
  };
  const family = (name: string) => voices.filter((voice) => voice.family === name && match(voice));
  const [windows, lite] = [family('Windows'), family('Lite')];
  const packs = ([['Studio', 'The most natural voices. They work without internet, and all of them come in one download.'], ['Kitten', 'Small, lively voices that work without internet. All eight come in one download.']] as const).map(([name, note]) => ({ name, note, voices: family(name) })).filter((pack) => pack.voices.length);
  return (
    <>
      <div className="card voice-now">
        <span className="kicker">Now</span>
        <p className="book-title">{now ? now.name : 'No voice chosen'}</p>
        {now && <p className="quiet small">{now.family === 'Windows' ? 'On this PC' : now.family} · {now.id === 'cloud' ? 'over the internet' : accent(now.language)}</p>}
        <textarea aria-label="Words to try" maxLength={600} rows={2} value={sample} onChange={(event) => setSample(event.target.value)} />
        <Button kind="main" icon={preview ? 'stop_fill' : 'play_arrow_fill'} disabled={!now} onClick={() => now && hear(now.id)}>{preview ? 'Stop' : 'Listen'}</Button>
      </div>
      <Group>
        <Slider label="Speed" value={settings.rate} min={0.5} max={2} show={(value) => `${value.toFixed(2)}×`} onChange={(rate) => void change({ rate })} />
        <Slider label="Pitch" value={settings.pitch} min={0.7} max={1.4} show={(value) => value.toFixed(2)} onChange={(pitch) => void change({ pitch })} />
      </Group>
      <div className="presets">{presets.map(([name, detail, rate, pitch]) => <button type="button" key={name} className={`card press ${settings.rate === rate && settings.pitch === pitch ? 'on' : ''}`} aria-pressed={settings.rate === rate && settings.pitch === pitch} onClick={() => void change({ rate, pitch })}><strong>{name}</strong><span className="small quiet">{detail}</span></button>)}</div>
      <SearchField placeholder="Name or accent" value={query} onChange={setQuery} />
      {!windows.length && !packs.length && !lite.length && <Empty title="No voice found" text="Try another name or accent." />}
      {windows.length > 0 && <Section title="On this PC" action="Get more from Windows" onAction={() => void api.openVoiceSettings().catch(fail)} note="These come with Windows and work at once."><Group>{windows.map((voice) => row(voice))}<SwitchRow title="Clear voice" detail="Makes the words of the Windows voices easier to follow, and evens out the Studio voices" checked={settings.kokoroShaping} onChange={(kokoroShaping) => void change({ kokoroShaping })} /></Group></Section>}
      {packs.map(({ name, note, voices: [first, ...others] }) => (
        <Section key={name} title={name} note={note}>
          <Group className="two">
            {first.state !== 'installed' && <div className="row"><span className="row-text"><span className="row-title">{count(others.length + 1, 'voice')} in one download</span><span className="row-detail">{first.size}</span><Download voice={first} /></span>{working(first) ? <Button onClick={() => void act(api.cancelVoiceDownload(first.id))}>Cancel</Button> : <Button kind="main" icon="download" onClick={() => void act(api.downloadVoice(first.id))}>{first.state === 'failed' ? 'Retry' : 'Download'}</Button>}</div>}
            {[first, ...others].map((voice) => row(voice, true))}
            {name === 'Studio' && !windows.length && first.state === 'installed' && <SwitchRow title="Clear voice" detail="Evens out the sound of the Studio voices" checked={settings.kokoroShaping} onChange={(kokoroShaping) => void change({ kokoroShaping })} />}
            {first.state === 'installed' && <Row icon="delete" title={`Delete the ${name} voices`} end={null} onClick={() => setDeleting(first)} />}
          </Group>
        </Section>
      ))}
      {lite.length > 0 && <Section title="Lite" note="Clear voices for any computer. Each is a download of its own."><Group className="two">{lite.map((voice) => row(voice))}</Group></Section>}
      <Cloud sample={sample} />
      <Section title="While listening">
        <Group>
          <SwitchRow title="Pause when headphones come off" detail="Stops the voice when a sound device is disconnected" checked={settings.pauseOnDeviceDisconnect} onChange={(pauseOnDeviceDisconnect) => void change({ pauseOnDeviceDisconnect })} />
        </Group>
      </Section>
      {deleting && <Confirm title={`Delete ${shared(deleting) ? `the ${deleting.family} voices` : deleting.name}?`} text={shared(deleting) ? `All ${deleting.family} voices share one package, so all of them go. You can download them again later.` : 'You can download this voice again later.'} action="Delete" onClose={() => setDeleting(null)} onConfirm={() => void stop().then(() => act(api.deleteVoice(deleting.id), 'Voice deleted'))} />}
    </>
  );
}
function Download({ voice }: { voice: Voice }) {
  if (voice.error && voice.state === 'failed') return <span className="small problem">{voice.error}</span>;
  if (!working(voice)) return null;
  const part = voice.total ? voice.downloaded / voice.total : 0;
  return <span className="stack voice-load"><span className="small quiet" role="status">{voice.state === 'downloading' ? `Downloading ${Math.round(part * 100)}%` : voice.state === 'validating' ? 'Installing' : voice.state === 'cancelling' ? 'Cancelling' : 'Waiting'}</span><Progress value={part} active /></span>;
}

const custom = 'http://localhost:8000/v1/audio/speech';
/** Name, model, voice, language, address, and whether Vern can list its voices. */
const providers: Record<CloudVoiceProvider, [string, string, string, string, string, boolean]> = {
  ELEVENLABS: ['ElevenLabs', 'eleven_v4', 'JBFqnCBsd6RMkjVDRZzb', '', 'https://api.elevenlabs.io/v1/text-to-speech', false],
  CARTESIA: ['Cartesia', 'sonic-3.6', 'db6b0ed5-d5d3-463d-ae85-518a07d3c2b4', 'en', 'https://api.cartesia.ai/tts/bytes', false],
  MINIMAX: ['MiniMax', 'speech-2.8-hd', 'English_expressive_narrator', '', 'https://api.minimax.io/v1/t2a_v2', false],
  KITTEN: ['KittenML', 'kitten-tts-2-latest', '07 — Saoirse — Joyful Irish Female', '', 'https://api.kittenml.com/v1/audio/speech', false],
  AZURE: ['Microsoft Azure', 'neural', 'en-US-JennyNeural', 'en-US', '', true],
  GOOGLE_CLOUD: ['Google Cloud', 'v1', 'en-US-Neural2-F', 'en-US', 'https://texttospeech.googleapis.com/v1/text:synthesize', true],
  CUSTOM: ['Your own server', 'tts-1', 'alloy', '', custom, false],
};
function Cloud({ sample }: { sample: string }) {
  const chosen = useApp((s) => s.settings.voice);
  const [again, setAgain] = useState(0);
  const status = useLoaded(() => api.cloudVoiceStatus(), [again]);
  const [edited, setEdited] = useState<CloudVoiceConfig | null>(null);
  const [key, setKey] = useState('');
  const [busy, setBusy] = useState('');
  const [open, setOpen] = useState(false);
  const [list, setList] = useState<CatalogVoice[] | null>(null);
  const [query, setQuery] = useState('');
  if (!status) return null;
  const draft = edited ?? status.config;
  const [name, , , , , listed] = providers[draft.provider];
  const set = (patch: Partial<CloudVoiceConfig>) => setEdited({ ...draft, ...patch });
  const save = async (config = draft) => {
    const next = await api.saveCloudVoiceConfig(config, key.trim() || null);
    // The settings of the window carry the same profile, so a later save must not bring back the old one.
    await change({ cloudVoice: next.config, ...(!next.config.enabled && chosen === 'cloud' ? { voice: app().voices.find((voice) => voice.state === 'installed' && voice.id !== 'cloud')?.id ?? chosen } : {}) });
    setEdited(null);
    setKey('');
    setAgain((now) => now + 1);
    await refreshVoices();
  };
  const run = async (what: string, work: () => Promise<void>) => { setBusy(what); try { await work(); } catch (reason) { fail(reason); } finally { setBusy(''); } };
  const test = () => run('test', async () => {
    await save();
    const { samples, sampleRate } = await api.testCloudVoice(sample.trim() || SAMPLE);
    const context = new AudioContext();
    const buffer = context.createBuffer(1, samples.length, sampleRate);
    buffer.copyToChannel(Float32Array.from(samples), 0);
    const source = new AudioBufferSourceNode(context, { buffer });
    source.connect(context.destination);
    source.onended = () => void context.close();
    source.start();
  });
  const cost = draft.pricePerMillion ? ` · about $${((status.usage.characters / 1e6) * draft.pricePerMillion).toFixed(2)}` : '';
  return (
    <Section title="Cloud voices" note="Every sentence you listen to is sent to the service you choose, and it may charge you. The key stays on this PC and is not part of backups.">
      <Group>
        <div className="row"><span className="row-text"><span className="row-title">Use a voice service with my own key</span><span className="row-detail">{status.hasKey ? `${providers[status.config.provider][0]} is set up` : 'ElevenLabs, Cartesia, MiniMax, KittenML, Azure, Google or your own server'}</span></span>
          <Switch label="Cloud voices" checked={status.config.enabled} disabled={!!busy} onChange={(enabled) => { setOpen(enabled); void run('save', () => save({ ...draft, enabled })); }} /></div>
        <Row title="Set up the service" end={<Icon name={open ? 'expand_less' : 'expand_more'} />} onClick={() => setOpen(!open)} />
        {open && (
          <div className="stack form">
            <Select label="Service" value={draft.provider} onChange={(provider) => { const [, model, voice, language, endpoint] = providers[provider]; set({ provider, model, voice, language, endpoint, region: provider === 'AZURE' ? 'eastus' : '' }); setKey(''); }} options={(Object.keys(providers) as CloudVoiceProvider[]).map((id) => [id, providers[id][0]] as const)} />
            <Field label="Key" type="password" autoComplete="off" spellCheck={false} value={key} placeholder={status.hasKey && draft.provider === status.config.provider ? 'Saved. Type a new one to replace it.' : draft.provider === 'CUSTOM' ? 'Only if your server asks for one' : `Your ${name} key`} onChange={(event) => setKey(event.target.value)} />
            <div className="pair"><Field label="Model" value={draft.model} onChange={(event) => set({ model: event.target.value })} /><Field label="Voice" value={draft.voice} onChange={(event) => set({ voice: event.target.value })} /></div>
            {draft.provider === 'AZURE' && <div className="pair"><Field label="Region" value={draft.region} placeholder="eastus" onChange={(event) => set({ region: event.target.value })} /><Field label="Language" value={draft.language} placeholder="en-US" onChange={(event) => set({ language: event.target.value })} /></div>}
            {draft.provider === 'CUSTOM' && <Field label="Address" type="url" value={draft.endpoint} placeholder={custom} onChange={(event) => set({ endpoint: event.target.value })} />}
            <div className="pair"><Select label="Try again when busy" value={String(draft.retries)} onChange={(value) => set({ retries: Number(value) })} options={[['0', 'No'], ['1', 'Once'], ['2', 'Twice']]} /><Field label="Price for a million letters ($)" type="number" min={0} step={0.5} value={draft.pricePerMillion || ''} onChange={(event) => set({ pricePerMillion: Math.max(0, Number(event.target.value) || 0) })} /></div>
            <Slider label="Wait at most" value={draft.timeoutSeconds} min={5} max={120} step={5} show={(value) => `${value} s`} onChange={(timeoutSeconds) => set({ timeoutSeconds })} />
            <div className="inline wrap">
              <Button kind="main" disabled={!!busy || (!edited && !key.trim())} onClick={() => void run('save', () => save())}>Save</Button>
              <Button icon="volume_up" disabled={!!busy} onClick={() => void test()}>{busy === 'test' ? 'Asking the service' : 'Test'}</Button>
              {listed && <Button icon="search" disabled={!!busy} onClick={() => void run('list', async () => { await save(); setList(await api.listCloudCatalogVoices()); })}>{busy === 'list' ? 'Reading' : 'Choose from its voices'}</Button>}
              {status.config.enabled && chosen !== 'cloud' && <Button onClick={() => void change({ voice: 'cloud' })}>Read with this voice</Button>}
            </div>
          </div>
        )}
        {status.usage.requests > 0 && <Row title="Used so far" detail={`${status.usage.characters.toLocaleString()} letters in ${count(status.usage.requests, 'request')}${cost}`} end={<Button kind="text" onClick={() => void run('clear', async () => { await api.clearCloudVoiceUsage(status.config.provider); setAgain((now) => now + 1); })}>Reset</Button>} />}
      </Group>
      {list && <Sheet title={`${name} voices`} onClose={() => setList(null)}><SearchField autoFocus placeholder="Name or language" value={query} onChange={setQuery} />
        <Group>{list.filter((one) => `${one.label} ${one.id} ${one.language}`.toLowerCase().includes(query.toLowerCase())).slice(0, 200).map((one) => <Row key={`${one.id} ${one.language}`} title={one.label} detail={one.language} end={one.id === draft.voice ? <Icon name="check" className="accent" /> : null} onClick={() => { set({ voice: one.id, language: one.language }); setList(null); }} />)}</Group></Sheet>}
    </Section>
  );
}

export function Pronunciation() {
  const rules = useApp((s) => s.settings.pronunciationRules);
  const [id, setId] = useState('');
  const [find, setFind] = useState('');
  const [say, setSay] = useState('');
  const clear = () => { setId(''); setFind(''); setSay(''); };
  const put = (next: typeof rules) => change({ pronunciationRules: next });
  return (
    <>
      <p className="quiet">Teach Vern how to say a name or a word. The text of your books stays as it is.</p>
      <form className="card stack" onSubmit={(event) => { event.preventDefault(); const rule = { id: id || crypto.randomUUID(), find: find.trim(), replaceWith: say.trim(), enabled: true }; if (rule.find) void put(id ? rules.map((one) => (one.id === id ? { ...rule, enabled: one.enabled } : one)) : [rule, ...rules]).then((done) => done && clear()); }}>
        <div className="pair"><Field label="Written" value={find} maxLength={100} placeholder="Hermione" onChange={(event) => setFind(event.target.value)} /><Field label="Said" value={say} maxLength={200} placeholder="her-my-oh-nee" onChange={(event) => setSay(event.target.value)} /></div>
        <div className="inline"><Button kind="main" type="submit" disabled={!find.trim() || (!id && rules.length >= 100)}>{id ? 'Save' : 'Add'}</Button><Button icon="volume_up" disabled={!say.trim()} onClick={() => void speakText(say)}>Listen</Button>{id && <Button kind="text" onClick={clear}>Cancel</Button>}</div>
        <p className="note">Leave “Said” empty to skip the word.</p>
      </form>
      {rules.length > 0 && <Group>{rules.map((one) => (
        <div key={one.id} className="row"><button type="button" className="row-text" onClick={() => { setId(one.id); setFind(one.find); setSay(one.replaceWith); }}><span className="row-title">{one.find}</span><span className="row-detail">{one.replaceWith || 'not spoken'}</span></button>
          <Switch label={`Use ${one.find}`} checked={one.enabled} onChange={(enabled) => void put(rules.map((rule) => (rule.id === one.id ? { ...rule, enabled } : rule)))} /><IconButton icon="delete" label={`Delete ${one.find}`} onClick={() => { void put(rules.filter((rule) => rule.id !== one.id)); if (id === one.id) clear(); }} /></div>
      ))}</Group>}
    </>
  );
}

/** A book, or everything in the queue, as a sound file. */
export function SoundFile() {
  const settings = useApp((s) => s.settings);
  const books = useApp((s) => s.books).filter((book) => book.textAvailable);
  const [picked, setPicked] = useState(books.some((book) => book.id === settings.lastBook) ? settings.lastBook : (books[0]?.id ?? ''));
  const [from, setFrom] = useState<'start' | 'here'>('start');
  const [busy, setBusy] = useState(false);
  const save = async (work: () => Promise<boolean>) => {
    setBusy(true);
    try { await stop(); if (await work()) say('Sound file saved'); } catch (reason) { fail(reason); } finally { setBusy(false); }
  };
  if (!books.length) return <Empty title="Add a book first" text="Then you can save it as a sound file and play it anywhere." />;
  return (
    <>
      <p className="quiet">Save a book as a sound file to play on any device, with the voice and speed you chose under Voices.</p>
      <div className="card stack">
        <Select label="Book" value={picked} onChange={setPicked} options={books.map((book) => [book.id, book.title] as [string, string])} />
        <Chips label="From" value={from} onChange={setFrom} options={[['start', 'From the start'], ['here', 'From where I am']]} />
        <div className="inline wrap"><Button kind="main" icon="graphic_eq" disabled={busy} onClick={() => void save(() => { const book = books.find((one) => one.id === picked); return book ? record(book.title, [[book, from === 'here' ? book.position : 0]]) : Promise.resolve(false); })}>{busy ? 'Speaking the book' : 'Save as a sound file'}</Button>
          {settings.queue.length > 0 && <Button icon="queue_music" disabled={busy} onClick={() => void save(() => record('Vern queue', settings.queue.flatMap((id) => { const book = books.find((one) => one.id === id); return book ? [[book, book.position]] : []; })))}>Save the queue ({settings.queue.length})</Button>}</div>
        {busy && <p className="line quiet" role="status"><span className="spinner" /> A long book takes a while. You can go on using Vern.</p>}
      </div>
    </>
  );
}
