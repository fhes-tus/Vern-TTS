import { useState, type ReactNode } from 'react';
import { api } from '../api';
import { assistants } from '../app/ai';
import { count } from '../app/format';
import { player, usePlayer } from '../app/player';
import { Screen } from '../app/shell';
import { showTipsAgain } from '../app/tips';
import { change, changeUi, fail, go, say, useApp } from '../app/store';
import { lookOf, uiFonts, useSystemDark } from '../app/theme';
import { useLoaded } from '../app/use-loaded';
import { Button, Chips, Confirm, Field, Group, Icon, Logo, PageHeader, Row, Section, Segments, Select, Slider, SwitchRow, type Hue, type IconName } from '../kit/kit';
import { ListenLook } from '../reader/listen';
import { NarrationSheet } from '../reader/narration-sheet';
import { SleepSheet, sleepText } from '../reader/sleep';
import { cssVariables, families, packs, scheme } from '../theme/engine';
import { aiStudyProviders, defaultSettings, type AiStudyConfig, type PdfImportSettings } from '../types';
import { GoalSheet } from './home';
import { NotesOptions } from './notes';
import { BackupSettings, size } from './settings-backup';
import { PhoneSettings } from './settings-phone';
import { Pronunciation, SoundFile, VoiceSettings } from './settings-voice';
import metadata from '../../package.json';
import './settings.css';

type Entry = { tab: string; name: string; icon: IconName; hue: Hue; page?: () => ReactNode; act?: () => void };
/** Settings, with the list on the left and the page beside it. A narrow window shows one at a time. */
export function Settings() {
  const tab = useApp((s) => s.route.tab);
  const [sheet, setSheet] = useState<'sleep' | 'narration' | null>(null);
  const last = useApp((s) => s.books.find((book) => book.id === (player().bookId ?? s.settings.lastBook))?.id);
  const sleeping = usePlayer(sleepText);
  const needBook = (next: 'sleep' | 'narration') => () => (last ? setSheet(next) : say('Open a book first'));
  const groups: [string, Entry[]][] = [
    ['Voice & audio', [
      { tab: 'voice', name: 'Voices', icon: 'record_voice_over', hue: 'violet', page: VoiceSettings },
      { tab: 'narration', name: 'Narration', icon: 'theater_comedy', hue: 'pink', act: needBook('narration') },
      { tab: 'pronunciation', name: 'Pronunciation', icon: 'spellcheck', hue: 'teal', page: Pronunciation },
      { tab: 'sleep', name: sleeping ? `Sleep timer · ${sleeping}` : 'Sleep timer', icon: 'timer', hue: 'blue', act: needBook('sleep') },
      { tab: 'sound', name: 'Save as a sound file', icon: 'graphic_eq', hue: 'orange', page: SoundFile },
    ]],
    ['Appearance', [
      { tab: 'theme', name: 'Display & theme', icon: 'palette', hue: 'pink', page: Theme },
      { tab: 'listening', name: 'Listening page', icon: 'headphones', hue: 'violet', page: () => <div className="stack options"><ListenLook /></div> },
      { tab: 'access', name: 'Accessibility', icon: 'accessibility_new', hue: 'green', page: Access },
    ]],
    ['Study & notes', [
      { tab: 'ai', name: 'AI study help', icon: 'psychology', hue: 'violet', page: Ai },
      { tab: 'notes', name: 'Notes', icon: 'edit_note', hue: 'orange', page: () => <div className="stack options"><NotesOptions /></div> },
    ]],
    ['Your library', [
      { tab: 'import', name: 'PDF & import tools', icon: 'picture_as_pdf', hue: 'pink', page: Import },
      { tab: 'phone', name: 'Sync with phone', icon: 'sync', hue: 'green', page: PhoneSettings },
      { tab: 'backup', name: 'Backup', icon: 'cloud_upload', hue: 'teal', page: BackupSettings },
      { tab: 'storage', name: 'Storage', icon: 'storage', hue: 'blue', page: Storage },
    ]],
    ['Help', [
      { tab: 'keys', name: 'Keyboard', icon: 'keyboard', hue: 'green', page: Keys },
      { tab: 'welcome', name: 'Welcome pages', icon: 'school', hue: 'violet', act: () => void changeUi({ welcomed: false }) },
      { tab: 'tips', name: 'Show tips again', icon: 'lightbulb', hue: 'orange', act: () => { showTipsAgain(); void changeUi({ tips: {} }); say('Tips are back on'); } },
      { tab: 'about', name: 'About', icon: 'info', hue: 'blue', page: About },
    ]],
  ];
  const all = groups.flatMap(([, entries]) => entries);
  const here = all.find((one) => one.tab === tab && one.page) ?? all[0];
  const Shown = here.page!;
  return (
    <div className={`settings ${tab ? 'chosen' : ''}`}>
      <nav className="settings-list" aria-label="Settings">
        <PageHeader title="Settings" />
        {groups.map(([name, entries]) => (
          <section key={name}><h2>{name}</h2><div className="card group">
            {entries.map((one) => (
              <button type="button" key={one.tab} data-tab={one.tab} className={`row ${one === here ? 'here' : ''}`} aria-current={one === here ? 'page' : undefined} onClick={() => (one.act ? one.act() : go('settings', { tab: one.tab, replace: innerWidth > 980 }))}>
                <span className={`row-icon ${one.hue}`}><Icon name={one.icon} /></span><span className="row-text row-title">{one.name}</span>{one.act && <Icon name="open_in_new" size={18} className="quiet" />}
              </button>
            ))}
          </div></section>
        ))}
      </nav>
      <Screen key={here.tab} className="narrow settings-page">
        <PageHeader title={here.name} onBack={tab ? () => go('settings') : undefined} />
        <div className="stack settings-body"><Shown /></div>
      </Screen>
      {sheet === 'sleep' && last && <SleepSheet bookId={last} onClose={() => setSheet(null)} />}
      {sheet === 'narration' && last && <NarrationSheet bookId={last} onClose={() => setSheet(null)} />}
    </div>
  );
}

