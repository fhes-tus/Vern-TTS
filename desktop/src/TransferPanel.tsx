import { useEffect, useRef, useState } from 'react';
import { Notice } from './Notice';
import { api, native } from './api';
import { inspectBackup } from './backup-conversion';
import { Modal } from './WorkspacePages';
import type { AndroidImportSummary, AutoBackupOverview, BackupPreview, Book } from './types';

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

// A malformed native reply must not take down the whole settings page.
function normalizeAutoBackups(value: unknown): AutoBackupOverview {
  const overview = (value ?? {}) as Partial<AutoBackupOverview>;
  return {
    files: Array.isArray(overview.files) ? overview.files : [],
    lastStatus: typeof overview.lastStatus === 'string' ? overview.lastStatus : null,
    lastRunAt: typeof overview.lastRunAt === 'number' ? overview.lastRunAt : null,
  };
}

export function TransferPanel({
  books,
  autoBackupWeekly = false,
  onToggleAutoBackup,
  beforeAction,
  onRestored,
}: {
  books: Book[];
  autoBackupWeekly?: boolean;
  onToggleAutoBackup?: (enabled: boolean) => Promise<boolean>;
  beforeAction: () => Promise<void>;
  onRestored: () => Promise<void>;
}) {
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const [preview, setPreview] = useState<BackupPreview | null>(null);
  const [restoreSettings, setRestoreSettings] = useState(false);
  const [bookId, setBookId] = useState('');
  const conversion = useRef<AbortController | null>(null);
  const [conversionProgress, setConversionProgress] = useState('');
  const [retained, setRetained] = useState<AndroidImportSummary[]>([]);
  const [retainedId, setRetainedId] = useState('');
  const [deletingRetained, setDeletingRetained] = useState('');
  const [autoBackups, setAutoBackups] = useState<AutoBackupOverview>({
    files: [],
    lastStatus: null,
    lastRunAt: null,
  });
  const [showAutoFiles, setShowAutoFiles] = useState(false);
  useEffect(() => {
    let mounted = true;
    void Promise.all([api.androidImports(), api.listAutoBackups()])
      .then(([items, auto]) => {
        if (mounted) {
          setRetained(items);
          setAutoBackups(normalizeAutoBackups(auto));
        }
      })
      .catch((e) => {
        if (mounted) setError(String(e));
      });
    return () => {
      mounted = false;
      conversion.current?.abort();
    };
  }, []);
  useEffect(
    () => () => {
      if (preview) void api.discardBackup(preview.token).catch(() => {});
    },
    [preview],
  );
  async function run(action: () => Promise<void>) {
    setBusy(true);
    setMessage('');
    setError('');
    try {
      await beforeAction();
      await action();
    } catch (e) {
      setError(String(e).replace(/^Error: /, ''));
    } finally {
      setBusy(false);
    }
  }
  function close() {
    if (busy || !preview) return;
    void api.discardBackup(preview.token).catch((e) => setError(String(e)));
    setPreview(null);
  }
  return (
    <section className="settings-card transfer-panel">
      <h2>Backup and restore</h2>
      <p className="muted">
        Includes books and original files, notes and media, study data and settings. Voice models
        download separately. Android JSON and ZIP backups can also be imported; the preview lists
        any data still awaiting desktop support.
      </p>
      <div className="action-row">
        <button
          className="primary"
          disabled={busy || !native}
          onClick={() =>
            void run(async () => {
              if (await api.exportBackup()) setMessage('Desktop backup saved.');
            })
          }
        >
          Save desktop backup
        </button>
        <button
          className="secondary"
          disabled={busy || !native}
          onClick={() =>
            void run(async () => {
              if (await api.exportAndroidSyncPack())
                setMessage('Android sync pack saved. Transfer to Android and restore in Vern.');
            })
          }
        >
          Export Android sync pack (ZIP)
        </button>
        <button
          className="secondary"
          disabled={busy || !native}
          onClick={() =>
            void run(async () => {
              const controller = new AbortController();
              conversion.current = controller;
              try {
                const next = await inspectBackup(controller.signal, (done, total) =>
                  setConversionProgress(`Converting Android readings: ${done} of ${total}`),
                );
                setRestoreSettings(false);
                setPreview(next);
              } finally {
                conversion.current = null;
                setConversionProgress('');
              }
            })
          }
        >
          Restore backup…
        </button>
      </div>
      {conversionProgress && (
        <div className="action-row">
          <p role="status">{conversionProgress}</p>
          <button className="secondary" onClick={() => conversion.current?.abort()}>
            Cancel conversion
          </button>
        </div>
      )}
      {retained.length > 0 && (
        <div className="workspace-filters">
          <label>
            Original Android backup
            <select
              disabled={busy}
              value={retainedId}
              onChange={(e) => setRetainedId(e.target.value)}
            >
              <option value="">Choose a retained backup</option>
              {retained.map((item) => (
                <option key={item.id} value={item.id}>
                  {item.createdAt
                    ? new Date(item.createdAt).toLocaleDateString()
                    : 'Android backup'}{' '}
                  · {item.readings} books · {item.assets} files · {item.id.slice(0, 8)}
                </option>
              ))}
            </select>
          </label>
          <button
            className="secondary"
            disabled={busy || !retained.some((item) => item.id === retainedId)}
            onClick={() =>
              void run(async () => {
                if (await api.exportAndroidImport(retainedId))
                  setMessage('Original Android backup saved.');
              })
            }
          >
            Export original backup
          </button>
          <button
            className="text-button"
            disabled={busy || !retained.some((item) => item.id === retainedId)}
            onClick={() => setDeletingRetained(retainedId)}
          >
            Delete retained backup…
          </button>
        </div>
      )}
      <div className="auto-backup-card">
        <div className="settings-toggle-row">
          <label className="note-check">
            <input
              type="checkbox"
              disabled={busy || !native || !onToggleAutoBackup}
              checked={autoBackupWeekly}
              onChange={(e) => {
                if (onToggleAutoBackup) void onToggleAutoBackup(e.target.checked);
              }}
            />
            Automatic weekly backups
          </label>
          <button
            className="secondary small"
            disabled={busy || !native}
            onClick={() =>
              void run(async () => {
                const next = await api.runAutoBackup();
                setAutoBackups(normalizeAutoBackups(next));
                setMessage('Automatic backup saved locally.');
              })
            }
          >
            Back up now
          </button>
        </div>
        <p className="muted">
          Saves up to 4 weekly JSON copies inside Vern’s app-data folder (without original source
          files or voice models).
          {autoBackups.files[0]
            ? ` Latest: ${autoBackups.files[0].date} (${formatBytes(autoBackups.files[0].size)}).`
            : ' No automatic backups saved yet.'}
          {autoBackups.lastStatus === 'failed' ? ' Last automatic run failed.' : ''}
        </p>
        {autoBackups.files.length > 0 && (
          <>
            <button
              type="button"
              className="text-button"
              onClick={() => setShowAutoFiles((prev) => !prev)}
            >
              {showAutoFiles
                ? 'Hide automatic backups'
                : `Show automatic backups (${autoBackups.files.length})`}
            </button>
            {showAutoFiles && (
              <div className="auto-backup-list">
                {autoBackups.files.map((entry) => (
                  <div className="auto-backup-row" key={entry.name}>
                    <span>
                      <strong>{entry.date}</strong> · {formatBytes(entry.size)}
                    </span>
                    <div className="action-row">
                      <button
                        className="secondary small"
                        disabled={busy}
                        onClick={() =>
                          void run(async () => {
                            const next = await api.previewAutoBackup(entry.name);
                            setRestoreSettings(false);
                            setPreview(next);
                          })
                        }
                      >
                        Review & restore
                      </button>
                      <button
                        className="secondary small"
                        disabled={busy}
                        onClick={() =>
                          void run(async () => {
                            if (await api.exportAutoBackup(entry.name)) {
                              setMessage(`Saved copy of ${entry.name}.`);
                            }
                          })
                        }
                      >
                        Save copy…
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </>
        )}
      </div>
      <h3>Export a book or its notes</h3>
      <div className="workspace-filters">
        <label>
          Book
          <select disabled={busy} value={bookId} onChange={(e) => setBookId(e.target.value)}>
            <option value="">Choose a book</option>
            {books.map((book) => (
              <option key={book.id} value={book.id}>
                {book.title}
              </option>
            ))}
          </select>
        </label>
      </div>
      <div className="action-row">
        {(['text', 'notes'] as const).map((kind) => (
          <button
            key={kind}
            className="secondary"
            disabled={busy || !native || !books.some((b) => b.id === bookId)}
            onClick={() =>
              void run(async () => {
                if (await api.exportBook(bookId, kind))
                  setMessage(kind === 'text' ? 'Book text saved.' : 'Notes saved as Markdown.');
              })
            }
          >
            {kind === 'text' ? 'Export book text' : 'Export notes & bookmarks'}
          </button>
        ))}
      </div>
      {busy && !conversionProgress && <p role="status">Working…</p>}
      {message && <Notice onDismiss={() => setMessage('')}>{message}</Notice>}
      {error && (
        <Notice error onDismiss={() => setError('')}>
          {error}
        </Notice>
      )}
      {preview && (
        <Modal
          title={`Restore ${preview.source === 'Android' ? 'Android ' : ''}backup`}
          dismissible={!busy}
          onClose={close}
        >
          <dl className="backup-counts">
            {(
              [
                ['Books', preview.books],
                ['Original files', preview.sourceFiles],
                ['Book notes & bookmarks', preview.annotations],
                ['Highlights', preview.highlights],
                ['Flashcards', preview.flashcards],
                ['Quizzes', preview.quizzes],
                ['Personal notes', preview.notes],
                ['Notebooks', preview.notebooks],
                ['Earlier note versions', preview.noteRevisions],
                ['Note attachments', preview.noteMedia],
                ['Reading lists', preview.readingLists],
                ['Reading sessions', preview.sessions],
                ['Recent books', preview.openedBooks],
                ['Legacy activity dates', preview.legacyDays],
                ['Legacy book totals', preview.legacyBookTimes],
                ['Vocabulary', preview.vocabulary],
                ['Pronunciation rules', preview.pronunciationRules],
              ] as const
            )
              .filter(([, count]) => !!count)
              .map(([label, count]) => (
                <div key={label}>
                  <dt>{label}</dt>
                  <dd>{count}</dd>
                </div>
              ))}
          </dl>
          {!!preview.retainedAndroidBackups && (
            <p>
              The original Android backup and included files are kept for re-export, including data
              still awaiting desktop support.
            </p>
          )}
          {preview.warnings?.map((warning, index) => (
            <p key={index} className="muted">
              {warning}
            </p>
          ))}
          <p>Adds new items. Existing items keep their content, position and review schedule.</p>
          <label className="restore-choice">
            <input
              type="checkbox"
              checked={restoreSettings}
              disabled={busy}
              onChange={(e) => setRestoreSettings(e.target.checked)}
            />{' '}
            Use backup reading and voice preferences
          </label>
          <div className="action-row">
            <button
              className="primary"
              disabled={busy}
              onClick={() =>
                void run(async () => {
                  const token = preview.token;
                  try {
                    await api.restoreBackup(token, restoreSettings);
                    await onRestored();
                    setRetained(await api.androidImports());
                    setMessage('Backup merged into your library.');
                  } finally {
                    setPreview(null);
                  }
                })
              }
            >
              Merge backup into library
            </button>
            <button className="secondary" disabled={busy} data-dialog-dismiss>
              Cancel
            </button>
          </div>
        </Modal>
      )}
      {deletingRetained && (
        <Modal
          title="Delete retained Android backup"
          dismissible={!busy}
          onClose={() => setDeletingRetained('')}
        >
          <p>
            Remove the original Android backup and its retained files from this library? Export it
            first if it contains data still awaiting desktop support. Imported books and notes
            remain.
          </p>
          <div className="action-row">
            <button
              className="danger"
              disabled={busy}
              onClick={() =>
                void run(async () => {
                  await api.deleteAndroidImport(deletingRetained);
                  setRetained(await api.androidImports());
                  setRetainedId('');
                  setDeletingRetained('');
                  setMessage('Retained Android backup deleted.');
                })
              }
            >
              Delete retained backup
            </button>
            <button type="button" className="secondary" disabled={busy} data-dialog-dismiss>
              Cancel
            </button>
          </div>
        </Modal>
      )}
    </section>
  );
}
