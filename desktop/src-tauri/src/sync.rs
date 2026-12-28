//! What Vern on a phone and on this PC have in common, as one flat list of items ("card:<id>" and so on).
//! The phone joins the two lists; this side describes its own and takes the joined one over, all or nothing.
//! Rules and message shapes: `docs/vern-sync.md`.
use crate::{
    activity::{DayPart, Mode, Session},
    android_restore::stable_id,
    highlights::ReadingHighlight,
    legacy_activity::LegacyDay,
    notes::{Note, Notebook},
    quizzes::{Question, Quiz, QuizTry},
    reading_lists::{ListItem, ReadingList},
    reading_tools::Vocabulary,
    storage::{error, hex_digest, now, Annotation, Result, Storage},
    study::Flashcard,
};
use rusqlite::{params, OptionalExtension};
use serde::{Deserialize, Serialize};
use serde_json::{json, Map, Value};
use sha2::{Digest, Sha256};
use std::collections::{BTreeMap, BTreeSet, HashMap};

pub type Items = BTreeMap<String, Value>;
const KEEP_GONE: u64 = 30 * 86_400_000;
/// Marks longer than this are kept by their beginning and end.
const WORDS: usize = 4000;

/// What this PC remembers between two syncs.
#[derive(Default, Serialize, Deserialize)]
#[serde(default)]
struct Memory {
    /// The list as it was after the last sync, also with what this PC cannot show.
    base: Items,
    /// The same items as this PC writes them. What differs from this was changed here.
    mine: Items,
    /// The shared name of each book in this library.
    books: BTreeMap<String, String>,
    /// Shared names of the books that are on the phone.
    there: BTreeSet<String>,
    /// Books that were removed here, so they are not offered again.
    hidden: BTreeSet<String>,
    /// Books the reader asked for; the phone brings them at its next sync.
    wanted: BTreeSet<String>,
}
#[derive(Serialize)]
pub struct Outgoing {
    pub revision: String,
    pub items: Items,
    /// Books that are here, by their shared names.
    pub here: BTreeSet<String>,
    pub wanted: BTreeSet<String>,
}
#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Device {
    pub id: String,
    pub name: String,
    pub paired_at: u64,
    pub last_at: Option<u64>,
}
/// A book that is on the phone only.
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RemoteBook {
    pub key: String,
    pub title: String,
    pub author: String,
    pub format: String,
    pub cover: Option<String>,
    pub part: u64,
    pub wanted: bool,
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Gone {
    pub key: String,
    pub kind: String,
    pub text: String,
    pub at: u64,
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Arrived {
    pub key: String,
    pub name: String,
    pub title: String,
    pub author: String,
}

fn text<'a>(item: &'a Value, field: &str) -> &'a str {
    item[field].as_str().unwrap_or("")
}
fn number(item: &Value, field: &str) -> u64 {
    item[field].as_u64().unwrap_or(0)
}
fn flag(item: &Value, field: &str) -> bool {
    item[field].as_bool().unwrap_or(false)
}
fn split(key: &str) -> (&str, &str) {
    key.split_once(':').unwrap_or((key, ""))
}
fn some(value: &str) -> Option<String> {
    (!value.is_empty()).then(|| value.to_string())
}
/// Only the letters and digits: spaces, hyphens and quotes differ between the two apps.
pub fn letters(text: &str) -> String {
    text.chars()
        .filter(|c| c.is_alphanumeric())
        .flat_map(char::to_lowercase)
        .collect()
}
fn part_of(position: usize, count: usize) -> u64 {
    (position * 10_000 / count.max(1)) as u64
}
/// Finds words in a book whose sentences may be cut in other places than where they came from.
struct Finder {
    letters: String,
    starts: Vec<usize>,
}
impl Finder {
    fn new(chunks: &[String]) -> Self {
        let mut all = String::new();
        let mut starts = Vec::with_capacity(chunks.len());
        for chunk in chunks {
            starts.push(all.len());
            all.push_str(&letters(chunk));
        }
        Self { letters: all, starts }
    }
    fn sentence(&self, at: usize) -> usize {
        self.starts.partition_point(|start| *start <= at).max(1) - 1
    }
    /// First and last sentence of `words`; of several places the one nearest to `part` of 10,000.
    fn find(&self, words: &str, part: u64) -> Option<(usize, usize)> {
        let wanted = letters(words);
        if wanted.is_empty() {
            return None;
        }
        let near = self.letters.len() * part.min(10_000) as usize / 10_000;
        let nearest = |needle: &str| {
            self.letters
                .match_indices(needle)
                .map(|(at, _)| at)
                .min_by_key(|at| at.abs_diff(near))
        };
        if let Some(at) = nearest(&wanted) {
            return Some((self.sentence(at), self.sentence(at + wanted.len() - 1)));
        }
        let head: String = wanted.chars().take(60).collect();
        let at = (head.chars().count() >= 20).then(|| nearest(&head)).flatten()?;
        Some((self.sentence(at), self.sentence(at)))
    }
}
/// Names of the colours that both apps share, else a plain `#rrggbb`.
const NOTE_COLOURS: [(&str, &str); 4] = [
    ("sage", "#c8e6c9"),
    ("rose", "#ffcdd2"),
    ("amber", "#fff9c4"),
    ("blue", "#b3e5fc"),
];
const MARK_COLOURS: [(&str, &str); 4] = [
    ("yellow", "#ffe082"),
    ("sage", "#a5d6a7"),
    ("blue", "#90caf9"),
    ("rose", "#f48fb1"),
];
fn to_hex(names: &[(&str, &str)], color: &str) -> Option<String> {
    let hex = names.iter().find(|(name, _)| *name == color).map_or(color, |(_, hex)| hex);
    hex.starts_with('#').then(|| hex.to_string())
}
fn from_hex(names: &[(&str, &str)], color: &str) -> Option<String> {
    let color = color.to_ascii_lowercase();
    let color = if color.len() == 9 { format!("#{}", &color[3..]) } else { color };
    let plain = color.len() == 7 && color.starts_with('#') && color[1..].bytes().all(|b| b.is_ascii_hexdigit());
    plain.then(|| names.iter().find(|(_, hex)| *hex == color).map_or(color.clone(), |(name, _)| name.to_string()))
}
fn list_order(sort: &str) -> &'static str {
    ["title", "title-desc", "newest", "oldest"].into_iter().find(|one| *one == sort).unwrap_or("manual")
}

