pub mod activity;
pub mod ai_study;
pub mod android_archive;
pub mod android_backup;
pub mod android_history;
pub mod android_migration;
pub mod android_restore;
mod android_settings;
pub mod backup_archive;
pub mod book_sites;
pub mod classics;
pub mod cloud_speech;
pub mod covers;
pub mod dictionary;
pub mod documents;
mod handoff;
pub mod highlights;
mod legacy_activity;
pub mod library;
pub mod note_media;
pub mod notes;
pub mod ocr;
pub mod opened_books;
mod profile;
pub mod quizzes;
pub mod reading_lists;
pub mod reading_tools;
pub mod speech;
pub mod storage;
pub mod study;
pub mod sync;
mod sync_link;
pub mod transfer;
pub mod voices;
pub mod windows_speech;
use speech::{Audio, Speech};
use std::{
    fs,
    io::Read,
    sync::{Arc, Mutex},
};
use storage::{error, Annotation, Book, Result, Settings, Storage};
use study::{CardInput, Flashcard};
use tauri::{Manager, State};
use tauri_plugin_dialog::DialogExt;
use transfer::{Backup, BackupPreview};
use voices::{descriptor, Voice, Voices};

struct AppState {
    data_dir: std::path::PathBuf,
    db: Mutex<Storage>,
    voices: Arc<Voices>,
    speech: Arc<Speech>,
    pending_backup: Mutex<Option<(String, Backup)>>,
    pending_import: Mutex<library::Pieces>,
    android_conversion: Mutex<Option<(String, android_restore::Conversion)>>,
    classics: Arc<classics::Downloads>,
    activity: Mutex<activity::Tracker>,
    dictionary: Arc<dictionary::DictionaryManager>,
    cloud_speech: Arc<cloud_speech::CloudSpeechManager>,
    ai_study: Arc<ai_study::AiStudyClient>,
    link: sync_link::Link,
}
impl AppState {
    fn new(root: std::path::PathBuf, db: Storage) -> Result<Self> {
        Ok(Self {
            db: Mutex::new(db),
            voices: Arc::new(Voices::new(root.join("voices"))?),
            speech: Arc::new(Speech::default()),
            pending_backup: Mutex::new(None),
            pending_import: Mutex::default(),
            android_conversion: Mutex::new(None),
            classics: Arc::new(classics::Downloads::default()),
            activity: Mutex::new(activity::Tracker::default()),
            dictionary: Arc::new(dictionary::DictionaryManager::new(root.clone())),
            cloud_speech: Arc::new(cloud_speech::CloudSpeechManager::default()),
            ai_study: Arc::new(ai_study::AiStudyClient::default()),
            link: sync_link::Link::default(),
            data_dir: root,
        })
    }
}
/// Sync is held back until a later version: a phone paired before finds no open door here. Goes with `syncReady` in sync.ts.
const SYNC_READY: bool = false;
#[derive(serde::Serialize)]
struct SyncStatus {
    devices: Vec<sync::Device>,
    gone: Vec<sync::Gone>,
}
#[tauri::command]
async fn sync_status(state: State<'_, Arc<AppState>>) -> Result<SyncStatus> {
    let state = state.inner().clone();
    work(move || {
        let db = state.db.lock().map_err(error)?;
        Ok(SyncStatus { devices: db.sync_devices()?, gone: db.sync_gone()? })
    })
    .await
}
#[tauri::command]
async fn start_pairing(app: tauri::AppHandle, state: State<'_, Arc<AppState>>) -> Result<sync_link::PairingCode> {
    let state = state.inner().clone();
    work(move || sync_link::Link::pair(&state, &app)).await
}
#[tauri::command]
fn stop_pairing(state: State<'_, Arc<AppState>>) -> Result<()> {
    state.link.stop_pairing()
}
#[tauri::command]
async fn remove_sync_device(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.remove_sync_device(&id)).await
}
#[tauri::command]
async fn list_remote_books(state: State<'_, Arc<AppState>>) -> Result<Vec<sync::RemoteBook>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.remote_books()).await
}
#[tauri::command]
async fn want_remote_book(state: State<'_, Arc<AppState>>, key: String, wanted: bool) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.want_book(&key, wanted)).await
}
#[tauri::command]
async fn hide_remote_book(state: State<'_, Arc<AppState>>, key: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.hide_book(&key)).await
}
#[tauri::command]
async fn restore_sync_removed(state: State<'_, Arc<AppState>>, key: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.restore_gone(&key)).await
}
#[tauri::command]
async fn list_arrived_books(state: State<'_, Arc<AppState>>) -> Result<Vec<sync::Arrived>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.arrived_books()).await
}
#[tauri::command]
async fn take_arrived_book(state: State<'_, Arc<AppState>>, key: String) -> Result<tauri::ipc::Response> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.arrived_bytes(&key).map(tauri::ipc::Response::new)).await
}
#[tauri::command]
async fn settle_arrived_book(state: State<'_, Arc<AppState>>, key: String, book: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.settle_arrived(&key, &book)).await
}
#[tauri::command]
async fn list_opened_books(
    state: State<'_, Arc<AppState>>,
) -> Result<Vec<opened_books::OpenedBook>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.opened_books()).await
}
#[tauri::command]
async fn record_reading_open(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.record_reading_open(&id)).await
}
#[tauri::command]
async fn remove_opened_book(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.remove_opened_book(&id)).await
}
#[tauri::command]
async fn clear_opened_books(state: State<'_, Arc<AppState>>) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.clear_opened_books()).await
}
#[tauri::command]
async fn list_highlights(
    state: State<'_, Arc<AppState>>,
    book_id: Option<String>,
) -> Result<Vec<highlights::ReadingHighlight>> {
    let state = state.inner().clone();
    work(move || {
        let db = state.db.lock().map_err(error)?;
        match book_id {
            Some(id) => db.book_highlights(&id),
            None => db.all_highlights(),
        }
    })
    .await
}
#[tauri::command]
async fn save_highlight(
    state: State<'_, Arc<AppState>>,
    input: highlights::HighlightInput,
) -> Result<highlights::ReadingHighlight> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.save_highlight(input)).await
}
#[tauri::command]
async fn delete_highlight(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.delete_highlight(&id)).await
}
#[tauri::command]
async fn list_note_media(
    state: State<'_, Arc<AppState>>,
    id: String,
) -> Result<Vec<note_media::NoteMedia>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.note_media(&id)).await
}
#[tauri::command]
async fn get_note_media(state: State<'_, Arc<AppState>>, id: String) -> Result<String> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.note_media_url(&id)).await
}
#[tauri::command]
async fn delete_note_media(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.delete_note_media(&id)).await
}
#[tauri::command]
async fn attach_note_media(
    app: tauri::AppHandle,
    state: State<'_, Arc<AppState>>,
    id: String,
) -> Result<Option<note_media::NoteMedia>> {
    let state = state.inner().clone();
    work(move || {
        let Some(file) = app
            .dialog()
            .file()
            .add_filter(
                "Image or recording",
                &["jpg", "jpeg", "png", "wav", "mp3", "ogg"],
            )
            .blocking_pick_file()
        else {
            return Ok(None);
        };
        let path = file.into_path().map_err(error)?;
        let input = fs::File::open(&path).map_err(error)?;
        if !input.metadata().map_err(error)?.is_file() {
            return Err("Choose a regular attachment file.".into());
        }
        let mut bytes = Vec::new();
        input
            .take(note_media::LIMIT as u64 + 1)
            .read_to_end(&mut bytes)
            .map_err(error)?;
        let name = path
            .file_name()
            .and_then(|v| v.to_str())
            .ok_or("Choose a file with a supported name.")?
            .to_string();
        state
            .db
            .lock()
            .map_err(error)?
            .add_note_media(&id, name, bytes)
            .map(Some)
    })
    .await
}
#[tauri::command]
async fn update_note_reminder(
    state: State<'_, Arc<AppState>>,
    id: String,
    reminder_at: Option<u64>,
) -> Result<notes::Note> {
    let state = state.inner().clone();
    work(move || {
        state
            .db
            .lock()
            .map_err(error)?
            .update_note_reminder(&id, reminder_at)
    })
    .await
}
#[tauri::command]
async fn list_note_revisions(
    state: State<'_, Arc<AppState>>,
    id: String,
) -> Result<Vec<notes::NoteRevision>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.note_revisions(&id)).await
}
#[tauri::command]
async fn list_reading_lists(
    state: State<'_, Arc<AppState>>,
) -> Result<Vec<reading_lists::ReadingList>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.reading_lists()).await
}
#[tauri::command]
async fn save_reading_list(
    state: State<'_, Arc<AppState>>,
    input: reading_lists::ListInput,
) -> Result<reading_lists::ReadingList> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.save_reading_list(input)).await
}
#[tauri::command]
async fn delete_reading_list(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.delete_reading_list(&id)).await
}
#[tauri::command]
async fn record_reading_activity(
    state: State<'_, Arc<AppState>>,
    event: activity::Event,
) -> Result<()> {
    let mono = std::time::Instant::now();
    let wall = storage::now();
    let state = state.inner().clone();
    work(move || {
        let mut tracker = state.activity.lock().map_err(error)?;
        let mut db = state.db.lock().map_err(error)?;
        tracker.event(&mut db, event, mono, wall)
    })
    .await
}
#[tauri::command]
async fn get_reading_activity(state: State<'_, Arc<AppState>>) -> Result<activity::Report> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.activity_report()).await
}
#[tauri::command]
async fn correct_reading_session(
    state: State<'_, Arc<AppState>>,
    id: String,
    corrected_ms: Option<u64>,
    excluded: bool,
) -> Result<()> {
    let state = state.inner().clone();
    work(move || {
        state
            .db
            .lock()
            .map_err(error)?
            .correct_session(&id, corrected_ms, excluded)
    })
    .await
}
#[tauri::command]
async fn add_reading_session(
    state: State<'_, Arc<AppState>>,
    target: activity::Target,
    mode: activity::Mode,
    started_at: u64,
    duration_ms: u64,
) -> Result<()> {
    let state = state.inner().clone();
    work(move || {
        state
            .db
            .lock()
            .map_err(error)?
            .manual_session(target, mode, started_at, duration_ms)
    })
    .await
}
#[tauri::command]
async fn export_reading_sessions(
    app: tauri::AppHandle,
    state: State<'_, Arc<AppState>>,
) -> Result<bool> {
    let state = state.inner().clone();
    work(move || {
        let bytes = state.db.lock().map_err(error)?.sessions_csv()?;
        save_export(&app, "Vern-reading-history.csv", "csv", &bytes)
    })
    .await
}
#[tauri::command]
async fn open_assistant(id: String) -> Result<()> {
    work(move || handoff::open(&id)).await
}
#[tauri::command]
async fn open_reference(site: String, text: String) -> Result<()> {
    work(move || handoff::open_reference(&site, &text)).await
}
#[tauri::command]
async fn open_app_link(id: String) -> Result<()> {
    work(move || handoff::open_about(&id)).await
}
#[tauri::command]
async fn open_voice_settings() -> Result<()> {
    work(handoff::open_voice_settings).await
}
#[tauri::command]
async fn list_classics(state: State<'_, Arc<AppState>>) -> Result<Vec<classics::Classic>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.classics()).await
}
#[tauri::command]
async fn download_classic(
    state: State<'_, Arc<AppState>>,
    id: String,
    text: bool,
) -> Result<tauri::ipc::Response> {
    let downloads = state.classics.clone();
    work(move || downloads.fetch(&id, text).map(tauri::ipc::Response::new)).await
}
#[tauri::command]
fn cancel_classic_download(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    state.classics.cancel(&id)
}
async fn work<T: Send + 'static>(f: impl FnOnce() -> Result<T> + Send + 'static) -> Result<T> {
    tauri::async_runtime::spawn_blocking(f)
        .await
        .map_err(error)?
}

