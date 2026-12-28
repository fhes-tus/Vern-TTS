//! The free book sites, shown in a web view of their own inside Vern's window.
//!
//! A site is treated as hostile. It runs in a private browser without access to Vern: no command answers it, it
//! cannot leave its own address, open windows, ask for permissions, start other programs or show dialogs. A file
//! it hands out waits in a folder of its own, without its name, until its content proves that it is a book.
use crate::storage::{error, Result};
use serde::{Deserialize, Serialize};
use std::{
    fs::{self, File},
    io::Read,
    path::{Path, PathBuf},
    sync::Mutex,
    time::Duration,
};
use tauri::{
    webview::{DownloadEvent, NewWindowResponse, PageLoadEvent, WebviewBuilder},
    AppHandle, Emitter, EventTarget, LogicalPosition, LogicalSize, Manager, Rect, Url, Webview,
    WebviewUrl,
};

pub const MAIN: &str = "main";
const VIEW: &str = "book-site";
const EVENT: &str = "book-site";
/// What Vern can add to the library.
const MAX_BOOK: u64 = crate::documents::FILE_LIMIT as u64;
const MAX_UNPACKED: u64 = 512 * 1024 * 1024;

struct Site {
    id: &'static str,
    home: &'static str,
    search: (&'static str, &'static str),
    /// The only addresses, with what is under them, that the page itself may go to.
    hosts: &'static [&'static str],
}
static SITES: [Site; 5] = [
    Site {
        id: "oceanofpdf",
        home: "https://oceanofpdf.com/",
        search: ("https://oceanofpdf.com/", "s"),
        hosts: &["oceanofpdf.com"],
    },
    Site {
        id: "gutenberg",
        home: "https://www.gutenberg.org/",
        search: ("https://www.gutenberg.org/ebooks/search/", "query"),
        hosts: &["gutenberg.org"],
    },
    Site {
        id: "standardebooks",
        home: "https://standardebooks.org/",
        search: ("https://standardebooks.org/ebooks", "query"),
        hosts: &["standardebooks.org"],
    },
    Site {
        id: "openlibrary",
        home: "https://openlibrary.org/",
        search: ("https://openlibrary.org/search", "q"),
        hosts: &["openlibrary.org", "archive.org"],
    },
    Site {
        id: "manybooks",
        home: "https://manybooks.net/",
        search: ("https://manybooks.net/search-book", "search"),
        hosts: &["manybooks.net"],
    },
];

fn site(id: &str) -> Result<&'static Site> {
    SITES
        .iter()
        .find(|site| site.id == id)
        .ok_or_else(|| "Unknown book site.".into())
}
fn first_page(site: &Site, query: &str) -> Result<Url> {
    let query = query.trim();
    if query.is_empty() {
        return Url::parse(site.home).map_err(error);
    }
    if query.chars().count() > 200 {
        return Err("The search is too long.".into());
    }
    let mut url = Url::parse(site.search.0).map_err(error)?;
    url.query_pairs_mut().append_pair(site.search.1, query);
    Ok(url)
}
fn is_safe(url: &Url) -> bool {
    url.scheme() == "https"
        && url.username().is_empty()
        && url.password().is_none()
        && url.port().is_none()
        && url.domain().is_some()
}
fn belongs(site: &Site, url: &Url) -> bool {
    is_safe(url)
        && url.host_str().is_some_and(|host| {
            site.hosts.iter().any(|own| {
                host.strip_suffix(own)
                    .is_some_and(|rest| rest.is_empty() || rest.ends_with('.'))
            })
        })
}

