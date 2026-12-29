import { useEffect, useState } from 'react';
import { api, native } from './api';
import { Notice } from './Notice';
import { aiStudyProviders, type AiStudyConfig, type AiStudyProvider, type Settings } from './types';

/**
 * Direct AI generation profile, matching Android's per-provider study profiles.
 * The provider/model/endpoint are normal settings; the key is written only by Rust
 * and never read back into the WebView.
 */
export function AiProviderSettings({
  settings,
  onSave,
}: {
  settings: Settings;
  onSave: (patch: Partial<Settings>) => Promise<boolean>;
}) {
  const [draft, setDraft] = useState<AiStudyConfig>(settings.aiStudy);
  const [key, setKey] = useState('');
  const [hasKey, setHasKey] = useState(false);
  const [status, setStatus] = useState('');
  const [busy, setBusy] = useState(false);
  const saved = settings.aiStudy;
  const dirty =
    draft.provider !== saved.provider ||
    draft.model.trim() !== saved.model ||
    draft.endpoint.trim() !== saved.endpoint ||
    !!key.trim();
  const provider = aiStudyProviders.find((p) => p.id === draft.provider) ?? aiStudyProviders[0];

  useEffect(() => {
    let live = true;
    api
      .aiStudyStatus()
      .then((s) => live && setHasKey(s.hasKey))
      .catch(() => live && setHasKey(false));
    return () => {
      live = false;
    };
  }, [saved.provider, saved.endpoint]);

  async function run(action: () => Promise<string>) {
    setBusy(true);
    setStatus('');
    try {
      setStatus(await action());
    } catch (error) {
      setStatus(String(error).replace(/^Error: /, ''));
    } finally {
      setBusy(false);
    }
  }
  const save = () =>
    run(async () => {
      const config = { ...draft, model: draft.model.trim(), endpoint: draft.endpoint.trim() };
      // Rust validates and stores the profile and key first; syncing the shared settings
      // afterwards makes other screens re-check key status only once the key exists.
      const next = await api.saveAiStudyConfig(config, key.trim() ? key.trim() : null);
      setHasKey(next.hasKey);
      setKey('');
      if (!(await onSave({ aiStudy: next.config })))
        return 'The AI provider settings were not saved.';
      return next.hasKey || config.provider === 'custom'
        ? 'AI provider saved.'
        : 'AI provider saved. Add an API key to generate in Vern.';
    });
  const removeKey = () =>
    run(async () => {
      const next = await api.saveAiStudyConfig(saved, '');
      setHasKey(next.hasKey);
      await onSave({ aiStudy: { ...next.config } });
      return 'API key removed from this PC.';
    });
  const test = () =>
    run(async () => {
      const reply = await api.aiGenerate('Reply with exactly one word: ready', false);
      return `Connected. ${provider.label} replied: “${reply.slice(0, 80)}”`;
    });

  return (
    <section className="settings-card" aria-labelledby="ai-provider-heading">
      <h2 id="ai-provider-heading">Generate in Vern</h2>
      <p>
        Use your own provider key to create explanations, study notes, flashcards and quizzes
        without leaving Vern. Only the passage and instructions you choose are sent, and only when
        you press Generate.
      </p>
      <div className="settings-pair">
        <label>
          Provider
          <select
            disabled={!native || busy}
            value={draft.provider}
            onChange={(e) => {
              setDraft({ provider: e.target.value as AiStudyProvider, model: '', endpoint: '' });
              setKey('');
            }}
          >
            {aiStudyProviders.map((p) => (
              <option key={p.id} value={p.id}>
                {p.label}
              </option>
            ))}
          </select>
        </label>
        <label>
          Model
          <input
            disabled={!native || busy}
            list="ai-study-models"
            maxLength={200}
            value={draft.model}
            placeholder={provider.defaultModel || 'Model name'}
            onChange={(e) => setDraft({ ...draft, model: e.target.value })}
          />
          <datalist id="ai-study-models">
            {provider.models.map((m) => (
              <option key={m} value={m} />
            ))}
          </datalist>
        </label>
      </div>
      {draft.provider === 'custom' && (
        <label>
          Chat-completions URL
          <input
            disabled={!native || busy}
            type="url"
            maxLength={2048}
            value={draft.endpoint}
            placeholder="https://… or http://localhost:11434/v1/chat/completions"
            onChange={(e) => setDraft({ ...draft, endpoint: e.target.value })}
          />
        </label>
      )}
      <label>
        API key
        <input
          disabled={!native || busy}
          type="password"
          autoComplete="off"
          spellCheck={false}
          maxLength={4096}
          value={key}
          placeholder={
            hasKey && draft.provider === saved.provider
              ? 'Saved on this PC. Type a new key to replace it.'
              : draft.provider === 'custom'
                ? 'Optional for local servers'
                : 'Paste your API key'
          }
          onChange={(e) => setKey(e.target.value)}
        />
      </label>
      <div className="action-row">
        <button
          className="primary"
          disabled={!native || busy || !dirty}
          onClick={() => void save()}
        >
          Save provider
        </button>
        <button
          className="secondary"
          disabled={!native || busy || dirty || (!hasKey && saved.provider !== 'custom')}
          onClick={() => void test()}
        >
          Test connection
        </button>
        {hasKey && (
          <button className="text-button" disabled={busy} onClick={() => void removeKey()}>
            Remove key
          </button>
        )}
      </div>
      {status && <Notice onDismiss={() => setStatus('')}>{status}</Notice>}
      <p className="muted">
        Keys are kept in Vern’s local database on this PC, are bound to the provider (and custom
        URL) they were saved for, and are not included in backups. Provider charges and data
        policies apply.
      </p>
    </section>
  );
}