#[tauri::command]
async fn list_books(state: State<'_, Arc<AppState>>) -> Result<Vec<library::Summary>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.summaries()).await
}
#[tauri::command]
async fn list_personal_notes(state: State<'_, Arc<AppState>>) -> Result<Vec<notes::Note>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.notes()).await
}
#[tauri::command]
async fn list_notebooks(state: State<'_, Arc<AppState>>) -> Result<Vec<notes::Notebook>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.notebooks()).await
}
#[tauri::command]
async fn save_personal_note(
    state: State<'_, Arc<AppState>>,
    input: notes::NoteInput,
) -> Result<notes::Note> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.save_note(input)).await
}
#[tauri::command]
async fn save_notebook(
    state: State<'_, Arc<AppState>>,
    id: Option<String>,
    name: String,
) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.save_notebook(id, name)).await
}
#[tauri::command]
async fn trash_personal_note(
    state: State<'_, Arc<AppState>>,
    id: String,
    trashed: bool,
) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.trash_note(&id, trashed)).await
}
#[tauri::command]
async fn delete_personal_note(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.delete_note(&id)).await
}
#[tauri::command]
async fn delete_notebook(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.delete_notebook(&id)).await
}
#[tauri::command]
async fn get_book_text(state: State<'_, Arc<AppState>>, id: String) -> Result<library::BookText> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.book_text(&id)).await
}
#[tauri::command]
async fn save_book_layout(
    state: State<'_, Arc<AppState>>,
    id: String,
    layout: serde_json::Value,
) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.save_layout(&id, &layout)).await
}
#[tauri::command]
async fn fetch_web_page(url: String) -> Result<library::WebPage> {
    work(move || library::fetch_page(&url)).await
}
#[tauri::command]
async fn save_progress(state: State<'_, Arc<AppState>>, id: String, position: usize) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.progress(&id, position)).await
}
#[tauri::command]
async fn toggle_favorite(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.favorite(&id)).await
}
#[tauri::command]
async fn update_book(
    state: State<'_, Arc<AppState>>,
    id: String,
    title: String,
    author: String,
    collection: String,
) -> Result<()> {
    let state = state.inner().clone();
    work(move || {
        state
            .db
            .lock()
            .map_err(error)?
            .update_book(&id, &title, &author, &collection)
    })
    .await
}
#[tauri::command]
async fn delete_book(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.delete_book(&id)).await
}
#[tauri::command]
async fn list_all_annotations(state: State<'_, Arc<AppState>>) -> Result<Vec<Annotation>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.all_annotations()).await
}
#[tauri::command]
async fn delete_annotation(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.delete_annotation(&id)).await
}
#[tauri::command]
async fn list_flashcards(state: State<'_, Arc<AppState>>) -> Result<Vec<Flashcard>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.flashcards()).await
}
#[tauri::command]
async fn list_quizzes(state: State<'_, Arc<AppState>>) -> Result<Vec<quizzes::Quiz>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.quizzes()).await
}
#[tauri::command]
async fn save_quiz(
    state: State<'_, Arc<AppState>>,
    input: quizzes::QuizInput,
) -> Result<quizzes::Quiz> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.save_quiz(input)).await
}
#[tauri::command]
async fn submit_quiz(
    state: State<'_, Arc<AppState>>,
    id: String,
    answers: Vec<Option<usize>>,
) -> Result<quizzes::Quiz> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.submit_quiz(&id, answers)).await
}
#[tauri::command]
async fn delete_quiz(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.delete_quiz(&id)).await
}
#[tauri::command]
async fn import_flashcards(
    state: State<'_, Arc<AppState>>,
    cards: Vec<CardInput>,
) -> Result<usize> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.import_flashcards(cards)).await
}
#[tauri::command]
async fn save_flashcard(state: State<'_, Arc<AppState>>, input: CardInput) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.save_flashcard(input)).await
}
#[tauri::command]
async fn restore_flashcard(state: State<'_, Arc<AppState>>, card: study::Flashcard) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.restore_flashcard(&card)).await
}
#[tauri::command]
async fn review_flashcard(
    state: State<'_, Arc<AppState>>,
    id: String,
    rating: String,
) -> Result<()> {
    let state = state.inner().clone();
    work(move || {
        state
            .db
            .lock()
            .map_err(error)?
            .review_flashcard(&id, &rating)
    })
    .await
}
#[tauri::command]
async fn delete_flashcard(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.delete_flashcard(&id)).await
}
#[tauri::command]
async fn list_annotations(
    state: State<'_, Arc<AppState>>,
    book_id: String,
) -> Result<Vec<Annotation>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.annotations(&book_id)).await
}
#[tauri::command]
async fn save_annotation(state: State<'_, Arc<AppState>>, annotation: Annotation) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.annotate(annotation)).await
}
#[tauri::command]
async fn get_settings(state: State<'_, Arc<AppState>>) -> Result<Settings> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.settings()).await
}
#[tauri::command]
async fn save_settings(state: State<'_, Arc<AppState>>, settings: Settings) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.save_settings(settings)).await
}