#[derive(Clone, Copy, Debug, PartialEq, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Kind {
    Epub,
    Pdf,
    Txt,
}
/// What a file is, by its content. Its name and what the site says about it do not count.
fn kind_of(path: &Path) -> Result<Kind> {
    let size = fs::metadata(path).map_err(error)?.len();
    if size == 0 || size > MAX_BOOK {
        return Err("The file is empty or larger than 64 MB.".into());
    }
    let mut start = Vec::new();
    File::open(path)
        .map_err(error)?
        .take(64 * 1024)
        .read_to_end(&mut start)
        .map_err(error)?;
    if start.starts_with(b"PK\x03\x04") {
        let mut zip = zip::ZipArchive::new(File::open(path).map_err(error)?).map_err(error)?;
        let mut unpacked = 0u64;
        if zip.len() > 20_000 {
            return Err("This EPUB has too many parts.".into());
        }
        for at in 0..zip.len() {
            unpacked += zip.by_index_raw(at).map_err(error)?.size();
            if unpacked > MAX_UNPACKED {
                return Err("This EPUB is too large when opened.".into());
            }
        }
        return match zip.by_name("META-INF/container.xml") {
            Ok(_) => Ok(Kind::Epub),
            Err(_) => Err("This is a ZIP file, not a book.".into()),
        };
    }
    if start[..start.len().min(1024)]
        .windows(5)
        .any(|part| part == b"%PDF-")
    {
        return Ok(Kind::Pdf);
    }
    let head = String::from_utf8_lossy(&start[..start.len().min(2048)]).to_lowercase();
    let page =
        head.contains("<!doctype html") || head.contains("<html") || head.contains("<script");
    let control = start
        .iter()
        .any(|byte| *byte < 32 && !matches!(byte, b'\t' | b'\n' | b'\r' | 0x0c | 0x1a));
    if page || control || start.starts_with(b"MZ") {
        return Err("The site did not hand out a book.".into());
    }
    Ok(Kind::Txt)
}
/// The ending of a file name, when it is one Vern knows is not a book.
fn unwanted(name: &Path) -> Option<String> {
    let ending = name.extension()?.to_string_lossy().to_lowercase();
    // Sites also hand out books from addresses such as "download.php".
    (![
        "epub", "pdf", "txt", "utf-8", "php", "bin", "download", "noimages", "images",
    ]
    .contains(&ending.as_str()))
    .then_some(ending)
}

#[derive(Clone, Deserialize)]
pub struct Place {
    x: f64,
    y: f64,
    width: f64,
    height: f64,
}
impl Place {
    fn rect(&self) -> Rect {
        Rect {
            position: LogicalPosition::new(self.x.max(0.0), self.y.max(0.0)).into(),
            size: LogicalSize::new(self.width.max(1.0), self.height.max(1.0)).into(),
        }
    }
}

#[derive(Clone, Serialize)]
#[serde(tag = "kind", rename_all = "camelCase")]
enum Told {
    Page {
        url: String,
        loading: bool,
    },
    Title {
        title: String,
    },
    /// The page wanted to go somewhere it may not.
    Stopped {
        host: String,
    },
    Downloading {
        name: String,
    },
    Failed {
        reason: String,
    },
    Ready(Ready),
}
#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Ready {
    id: String,
    name: String,
    format: Kind,
    bytes: u64,
    host: String,
}
struct Waiting {
    path: PathBuf,
    name: String,
    arrived: bool,
}
#[derive(Default)]
pub struct BookSites {
    /// The file on its way, or the one that waits for a yes.
    file: Mutex<Option<Waiting>>,
}

fn tell(app: &AppHandle, told: Told) {
    let _ = app.emit_to(EventTarget::webview(MAIN), EVENT, told);
}
fn quarantine(app: &AppHandle) -> Result<PathBuf> {
    Ok(app.path().app_data_dir().map_err(error)?.join("site-files"))
}
fn profile(app: &AppHandle) -> Result<PathBuf> {
    Ok(app
        .path()
        .app_data_dir()
        .map_err(error)?
        .join("site-browser"))
}
/// Removes what a session left, also one that ended with a crash.
pub fn clear(app: &AppHandle) {
    for folder in [quarantine(app), profile(app)].into_iter().flatten() {
        let _ = fs::remove_dir_all(folder);
    }
}
fn drop_file(app: &AppHandle) {
    let waiting = app
        .state::<BookSites>()
        .file
        .lock()
        .ok()
        .and_then(|mut file| file.take());
    if let Some(waiting) = waiting {
        let _ = fs::remove_file(waiting.path);
    }
}