impl Memory {
    fn book_of(&self, item: &Value) -> Option<&String> {
        let key = item["book"].as_str()?;
        self.books.iter().find(|(_, one)| *one == key).map(|(id, _)| id)
    }
    /// The list this PC sends: what it wrote itself since the last sync over what was agreed on then.
    fn outgoing(&self, own: &Items) -> Items {
        let mut items = Items::new();
        for (key, value) in own {
            let Some(agreed) = self.base.get(key) else {
                items.insert(key.clone(), value.clone());
                continue;
            };
            let before = self.mine.get(key);
            let mut joined = agreed.clone();
            for (field, now) in value.as_object().into_iter().flatten() {
                if before.is_none_or(|old| old[field] != *now) {
                    joined[field] = now.clone();
                }
            }
            items.insert(key.clone(), joined);
        }
        for (key, value) in &self.base {
            if own.contains_key(key) {
                continue;
            }
            let (kind, _) = split(key);
            let always = ["book", "place", "day", "done"].contains(&kind);
            let away = value["book"].is_string() && self.book_of(value).is_none();
            // What was never shown here, or belongs to a book that is not here, was not deleted here.
            if always || away || !self.mine.contains_key(key) {
                items.insert(key.clone(), value.clone());
            }
        }
        items
    }
}

impl Storage {
    fn sync_memory(&self) -> Result<Memory> {
        let value: Option<String> = self
            .connection
            .query_row("SELECT value FROM sync_state WHERE id=1", [], |r| r.get(0))
            .optional()
            .map_err(error)?;
        value.map_or_else(|| Ok(Memory::default()), |v| serde_json::from_str(&v).map_err(error))
    }
    fn save_sync_memory(&self, memory: &Memory) -> Result<()> {
        self.connection
            .execute(
                "INSERT INTO sync_state(id,value) VALUES(1,?1) ON CONFLICT(id) DO UPDATE SET value=excluded.value",
                [serde_json::to_string(memory).map_err(error)?],
            )
            .map_err(error)?;
        Ok(())
    }
    /// Runs `work` in one piece: when it fails, the library is as it was.
    fn together<T>(&mut self, work: impl FnOnce(&mut Self) -> Result<T>) -> Result<T> {
        self.connection.execute_batch("SAVEPOINT sync").map_err(error)?;
        let result = work(self);
        let end = if result.is_ok() { "RELEASE sync" } else { "ROLLBACK TO sync; RELEASE sync" };
        self.connection.execute_batch(end).map_err(error)?;
        result
    }
    fn sentence(&self, book: &str, position: usize) -> Result<String> {
        self.connection
            .query_row(
                "SELECT COALESCE(json_extract(chunks,'$['||?2||']'),'') FROM books WHERE id=?1",
                params![book, position as i64],
                |r| r.get(0),
            )
            .map_err(error)
    }
    fn source_digest(&self, book: &str) -> Result<Option<String>> {
        let digest: Option<String> = self
            .connection
            .query_row("SELECT digest FROM sources WHERE book_id=?1", [book], |r| r.get(0))
            .optional()
            .map_err(error)?;
        match digest {
            Some(digest) if digest.is_empty() => {
                let bytes = self.source_file(book)?.ok_or("Missing original file.")?.bytes;
                let digest = hex_digest(Sha256::digest(bytes));
                self.connection
                    .execute("UPDATE sources SET digest=?1 WHERE book_id=?2", params![digest, book])
                    .map_err(error)?;
                Ok(Some(digest))
            }
            other => Ok(other),
        }
    }