fn save_export(app: &tauri::AppHandle, name: &str, extension: &str, bytes: &[u8]) -> Result<bool> {
    let Some(file) = app
        .dialog()
        .file()
        .add_filter("Export", &[extension])
        .set_file_name(name)
        .blocking_save_file()
    else {
        return Ok(false);
    };
    let path = file.into_path().map_err(error)?;
    if !path
        .extension()
        .is_some_and(|ext| ext.to_string_lossy().eq_ignore_ascii_case(extension))
    {
        return Err(format!("Choose a .{extension} filename."));
    }
    transfer::write_file(&path, bytes)?;
    Ok(true)
}
#[tauri::command]
async fn export_backup(app: tauri::AppHandle, state: State<'_, Arc<AppState>>) -> Result<bool> {
    let state = state.inner().clone();
    work(move || {
        let Some(file) = app
            .dialog()
            .file()
            .add_filter("Vern full backup", &["vernbackup", "zip"])
            .set_file_name("Vern-library.vernbackup")
            .blocking_save_file()
        else {
            return Ok(false);
        };
        let path = file.into_path().map_err(error)?;
        if !path.extension().is_some_and(|ext| {
            ["vernbackup", "zip"]
                .iter()
                .any(|allowed| ext.to_string_lossy().eq_ignore_ascii_case(allowed))
        }) {
            return Err("Choose a .vernbackup or .zip filename.".into());
        }
        let snapshot = state.db.lock().map_err(error)?.backup_database_snapshot()?;
        let snapshot_db = Storage::open(snapshot.path())?;
        backup_archive::write(&snapshot_db, &path)?;
        Ok(true)
    })
    .await
}
#[tauri::command]
async fn inspect_backup(
    app: tauri::AppHandle,
    state: State<'_, Arc<AppState>>,
) -> Result<Option<BackupInspection>> {
    let state = state.inner().clone();
    work(move || {
        *state.pending_backup.lock().map_err(error)? = None;
        *state.android_conversion.lock().map_err(error)? = None;
        let Some(file) = app
            .dialog()
            .file()
            .add_filter("Vern backup", &["vernbackup", "zip", "json"])
            .blocking_pick_file()
        else {
            return Ok(None);
        };
        let path = file.into_path().map_err(error)?;
        let token = uuid::Uuid::new_v4().to_string();
        if android_restore::is_android(&path)? {
            let conversion = android_restore::Conversion::read(&path)?;
            let documents = conversion.document_count();
            *state.android_conversion.lock().map_err(error)? = Some((token.clone(), conversion));
            return Ok(Some(BackupInspection::Android { token, documents }));
        }
        let backup = transfer::read_backup(&path)?;
        let preview = backup.preview(token.clone());
        *state.pending_backup.lock().map_err(error)? = Some((token, backup));
        Ok(Some(BackupInspection::Desktop { preview }))
    })
    .await
}
#[derive(serde::Serialize)]
#[serde(tag = "kind", rename_all = "lowercase")]
enum BackupInspection {
    Desktop { preview: BackupPreview },
    Android { token: String, documents: usize },
}
#[tauri::command]
async fn android_backup_text(
    state: State<'_, Arc<AppState>>,
    token: String,
) -> Result<Option<android_backup::AndroidTextInput>> {
    let state = state.inner().clone();
    work(move || {
        let pending = state.android_conversion.lock().map_err(error)?;
        let (id, conversion) = pending.as_ref().ok_or("Choose the Android backup again.")?;
        if id != &token {
            return Err("Choose the Android backup again.".into());
        }
        conversion.next_text()
    })
    .await
}
#[tauri::command]
async fn accept_android_text(
    state: State<'_, Arc<AppState>>,
    token: String,
    index: usize,
    converted: android_migration::ConvertedAndroidText,
) -> Result<()> {
    let state = state.inner().clone();
    work(move || {
        let mut pending = state.android_conversion.lock().map_err(error)?;
        let (id, conversion) = pending.as_mut().ok_or("Choose the Android backup again.")?;
        if id != &token {
            return Err("Choose the Android backup again.".into());
        }
        conversion.accept(index, converted)
    })
    .await
}
#[tauri::command]
async fn finish_android_backup(
    state: State<'_, Arc<AppState>>,
    token: String,
) -> Result<BackupPreview> {
    let state = state.inner().clone();
    work(move || {
        let conversion = {
            let mut pending = state.android_conversion.lock().map_err(error)?;
            if !pending.as_ref().is_some_and(|(id, _)| id == &token) {
                return Err("Choose the Android backup again.".into());
            }
            pending.take().ok_or("Choose the Android backup again.")?.1
        };
        let settings = state.db.lock().map_err(error)?.settings()?;
        let backup = conversion.finish(settings)?;
        let preview = backup.preview(token.clone());
        *state.pending_backup.lock().map_err(error)? = Some((token, backup));
        Ok(preview)
    })
    .await
}
#[tauri::command]
async fn list_android_imports(
    state: State<'_, Arc<AppState>>,
) -> Result<Vec<android_archive::ImportSummary>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.android_import_summaries()).await
}
#[tauri::command]
async fn export_android_import(
    app: tauri::AppHandle,
    state: State<'_, Arc<AppState>>,
    id: String,
) -> Result<bool> {
    let state = state.inner().clone();
    work(move || {
        let Some(file) = app
            .dialog()
            .file()
            .add_filter("Original Android backup", &["zip"])
            .set_file_name("Vern-Android-backup.zip")
            .blocking_save_file()
        else {
            return Ok(false);
        };
        let snapshot = state.db.lock().map_err(error)?.backup_database_snapshot()?;
        Storage::open(snapshot.path())?
            .export_android_import(&id, &file.into_path().map_err(error)?)?;
        Ok(true)
    })
    .await
}
#[tauri::command]
async fn delete_android_import(state: State<'_, Arc<AppState>>, id: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.delete_android_import(&id)).await
}
#[tauri::command]
async fn list_auto_backups(
    state: State<'_, Arc<AppState>>,
) -> Result<transfer::AutoBackupOverview> {
    let state = state.inner().clone();
    work(move || transfer::list_auto_backups(&state.data_dir)).await
}
#[tauri::command]
async fn run_auto_backup(state: State<'_, Arc<AppState>>) -> Result<transfer::AutoBackupOverview> {
    let state = state.inner().clone();
    work(move || {
        let snapshot = state.db.lock().map_err(error)?.backup_database_snapshot()?;
        let db = Storage::open(snapshot.path())?;
        transfer::run_auto_backup(&db, &state.data_dir)
    })
    .await
}
#[tauri::command]
async fn check_auto_backup_due(
    state: State<'_, Arc<AppState>>,
) -> Result<Option<transfer::AutoBackupOverview>> {
    let state = state.inner().clone();
    work(move || {
        let snapshot = {
            let db = state.db.lock().map_err(error)?;
            if !transfer::should_run_weekly_auto_backup(&db, &state.data_dir, storage::now())? {
                return Ok(None);
            }
            db.backup_database_snapshot()?
        };
        let db = Storage::open(snapshot.path())?;
        transfer::run_auto_backup(&db, &state.data_dir).map(Some)
    })
    .await
}
#[tauri::command]
async fn preview_auto_backup(
    state: State<'_, Arc<AppState>>,
    name: String,
) -> Result<BackupPreview> {
    let state = state.inner().clone();
    work(move || {
        let backup = transfer::read_auto_backup(&state.data_dir, &name)?;
        let token = uuid::Uuid::new_v4().to_string();
        let preview = backup.preview(token.clone());
        *state.pending_backup.lock().map_err(error)? = Some((token, backup));
        Ok(preview)
    })
    .await
}
#[tauri::command]
async fn export_auto_backup(
    app: tauri::AppHandle,
    state: State<'_, Arc<AppState>>,
    name: String,
) -> Result<bool> {
    let state = state.inner().clone();
    work(move || {
        let bytes = transfer::read_auto_backup_bytes(&state.data_dir, &name)?;
        let safe_name = std::path::Path::new(&name)
            .file_name()
            .and_then(|s| s.to_str())
            .unwrap_or("vern_auto_backup.json");
        save_export(&app, safe_name, "json", &bytes)
    })
    .await
}
#[tauri::command]
async fn restore_backup(
    state: State<'_, Arc<AppState>>,
    token: String,
    restore_settings: bool,
) -> Result<()> {
    let state = state.inner().clone();
    work(move || {
        let backup = {
            let mut pending = state.pending_backup.lock().map_err(error)?;
            if !pending.as_ref().is_some_and(|(id, _)| id == &token) {
                return Err("Choose and preview the backup again.".into());
            }
            pending.take().ok_or("Choose a backup first.")?.1
        };
        state
            .db
            .lock()
            .map_err(error)?
            .restore_backup(backup, restore_settings)
    })
    .await
}
#[tauri::command]
fn discard_backup(state: State<'_, Arc<AppState>>, token: String) -> Result<()> {
    let mut conversion = state.android_conversion.lock().map_err(error)?;
    if conversion.as_ref().is_some_and(|(id, _)| id == &token) {
        *conversion = None;
    }
    drop(conversion);
    let mut pending = state.pending_backup.lock().map_err(error)?;
    if pending.as_ref().is_some_and(|(id, _)| id == &token) {
        *pending = None;
    }
    Ok(())
}
#[tauri::command]
async fn export_book(
    app: tauri::AppHandle,
    state: State<'_, Arc<AppState>>,
    id: String,
    kind: String,
) -> Result<bool> {
    let state = state.inner().clone();
    work(move || {
        let bytes = state.db.lock().map_err(error)?.export_book(&id, &kind)?;
        let (name, ext) = if kind == "notes" {
            ("Vern-notes.md", "md")
        } else {
            ("Vern-book.txt", "txt")
        };
        save_export(&app, name, ext, &bytes)
    })
    .await
}
fn synthesize_chunk_audio(
    state: &Arc<AppState>,
    voice_id: &str,
    text: &str,
    rate: f32,
) -> Result<speech::Audio> {
    let (pitch, kokoro_shaping, cloud_cfg, cloud_key) = {
        let db = state.db.lock().map_err(error)?;
        let settings = db.settings()?;
        let key = if crate::cloud_speech::valid_id(voice_id) {
            db.cloud_credential(settings.cloud_voice.provider.as_str())?
        } else {
            None
        };
        (
            settings.pitch,
            settings.kokoro_shaping,
            settings.cloud_voice,
            key,
        )
    };
    if crate::cloud_speech::valid_id(voice_id) {
        let audio = state.cloud_speech.synthesize(
            &cloud_cfg,
            cloud_key.as_deref().unwrap_or(""),
            text,
            || true,
        )?;
        let _ = state
            .db
            .lock()
            .map_err(error)?
            .record_cloud_submission(cloud_cfg.provider.as_str(), text.chars().count() as u64);
        speech::process_audio(
            &audio.samples,
            audio.sample_rate,
            pitch,
            false,
            false,
            || true,
        )
    } else {
        let generation = state
            .speech
            .generation
            .load(std::sync::atomic::Ordering::SeqCst);
        state.speech.synthesize_with_options(
            &state.voices,
            voice_id,
            text,
            rate,
            pitch,
            kokoro_shaping,
            generation,
        )
    }
}