pub fn open(app: &AppHandle, id: &str, query: &str, place: &Place) -> Result<()> {
    let site = site(id)?;
    let first = first_page(site, query)?;
    close(app);
    let window = app.get_window(MAIN).ok_or("Vern's window is not open.")?;
    let (moving, opening, downloading) = (app.clone(), app.clone(), app.clone());
    // SmartScreen is on here; the web view library turns it off unless told otherwise.
    let builder = WebviewBuilder::new(
        VIEW,
        WebviewUrl::External(Url::parse("about:blank").map_err(error)?),
    )
    .additional_browser_args("--disable-features=msWebOOUI,msPdfOOUI")
    .data_directory(profile(app)?)
    .incognito(true)
    .devtools(false)
    .general_autofill_enabled(false)
    .browser_extensions_enabled(false)
    .on_navigation(move |url| {
        let fine = url.as_str() == "about:blank" || belongs(site, url);
        if !fine {
            tell(
                &moving,
                Told::Stopped {
                    host: url.host_str().unwrap_or(url.scheme()).to_string(),
                },
            );
        }
        fine
    })
    .on_new_window(move |url, _| {
        // A link made for a new tab opens here, if it stays on the site.
        if belongs(site, &url) {
            if let Some(view) = opening.get_webview(VIEW) {
                let _ = view.navigate(url);
            }
        } else {
            tell(
                &opening,
                Told::Stopped {
                    host: url.host_str().unwrap_or(url.scheme()).to_string(),
                },
            );
        }
        NewWindowResponse::Deny
    })
    .on_page_load(|view, load| {
        if load.url().scheme() == "https" {
            let loading = load.event() == PageLoadEvent::Started;
            tell(
                view.app_handle(),
                Told::Page {
                    url: load.url().to_string(),
                    loading,
                },
            );
        }
    })
    .on_document_title_changed(|view, title| {
        let title = title
            .chars()
            .filter(|c| !c.is_control())
            .take(200)
            .collect();
        tell(view.app_handle(), Told::Title { title });
    })
    .on_download(move |_, event| downloaded(&downloading, event));
    let at = place.rect();
    let view = window
        .add_child(builder, at.position, at.size)
        .map_err(error)?;
    if let Err(reason) = lock_down(&view) {
        close(app);
        return Err(format!("Vern could not open this site safely: {reason}"));
    }
    view.navigate(first).map_err(error)
}