    /// Everything this PC has, in the shared form. Gives new books their shared name on the way.
    fn sync_own(&self, memory: &mut Memory) -> Result<Items> {
        let mut items = Items::new();
        let books = self.summaries()?;
        let classics: HashMap<String, String> =
            self.classic_links()?.into_iter().map(|link| (link.book_id, link.catalog_id)).collect();
        for id in memory.books.keys().filter(|id| !books.iter().any(|b| b.id == **id)).cloned().collect::<Vec<_>>() {
            let key = memory.books.remove(&id).unwrap_or_default();
            memory.hidden.insert(key);
        }
        for book in &books {
            let known = memory.books.get(&book.id).cloned();
            let agreed = known.as_ref().and_then(|key| memory.mine.get(&format!("book:{key}")));
            let (file, words) = match agreed {
                Some(value) => (some(text(value, "file")), some(text(value, "letters"))),
                None => {
                    let file = self.source_digest(&book.id)?;
                    let words = match file {
                        Some(_) => None,
                        None => Some(hex_digest(Sha256::digest(letters(&self.book(&book.id)?.chunks.concat())))),
                    };
                    (file, words)
                }
            };
            let catalog = classics.get(&book.id).cloned();
            let key = match known {
                Some(key) => key,
                None => {
                    let taken: BTreeSet<&String> = memory.books.values().collect();
                    let same = |value: &Value| {
                        (file.is_some() && file.as_deref() == value["file"].as_str())
                            || (catalog.is_some() && catalog.as_deref() == value["catalog"].as_str())
                            || (words.is_some() && words.as_deref() == value["letters"].as_str())
                    };
                    let agreed = memory
                        .base
                        .iter()
                        .filter_map(|(key, value)| Some((key.strip_prefix("book:")?.to_string(), value)))
                        .find(|(key, value)| !taken.contains(key) && same(value))
                        .map(|(key, _)| key);
                    let own = file.as_deref().or(words.as_deref()).unwrap_or(&book.id)[..32].to_string();
                    let key = agreed.unwrap_or(if taken.contains(&own) { uuid::Uuid::new_v4().simple().to_string() } else { own });
                    memory.books.insert(book.id.clone(), key.clone());
                    key
                }
            };
            memory.hidden.remove(&key);
            memory.wanted.remove(&key);
            items.insert(
                format!("book:{key}"),
                json!({"title":book.title,"author":some(&book.author),"format":book.format,"catalog":catalog,"file":file,"letters":words,
                    "favorite":book.favorite,"collection":book.collection}),
            );
            items.insert(
                format!("place:{key}"),
                json!({"book":key,"words":self.sentence(&book.id,book.position)?,"part":part_of(book.position,book.sentences),"at":book.updated_at}),
            );
            // Vern on PC takes a book for finished when it is at its end.
            let moved = memory.base.get(&format!("place:{key}")).is_none_or(|place| number(place, "at") != book.updated_at);
            if moved && book.sentences > 1 && book.position + 1 >= book.sentences && !memory.base.values().any(|v| text(v, "book") == key && v["done"] == true) {
                let day = chrono::DateTime::from_timestamp_millis(book.updated_at as i64)
                    .map(|t| t.with_timezone(&chrono::Local).date_naive().to_string())
                    .unwrap_or_default();
                items.insert(format!("done:{key}@{day}"), json!({"book":key,"title":book.title,"at":book.updated_at,"done":true}));
            }
        }
        let key_of = |id: &Option<String>| id.as_ref().and_then(|id| memory.books.get(id)).cloned();
        // Removing a book here takes its name off times and words; the other device still has it.
        let away = |key: &str| memory.base.get(key).filter(|v| v["book"].is_string() && memory.book_of(v).is_none()).map(|v| text(v, "book").to_string());
        // A book that is not here, or came just now, still stands in its lists.
        let unsettled = |key: &str| !memory.books.values().any(|one| one == key)
            || (memory.base.contains_key(&format!("place:{key}")) && !memory.mine.contains_key(&format!("place:{key}")));
        let mut texts: HashMap<String, Vec<String>> = HashMap::new();
        let mut words_at = |book: &str, from: usize, to: usize| -> Result<(String, u64)> {
            if !texts.contains_key(book) {
                texts.insert(book.to_string(), self.book(book)?.chunks);
            }
            let chunks = &texts[book];
            let to = to.min(chunks.len().saturating_sub(1));
            let words = chunks.get(from..=to).unwrap_or(&[]).join(" ");
            Ok((words.chars().take(WORDS).collect(), part_of(from, chunks.len())))
        };
        for one in self.all_annotations()? {
            let Some(key) = key_of(&Some(one.book_id.clone())) else { continue };
            if one.id == stable_id("booknote", &key) {
                items.insert(format!("booknote:{key}"), json!({"book":key,"text":one.text}));
                continue;
            }
            let (words, part) = words_at(&one.book_id, one.position, one.position)?;
            let note = if one.kind == "bookmark" && letters(&one.text) == letters(&words) { "" } else { &one.text };
            items.insert(format!("mark:{}", one.id), json!({"book":key,"kind":one.kind,"words":words,"part":part,"note":note,"color":null}));
        }
        for one in self.all_highlights()? {
            let Some(key) = key_of(&Some(one.book_id.clone())) else { continue };
            let (words, part) = words_at(&one.book_id, one.position, one.end_position)?;
            items.insert(format!("mark:{}", one.id), json!({"book":key,"kind":"bookmark","words":words,"part":part,"note":one.note,
                "color":to_hex(&MARK_COLOURS,&one.color),"created":one.created_at,"updated":one.updated_at}));
        }
        for one in self.flashcards()? {
            items.insert(format!("card:{}", one.id), json!({"book":key_of(&one.book_id),"deck":one.deck,"front":one.front,"back":one.back,
                "sched":{"recall":one.recall,"due":one.due_at,"days":one.interval_days,"reps":one.repetitions,"ease":(one.ease*1000.0).round() as u64}}));
        }
        for one in self.quizzes()? {
            items.insert(format!("quiz:{}", one.id), json!({"book":key_of(&one.book_id),"title":one.title,"questions":one.questions,
                "best":one.best_score,"tries":one.tries,"created":one.created_at}));
        }
        for one in self.notebooks()? {
            items.insert(format!("notebook:{}", one.id), json!({"name":one.name,"created":one.created_at}));
        }
        for one in self.notes()? {
            items.insert(format!("note:{}", one.id), json!({"title":one.title,"content":one.content,"color":to_hex(&NOTE_COLOURS,&one.color),
                "pinned":one.pinned,"checklist":one.is_checklist,"labels":one.label_ids,"reminder":one.reminder_at,
                "created":one.created_at,"updated":one.updated_at,"deleted":one.deleted_at}));
        }
        for one in self.reading_lists()? {
            let mut books: Vec<Value> = one.items.iter().filter_map(|i| Some(json!({"book":memory.books.get(&i.book_id)?,"at":i.added_at}))).collect();
            let agreed = memory.base.get(&format!("list:{}", one.id)).and_then(|v| v["books"].as_array());
            for (at, entry) in agreed.into_iter().flatten().enumerate() {
                if unsettled(text(entry, "book")) && !books.iter().any(|b| b["book"] == entry["book"]) {
                    books.insert(at.min(books.len()), entry.clone());
                }
            }
            items.insert(format!("list:{}", one.id), json!({"title":one.title,"description":one.description,"archived":one.archived,
                "sort":one.sort_mode,"books":books,"created":one.created_at,"updated":one.updated_at}));
        }
        for one in self.sessions()? {
            let days: Map<String, Value> = one.days.iter().map(|d| (d.date.clone(), json!(d.milliseconds))).collect();
            let key = format!("session:{}", one.id);
            let book = key_of(&one.book_id).or_else(|| away(&key));
            items.insert(key, json!({"book":book,"title":one.title,"mode":one.mode,"start":one.started_at,
                "updated":one.updated_at,"days":days,"corrected":one.corrected_ms,"excluded":one.excluded,"manual":one.manual}));
        }
        for one in &self.settings()?.vocabulary {
            let book = key_of(&one.book_id).or_else(|| {
                let same = |v: &&Value| text(v, "word").trim().to_lowercase() == one.word.trim().to_lowercase() && v["meaning"].is_string();
                memory.base.values().filter(same).find(|v| v["book"].is_string() && memory.book_of(v).is_none()).map(|v| text(v, "book").to_string())
            });
            items.insert(word_key(book.as_deref(), &one.word), json!({"book":book,"word":one.word,"meaning":one.definition}));
        }
        for one in self.legacy_days()? {
            items.insert(format!("day:{}", one.date), json!({"opens":one.app_open_count,"usage":one.usage_ms,"ms":one.reading_ms,"read":!one.read_book_ids.is_empty()}));
        }
        Ok(items)
    }