fn sanitize_export_name(title: &str) -> String {
    let clean: String = title
        .chars()
        .map(|c| {
            if c.is_alphanumeric() || matches!(c, ' ' | '-' | '_') {
                c
            } else {
                '_'
            }
        })
        .collect();
    let trimmed = clean.trim();
    if trimmed.is_empty() {
        "Vern-reading".to_string()
    } else {
        trimmed.chars().take(50).collect()
    }
}

/// Speaks `texts`, which the window has prepared for this voice, and saves them as one sound file.
#[tauri::command]
async fn export_audio(
    app: tauri::AppHandle,
    state: State<'_, Arc<AppState>>,
    title: String,
    texts: Vec<String>,
    voice_id: String,
    rate: f32,
) -> Result<bool> {
    let state = state.inner().clone();
    work(move || {
        if texts.is_empty() {
            return Err("There is nothing to read aloud here.".into());
        }
        if !voices::valid_id(&voice_id) {
            return Err("Unknown voice.".into());
        }
        if !(0.5..=2.0).contains(&rate) {
            return Err("Choose a narration speed between 0.5× and 2×.".into());
        }
        // Vern's own voices already leave a pause after each sentence.
        let gap = if voices::descriptor(&voice_id).is_ok() {
            0.0
        } else {
            0.15
        };
        let mut samples: Vec<f32> = Vec::new();
        let mut sample_rate = 0;
        for text in &texts {
            let audio = synthesize_chunk_audio(&state, &voice_id, text, rate)?;
            if sample_rate == 0 {
                sample_rate = audio.sample_rate;
            } else {
                samples.resize(samples.len() + (gap * sample_rate as f32) as usize, 0.0);
            }
            samples.extend(speech::resample(
                &audio.samples,
                audio.sample_rate,
                sample_rate,
            ));
            if samples.len() > transfer::WAV_LIMIT / 2 - 44 {
                return Err("This is too long for one sound file. Save it from a later place, or at a higher speed.".into());
            }
        }
        let bytes = transfer::wav_bytes(speech::Audio {
            samples,
            sample_rate,
        })?;
        let filename = format!("{}.wav", sanitize_export_name(&title));
        save_export(&app, &filename, "wav", &bytes)
    })
    .await
}