fn downloaded(app: &AppHandle, event: DownloadEvent) -> bool {
    match event {
        DownloadEvent::Requested { url, destination } => match accept(app, &url, destination) {
            Ok(name) => {
                tell(app, Told::Downloading { name });
                true
            }
            Err(reason) => {
                tell(
                    app,
                    Told::Failed {
                        reason: reason.to_string(),
                    },
                );
                false
            }
        },
        DownloadEvent::Finished { url, success, .. } => {
            let app = app.clone();
            let host = url.host_str().unwrap_or_default().to_string();
            // Reading an archive is too slow for the window's own thread.
            std::thread::spawn(move || match finish(&app, success, host) {
                Ok(ready) => tell(&app, Told::Ready(ready)),
                Err(reason) => {
                    drop_file(&app);
                    tell(
                        &app,
                        Told::Failed {
                            reason: reason.to_string(),
                        },
                    );
                }
            });
            true
        }
        _ => false,
    }
}
fn accept(app: &AppHandle, url: &Url, destination: &mut PathBuf) -> Result<String> {
    if !is_safe(url) {
        return Err("Vern takes books only over a secure connection.".into());
    }
    let name = destination
        .file_name()
        .map(|name| name.to_string_lossy().to_string())
        .unwrap_or_default();
    if let Some(ending) = unwanted(destination) {
        return Err(format!(
            "Vern takes EPUB, PDF and text here, not “.{ending}” files."
        ));
    }
    let state = app.state::<BookSites>();
    let mut file = state.file.lock().map_err(error)?;
    if file.is_some() {
        return Err("Add or delete the book that is waiting first.".into());
    }
    let folder = quarantine(app)?;
    fs::create_dir_all(&folder).map_err(error)?;
    let path = folder.join(format!("{}.part", uuid::Uuid::new_v4()));
    *destination = path.clone();
    *file = Some(Waiting {
        path: path.clone(),
        name: name.clone(),
        arrived: false,
    });
    let app = app.clone();
    std::thread::spawn(move || watch(&app, &path));
    Ok(name)
}
/// Ends the site when a download is larger than any book Vern takes.
fn watch(app: &AppHandle, path: &Path) {
    loop {
        std::thread::sleep(Duration::from_millis(700));
        let ours = |file: &Option<Waiting>| {
            file.as_ref()
                .is_some_and(|one| one.path == path && !one.arrived)
        };
        if !app
            .state::<BookSites>()
            .file
            .lock()
            .is_ok_and(|file| ours(&file))
        {
            return;
        }
        // The browser writes beside the final name until it is done.
        let size: u64 = path
            .parent()
            .and_then(|folder| fs::read_dir(folder).ok())
            .into_iter()
            .flatten()
            .flatten()
            .filter_map(|entry| entry.metadata().ok())
            .map(|about| about.len())
            .sum();
        if size > MAX_BOOK {
            close(app);
            tell(
                app,
                Told::Failed {
                    reason:
                        "The file is larger than 64 MB, so Vern stopped it and closed the site."
                            .into(),
                },
            );
            return;
        }
    }
}
fn finish(app: &AppHandle, success: bool, host: String) -> Result<Ready> {
    if !success {
        return Err("The download did not finish.".into());
    }
    let (path, name) = {
        let state = app.state::<BookSites>();
        let mut file = state.file.lock().map_err(error)?;
        let waiting = file.as_mut().ok_or("The download was stopped.")?;
        waiting.arrived = true;
        (waiting.path.clone(), waiting.name.clone())
    };
    let format = kind_of(&path)?;
    Ok(Ready {
        id: path
            .file_stem()
            .unwrap_or_default()
            .to_string_lossy()
            .to_string(),
        name,
        format,
        bytes: fs::metadata(&path).map_err(error)?.len(),
        host,
    })
}
/// Hands the checked file to the library and removes it from the waiting folder.
pub fn take(app: &AppHandle, id: &str) -> Result<Vec<u8>> {
    let state = app.state::<BookSites>();
    let mut file = state.file.lock().map_err(error)?;
    let path = file
        .as_ref()
        .filter(|one| one.path.file_stem().is_some_and(|stem| stem == id))
        .map(|one| one.path.clone())
        .ok_or("This download is no longer there.")?;
    kind_of(&path)?;
    let bytes = fs::read(&path).map_err(error)?;
    let _ = fs::remove_file(&path);
    *file = None;
    Ok(bytes)
}
pub fn discard(app: &AppHandle) {
    drop_file(app);
}
pub fn place(app: &AppHandle, place: &Place, visible: bool) -> Result<()> {
    let Some(view) = app.get_webview(VIEW) else {
        return Ok(());
    };
    if !visible {
        return view.hide().map_err(error);
    }
    view.set_bounds(place.rect()).map_err(error)?;
    view.show().map_err(error)
}
/// The rules of the open site still count, so another site's address goes nowhere.
pub fn search(app: &AppHandle, id: &str, query: &str) -> Result<()> {
    let view = app.get_webview(VIEW).ok_or("The site is closed.")?;
    view.navigate(first_page(site(id)?, query)?).map_err(error)
}
pub fn go(app: &AppHandle, way: &str) -> Result<()> {
    let view = app.get_webview(VIEW).ok_or("The site is closed.")?;
    match way {
        "back" => view.eval("history.back()"),
        "forward" => view.eval("history.forward()"),
        "reload" => view.reload(),
        _ => return Err("Unknown direction.".into()),
    }
    .map_err(error)
}
pub fn close(app: &AppHandle) {
    if let Some(view) = app.get_webview(VIEW) {
        let _ = view.close();
    }
    drop_file(app);
}