    /// Takes over what was agreed on earlier for books that arrived since.
    fn sync_settle(&mut self, memory: &mut Memory) -> Result<Items> {
        let mut own = self.sync_own(memory)?;
        let waiting: Vec<(String, Value)> = memory
            .base
            .iter()
            .filter(|(key, value)| !memory.mine.contains_key(*key) && (value["book"].is_null() || memory.book_of(value).is_some()))
            .map(|(key, value)| (key.clone(), value.clone()))
            .collect();
        // A list names the books it could not show yet, so it is written again when one of them came.
        if waiting.is_empty() {
            return Ok(own);
        }
        let arrived = waiting.iter().any(|(key, _)| key.starts_with("place:"));
        self.sync_write(memory, &waiting)?;
        if arrived {
            let lists: Vec<(String, Value)> = memory.outgoing(&own).into_iter().filter(|(key, _)| key.starts_with("list:")).collect();
            self.sync_write(memory, &lists)?;
        }
        own = self.sync_own(memory)?;
        for (key, value) in &own {
            if memory.base.contains_key(key) && (!memory.mine.contains_key(key) || arrived && key.starts_with("list:")) {
                memory.mine.insert(key.clone(), value.clone());
            }
        }
        Ok(own)
    }

    pub fn sync_state(&mut self) -> Result<Outgoing> {
        self.together(|db| {
            let mut memory = db.sync_memory()?;
            let own = db.sync_settle(&mut memory)?;
            db.save_sync_memory(&memory)?;
            let items = memory.outgoing(&own);
            let here = memory.books.values().cloned().collect();
            Ok(Outgoing {
                revision: hex_digest(Sha256::digest(serde_json::to_vec(&items).map_err(error)?)),
                items,
                here,
                wanted: memory.wanted,
            })
        })
    }

    /// Takes the joined list over. Returns the books whose cover this PC does not have.
    pub fn sync_apply(&mut self, revision: &str, joined: Items, there: BTreeSet<String>) -> Result<Vec<String>> {
        let state = self.sync_state()?;
        if state.revision != revision {
            return Err("changed".into());
        }
        self.together(|db| {
            let mut memory = db.sync_memory()?;
            let own = db.sync_own(&mut memory)?;
            for (key, value) in &own {
                if !joined.contains_key(key) && !["book", "place", "day", "done"].contains(&split(key).0) {
                    db.sync_remove(key)?;
                    db.connection
                        .execute(
                            "INSERT INTO sync_gone(key,value,at) VALUES(?1,?2,?3) ON CONFLICT(key) DO UPDATE SET value=excluded.value,at=excluded.at",
                            params![key, serde_json::to_string(value).map_err(error)?, now() as i64],
                        )
                        .map_err(error)?;
                }
            }
            db.connection
                .execute("DELETE FROM sync_gone WHERE at<?1", [now().saturating_sub(KEEP_GONE) as i64])
                .map_err(error)?;
            let changed: Vec<(String, Value)> = joined
                .iter()
                .filter(|(key, value)| state.items.get(*key) != Some(value) || !own.contains_key(*key))
                .map(|(key, value)| (key.clone(), value.clone()))
                .collect();
            db.sync_write(&memory, &changed)?;
            memory.base = joined;
            memory.there = there;
            memory.mine = db.sync_own(&mut memory)?;
            memory.mine.retain(|key, _| memory.base.contains_key(key));
            db.save_sync_memory(&memory)?;
            let mut missing = Vec::new();
            for key in memory.there.iter().filter(|key| !memory.books.values().any(|one| one == *key)) {
                let has: bool = db
                    .connection
                    .query_row("SELECT EXISTS(SELECT 1 FROM sync_covers WHERE key=?1)", [key], |r| r.get(0))
                    .map_err(error)?;
                if !has {
                    missing.push(key.clone());
                }
            }
            Ok(missing)
        })
    }