#[tauri::command]
async fn update_book_passage(
    state: State<'_, Arc<AppState>>,
    id: String,
    position: usize,
    text: String,
) -> Result<()> {
    let state = state.inner().clone();
    work(move || {
        state
            .db
            .lock()
            .map_err(error)?
            .update_book_passage(&id, position, &text)
            .map(|_| ())
    })
    .await
}

#[tauri::command]
async fn export_android_sync_pack(
    app: tauri::AppHandle,
    state: State<'_, Arc<AppState>>,
) -> Result<bool> {
    let state = state.inner().clone();
    work(move || {
        let bytes = state.db.lock().map_err(error)?.export_android_sync_pack()?;
        let now = chrono::Local::now().format("%Y%m%d_%H%M%S");
        let filename = format!("veritas_backup_{now}.zip");
        save_export(&app, &filename, "zip", &bytes)
    })
    .await
}

#[derive(serde::Deserialize)]
#[serde(rename_all = "camelCase")]
struct Import {
    book: Book,
    name: String,
    page_starts: Vec<usize>,
    layout: Option<serde_json::Value>,
    /// The catalogue id when this is one of the free classics.
    classic: Option<String>,
}
/// Takes one piece of an import; its headers say which import it belongs to and how many bytes follow.
/// WebView2 dies when a whole large book arrives as one body.
/// The last piece answers with the id of the saved book, which is an older one when the same text was imported before.
#[tauri::command]
async fn save_book_with_source(
    state: State<'_, Arc<AppState>>,
    request: tauri::ipc::Request<'_>,
) -> Result<Option<String>> {
    let tauri::ipc::InvokeBody::Raw(piece) = request.body() else {
        return Err("The import is incomplete.".into());
    };
    let header = |name: &str| {
        request
            .headers()
            .get(name)
            .and_then(|value| value.to_str().ok())
    };
    let id = header("x-import").ok_or("The import is incomplete.")?;
    let rest = header("x-rest")
        .and_then(|value| value.parse().ok())
        .ok_or("The import is incomplete.")?;
    let Some(body) = state
        .pending_import
        .lock()
        .map_err(error)?
        .add(id, piece, rest)?
    else {
        return Ok(None);
    };
    let state = state.inner().clone();
    work(move || {
        let (about, file) = library::split_import(&body)?;
        let import: Import = serde_json::from_slice(about).map_err(error)?;
        let bytes = file.to_vec();
        drop(body);
        let mut db = state.db.lock().map_err(error)?;
        let text_available = import.book.text_available;
        let saved = match &import.classic {
            Some(classic) => {
                db.save_classic(classic, import.book, import.name, bytes, import.page_starts)?
            }
            None => db.import_source(
                import.book,
                import.name,
                bytes,
                import.page_starts,
                text_available,
            )?,
        };
        if let Some(layout) = &import.layout {
            db.save_layout(&saved.id, layout)?;
        }
        Ok(Some(saved.id))
    })
    .await
}
#[tauri::command]
async fn get_source_info(
    state: State<'_, Arc<AppState>>,
    id: String,
) -> Result<Option<documents::SourceInfo>> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.source_info(&id)).await
}
#[tauri::command]
async fn save_book_cover(state: State<'_, Arc<AppState>>, id: String, cover: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.save_cover(&id, &cover)).await
}
#[tauri::command]
async fn get_source_bytes(
    state: State<'_, Arc<AppState>>,
    id: String,
) -> Result<tauri::ipc::Response> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.source_bytes(&id))
        .await
        .map(tauri::ipc::Response::new)
}
#[tauri::command]
async fn save_source_page(state: State<'_, Arc<AppState>>, id: String, page: usize) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.source_page(&id, page)).await
}
#[tauri::command]
async fn save_source_index(
    state: State<'_, Arc<AppState>>,
    id: String,
    pages: Vec<usize>,
) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.source_index(&id, pages)).await
}
/// Offline OCR of a Gray8 image sent as a raw IPC body, with its size in headers.
#[tauri::command]
async fn ocr_image(request: tauri::ipc::Request<'_>) -> Result<String> {
    let tauri::ipc::InvokeBody::Raw(gray) = request.body() else {
        return Err("OCR expects raw image bytes.".into());
    };
    let dimension = |name: &str| -> Result<u32> {
        request
            .headers()
            .get(name)
            .and_then(|v| v.to_str().ok())
            .and_then(|v| v.parse().ok())
            .ok_or_else(|| "OCR image dimensions are missing.".to_string())
    };
    let (width, height) = (dimension("x-ocr-width")?, dimension("x-ocr-height")?);
    ocr::validate_gray(width, height, gray)?;
    let gray = gray.clone();
    work(move || ocr::recognize_gray(width, height, gray)).await
}
#[tauri::command]
async fn list_voices(state: State<'_, Arc<AppState>>) -> Result<Vec<Voice>> {
    let voices = state.voices.clone();
    work(move || voices.list()).await
}
#[tauri::command]
async fn download_voice(state: State<'_, Arc<AppState>>, voice_id: String) -> Result<()> {
    let d = descriptor(&voice_id)?;
    let state = state.inner().clone();
    let voices = state.voices.clone();
    if !voices.begin(d)? {
        return Ok(());
    }
    tauri::async_runtime::spawn(async move {
        if let Ok(_permit) = voices.slots.clone().acquire_owned().await {
            let report = voices.clone();
            if let Err(join_error) = tauri::async_runtime::spawn_blocking(move || {
                // A better package takes the place of the one that may be loaded.
                let _ = state.speech.close_engine();
                voices.install(d)
            })
            .await
            {
                report.invalidate(
                    d,
                    format!("Voice download worker stopped: {join_error}. Retry the download."),
                );
            }
        }
    });
    Ok(())
}
#[tauri::command]
fn cancel_download(state: State<'_, Arc<AppState>>, voice_id: String) -> Result<()> {
    state.voices.cancel(&voice_id)
}
#[tauri::command]
async fn delete_voice(state: State<'_, Arc<AppState>>, voice_id: String) -> Result<()> {
    let d = descriptor(&voice_id)?;
    let state = state.inner().clone();
    work(move || {
        state.speech.close_engine()?;
        state.voices.remove(d)
    })
    .await
}
fn folder_size(path: &std::path::Path) -> u64 {
    let Ok(entries) = fs::read_dir(path) else {
        return 0;
    };
    entries
        .flatten()
        .map(|entry| match entry.metadata() {
            Ok(meta) if meta.is_dir() => folder_size(&entry.path()),
            Ok(meta) => meta.len(),
            Err(_) => 0,
        })
        .sum()
}
#[derive(serde::Serialize)]
#[serde(rename_all = "camelCase")]
struct StorageSizes {
    library: u64,
    voices: u64,
    backups: u64,
    dictionary: u64,
    other: u64,
}
/// How much room the library, voices, backups and the rest take on this disk.
#[tauri::command]
async fn storage_sizes(state: State<'_, Arc<AppState>>) -> Result<StorageSizes> {
    let root = state.data_dir.clone();
    work(move || {
        let library = ["vern.sqlite3", "vern.sqlite3-wal", "vern.sqlite3-shm"]
            .iter()
            .filter_map(|name| fs::metadata(root.join(name)).ok())
            .map(|meta| meta.len())
            .sum();
        let voices = folder_size(&root.join("voices"));
        let backups = folder_size(&transfer::auto_backup_dir(&root));
        let dictionary = folder_size(&dictionary::dict_dir(&root));
        let other = folder_size(&root).saturating_sub(library + voices + backups + dictionary);
        Ok(StorageSizes {
            library,
            voices,
            backups,
            dictionary,
            other,
        })
    })
    .await
}
#[tauri::command]
fn cancel_speech(state: State<'_, Arc<AppState>>, generation: u64) {
    state.speech.cancel(generation);
}
#[tauri::command]
async fn synthesize(
    state: State<'_, Arc<AppState>>,
    voice_id: String,
    text: String,
    rate: f32,
    generation: u64,
    pitch: Option<f32>,
    kokoro_shaping: Option<bool>,
) -> Result<tauri::ipc::Response> {
    let state = state.inner().clone();
    work(move || {
        if text.len() > speech::TEXT_LIMIT || text.trim().is_empty() || !(0.5..=2.0).contains(&rate)
        {
            return Err("Invalid speech chunk.".into());
        }
        if !voices::valid_id(&voice_id) {
            return Err("Unknown voice.".into());
        }
        let saved_settings = state.db.lock().map_err(error)?.settings()?;
        let pitch = pitch.unwrap_or(saved_settings.pitch);
        let kokoro_shaping = kokoro_shaping.unwrap_or(saved_settings.kokoro_shaping);
        if !(0.7..=1.4).contains(&pitch) {
            return Err("Choose a speech pitch between 0.7× and 1.4×.".into());
        }
        let is_current = || {
            state
                .speech
                .generation
                .load(std::sync::atomic::Ordering::SeqCst)
                == generation
        };
        if !is_current() {
            return Err("Speech request cancelled.".into());
        }
        if crate::cloud_speech::valid_id(&voice_id) {
            let key = {
                let db = state.db.lock().map_err(error)?;
                db.cloud_credential(saved_settings.cloud_voice.provider.as_str())?
            };
            let audio = state.cloud_speech.synthesize(
                &saved_settings.cloud_voice,
                key.as_deref().unwrap_or(""),
                &text,
                is_current,
            )?;
            let _ = state.db.lock().map_err(error)?.record_cloud_submission(
                saved_settings.cloud_voice.provider.as_str(),
                text.chars().count() as u64,
            );
            return speech::process_audio(
                &audio.samples,
                audio.sample_rate,
                pitch,
                false,
                false,
                is_current,
            );
        }
        state.speech.synthesize_with_options(
            &state.voices,
            &voice_id,
            &text,
            rate,
            pitch,
            kokoro_shaping,
            generation,
        )
    })
    .await
    // Raw bytes: a JSON list of samples would be many times larger and slow to read in the window.
    .map(|audio: Audio| {
        let mut bytes = Vec::with_capacity(4 + audio.samples.len() * 4);
        bytes.extend(audio.sample_rate.to_le_bytes());
        for sample in &audio.samples {
            bytes.extend(sample.to_le_bytes());
        }
        tauri::ipc::Response::new(bytes)
    })
}

