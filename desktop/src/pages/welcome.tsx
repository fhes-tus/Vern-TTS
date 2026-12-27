import { useState } from 'react';
import { speakText, stop, usePlayer } from '../app/player';
import { change, changeUi, useApp } from '../app/store';
import { Button, Chips, Field, IconButton, Logo, Slider } from '../kit/kit';
import { assistants } from '../app/ai';
import './welcome.css';

const steps = [
  ['read', 'Welcome to Vern', 'Read your books, or have them read to you.'],
  ['bookshelf', 'What do you usually read?', 'Pick the one you read most.'],
  ['ready', 'Find your pace', 'Play it, then change the speed.'],
  ['study', 'Take notes as you read', 'Highlight a line, write a note or make flashcards.'],
  ['listen', 'What should we call you?', 'Your name shows on Home. You can leave it empty.'],
] as const;
const reads = [['novels', 'Novels & stories'], ['study', 'Textbooks & lectures'], ['work', 'Articles & papers'], ['faith', 'Faith & reflection'], ['mix', 'A bit of everything']] as const;
/** The five pages at the first start, and again from Settings. */
export function Welcome() {
  const [at, setAt] = useState(0);
  const settings = useApp((s) => s.settings);
  const ui = useApp((s) => s.ui);
  const playing = usePlayer((s) => !!s.preview);
  const voice = useApp((s) => s.voices.some((one) => one.id === s.settings.voice && one.state === 'installed') ? s.settings.voice : s.voices.find((one) => one.state === 'installed')?.id);
  const [name, setName] = useState(ui.name);
  const [picture, title, text] = steps[at];
  const done = () => { void stop(); void change({ ...(voice && voice !== settings.voice ? { voice } : {}), ui: { ...ui, name: name.trim(), welcomed: true } }); };
  const next = () => { void stop(); if (at < steps.length - 1) setAt(at + 1); else done(); };
  return (
    <main className="welcome">
      <div className="welcome-art">{steps.map(([one], n) => <img key={one} src={`/art/vern_setup_${one}.jpg`} alt="" className={one === picture ? 'now' : ''} loading={n > 1 ? 'lazy' : undefined} />)}</div>
      <div className="welcome-side">
        <div className="line"><Logo size={26} /><span className="grow" />{at < steps.length - 1 && <Button kind="text" onClick={done}>Set up later</Button>}</div>
        <div className="welcome-body" key={at}>
          <h1>{title}</h1><p className="quiet">{text}</p>
          {at === 1 && <Chips label={title} value={ui.reads} onChange={(value) => void changeUi({ reads: value })} options={reads} />}
          {at === 2 && <><blockquote>Greater love has no one than this: that a man would lay down his life for his friends.</blockquote>
            <Slider label="Speed" value={settings.rate} min={0.5} max={2} show={(value) => `${value.toFixed(2)}×`} onChange={(rate) => void change({ rate })} />
            <Button icon={playing ? 'stop_fill' : 'play_arrow_fill'} disabled={!voice} onClick={() => void (playing ? stop() : speakText('Greater love has no one than this: that a man would lay down his life for his friends.', voice))}>{playing ? 'Stop' : 'Listen to a sample'}</Button>
            {!voice && <p className="note">This PC has no Windows voice yet. You can download one of Vern’s own under Settings, Voices.</p>}</>}
          {at === 3 && <><h3>Your AI app, for flashcards and quizzes</h3><Chips label="AI app" value={settings.aiAssistant} onChange={(aiAssistant) => void change({ aiAssistant })} options={assistants} /></>}
          {at === 4 && <form onSubmit={(event) => { event.preventDefault(); done(); }}><Field label="Your name (optional)" autoFocus value={name} maxLength={60} onChange={(event) => setName(event.target.value)} /></form>}
        </div>
        <div className="line welcome-foot">
          {at > 0 && <IconButton icon="arrow_back" label="Previous step" onClick={() => { void stop(); setAt(at - 1); }} />}
          <span className="dots" aria-label={`${at + 1} of ${steps.length}`} role="img">{steps.map(([one], n) => <i key={one} className={n === at ? 'on' : ''} />)}</span><span className="grow" />
          <Button kind="main" onClick={next}>{at === 0 ? 'Get started' : at === steps.length - 1 ? 'Open my library' : 'Continue'}</Button>
        </div>
      </div>
    </main>
  );
}