    /// Writes items into the library. One that this PC cannot take, such as a note over its size, is left out:
    /// it stays in the agreed list, so it is neither lost nor taken for deleted.
    fn sync_write(&mut self, memory: &Memory, items: &[(String, Value)]) -> Result<()> {
        let mut finders: HashMap<String, Option<Finder>> = HashMap::new();
        // Notes and lists refer to notebooks and books, so those come first.
        let order = |key: &str| match split(key).0 {
            "book" => 0,
            "notebook" => 1,
            _ => 2,
        };
        let mut sorted: Vec<&(String, Value)> = items.iter().collect();
        sorted.sort_by_key(|(key, _)| order(key));
        for (key, value) in sorted {
            self.connection.execute_batch("SAVEPOINT sync_item").map_err(error)?;
            let end = match self.sync_write_one(memory, &mut finders, key, value) {
                Ok(()) => "RELEASE sync_item",
                Err(_) => "ROLLBACK TO sync_item; RELEASE sync_item",
            };
            self.connection.execute_batch(end).map_err(error)?;
        }
        Ok(())
    }
    fn sync_write_one(&mut self, memory: &Memory, finders: &mut HashMap<String, Option<Finder>>, key: &str, value: &Value) -> Result<()> {
        let (kind, id) = split(key);
        let book = memory.book_of(value).cloned();
        let away = || "The book is not here.".to_string();
        let mut find = |db: &Self, book: &str| -> Result<Option<(usize, usize)>> {
            if !finders.contains_key(book) {
                let finder = db.book(book).ok().filter(|b| b.text_available).map(|b| Finder::new(&b.chunks));
                finders.insert(book.to_string(), finder);
            }
            Ok(finders[book].as_ref().and_then(|f| f.find(text(value, "words"), number(value, "part"))))
        };
        match kind {
            "book" => {
                let local = memory.books.iter().find(|(_, one)| *one == id).map(|(id, _)| id.clone()).ok_or_else(away)?;
                let now = self.book(&local)?;
                let author = value["author"].as_str().unwrap_or(&now.author);
                self.update_book(&local, text(value, "title"), author, text(value, "collection"))?;
                if now.favorite != flag(value, "favorite") {
                    self.favorite(&local)?;
                }
            }
            "place" => {
                let book = book.ok_or_else(away)?;
                let count = self.book(&book)?.chunks.len();
                let position = find(self, &book)?.map_or(count * number(value, "part").min(10_000) as usize / 10_000, |found| found.0);
                self.progress(&book, position.min(count - 1))?;
                self.connection
                    .execute("UPDATE books SET updated_at=?1 WHERE id=?2", params![number(value, "at") as i64, book])
                    .map_err(error)?;
            }
            "mark" => {
                let book = book.ok_or_else(away)?;
                // A place that cannot be found is never guessed.
                let (from, to) = find(self, &book)?.ok_or("These words are not in this book.")?;
                self.sync_remove(key)?;
                let color = from_hex(&MARK_COLOURS, text(value, "color"));
                let note = text(value, "note");
                if let (Some(color), "bookmark") = (color, text(value, "kind")) {
                    let created = number(value, "created").max(1);
                    self.restore_highlight(&ReadingHighlight {
                        id: id.into(), book_id: book, position: from, end_position: to, color, note: note.into(),
                        created_at: created, updated_at: number(value, "updated").max(created),
                    })?;
                } else {
                    let words = if note.trim().is_empty() { self.sentence(&book, from)? } else { note.into() };
                    self.annotate(Annotation { id: id.into(), book_id: book, position: from, text: words, kind: text(value, "kind").into() })?;
                }
            }
            "booknote" => {
                let book = book.ok_or_else(away)?;
                self.annotate(Annotation { id: stable_id("booknote", id), book_id: book, position: 0, text: text(value, "text").into(), kind: "note".into() })?;
            }
            "card" => {
                let sched = &value["sched"];
                self.connection.execute("DELETE FROM flashcards WHERE id=?1", [id]).map_err(error)?;
                self.restore_card(&Flashcard {
                    id: id.into(), book_id: book, position: None, deck: some(text(value, "deck")).unwrap_or("Cards".into()),
                    front: text(value, "front").into(), back: text(value, "back").into(), recall: text(sched, "recall").into(),
                    due_at: number(sched, "due"), interval_days: number(sched, "days") as u32, repetitions: number(sched, "reps") as u32,
                    ease: number(sched, "ease").clamp(1300, 3000) as f32 / 1000.0,
                })?;
            }
            "quiz" => {
                let questions: Vec<Question> = serde_json::from_value(value["questions"].clone()).map_err(error)?;
                let tries: Vec<QuizTry> = serde_json::from_value(value["tries"].clone()).unwrap_or_default();
                let old = self.quizzes()?.into_iter().find(|one| one.id == id);
                let last = tries.last().map(|one| one.score).filter(|s| *s <= questions.len()).or(old.as_ref().and_then(|q| q.last_score));
                let best = value["best"].as_u64().map(|n| n as usize).max(last);
                self.delete_quiz(id)?;
                self.restore_quiz(&Quiz {
                    id: id.into(), title: text(value, "title").chars().take(200).collect(), book_id: book, best_score: best, last_score: last,
                    attempts: if last.is_none() { 0 } else { (tries.len() as u32).max(old.map_or(1, |q| q.attempts)) },
                    created_at: number(value, "created"), questions, tries,
                })?;
            }
            "notebook" => self.restore_notebook(&Notebook { id: id.into(), name: text(value, "name").into(), created_at: number(value, "created") })?,
            "note" => {
                let known: BTreeSet<String> = self.notebooks()?.into_iter().map(|one| one.id).collect();
                let labels: Vec<String> = serde_json::from_value(value["labels"].clone()).unwrap_or_default();
                let created = number(value, "created");
                self.restore_note(&Note {
                    id: id.into(), title: text(value, "title").into(), content: text(value, "content").into(),
                    color: from_hex(&NOTE_COLOURS, text(value, "color")).unwrap_or("paper".into()),
                    pinned: flag(value, "pinned"), is_checklist: flag(value, "checklist"), label_ids: labels.into_iter().filter(|one| known.contains(one)).collect(),
                    reminder_at: value["reminder"].as_u64().filter(|t| *t > 0), created_at: created, updated_at: number(value, "updated").max(created),
                    deleted_at: value["deleted"].as_u64(),
                })?;
            }
            "list" => {
                let items = value["books"].as_array().into_iter().flatten()
                    .filter_map(|one| Some(ListItem { book_id: memory.book_of(one)?.clone(), added_at: number(one, "at") }))
                    .collect();
                let created = number(value, "created");
                self.restore_reading_list(&ReadingList {
                    id: id.into(), title: text(value, "title").into(), description: text(value, "description").into(), created_at: created,
                    updated_at: number(value, "updated").max(created), archived: flag(value, "archived"), sort_mode: list_order(text(value, "sort")).into(), items,
                })?;
            }
            "session" => {
                let days: Vec<DayPart> = value["days"].as_object().into_iter().flatten()
                    .map(|(date, ms)| DayPart { date: date.clone(), milliseconds: ms.as_u64().unwrap_or(0) }).filter(|d| d.milliseconds > 0).collect();
                let old = self.sessions()?.into_iter().find(|one| one.id == id);
                let session = Session {
                    id: id.into(), book_id: book, title: some(text(value, "title")).unwrap_or("Reading".into()),
                    mode: if text(value, "mode") == "listening" { Mode::Listening } else { Mode::Reading },
                    started_at: number(value, "start"), updated_at: number(value, "updated").max(number(value, "start")),
                    start_position: old.as_ref().and_then(|s| s.start_position), end_position: old.as_ref().and_then(|s| s.end_position),
                    measured_ms: days.iter().map(|d| d.milliseconds).sum(), corrected_ms: value["corrected"].as_u64(),
                    excluded: flag(value, "excluded"), manual: flag(value, "manual"), days, android_source: None,
                };
                self.connection.execute("DELETE FROM reading_sessions WHERE id=?1", [id]).map_err(error)?;
                self.restore_session(&session)?;
            }
            "word" => {
                let mut settings = self.settings()?;
                let entry = Vocabulary { id: id.into(), word: text(value, "word").into(), definition: text(value, "meaning").into(), position: book.as_ref().map(|_| 0), book_id: book };
                match settings.vocabulary.iter_mut().find(|one| word_key(memory.books.get(one.book_id.as_deref().unwrap_or("")).map(String::as_str), &one.word) == key) {
                    Some(old) => old.definition = entry.definition,
                    None => settings.vocabulary.insert(0, entry),
                }
                self.save_settings(settings)?;
            }
            "day" => {
                let read_book_ids = if flag(value, "read") || flag(value, "restored") { vec![hex_digest(Sha256::digest("vern:sync:read"))] } else { vec![] };
                self.restore_legacy_day(&LegacyDay { date: id.into(), app_open_count: number(value, "opens") as u32, usage_ms: number(value, "usage"), reading_ms: number(value, "ms"), read_book_ids })?;
            }
            // Newer versions may send more; it stays in the agreed list.
            _ => return Err("Not known here.".into()),
        }
        Ok(())
    }
    fn sync_remove(&mut self, key: &str) -> Result<()> {
        let (kind, id) = split(key);
        match kind {
            "mark" => {
                self.delete_annotation(id)?;
                self.delete_highlight(id)
            }
            "booknote" => self.delete_annotation(&stable_id("booknote", id)),
            "card" => self.delete_flashcard(id),
            "quiz" => self.delete_quiz(id),
            "notebook" => self.delete_notebook(id),
            "list" => self.delete_reading_list(id),
            "note" | "session" => {
                let table = if kind == "note" { "personal_notes" } else { "reading_sessions" };
                self.connection.execute(&format!("DELETE FROM {table} WHERE id=?1"), [id]).map_err(error)?;
                Ok(())
            }
            "word" => {
                let memory = self.sync_memory()?;
                let mut settings = self.settings()?;
                settings.vocabulary.retain(|one| word_key(memory.books.get(one.book_id.as_deref().unwrap_or("")).map(String::as_str), &one.word) != key);
                self.save_settings(settings)
            }
            _ => Ok(()),
        }
    }