#[tauri::command]
async fn get_dictionary_status(
    state: State<'_, Arc<AppState>>,
) -> Result<(
    Option<dictionary::DictionaryPackInfo>,
    dictionary::DictionaryDownloadState,
)> {
    let state = state.inner().clone();
    work(move || state.dictionary.status()).await
}

#[tauri::command]
async fn lookup_dictionary_word(
    state: State<'_, Arc<AppState>>,
    word: String,
) -> Result<Option<dictionary::DictionaryEntry>> {
    let state = state.inner().clone();
    work(move || state.dictionary.lookup(&word)).await
}

#[tauri::command]
async fn suggest_dictionary_words(
    state: State<'_, Arc<AppState>>,
    input: String,
) -> Result<Vec<String>> {
    let state = state.inner().clone();
    work(move || state.dictionary.suggestions(&input)).await
}

#[tauri::command]
async fn browse_dictionary_words(
    state: State<'_, Arc<AppState>>,
    prefix: String,
    after: Option<String>,
    page_size: usize,
) -> Result<dictionary::DictionaryWordPage> {
    let state = state.inner().clone();
    work(move || {
        state
            .dictionary
            .browse(&prefix, after.as_deref(), page_size)
    })
    .await
}

#[tauri::command]
async fn download_dictionary(state: State<'_, Arc<AppState>>) -> Result<()> {
    let state = state.inner().clone();
    state.dictionary.start_download()
}