/// What the web view library leaves open. A failure closes the site.
#[cfg(windows)]
fn lock_down(view: &Webview) -> Result<()> {
    use webview2_com::{
        take_pwstr, LaunchingExternalUriSchemeEventHandler, Microsoft::Web::WebView2::Win32::*,
        NavigationStartingEventHandler, PermissionRequestedEventHandler,
    };
    use windows::core::{Interface, PWSTR};
    unsafe fn all(controller: ICoreWebView2Controller) -> windows::core::Result<()> {
        let web = controller.CoreWebView2()?;
        let settings = web.Settings()?;
        settings.SetIsWebMessageEnabled(false)?;
        settings.SetAreHostObjectsAllowed(false)?;
        settings.SetAreDefaultScriptDialogsEnabled(false)?;
        settings.SetAreDevToolsEnabled(false)?;
        settings.SetIsStatusBarEnabled(true)?;
        let forms: ICoreWebView2Settings4 = settings.cast()?;
        forms.SetIsPasswordAutosaveEnabled(false)?;
        forms.SetIsGeneralAutofillEnabled(false)?;
        let reputation: ICoreWebView2Settings8 = settings.cast()?;
        reputation.SetIsReputationCheckingRequired(true)?;
        let mut token = 0;
        web.add_PermissionRequested(
            &PermissionRequestedEventHandler::create(Box::new(|_, args| match args {
                Some(args) => args.SetState(COREWEBVIEW2_PERMISSION_STATE_DENY),
                None => Ok(()),
            })),
            &mut token,
        )?;
        web.add_FrameNavigationStarting(
            &NavigationStartingEventHandler::create(Box::new(|_, args| {
                let Some(args) = args else { return Ok(()) };
                let mut address = PWSTR::null();
                args.Uri(&mut address)?;
                let address = take_pwstr(address);
                let fine = ["about:", "blob:https:", "data:"]
                    .iter()
                    .any(|start| address.starts_with(start))
                    || Url::parse(&address).is_ok_and(|url| {
                        is_safe(&url)
                            && !url
                                .host_str()
                                .is_some_and(|host| host.ends_with("localhost"))
                    });
                args.SetCancel(!fine)
            })),
            &mut token,
        )?;
        let outside: ICoreWebView2_18 = web.cast()?;
        outside.add_LaunchingExternalUriScheme(
            &LaunchingExternalUriSchemeEventHandler::create(Box::new(|_, args| match args {
                Some(args) => args.SetCancel(true),
                None => Ok(()),
            })),
            &mut token,
        )
    }
    let (told, answer) = std::sync::mpsc::channel();
    view.with_webview(move |platform| {
        let _ =
            told.send(unsafe { all(platform.controller()) }.map_err(|reason| reason.to_string()));
    })
    .map_err(error)?;
    answer
        .recv_timeout(Duration::from_secs(20))
        .map_err(error)?
}
#[cfg(not(windows))]
fn lock_down(_: &Webview) -> Result<()> {
    Err("The book sites are only made safe on Windows so far.".into())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_site_cannot_leave_its_own_address() {
        let library = site("openlibrary").unwrap();
        let goes = |address: &str| belongs(library, &Url::parse(address).unwrap());
        assert!(goes("https://openlibrary.org/search?q=a"));
        assert!(goes("https://ia800.us.archive.org/1/book.epub"));
        for address in [
            "http://openlibrary.org/",
            "https://openlibrary.org.evil.example/",
            "https://evilopenlibrary.org/",
            "https://openlibrary.org:8443/",
            "https://user@openlibrary.org/",
            "https://tauri.localhost/",
            "https://127.0.0.1/",
            "file:///C:/Windows/win.ini",
            "javascript:alert(1)",
            "ms-settings:privacy",
        ] {
            assert!(!goes(address), "{address}");
        }
    }
    #[test]
    fn the_search_is_only_ever_a_search() {
        let url = first_page(site("gutenberg").unwrap(), " a&b=c#d ").unwrap();
        assert_eq!(
            url.as_str(),
            "https://www.gutenberg.org/ebooks/search/?query=a%26b%3Dc%23d"
        );
        assert_eq!(
            first_page(site("manybooks").unwrap(), " ")
                .unwrap()
                .as_str(),
            "https://manybooks.net/"
        );
        assert!(site("https://evil.example").is_err());
    }
    #[test]
    fn a_file_is_a_book_only_by_its_content() {
        let folder = std::env::temp_dir().join(format!("vern-sites-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&folder).unwrap();
        let kind = |bytes: &[u8]| {
            let path = folder.join("one.part");
            fs::write(&path, bytes).unwrap();
            kind_of(&path).ok()
        };
        let zip = |name: &str| {
            let mut out = zip::ZipWriter::new(std::io::Cursor::new(Vec::new()));
            out.start_file(name, zip::write::SimpleFileOptions::default())
                .unwrap();
            out.finish().unwrap().into_inner()
        };
        assert_eq!(kind(b"%PDF-1.7 ..."), Some(Kind::Pdf));
        assert_eq!(kind(&zip("META-INF/container.xml")), Some(Kind::Epub));
        assert_eq!(
            kind("Chapter 1\r\nIt was a dark night…".as_bytes()),
            Some(Kind::Txt)
        );
        assert_eq!(kind(&zip("setup.exe")), None);
        assert_eq!(kind(b"MZ\x90\x00\x03"), None);
        assert_eq!(kind(b"MZ this looks like text"), None);
        assert_eq!(kind(b"<!DOCTYPE html><p>Sign in"), None);
        assert_eq!(kind(b""), None);
        assert_eq!(unwanted(Path::new("Alice.EXE")).as_deref(), Some("exe"));
        assert_eq!(unwanted(Path::new("Alice.epub")), None);
        fs::remove_dir_all(&folder).unwrap();
    }
}