    // Books of the phone.
    pub fn remote_books(&self) -> Result<Vec<RemoteBook>> {
        let memory = self.sync_memory()?;
        let here: BTreeSet<&String> = memory.books.values().collect();
        let mut books = Vec::new();
        for key in memory.there.iter().filter(|key| !here.contains(key) && !memory.hidden.contains(*key)) {
            let Some(book) = memory.base.get(&format!("book:{key}")) else { continue };
            let place = memory.base.get(&format!("place:{key}"));
            books.push((
                place.map_or(0, |p| number(p, "at")),
                RemoteBook {
                    key: key.clone(), title: text(book, "title").into(), author: text(book, "author").into(), format: text(book, "format").into(),
                    cover: self.sync_cover(key)?, part: place.map_or(0, |p| number(p, "part")), wanted: memory.wanted.contains(key),
                },
            ));
        }
        books.sort_by(|a, b| b.0.cmp(&a.0));
        Ok(books.into_iter().map(|(_, book)| book).collect())
    }
    pub fn want_book(&mut self, key: &str, wanted: bool) -> Result<()> {
        let mut memory = self.sync_memory()?;
        if wanted && memory.there.contains(key) { memory.wanted.insert(key.into()); } else { memory.wanted.remove(key); }
        self.save_sync_memory(&memory)
    }
    pub fn hide_book(&mut self, key: &str) -> Result<()> {
        let mut memory = self.sync_memory()?;
        memory.hidden.insert(key.into());
        memory.wanted.remove(key);
        self.save_sync_memory(&memory)
    }
    fn sync_cover(&self, key: &str) -> Result<Option<String>> {
        self.connection.query_row("SELECT cover FROM sync_covers WHERE key=?1", [key], |r| r.get(0)).optional().map_err(error)
    }
    pub fn save_sync_cover(&mut self, key: &str, cover: &str) -> Result<()> {
        if !cover.is_empty() { crate::covers::validate_cover(cover)?; }
        self.connection
            .execute("INSERT INTO sync_covers(key,cover) VALUES(?1,?2) ON CONFLICT(key) DO UPDATE SET cover=excluded.cover", params![key, some(cover)])
            .map_err(error)?;
        Ok(())
    }
    pub fn shared_cover(&self, key: &str) -> Result<Option<String>> {
        let memory = self.sync_memory()?;
        let id = memory.books.iter().find(|(_, one)| *one == key).map(|(id, _)| id).ok_or("This book is not on the PC any more.")?;
        self.connection.query_row("SELECT cover FROM books WHERE id=?1", [id], |r| r.get(0)).map_err(error)
    }
    /// The file of a book for the phone; without one, its text.
    pub fn shared_book(&self, key: &str) -> Result<(String, Vec<u8>)> {
        let memory = self.sync_memory()?;
        let id = memory.books.iter().find(|(_, one)| *one == key).map(|(id, _)| id).ok_or("This book is not on the PC any more.")?;
        if let Some(source) = self.source_file(id)? {
            return Ok((source.name, source.bytes));
        }
        // shortcut: a book without its file goes over as one run of sentences; keep its paragraphs when such books matter.
        Ok(("book.txt".into(), self.book(id)?.chunks.join(" ").into_bytes()))
    }
    pub fn keep_arrived(&mut self, key: &str, name: &str, bytes: &[u8]) -> Result<()> {
        if !self.sync_memory()?.wanted.contains(key) || bytes.is_empty() || bytes.len() > crate::documents::FILE_LIMIT || name.chars().count() > 255
            || name.chars().any(|c| c.is_control() || matches!(c, '/' | '\\' | ':')) {
            return Err("This book was not asked for.".into());
        }
        self.connection.execute("INSERT OR REPLACE INTO sync_arrived(key,name,bytes) VALUES(?1,?2,?3)", params![key, name, bytes]).map_err(error)?;
        Ok(())
    }
    pub fn arrived_books(&self) -> Result<Vec<Arrived>> {
        let memory = self.sync_memory()?;
        let mut query = self.connection.prepare("SELECT key,name FROM sync_arrived").map_err(error)?;
        let rows = query.query_map([], |r| Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?))).map_err(error)?;
        rows.map(|row| {
            let (key, name) = row.map_err(error)?;
            let book = memory.base.get(&format!("book:{key}")).cloned().unwrap_or(Value::Null);
            Ok(Arrived { name, title: text(&book, "title").into(), author: text(&book, "author").into(), key })
        }).collect()
    }
    pub fn arrived_bytes(&self, key: &str) -> Result<Vec<u8>> {
        self.connection.query_row("SELECT bytes FROM sync_arrived WHERE key=?1", [key], |r| r.get(0)).map_err(error)
    }
    /// The window made a book of what arrived, or could not: then `book` is empty and it is let go.
    pub fn settle_arrived(&mut self, key: &str, book: &str) -> Result<()> {
        self.together(|db| {
            db.connection.execute("DELETE FROM sync_arrived WHERE key=?1", [key]).map_err(error)?;
            let mut memory = db.sync_memory()?;
            memory.wanted.remove(key);
            if !book.is_empty() {
                db.book(book)?;
                if !memory.books.values().any(|one| one == key) {
                    memory.books.insert(book.into(), key.into());
                }
                if let Some(cover) = db.sync_cover(key)? {
                    db.connection.execute("UPDATE books SET cover=COALESCE(cover,?1) WHERE id=?2", params![cover, book]).map_err(error)?;
                }
                db.sync_settle(&mut memory)?;
            }
            db.save_sync_memory(&memory)
        })
    }

    // What a sync removed here.
    pub fn sync_gone(&self) -> Result<Vec<Gone>> {
        let mut query = self.connection.prepare("SELECT key,value,at FROM sync_gone WHERE at>=?1 ORDER BY at DESC").map_err(error)?;
        let rows = query.query_map([now().saturating_sub(KEEP_GONE) as i64], |r| Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?, r.get::<_, i64>(2)?))).map_err(error)?;
        rows.map(|row| {
            let (key, value, at) = row.map_err(error)?;
            let value: Value = serde_json::from_str(&value).map_err(error)?;
            let words = ["title", "front", "word", "name", "note", "text", "words", "content"].iter().map(|field| text(&value, field)).find(|one| !one.trim().is_empty());
            Ok(Gone { kind: split(&key).0.into(), text: words.unwrap_or("").chars().take(200).collect(), at: at as u64, key })
        }).collect()
    }
    pub fn restore_gone(&mut self, key: &str) -> Result<()> {
        let value: String = self.connection.query_row("SELECT value FROM sync_gone WHERE key=?1", [key], |r| r.get(0)).map_err(error)?;
        let value: Value = serde_json::from_str(&value).map_err(error)?;
        self.together(|db| {
            let memory = db.sync_memory()?;
            db.sync_write_one(&memory, &mut HashMap::new(), key, &value)?;
            db.connection.execute("DELETE FROM sync_gone WHERE key=?1", [key]).map_err(error)?;
            Ok(())
        })
    }

    // Paired phones.
    pub fn sync_devices(&self) -> Result<Vec<Device>> {
        let mut query = self.connection.prepare("SELECT id,name,paired_at,last_at FROM sync_devices ORDER BY paired_at").map_err(error)?;
        let rows = query.query_map([], |r| Ok(Device { id: r.get(0)?, name: r.get(1)?, paired_at: r.get::<_, i64>(2)? as u64, last_at: r.get::<_, Option<i64>>(3)?.map(|t| t as u64) })).map_err(error)?;
        rows.map(|r| r.map_err(error)).collect()
    }
    pub(crate) fn sync_device_key(&self, id: &str) -> Result<Option<Vec<u8>>> {
        self.connection.query_row("SELECT key FROM sync_devices WHERE id=?1", [id], |r| r.get(0)).optional().map_err(error)
    }
    pub(crate) fn add_sync_device(&mut self, id: &str, name: &str, key: &[u8]) -> Result<()> {
        self.connection.execute("INSERT INTO sync_devices(id,name,key,paired_at) VALUES(?1,?2,?3,?4)", params![id, name.chars().take(80).collect::<String>(), key, now() as i64]).map_err(error)?;
        Ok(())
    }
    pub(crate) fn sync_device_seen(&mut self, id: &str) -> Result<()> {
        self.connection.execute("UPDATE sync_devices SET last_at=?1 WHERE id=?2", params![now() as i64, id]).map_err(error)?;
        Ok(())
    }
    /// Without a phone nothing is left to compare with: the next pairing starts as a first sync.
    pub fn remove_sync_device(&mut self, id: &str) -> Result<()> {
        self.connection.execute("DELETE FROM sync_devices WHERE id=?1", [id]).map_err(error)?;
        if self.sync_devices()?.is_empty() {
            self.connection.execute_batch("DELETE FROM sync_state; DELETE FROM sync_covers; DELETE FROM sync_arrived;").map_err(error)?;
        }
        Ok(())
    }
}
/// The same word in the same book is one entry on both sides.
fn word_key(book: Option<&str>, word: &str) -> String {
    format!("word:{}", stable_id("word", &format!("{}:{}", book.unwrap_or(""), word.trim().to_lowercase())))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::storage::Book;
    fn library(chunks: &[&str]) -> (Storage, Book) {
        let mut db = Storage::open(std::path::Path::new(":memory:")).unwrap();
        let book = db.save_book(Book {
            id: String::new(), title: "A walk".into(), author: String::new(), format: "TXT".into(), chunks: chunks.iter().map(|s| s.to_string()).collect(),
            position: 0, favorite: false, collection: String::new(), text_available: true, updated_at: 0, cover: None,
        }).unwrap();
        (db, book)
    }
    #[test]
    fn a_joined_list_is_taken_over_and_sent_back_unchanged() {
        let (mut db, book) = library(&["We left early.", "The road was long. It was hot.", "Then we came home."]);
        let state = db.sync_state().unwrap();
        let key = state.here.first().unwrap().clone();
        let mut joined = state.items.clone();
        // The phone cuts the second passage in two and knows things this PC does not show.
        joined.insert(format!("place:{key}"), json!({"book":key,"words":"It was hot.","part":5000,"at":77}));
        joined.insert("mark:0b7f6a50-0000-4000-8000-000000000001".into(), json!({"book":key,"kind":"bookmark","words":"The road was long.","part":2500,"note":"","color":"#FFE082","created":5,"updated":6,"extra":"kept"}));
        joined.insert("mark:0b7f6a50-0000-4000-8000-000000000002".into(), json!({"book":key,"kind":"note","words":"not in this book at all, anywhere","part":0,"note":"n","color":null}));
        joined.insert("card:0b7f6a50-0000-4000-8000-000000000003".into(), json!({"book":"elsewhere","deck":"D","front":"F","back":"B","page":4,"sched":{"recall":"good","due":9,"days":1,"reps":1,"ease":2500}}));
        assert!(db.sync_apply("old", joined.clone(), BTreeSet::new()).is_err());
        let there = BTreeSet::from(["elsewhere".to_string()]);
        assert_eq!(db.sync_apply(&state.revision, joined.clone(), there).unwrap(), ["elsewhere"]);
        assert_eq!(db.book(&book.id).unwrap().position, 1);
        assert_eq!(db.all_highlights().unwrap()[0].position, 1);
        let again = db.sync_state().unwrap();
        assert_eq!(again.items, joined);
        // A change made here travels, with what only the phone knows about the item.
        let mark = db.all_highlights().unwrap().remove(0);
        db.save_highlight(crate::highlights::HighlightInput { id: Some(mark.id.clone()), book_id: book.id.clone(), position: 1, end_position: None, color: "blue".into(), note: "why".into() }).unwrap();
        let changed = &db.sync_state().unwrap().items[&format!("mark:{}", mark.id)];
        assert_eq!((text(changed, "note"), text(changed, "color"), text(changed, "extra")), ("why", "#90caf9", "kept"));
        assert_eq!(text(changed, "words"), "The road was long.");
        // Deleted here: gone from the list. A book that is removed keeps everything it had.
        db.delete_highlight(&mark.id).unwrap();
        assert!(!db.sync_state().unwrap().items.contains_key(&format!("mark:{}", mark.id)));
        db.delete_book(&book.id).unwrap();
        let away = db.sync_state().unwrap();
        assert!(away.items.contains_key(&format!("place:{key}")) && away.here.is_empty());
    }
    #[test]
    fn a_book_that_comes_later_gets_its_place_and_marks_and_removed_items_can_return() {
        let (mut db, _) = library(&["Something else."]);
        let state = db.sync_state().unwrap();
        let mut joined = state.items.clone();
        let words = "One two three. Four five six.";
        joined.insert("book:k".into(), json!({"title":"Later","author":null,"format":"TXT","catalog":null,"file":null,"letters":hex_digest(Sha256::digest(letters(words))),"favorite":true,"collection":"C"}));
        joined.insert("place:k".into(), json!({"book":"k","words":"Four five six.","part":5000,"at":99}));
        let id = "0b7f6a50-0000-4000-8000-000000000009";
        joined.insert(format!("card:{id}"), json!({"book":"k","deck":"D","front":"F","back":"B","sched":{"recall":"","due":0,"days":0,"reps":0,"ease":2500}}));
        db.sync_apply(&state.revision, joined, BTreeSet::from(["k".into()])).unwrap();
        assert_eq!(db.remote_books().unwrap()[0].title, "Later");
        assert!(db.flashcards().unwrap().len() == 1 && db.keep_arrived("k", "later.txt", b"x").is_err());
        db.want_book("k", true).unwrap();
        db.keep_arrived("k", "later.txt", words.as_bytes()).unwrap();
        let book = db.save_book(Book { id: String::new(), title: "File name".into(), author: String::new(), format: "TXT".into(), chunks: vec!["One two three.".into(), "Four five six.".into()], position: 0, favorite: false, collection: String::new(), text_available: true, updated_at: 0, cover: None }).unwrap();
        db.settle_arrived("k", &book.id).unwrap();
        let book = db.book(&book.id).unwrap();
        assert_eq!((book.position, &*book.title, book.favorite, book.updated_at), (1, "Later", true, 99));
        assert!(db.remote_books().unwrap().is_empty() && db.arrived_books().unwrap().is_empty());
        let state = db.sync_state().unwrap();
        let mut joined = state.items.clone();
        joined.remove(&format!("card:{id}"));
        db.sync_apply(&state.revision, joined, BTreeSet::new()).unwrap();
        assert!(db.flashcards().unwrap().is_empty());
        db.restore_gone(&db.sync_gone().unwrap()[0].key).unwrap();
        assert_eq!(db.flashcards().unwrap()[0].front, "F");
        assert!(db.sync_state().unwrap().items.contains_key(&format!("card:{id}")));
    }
}