#[tauri::command]
async fn cancel_dictionary_download(state: State<'_, Arc<AppState>>) -> Result<()> {
    let state = state.inner().clone();
    state.dictionary.cancel_download()
}

#[tauri::command]
async fn delete_dictionary(state: State<'_, Arc<AppState>>) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.dictionary.remove()).await
}

#[tauri::command]
async fn get_cloud_voice_status(
    state: State<'_, Arc<AppState>>,
) -> Result<cloud_speech::CloudVoiceStatus> {
    let state = state.inner().clone();
    work(move || {
        let db = state.db.lock().map_err(error)?;
        let settings = db.settings()?;
        let has_key = db
            .cloud_credential(settings.cloud_voice.provider.as_str())?
            .is_some_and(|k| !k.is_empty());
        let (chars, reqs) = db.cloud_usage(settings.cloud_voice.provider.as_str())?;
        Ok(cloud_speech::CloudVoiceStatus {
            config: settings.cloud_voice,
            has_key,
            usage: cloud_speech::CloudVoiceUsage {
                characters: chars,
                requests: reqs,
            },
        })
    })
    .await
}

#[tauri::command]
async fn save_cloud_voice_config(
    state: State<'_, Arc<AppState>>,
    config: cloud_speech::CloudVoiceConfig,
    key: Option<String>,
) -> Result<cloud_speech::CloudVoiceStatus> {
    let state = state.inner().clone();
    work(move || {
        if config.enabled {
            config.checked()?;
        }
        let mut db = state.db.lock().map_err(error)?;
        if let Some(ref k) = key {
            db.set_cloud_credential(config.provider.as_str(), k)?;
        }
        let mut settings = db.settings()?;
        settings.cloud_voice = config.clone();
        db.save_settings(settings)?;
        let has_key = db
            .cloud_credential(config.provider.as_str())?
            .is_some_and(|k| !k.is_empty());
        let (chars, reqs) = db.cloud_usage(config.provider.as_str())?;
        Ok(cloud_speech::CloudVoiceStatus {
            config,
            has_key,
            usage: cloud_speech::CloudVoiceUsage {
                characters: chars,
                requests: reqs,
            },
        })
    })
    .await
}

#[tauri::command]
async fn test_cloud_voice(state: State<'_, Arc<AppState>>, text: String) -> Result<Audio> {
    let state = state.inner().clone();
    work(move || {
        let (config, key) = {
            let db = state.db.lock().map_err(error)?;
            let settings = db.settings()?;
            let key = db.cloud_credential(settings.cloud_voice.provider.as_str())?;
            (settings.cloud_voice, key)
        };
        let audio =
            state
                .cloud_speech
                .synthesize(&config, key.as_deref().unwrap_or(""), &text, || true)?;
        let _ = state
            .db
            .lock()
            .map_err(error)?
            .record_cloud_submission(config.provider.as_str(), text.chars().count() as u64);
        Ok(audio)
    })
    .await
}

#[tauri::command]
async fn list_cloud_catalog_voices(
    state: State<'_, Arc<AppState>>,
) -> Result<Vec<cloud_speech::CatalogVoice>> {
    let state = state.inner().clone();
    work(move || {
        let (config, key) = {
            let db = state.db.lock().map_err(error)?;
            let settings = db.settings()?;
            let key = db.cloud_credential(settings.cloud_voice.provider.as_str())?;
            (settings.cloud_voice, key)
        };
        state
            .cloud_speech
            .list_catalog(&config, key.as_deref().unwrap_or(""))
    })
    .await
}

fn ai_study_status(
    db: &Storage,
    config: ai_study::AiStudyConfig,
) -> Result<ai_study::AiStudyStatus> {
    let has_key = db
        .cloud_credential(&config.credential_name())?
        .is_some_and(|k| !k.is_empty());
    Ok(ai_study::AiStudyStatus { config, has_key })
}
#[tauri::command]
async fn get_ai_study_status(state: State<'_, Arc<AppState>>) -> Result<ai_study::AiStudyStatus> {
    let state = state.inner().clone();
    work(move || {
        let db = state.db.lock().map_err(error)?;
        let config = db.settings()?.ai_study;
        ai_study_status(&db, config)
    })
    .await
}
/// Saves the provider profile; `key: Some("")` removes the stored key, `None` keeps it.
#[tauri::command]
async fn save_ai_study_config(
    state: State<'_, Arc<AppState>>,
    config: ai_study::AiStudyConfig,
    key: Option<String>,
) -> Result<ai_study::AiStudyStatus> {
    let state = state.inner().clone();
    work(move || {
        config.checked()?;
        if key
            .as_ref()
            .is_some_and(|k| k.len() > 4096 || k.chars().any(char::is_control))
        {
            return Err("The API key is not valid.".into());
        }
        let mut db = state.db.lock().map_err(error)?;
        let mut settings = db.settings()?;
        settings.ai_study = config.clone();
        db.save_settings(settings)?;
        if let Some(key) = key {
            db.set_cloud_credential(&config.credential_name(), &key)?;
        }
        ai_study_status(&db, config)
    })
    .await
}
#[tauri::command]
async fn ai_generate(
    state: State<'_, Arc<AppState>>,
    prompt: String,
    json_output: bool,
) -> Result<String> {
    let state = state.inner().clone();
    work(move || {
        let (config, key) = {
            let db = state.db.lock().map_err(error)?;
            let config = db.settings()?.ai_study;
            let key = db.cloud_credential(&config.credential_name())?;
            (config, key.unwrap_or_default())
        };
        // The database lock is released before the network request.
        state.ai_study.generate(&config, &key, &prompt, json_output)
    })
    .await
}
#[tauri::command]
async fn clear_cloud_voice_usage(state: State<'_, Arc<AppState>>, provider: String) -> Result<()> {
    let state = state.inner().clone();
    work(move || state.db.lock().map_err(error)?.clear_cloud_usage(&provider)).await
}