const accents: [string, string][] = [['', 'Theme colour'], ['#2f66d0', 'Blue'], ['#7c4ddb', 'Violet'], ['#c62f62', 'Rose'], ['#c8621b', 'Orange'], ['#a47a12', 'Gold'], ['#2f8a4a', 'Green'], ['#12866f', 'Teal'], ['#5a6472', 'Slate']];
function Theme() {
  const settings = useApp((s) => s.settings);
  const ui = useApp((s) => s.ui);
  const system = useSystemDark();
  const look = lookOf(settings, ui);
  const plain = { ...look, family: settings.colorTheme === 'amoled' || /high_contrast/.test(settings.colorTheme) ? 'sage' : settings.colorTheme };
  return (
    <>
      <Segments label="Light or dark" value={settings.theme} onChange={(theme) => void change({ theme })} options={[['system', 'As Windows'], ['light', 'Light'], ['dark', 'Dark']]} />
      <Section title="Style">
        <div className="packs">
          {packs.map((pack) => (
            <button type="button" key={pack.id} className={`pack ${ui.pack === pack.id ? 'on' : ''}`} aria-pressed={ui.pack === pack.id} style={cssVariables({ ...plain, pack: pack.id }, system) as React.CSSProperties} onClick={() => void changeUi({ pack: pack.id })}>
              <span className="pack-picture" aria-hidden="true"><span className="pack-card"><i /><i /><b /></span><span className="pack-keys"><u /><em /><u /></span></span>
              <span>{pack.name}{ui.pack === pack.id && <Icon name="check" size={18} />}</span>
            </button>
          ))}
        </div>
      </Section>
      <Section title="Colours">
        <div className="families">
          {families.map((family) => { const s = scheme({ ...plain, family: family.id, accent: '' }, system); return (
            <button type="button" key={family.id} className={plain.family === family.id ? 'on' : ''} aria-pressed={plain.family === family.id} onClick={() => void change({ colorTheme: family.id })}><span style={{ background: s.background, borderColor: s.outline }}><i style={{ background: s.primary }} /><i style={{ background: s.secondaryContainer }} /></span>{family.name}</button>
          ); })}
        </div>
        <div className="accents" role="group" aria-label="Accent colour">
          {accents.map(([colour, name]) => <button type="button" key={name} aria-label={name} title={name} aria-pressed={settings.accentColor.toLowerCase() === colour} style={{ background: colour || 'conic-gradient(#c62f62, #a47a12, #2f8a4a, #2f66d0, #7c4ddb, #c62f62)' }} onClick={() => void change({ accentColor: colour })}>{settings.accentColor.toLowerCase() === colour && <Icon name="check" size={18} />}</button>)}
          <label title="Your own colour"><input type="color" aria-label="Your own colour" value={settings.accentColor || '#3b6ea5'} onChange={(event) => void change({ accentColor: event.target.value })} /></label>
        </div>
      </Section>
      <Section title="Typeface">
        <div className="faces">{uiFonts.map((font) => <button type="button" key={font.id} className={`card press ${ui.uiFont === font.id ? 'on' : ''}`} aria-pressed={ui.uiFont === font.id} onClick={() => void changeUi({ uiFont: font.id })}><span style={{ fontFamily: font.book }}>Aa</span><span style={{ fontFamily: font.ui }}>{font.name}</span></button>)}</div>
      </Section>
      <Section title="Details">
        <Group>
          <SwitchRow title="Black pages" detail="Dark themes use true black" checked={ui.amoled} onChange={(amoled) => void changeUi({ amoled })} />
          <SwitchRow title="Colourful card on Home" detail="The book you are reading gets your accent colour" checked={ui.colourfulCard} onChange={(colourfulCard) => void changeUi({ colourfulCard })} />
          <SwitchRow title="Funky shelves" detail="Books lean a little, as on a real shelf" checked={ui.shelfTilt} onChange={(shelfTilt) => void changeUi({ shelfTilt })} />
          <SwitchRow title="Names in the side bar" checked={ui.navLabels} onChange={(navLabels) => void changeUi({ navLabels })} />
          <SwitchRow title="Play the queue" detail="The next book starts when one ends" checked={ui.autoPlayQueue} onChange={(autoPlayQueue) => void changeUi({ autoPlayQueue })} />
        </Group>
        <Field label="Your name, shown on Home" value={ui.name} maxLength={60} onChange={(event) => void changeUi({ name: event.target.value })} />
      </Section>
    </>
  );
}
function Access() {
  const settings = useApp((s) => s.settings);
  const ui = useApp((s) => s.ui);
  const [goal, setGoal] = useState(false);
  return (
    <>
      <p className="card sample" style={{ fontSize: settings.fontSize, lineHeight: settings.lineSpacing }}>{settings.bionicReading ? 'Every morning the boats went out before the town woke.'.split(' ').map((word, n) => <span key={n}><b>{word.slice(0, Math.ceil(word.length / 2))}</b>{word.slice(Math.ceil(word.length / 2))} </span>) : 'Every morning the boats went out before the town woke.'}</p>
      <Section title="Easier to read">
        <Group>
          <Slider label="Text size" value={settings.fontSize} min={12} max={40} step={1} onChange={(fontSize) => void change({ fontSize })} />
          <Slider label="Line spacing" value={settings.lineSpacing} min={1.2} max={2.2} step={0.05} show={(value) => value.toFixed(2)} onChange={(lineSpacing) => void change({ lineSpacing })} />
          <SwitchRow title="Bionic reading" detail="The start of each word is bold" checked={settings.bionicReading} onChange={(bionicReading) => void change({ bionicReading })} />
          <SwitchRow title="Section labels" detail="Numbers beside the paragraphs" checked={settings.showSectionNumbers} onChange={(showSectionNumbers) => void change({ showSectionNumbers })} />
        </Group>
      </Section>
      <Section title="Easier to see">
        <Group>
          <SwitchRow title="High contrast" detail="Black and white with clear edges" checked={ui.highContrast || /high_contrast/.test(settings.colorTheme)} onChange={(highContrast) => void change({ ui: { ...ui, highContrast }, ...(/high_contrast/.test(settings.colorTheme) ? { colorTheme: 'sage' } : {}) })} />
          <SwitchRow title="Reduce motion" detail="Pages and panels appear without moving" checked={settings.reduceMotion} onChange={(reduceMotion) => void change({ reduceMotion })} />
          <SwitchRow title="Reduce transparency" detail="Solid panels for clearer text and controls" checked={settings.reduceTransparency} onChange={(reduceTransparency) => void change({ reduceTransparency })} />
        </Group>
      </Section>
      <Section title="Daily rhythm">
        <Group>
          <Row title="Daily reading goal" detail="A small target to help make reading a habit" end={<strong>{settings.dailyGoalMinutes ? `${settings.dailyGoalMinutes} min` : 'Off'}</strong>} onClick={() => setGoal(true)} />
          <SwitchRow title="Rest day" detail="One day a week without reading does not break your streak" checked={ui.restDay} onChange={(restDay) => void changeUi({ restDay })} />
        </Group>
      </Section>
      {goal && <GoalSheet onClose={() => setGoal(false)} />}
    </>
  );
}
function Ai() {
  const settings = useApp((s) => s.settings);
  const saved = settings.aiStudy;
  const [draft, setDraft] = useState<AiStudyConfig>(saved);
  const [key, setKey] = useState('');
  const [busy, setBusy] = useState(false);
  const status = useLoaded(() => api.aiStudyStatus(), [saved]);
  const provider = aiStudyProviders.find((one) => one.id === draft.provider) ?? aiStudyProviders[0];
  const changed = draft.provider !== saved.provider || draft.model.trim() !== saved.model || draft.endpoint.trim() !== saved.endpoint || !!key.trim();
  const has = !!status?.hasKey && draft.provider === saved.provider;
  const run = async (work: () => Promise<string>) => { setBusy(true); try { say(await work()); } catch (reason) { fail(reason); } finally { setBusy(false); } };
  // The key goes straight to the Rust side and is never read back. The settings follow once it is stored.
  const save = (config: AiStudyConfig, secret: string | null, text: string) => run(async () => { const next = await api.saveAiStudyConfig(config, secret); setKey(''); setDraft(next.config); await change({ aiStudy: { ...next.config } }); return text; });
  return (
    <>
      <p className="quiet">Flashcards, quizzes, summaries and translations from what you read. Use the AI app you already have, or a key of your own to get the answers inside Vern.</p>
      <Section title="Your AI app" note="Vern copies the passage with the question and opens the app in your browser. No key is needed.">
        <Chips label="Your AI app" value={settings.aiAssistant} onChange={(aiAssistant) => void change({ aiAssistant })} options={assistants} />
      </Section>
      <Section title="Answers inside Vern" note="The key stays on this PC and is not part of backups. Only the passage you choose is sent, and only when you ask. The service may charge you.">
        <div className="card stack">
          <div className="pair"><Select label="Service" value={draft.provider} onChange={(id) => { setDraft({ provider: id, model: '', endpoint: '' }); setKey(''); }} options={aiStudyProviders.map((one) => [one.id, one.id === 'custom' ? 'Your own server' : one.label] as const)} />
            <Field label="Model" list="ai-models" maxLength={200} value={draft.model} placeholder={provider.defaultModel || 'Name of the model'} onChange={(event) => setDraft({ ...draft, model: event.target.value })} /><datalist id="ai-models">{provider.models.map((one) => <option key={one} value={one} />)}</datalist></div>
          {draft.provider === 'custom' && <Field label="Address" type="url" maxLength={2048} value={draft.endpoint} placeholder="http://localhost:11434/v1/chat/completions" onChange={(event) => setDraft({ ...draft, endpoint: event.target.value })} />}
          <Field label="Key" type="password" autoComplete="off" spellCheck={false} maxLength={4096} value={key} placeholder={has ? 'Saved. Type a new one to replace it.' : draft.provider === 'custom' ? 'Only if your server asks for one' : 'Paste your key'} onChange={(event) => setKey(event.target.value)} />
          <div className="inline wrap">
            <Button kind="main" disabled={busy || !changed} onClick={() => void save({ ...draft, model: draft.model.trim(), endpoint: draft.endpoint.trim() }, key.trim() || null, 'Saved')}>Save</Button>
            <Button disabled={busy || changed || (!has && saved.provider !== 'custom')} onClick={() => void run(async () => `It works. ${provider.label} answered: ${(await api.aiGenerate('Reply with exactly one word: ready', false)).slice(0, 80)}`)}>Test</Button>
            {has && <Button kind="text" disabled={busy} onClick={() => void save(saved, '', 'Key removed from this PC')}>Remove the key</Button>}
          </div>
        </div>
      </Section>
    </>
  );
}
function Import() {
  const pdf = useApp((s) => s.settings.pdfImport);
  const put = (patch: Partial<PdfImportSettings>) => void change({ pdfImport: { ...pdf, ...patch } });
  const toggle = (key: keyof PdfImportSettings, title: string, detail?: string) => <SwitchRow title={title} detail={detail} checked={!!pdf[key]} onChange={(on) => put({ [key]: on })} />;
  const page = (value: string) => Math.max(0, Math.min(3000, Math.trunc(Number(value) || 0)));
  return (
    <>
      <p className="quiet">For the next file you add. Books in your library stay as they are, and Original always shows the pages untouched.</p>
      <Section title="Words from a PDF">
        <Chips label="Words from a PDF" value={pdf.extractionMode ?? 'auto'} onChange={(extractionMode) => put({ extractionMode })} options={[['auto', 'Automatic'], ['text', 'Text only'], ['ocr', 'Read the pictures']]} />
        <p className="note">Automatic reads the pictures of a page with Windows text recognition when the page has no good text of its own.</p>
      </Section>
      <Section title="Pages"><div className="pair"><Field label="First page" type="number" min={1} max={3000} value={pdf.startPage} onChange={(event) => { const startPage = Math.max(1, page(event.target.value)); put({ startPage, endPage: pdf.endPage && pdf.endPage < startPage ? startPage : pdf.endPage }); }} /><Field label="Last page" type="number" min={1} max={3000} placeholder="The end" value={pdf.endPage || ''} onChange={(event) => { const endPage = page(event.target.value); put({ endPage, startPage: endPage && endPage < pdf.startPage ? endPage : pdf.startPage }); }} /></div></Section>
      <Section title="Clean up">
        <Group>
          {toggle('detectColumns', 'Columns', 'Reads the left column to its end before the right one')}
          {toggle('cleanupRepeatedLines', 'Leave out repeated headers and footers')}
          {toggle('removePageNumbers', 'Leave out page numbers')}
          {toggle('repairHyphenation', 'Join words that were split at the end of a line')}
          {toggle('removeTopPageNoise', 'Leave out short lines at the top')}
          {toggle('removeBottomPageNoise', 'Leave out short lines at the bottom')}
        </Group>
      </Section>
      <Section title="Cut the margins"><Group>{(['Top', 'Bottom', 'Left', 'Right'] as const).map((side) => { const key = `crop${side}Percent` as const; return <Slider key={side} label={side} value={pdf[key] ?? 0} min={0} max={39} step={1} show={(value) => (value ? `${value}%` : 'Nothing')} onChange={(value) => put({ [key]: value })} />; })}</Group></Section>
      <Section title="Text files"><Select label="Letters are saved as" value={pdf.textEncoding ?? 'auto'} onChange={(textEncoding) => put({ textEncoding })} options={[['auto', 'Find out by itself'], ['utf-8', 'UTF-8'], ['utf-16le', 'UTF-16 LE'], ['utf-16be', 'UTF-16 BE'], ['windows-1252', 'Windows-1252'], ['iso-8859-1', 'ISO-8859-1']]} /></Section>
      <Button icon="undo" onClick={() => void change({ pdfImport: defaultSettings.pdfImport })}>Restore defaults</Button>
    </>
  );
}
function Storage() {
  const [again, setAgain] = useState(0);
  const sizes = useLoaded(() => api.storageSizes(), [again]);
  const books = useApp((s) => s.books.length);
  const [deleting, setDeleting] = useState(false);
  if (!sizes) return <p className="quiet">Counting</p>;
  const parts: [string, number, string][] = [['Books, notes and progress', sizes.library, 'var(--primary)'], ['Voices', sizes.voices, '#7c4ddb'], ['Backups', sizes.backups, '#12866f'], ['Dictionary', sizes.dictionary, '#c8621b'], ['Temporary files', sizes.other, 'var(--outline)']];
  const total = parts.reduce((sum, [, bytes]) => sum + bytes, 0);
  return (
    <>
      <div className="card stack"><p className="ins-total storage-total">{size(total)}</p><p className="quiet">used by Vern, with {count(books, 'book')}</p>
        <div className="storage-bar" aria-hidden="true">{parts.map(([name, bytes, colour]) => <i key={name} style={{ flexGrow: bytes, background: colour }} />)}</div></div>
      <Group>{parts.map(([name, bytes, colour]) => <Row key={name} title={<span className="line"><i className="size-dot" style={{ background: colour }} />{name}</span>} end={<strong>{size(bytes)}</strong>} onClick={name === 'Voices' ? () => go('settings', { tab: 'voice' }) : name === 'Backups' ? () => go('settings', { tab: 'backup' }) : undefined} />)}</Group>
      <p className="note">Remove voices you do not use under Voices, and books in your library.</p>
      {sizes.dictionary > 0 && <Button icon="delete" onClick={() => setDeleting(true)}>Delete the dictionary</Button>}
      {deleting && <Confirm title="Delete the dictionary?" text="Looking up words stops until you download it again." action="Delete" onClose={() => setDeleting(false)} onConfirm={() => void api.deleteDictionary().then(() => setAgain(again + 1), fail)} />}
    </>
  );
}
const keys: [string, [string, string][]][] = [
  ['Everywhere', [['Ctrl 1 to 4', 'Home, Library, Study, Notes'], ['Ctrl O', 'Add a book'], ['Ctrl F', 'Search'], ['Ctrl ,', 'Settings'], ['Alt ← and Alt →', 'Back and forward'], ['Space', 'Play or pause']]],
  ['Reading', [['← →, Page up and down', 'Turn the page'], ['Home and End', 'Start and end of the book'], ['Space', 'Play or pause'], ['C', 'Contents, bookmarks and notes'], ['B', 'Bookmark this page'], ['T', 'Look of the text'], ['Ctrl F', 'Search in this book'], ['Ctrl + and Ctrl −, or Ctrl and the wheel', 'Text size, or zoom in Original'], ['Ctrl 0', 'Full width in Original'], ['F or F11', 'Full screen'], ['Esc', 'Close a panel, then the book']]],
  ['Listening', [['Space', 'Play or pause'], ['← →', 'One sentence back or on'], ['Page up and down', 'One section back or on'], ['Esc', 'Back']]],
  ['Speed reading', [['Space', 'Start or stop'], ['← →', '20 words back or on'], ['↑ ↓', 'Faster or slower'], ['Esc', 'Back']]],
  ['Notes', [['Ctrl B, I, U, H', 'Bold, italic, underline, highlight'], ['Ctrl S', 'Save now'], ['Enter in a checklist', 'New item'], ['Esc', 'Close the note']]],
];
function Keys() {
  return <>{keys.map(([title, some]) => <Section key={title} title={title}><Group>{some.map(([key, what]) => <Row key={key} title={what} end={<kbd>{key}</kbd>} />)}</Group></Section>)}</>;
}
const licences = ['OFL-outfit.txt', 'OFL-literata.txt', 'OFL-bitter.txt', 'OFL-atkinsonhyperlegible.txt', 'MaterialSymbols-LICENSE.txt', 'OfficePageRenderer-NOTICES.txt'];
function About() {
  const [licence, setLicence] = useState('');
  const text = useLoaded(async () => (licence ? (await fetch(`/licenses/${licence}`)).text() : ''), [licence]);
  const link = (id: string, title: string, detail: string, icon: IconName, hue: Hue) => <Row icon={icon} hue={hue} title={title} detail={detail} end={<Icon name="open_in_new" size={18} className="quiet" />} onClick={() => void api.openAppLink(id).catch(fail)} />;
  return (
    <>
      <div className="about"><Logo size={54} /><p className="book-title">Vern</p><p className="quiet">Read your books, or have them read to you.</p><p className="quiet small">Version {metadata.version} for Windows</p></div>
      <Group>{link('contact', 'Contact the developer', 'A question, an idea, or just hello', 'edit', 'blue')}{link('support', 'Support Vern', 'Help this little reading space grow', 'favorite', 'pink')}{link('issues', 'Report an issue', 'Tell us what could work better', 'flag', 'orange')}</Group>
      <Group>{link('website', 'Website', 'Vern for Android and PC', 'language', 'teal')}{link('github', 'GitHub', 'The source code', 'article', 'violet')}{link('telegram', 'Telegram', 'News and new versions', 'share', 'blue')}</Group>
      <p className="note">Your library stays on this PC. Downloads, cloud voices, web pages and AI help use the internet only when you ask for them.</p>
      <Section title="Licences" note="Vern also uses Tauri, React, SQLite, PDF.js, sherpa-onnx, Piper, Kokoro and KittenTTS."><div className="chips">{licences.map((one) => <Button key={one} kind="text" onClick={() => setLicence(licence === one ? '' : one)}>{one.replace(/^OFL-|-LICENSE|-NOTICES|\.txt$/g, '').replace(/^./, (letter) => letter.toUpperCase())}</Button>)}</div>{licence && <pre className="card licence">{text}</pre>}</Section>
    </>
  );
}
