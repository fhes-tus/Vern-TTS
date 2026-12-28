import { useMemo } from 'react';
import { count } from '../app/format';
import { speakText } from '../app/player';
import { changeUi, go, openText, useApp } from '../app/store';
import { useLoaded } from '../app/use-loaded';
import { Button, Chips, Icon, IconButton, Sheet, Slider, SwitchRow } from '../kit/kit';
import type { Ui } from '../types';
import { DIALOGUE, NARRATOR, speakers } from './narration';

type Role = Ui['cast'][number];
/** Narration: a voice of its own for each person who speaks. */
export function NarrationSheet({ bookId, onClose }: { bookId: string; onClose: () => void }) {
  const ui = useApp((s) => s.ui);
  const voices = useApp((s) => s.voices).filter((voice) => voice.state === 'installed');
  const voice = useApp((s) => s.settings.voice);
  const text = useLoaded(() => openText(bookId), [bookId]);
  const found = useMemo(() => (text ? speakers(text.chunks, text.layout).filter((one) => one.lines > 1).slice(0, 12) : []), [text]);
  const people = [{ name: NARRATOR, label: 'Narrator', lines: 0 }, { name: DIALOGUE, label: 'Other dialogue', lines: 0 }, ...found.map((one) => ({ ...one, label: one.name }))];
  const set = (name: string, patch: Partial<Role> | null) => {
    const old = ui.cast.find((one) => one.name === name) ?? { name, voice, rate: 1, pitch: 1 };
    const rest = ui.cast.filter((one) => one.name !== name);
    void changeUi({ cast: patch ? [...rest, { ...old, ...patch }].slice(-60) : rest });
  };
  return (
    <Sheet wide title="Narration" onClose={onClose}>
      <div className="card group">
        <SwitchRow title="Give characters their own voices" detail="Vern finds who speaks from the words around the quotation marks" checked={ui.narration} onChange={(narration) => void changeUi({ narration })} />
        <SwitchRow title="Express punctuation" detail="Questions and exclamations get a little more time" checked={ui.punctuation > 0} onChange={(on) => void changeUi({ punctuation: on ? 1 : 0 })} />
      </div>
      {ui.punctuation > 0 && <Chips label="Strength" value={String(ui.punctuation)} onChange={(value) => void changeUi({ punctuation: Number(value) })} options={[['0.5', 'Light'], ['1', 'Medium'], ['2', 'Strong']]} />}
      {ui.narration && (
        <>
          <div className="cast">
            {people.map(({ name, label, lines }) => {
              const role = ui.cast.find((one) => one.name === name);
              return (
                <details key={name} className="card">
                  <summary>
                    <Icon name={name === NARRATOR ? 'menu_book' : name === DIALOGUE ? 'record_voice_over' : 'person'} />
                    <span className="row-text"><span className="row-title">{label}</span><span className="row-detail">{role ? voices.find((one) => one.id === role.voice)?.name ?? 'Voice not installed' : name === NARRATOR || name === DIALOGUE ? 'Your usual voice' : 'As other dialogue'}{lines ? ` · ${count(lines, 'line')}` : ''}</span></span>
                    <Icon name="expand_more" className="quiet" />
                  </summary>
                  <div className="stack">
                    <div className="inline">
                      <label className="field"><span>Voice</span>
                        <select value={role?.voice ?? ''} onChange={(event) => set(name, event.target.value ? { voice: event.target.value } : null)}>
                          <option value="">{name === NARRATOR || name === DIALOGUE ? 'Your usual voice' : 'As other dialogue'}</option>
                          {voices.map((one) => <option key={one.id} value={one.id}>{one.name} · {one.family}</option>)}
                        </select>
                      </label>
                      <IconButton raised icon="volume_up" label={`Hear ${label}`} onClick={() => void speakText('“I will read this part of the story for you,” said the voice.', role?.voice ?? voice)} />
                    </div>
                    {role && (
                      <div className="two">
                        <Slider label="Speed" value={role.rate} min={0.6} max={1.5} show={(value) => `${value.toFixed(2)}×`} onChange={(rate) => set(name, { rate })} />
                        <Slider label="Pitch" value={role.pitch} min={0.7} max={1.4} show={(value) => value.toFixed(2)} onChange={(pitch) => set(name, { pitch })} />
                      </div>
                    )}
                  </div>
                </details>
              );
            })}
          </div>
          <Button icon="download" onClick={() => { onClose(); go('settings', { tab: 'voice' }); }}>Get more voices</Button>
        </>
      )}
    </Sheet>
  );
}