#[tauri::command]
async fn open_book_site(
    app: tauri::AppHandle,
    id: String,
    query: String,
    place: book_sites::Place,
) -> Result<()> {
    work(move || book_sites::open(&app, &id, &query, &place)).await
}
#[tauri::command]
async fn place_book_site(
    app: tauri::AppHandle,
    place: book_sites::Place,
    visible: bool,
) -> Result<()> {
    work(move || book_sites::place(&app, &place, visible)).await
}
#[tauri::command]
async fn search_book_site(app: tauri::AppHandle, id: String, query: String) -> Result<()> {
    work(move || book_sites::search(&app, &id, &query)).await
}
#[tauri::command]
async fn steer_book_site(app: tauri::AppHandle, way: String) -> Result<()> {
    work(move || book_sites::go(&app, &way)).await
}
#[tauri::command]
async fn close_book_site(app: tauri::AppHandle) -> Result<()> {
    work(move || {
        book_sites::close(&app);
        Ok(())
    })
    .await
}
#[tauri::command]
async fn take_site_book(app: tauri::AppHandle, id: String) -> Result<tauri::ipc::Response> {
    work(move || book_sites::take(&app, &id).map(tauri::ipc::Response::new)).await
}
#[tauri::command]
async fn discard_site_book(app: tauri::AppHandle) -> Result<()> {
    work(move || {
        book_sites::discard(&app);
        Ok(())
    })
    .await
}

pub fn run() {
    // Before anything that makes a web client: without it the first one ends the app.
    let _ = rustls::crypto::ring::default_provider().install_default();
    let mut context = tauri::generate_context!();
    if let Some(path) = std::env::var_os("VERN_PROFILE_DIR") {
        let root = profile::validate(path.into()).expect("Invalid isolated Vern profile");
        context.config_mut().app.app_directories_override =
            Some(tauri::utils::config::AppDirectoriesOverride::Root(root));
    }
    let commands: Box<dyn Fn(tauri::ipc::Invoke<tauri::Wry>) -> bool + Send + Sync> =
        Box::new(tauri::generate_handler![
            sync_status,
            start_pairing,
            stop_pairing,
            remove_sync_device,
            list_remote_books,
            want_remote_book,
            hide_remote_book,
            restore_sync_removed,
            list_arrived_books,
            take_arrived_book,
            settle_arrived_book,
            list_opened_books,
            record_reading_open,
            remove_opened_book,
            clear_opened_books,
            list_highlights,
            save_highlight,
            delete_highlight,
            list_reading_lists,
            save_reading_list,
            delete_reading_list,
            record_reading_activity,
            get_reading_activity,
            correct_reading_session,
            add_reading_session,
            export_reading_sessions,
            list_books,
            list_personal_notes,
            list_note_media,
            get_note_media,
            attach_note_media,
            delete_note_media,
            list_note_revisions,
            list_notebooks,
            save_personal_note,
            update_note_reminder,
            save_notebook,
            trash_personal_note,
            delete_personal_note,
            delete_notebook,
            list_classics,
            open_assistant,
            open_reference,
            open_app_link,
            open_voice_settings,
            delete_voice,
            storage_sizes,
            download_classic,
            cancel_classic_download,
            get_book_text,
            save_book_layout,
            fetch_web_page,
            save_book_with_source,
            get_source_info,
            save_book_cover,
            get_source_bytes,
            save_source_page,
            save_source_index,
            save_progress,
            toggle_favorite,
            update_book,
            delete_book,
            list_all_annotations,
            delete_annotation,
            list_flashcards,
            save_flashcard,
            list_quizzes,
            save_quiz,
            submit_quiz,
            delete_quiz,
            import_flashcards,
            review_flashcard,
            restore_flashcard,
            delete_flashcard,
            list_annotations,
            save_annotation,
            get_settings,
            save_settings,
            export_backup,
            inspect_backup,
            android_backup_text,
            accept_android_text,
            finish_android_backup,
            list_android_imports,
            export_android_import,
            delete_android_import,
            list_auto_backups,
            run_auto_backup,
            check_auto_backup_due,
            preview_auto_backup,
            export_auto_backup,
            restore_backup,
            discard_backup,
            export_book,
            export_audio,
            update_book_passage,
            export_android_sync_pack,
            ocr_image,
            list_voices,
            download_voice,
            cancel_download,
            cancel_speech,
            synthesize,
            get_dictionary_status,
            lookup_dictionary_word,
            suggest_dictionary_words,
            browse_dictionary_words,
            download_dictionary,
            cancel_dictionary_download,
            delete_dictionary,
            get_cloud_voice_status,
            save_cloud_voice_config,
            test_cloud_voice,
            list_cloud_catalog_voices,
            clear_cloud_voice_usage,
            get_ai_study_status,
            save_ai_study_config,
            ai_generate,
            open_book_site,
            place_book_site,
            search_book_site,
            steer_book_site,
            close_book_site,
            take_site_book,
            discard_site_book
        ]);
    tauri::Builder::default()
        .plugin(tauri_plugin_dialog::init())
        .setup(|app| {
            let root = app.path().app_data_dir()?;
            #[cfg(debug_assertions)]
            let root = match std::env::var_os("VERN_DEV_DATA_DIR") {
                Some(path) => {
                    let path = std::path::PathBuf::from(path);
                    if !path.is_absolute() {
                        return Err(std::io::Error::other(
                            "VERN_DEV_DATA_DIR must be an absolute path.",
                        )
                        .into());
                    }
                    path
                }
                None => root,
            };
            fs::create_dir_all(&root)?;
            let db = Storage::open(&root.join("vern.sqlite3"))?;
            let state = AppState::new(root, db)?;
            let state = Arc::new(state);
            if SYNC_READY && !state.db.lock().map_err(error)?.sync_devices()?.is_empty() {
                let _ = sync_link::Link::start(&state, app.handle());
            }
            app.manage(state);
            app.manage(book_sites::BookSites::default());
            book_sites::clear(app.handle());
            Ok(())
        })
        // Vern's own page is the only one that may ask for anything. A book site has no permission either.
        .invoke_handler(move |invoke| {
            if invoke.message.webview_ref().label() != book_sites::MAIN {
                invoke.resolver.reject("Not allowed.");
                return true;
            }
            commands(invoke)
        })
        .run(context)
        .expect("Could not run Vern");
}
