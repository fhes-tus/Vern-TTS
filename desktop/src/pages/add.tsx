import { useRef, useState } from 'react';
import { ACCEPT, addFiles, adding, addPictures, addText, addWebPage } from '../app/books';
import { go, message, set } from '../app/store';
import { Button, Field, Group, Row, Sheet } from '../kit/kit';

type Way = 'menu' | 'web' | 'paste' | 'scan';
export function AddSheet({ onClose }: { onClose: () => void }) {
  const [way, setWay] = useState<Way>('menu');
  const files = useRef<HTMLInputElement>(null);
  if (way === 'web') return <FromWeb onClose={onClose} />;
  if (way === 'paste') return <PasteText onClose={onClose} />;
  if (way === 'scan') return <Scan onClose={onClose} />;
  return (
    <Sheet title="Add to your library" onClose={onClose}>
      <input
        ref={files}
        type="file"
        hidden
        multiple
        accept={ACCEPT}
        onChange={(event) => {
          const chosen = [...(event.target.files ?? [])];
          onClose();
          void addFiles(chosen);
        }}
      />
      <Group>
        <Row icon="folder" hue="blue" title="Files on this computer" detail="EPUB, PDF, Word, PowerPoint, text, Markdown, CSV or web pages. You can also drop them on the window." onClick={() => files.current?.click()} />
        <Row icon="language" hue="teal" title="From the web" detail="Save an article to read or hear" onClick={() => setWay('web')} />
        <Row icon="content_paste" hue="violet" title="Paste text" onClick={() => setWay('paste')} />
        <Row icon="document_scanner" hue="orange" title="Read pictures" detail="Photos or scans of pages become text" onClick={() => setWay('scan')} />
        <Row icon="local_library" hue="green" title="Discover free classics" onClick={() => { onClose(); go('library', { tab: 'discover' }); }} />
        <Row icon="edit_note" hue="pink" title="Write a note" onClick={() => { onClose(); go('notes', { id: 'new' }); }} />
      </Group>
    </Sheet>
  );
}
/** Closes only after it worked, so that nothing typed is lost. */
function useAdding(onClose: () => void) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const run = async (name: string, work: () => Promise<string>) => {
    setBusy(true);
    setError('');
    try {
      await adding(name, work);
      onClose();
    } catch (reason) {
      setError(message(reason));
      setBusy(false);
    }
  };
  return { busy, error, run };
}
const Problem = ({ text }: { text: string }) => (text ? <p className="problem" role="alert">{text}</p> : null);

function FromWeb({ onClose }: { onClose: () => void }) {
  const [address, setAddress] = useState('');
  const { busy, error, run } = useAdding(onClose);
  const start = () => address.trim() && !busy && void run(address.trim(), () => addWebPage(address));
  return (
    <Sheet title="From the web" onClose={onClose} footer={<Button kind="main" disabled={busy || !address.trim()} onClick={start}>{busy ? 'Reading the page…' : 'Add article'}</Button>}>
      <p className="quiet">Vern keeps the words of the article, without menus and adverts.</p>
      <Field label="Web address" type="url" autoFocus value={address} placeholder="https://" onChange={(event) => setAddress(event.target.value)} onKeyDown={(event) => event.key === 'Enter' && start()} />
      <Problem text={error} />
    </Sheet>
  );
}
function PasteText({ onClose }: { onClose: () => void }) {
  const [title, setTitle] = useState('');
  const [text, setText] = useState('');
  const { busy, error, run } = useAdding(onClose);
  const name = title.trim() || text.trim().split('\n')[0].slice(0, 60);
  return (
    <Sheet title="Paste text" wide onClose={onClose} footer={<Button kind="main" disabled={busy || !text.trim()} onClick={() => void run(name, () => addText(name, text))}>{busy ? 'Adding…' : 'Add to library'}</Button>}>
      <Field label="Title" value={title} placeholder="Taken from the first line if you leave it empty" onChange={(event) => setTitle(event.target.value)} />
      <label className="field">
        <span>Text</span>
        <textarea rows={14} autoFocus value={text} onChange={(event) => setText(event.target.value)} />
      </label>
      <Problem text={error} />
    </Sheet>
  );
}
function Scan({ onClose }: { onClose: () => void }) {
  const [files, setFiles] = useState<File[]>([]);
  const [title, setTitle] = useState('');
  const input = useRef<HTMLInputElement>(null);
  const { busy, error, run } = useAdding(onClose);
  return (
    <Sheet title="Read pictures" onClose={onClose} footer={<Button kind="main" disabled={busy || !files.length} onClick={() => void run('pictures', () => addPictures(files, title))}>{busy ? 'Reading…' : 'Make a document'}</Button>}>
      <p className="quiet">Choose photos or scans in page order. The text is read on this computer.</p>
      <input ref={input} type="file" hidden multiple accept="image/png,image/jpeg,image/webp,image/bmp" onChange={(event) => setFiles([...(event.target.files ?? [])].sort((a, b) => a.name.localeCompare(b.name, undefined, { numeric: true })))} />
      <Button icon="image" onClick={() => input.current?.click()}>
        {files.length ? `${files.length} chosen` : 'Choose pictures'}
      </Button>
      <Field label="Title" value={title} onChange={(event) => setTitle(event.target.value)} />
      <Problem text={error} />
    </Sheet>
  );
}
export const openAdd = () => set({ adding: true });
