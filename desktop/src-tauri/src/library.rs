//! What the shelves and the reader ask for: books without their text, one book's text with its layout,
//! and pages from the web.
use crate::storage::{error, read_unsigned, Result, Storage};
use rusqlite::{params, OptionalExtension};
use serde::Serialize;
use serde_json::Value;
use std::{
    io::Read,
    net::{IpAddr, SocketAddr, ToSocketAddrs},
    time::Duration,
};

pub(crate) const FORMATS: [&str; 8] = ["TXT", "MD", "LOG", "CSV", "EPUB", "PDF", "DOCX", "PPTX"];

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Summary {
    pub id: String,
    pub title: String,
    pub author: String,
    pub format: String,
    pub position: usize,
    pub favorite: bool,
    pub updated_at: u64,
    pub collection: String,
    pub text_available: bool,
    pub cover: Option<String>,
    pub sentences: usize,
    pub characters: usize,
    /// Pages, slides or chapters of the original file; 0 when there is none.
    pub parts: usize,
    pub has_source: bool,
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BookText {
    pub chunks: Vec<String>,
    pub layout: Option<Value>,
}

impl Storage {
    pub fn summaries(&self) -> Result<Vec<Summary>> {
        let mut query = self
            .connection
            .prepare("SELECT b.id,b.title,b.author,b.format,b.position,b.favorite,b.updated_at,b.collection,b.text_available,b.cover,b.sentences,b.characters,COALESCE(json_array_length(s.page_starts),0),s.book_id IS NOT NULL FROM books b LEFT JOIN sources s ON s.book_id=b.id ORDER BY b.updated_at DESC")
            .map_err(error)?;
        let rows = query
            .query_map([], |row| {
                Ok(Summary {
                    id: row.get(0)?,
                    title: row.get(1)?,
                    author: row.get(2)?,
                    format: row.get(3)?,
                    position: read_unsigned(row, 4)?,
                    favorite: row.get(5)?,
                    updated_at: read_unsigned(row, 6)?,
                    collection: row.get(7)?,
                    text_available: row.get(8)?,
                    cover: row.get(9)?,
                    sentences: read_unsigned(row, 10)?,
                    characters: read_unsigned(row, 11)?,
                    parts: read_unsigned(row, 12)?,
                    has_source: row.get(13)?,
                })
            })
            .map_err(error)?;
        rows.map(|row| row.map_err(error)).collect()
    }
    pub fn book_text(&self, id: &str) -> Result<BookText> {
        let (chunks, layout): (String, Option<String>) = self
            .connection
            .query_row("SELECT chunks,layout FROM books WHERE id=?1", [id], |r| {
                Ok((r.get(0)?, r.get(1)?))
            })
            .map_err(error)?;
        Ok(BookText {
            chunks: serde_json::from_str(&chunks).map_err(error)?,
            layout: layout.and_then(|value| serde_json::from_str(&value).ok()),
        })
    }
    pub fn save_layout(&mut self, id: &str, layout: &Value) -> Result<()> {
        let text = serde_json::to_string(layout).map_err(error)?;
        if layout.get("v").and_then(Value::as_u64) != Some(1)
            || !["blocks", "marks", "toc"]
                .iter()
                .all(|part| layout.get(part).is_some_and(Value::is_array))
            || text.len() > 24 * 1024 * 1024
        {
            return Err("The page layout of this book is invalid.".into());
        }
        self.connection
            .execute("UPDATE books SET layout=?1 WHERE id=?2", params![text, id])
            .map_err(error)?;
        Ok(())
    }
    pub fn source_bytes(&self, id: &str) -> Result<Vec<u8>> {
        self.connection
            .query_row("SELECT bytes FROM sources WHERE book_id=?1", [id], |r| {
                r.get(0)
            })
            .optional()
            .map_err(error)?
            .ok_or_else(|| "Import this file again to see its original pages.".into())
    }
}

/// The one import that is on its way. A new one takes the place of an import that never ended.
#[derive(Default)]
pub struct Pieces {
    id: String,
    body: Vec<u8>,
}
/// The file, and room for its text and layout.
const IMPORT_LIMIT: usize = crate::documents::FILE_LIMIT + 192 * 1024 * 1024;
impl Pieces {
    /// `rest` is how many bytes follow this piece. Gives the whole import after the last one.
    pub fn add(&mut self, id: &str, piece: &[u8], rest: usize) -> Result<Option<Vec<u8>>> {
        if self.id != id {
            *self = Self {
                id: id.to_string(),
                body: Vec::new(),
            };
        }
        if rest > IMPORT_LIMIT || self.body.len() + piece.len() > IMPORT_LIMIT - rest {
            *self = Self::default();
            return Err("This book is too large to add.".into());
        }
        self.body.extend_from_slice(piece);
        Ok((rest == 0).then(|| std::mem::take(self).body))
    }
}

/// The pieces of an import together are one body: the length of the description (4 bytes), the description, the file.
/// JSON number arrays would make a large file several times its size on the way.
pub fn split_import(body: &[u8]) -> Result<(&[u8], &[u8])> {
    let length = body
        .get(..4)
        .map(|part| u32::from_le_bytes([part[0], part[1], part[2], part[3]]) as usize)
        .ok_or("The import is incomplete.")?;
    let rest = &body[4..];
    if length > rest.len() {
        return Err("The import is incomplete.".into());
    }
    Ok(rest.split_at(length))
}

#[derive(Serialize)]
pub struct WebPage {
    pub url: String,
    pub kind: String,
    pub text: String,
}
fn public(address: IpAddr) -> bool {
    match address {
        IpAddr::V4(v4) => {
            let [a, b, ..] = v4.octets();
            !(v4.is_private()
                || v4.is_loopback()
                || v4.is_link_local()
                || v4.is_unspecified()
                || v4.is_broadcast()
                || v4.is_multicast()
                || v4.is_documentation()
                || a == 0
                || a >= 240
                || (a == 100 && (64..128).contains(&b))
                || (a == 192 && b == 0)
                || (a == 198 && (b == 18 || b == 19)))
        }
        IpAddr::V6(v6) => match v6.to_ipv4() {
            Some(v4) => public(IpAddr::V4(v4)),
            None => {
                let first = v6.segments()[0];
                // Only global unicast, without the ranges that carry an IPv4 address inside.
                (first & 0xe000) == 0x2000
                    && first != 0x2002
                    && !(first == 0x2001 && v6.segments()[1] == 0)
            }
        },
    }
}
fn public_addresses(url: &reqwest::Url) -> Result<(String, Vec<SocketAddr>)> {
    if !matches!(url.scheme(), "http" | "https") || !url.username().is_empty() {
        return Err("Use a web address that starts with https:// or http://.".into());
    }
    let host = url.host_str().ok_or("This web address has no site name.")?;
    let port = url.port_or_known_default().unwrap_or(443);
    let addresses: Vec<SocketAddr> = (host.trim_matches(['[', ']']), port)
        .to_socket_addrs()
        .map_err(|_| "This site could not be found. Check the address and your connection.")?
        .collect();
    if addresses.is_empty() || addresses.iter().any(|one| !public(one.ip())) {
        return Err("Vern only opens public web pages.".into());
    }
    Ok((host.to_string(), addresses))
}
/// One page the reader asked for. No cookies, no scripts, and never an address inside their own network.
pub fn fetch_page(address: &str) -> Result<WebPage> {
    const LIMIT: u64 = 8 * 1024 * 1024;
    let _ = rustls::crypto::ring::default_provider().install_default();
    let mut url = reqwest::Url::parse(address.trim()).map_err(|_| "This is not a web address.")?;
    for _ in 0..6 {
        let (host, addresses) = public_addresses(&url)?;
        let client = reqwest::blocking::Client::builder()
            .connect_timeout(Duration::from_secs(15))
            .timeout(Duration::from_secs(45))
            .user_agent("Mozilla/5.0 (compatible; Vern reader)")
            .redirect(reqwest::redirect::Policy::none())
            .no_proxy()
            .resolve_to_addrs(&host, &addresses)
            .build()
            .map_err(error)?;
        let response = client
            .get(url.clone())
            .header("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9")
            .send()
            .map_err(|_| "The page did not answer. Check the address and your connection.")?;
        if response.status().is_redirection() {
            let next = response
                .headers()
                .get("location")
                .and_then(|value| value.to_str().ok())
                .ok_or("The page moved without saying where.")?;
            url = url.join(next).map_err(error)?;
            continue;
        }
        if !response.status().is_success() {
            return Err(format!(
                "The site answered with an error ({}).",
                response.status().as_u16()
            ));
        }
        let kind = response
            .headers()
            .get("content-type")
            .and_then(|value| value.to_str().ok())
            .unwrap_or("text/html")
            .to_ascii_lowercase();
        if !(kind.contains("html") || kind.starts_with("text/")) {
            return Err(
                "This address is a file, not a page. Download it, then add it as a file.".into(),
            );
        }
        let mut bytes = Vec::new();
        response
            .take(LIMIT + 1)
            .read_to_end(&mut bytes)
            .map_err(error)?;
        if bytes.len() as u64 > LIMIT {
            return Err("This page is larger than 8 MB.".into());
        }
        let head = String::from_utf8_lossy(&bytes[..bytes.len().min(2048)]).to_ascii_lowercase();
        let latin = [&kind, &head].iter().any(|text| {
            text.contains("charset=iso-8859-1") || text.contains("charset=windows-1252")
        });
        return Ok(WebPage {
            url: url.to_string(),
            kind: if kind.contains("html") {
                "html"
            } else {
                "text"
            }
            .into(),
            text: if latin && std::str::from_utf8(&bytes).is_err() {
                bytes.iter().map(|byte| *byte as char).collect()
            } else {
                String::from_utf8_lossy(&bytes).into_owned()
            },
        });
    }
    Err("The page sent Vern to too many other addresses.".into())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::storage::Book;
    #[test]
    fn web_pages_never_come_from_the_readers_own_network() {
        for address in [
            "http://127.0.0.1/",
            "http://192.168.1.1/",
            "http://10.0.0.2/",
            "http://169.254.169.254/latest",
            "http://[::1]/",
            "http://[::ffff:127.0.0.1]/",
            "http://[fd00::1]/",
            "http://100.64.0.1/",
            "http://0.0.0.0/",
            "file:///c:/windows/win.ini",
            "http://user@8.8.8.8/",
        ] {
            assert!(fetch_page(address).is_err(), "{address}");
        }
        assert!(public("8.8.8.8".parse().unwrap()));
        assert!(public("2606:4700::1111".parse().unwrap()));
    }
    #[test]
    fn imports_split_and_reject_short_bodies() {
        let mut body = 2u32.to_le_bytes().to_vec();
        body.extend(b"{}file");
        assert_eq!(split_import(&body).unwrap(), (&b"{}"[..], &b"file"[..]));
        assert!(split_import(&[1, 0]).is_err());
        let mut pieces = Pieces::default();
        assert_eq!(pieces.add("left", b"half", 9).unwrap(), None);
        assert_eq!(pieces.add("a", b"one", 3).unwrap(), None);
        assert_eq!(
            pieces.add("a", b"two", 0).unwrap(),
            Some(b"onetwo".to_vec())
        );
        assert!(pieces.add("b", b"x", usize::MAX).is_err());
        assert!(split_import(&[9, 0, 0, 0, 1]).is_err());
    }
    #[test]
    fn shelves_count_sentences_and_an_edited_book_can_be_restored() {
        let path = std::env::temp_dir().join(format!("vern-shelf-{}.sqlite", uuid::Uuid::new_v4()));
        let mut db = Storage::open(&path).unwrap();
        let book: Book = serde_json::from_str(
            r#"{"title":"T","author":"","format":"TXT","chunks":["One.","Two."],"position":0,"favorite":false}"#,
        )
        .unwrap();
        let id = db.save_book(book).unwrap().id;
        let layout = serde_json::json!({"v":1,"blocks":[],"marks":[],"toc":[]});
        db.save_layout(&id, &layout).unwrap();
        assert!(db.save_layout(&id, &serde_json::json!({"v":2})).is_err());
        assert_eq!(db.book_text(&id).unwrap().layout, Some(layout));
        let edited = db.update_book_passage(&id, 0, "One, longer.").unwrap();
        let shelf = db.summaries().unwrap();
        assert_eq!((shelf[0].sentences, shelf[0].has_source), (2, false));
        assert!(shelf[0].characters > 20);
        db.delete_book(&id).unwrap();
        assert_eq!(
            db.restore_book_exact(edited, None).unwrap().chunks[0],
            "One, longer."
        );
        drop(db);
        std::fs::remove_file(path).unwrap();
    }
}
