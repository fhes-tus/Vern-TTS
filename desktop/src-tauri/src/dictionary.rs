use crate::storage::{error, hex_digest, Result};
use rusqlite::{params, Connection, Transaction};
use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};
use sha2::{Digest, Sha256};
use std::{
    collections::HashMap,
    fs::{self, File},
    io::{BufReader, Read},
    path::{Path, PathBuf},
    sync::{
        atomic::{AtomicBool, Ordering},
        Arc, LazyLock, Mutex,
    },
    time::Duration,
};
use unicode_normalization::UnicodeNormalization;
use zip::ZipArchive;

pub const PACK_ID: &str = "oewn-2026";
pub const PACK_TITLE: &str = "English · Open English WordNet 2026";
/// The same file as Vern Android uses.
pub const PACK_URL: &str = "https://github.com/globalwordnet/english-wordnet/releases/download/2026-edition/english-wordnet-2026-json.zip";
pub const PACK_SHA256: &str = "126d271824ccfb57a991bbdfdf4d73b2662bda54b461a010b1aed83eb2a04597";
pub const DOWNLOAD_BYTES: u64 = 9_392_609;
pub const SOURCE_URL: &str = "https://en-word.net/";
pub const LICENSE_URL: &str = "https://creativecommons.org/licenses/by/4.0/";
pub const CREDIT: &str =
    "Open English WordNet Community, derived from Princeton WordNet. CC BY 4.0. Data converted and indexed for Vern.";

const PACK_VERSION: i32 = 2;
/// The rank of a meaning starts with the number of its homograph: "lead" the metal, "lead" the leash.
const RANKS: i64 = 1_000;
const MOST_MEANINGS: usize = 24;
const MAX_FILE: u64 = 4 * 1024 * 1024;
/// The small words of grammar ("the", "whom"), which WordNet leaves out on purpose.
const GRAMMAR_WORDS: &str = include_str!("../../../app/src/main/assets/grammar_words.json");

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DictionarySense {
    pub part_of_speech: String,
    pub definition: String,
    pub examples: Vec<String>,
    pub synonyms: Vec<String>,
    pub pronunciation: Option<String>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DictionaryEntry {
    pub query: String,
    pub headword: String,
    pub senses: Vec<DictionarySense>,
    /// When all meanings are said alike; otherwise the meanings have their own.
    pub pronunciation: Option<String>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DictionaryPackInfo {
    pub id: String,
    pub title: String,
    pub words: u32,
    pub bytes: u64,
    pub source: String,
    pub license: String,
    pub credit: String,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DictionaryWordPage {
    pub words: Vec<String>,
    pub has_more: bool,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DictionaryDownloadState {
    pub is_downloading: bool,
    pub progress: u32,
    pub error: Option<String>,
}

pub fn normalize_query(value: &str) -> Option<String> {
    let replaced: String = value
        .chars()
        .map(|c| {
            if c == '’' {
                '\''
            } else if c == '_' {
                ' '
            } else {
                c
            }
        })
        .collect();
    let nfc: String = replaced.nfc().collect();
    let trimmed = nfc.trim();
    if trimmed.is_empty() {
        return None;
    }
    let mut clean = String::with_capacity(trimmed.len());
    let mut last_was_space = false;
    for c in trimmed.chars() {
        if c.is_control() {
            return None;
        }
        if c.is_whitespace() {
            if !last_was_space {
                clean.push(' ');
                last_was_space = true;
            }
        } else {
            for lc in c.to_lowercase() {
                clean.push(lc);
            }
            last_was_space = false;
        }
    }
    if (1..=80).contains(&clean.chars().count()) {
        Some(clean)
    } else {
        None
    }
}

fn part_of_speech(letter: &str) -> &str {
    match letter {
        "n" => "noun",
        "v" => "verb",
        "a" => "adjective",
        "r" => "adverb",
        other => other,
    }
}

/// "s" is an adjective that belongs to another one.
fn kind(letter: &str) -> Result<&str> {
    match letter {
        "s" => Ok("a"),
        "n" | "v" | "a" | "r" => Ok(letter),
        _ => Err("The dictionary has an unknown kind of word.".into()),
    }
}

fn synset_number(id: &str) -> Result<i64> {
    id.split('-')
        .next()
        .and_then(|number| number.parse().ok())
        .ok_or_else(|| "The dictionary has an unknown meaning number.".into())
}

/// Text, or an object that has its text beside its source.
fn strings(value: &Value, name: &str) -> Vec<String> {
    value[name]
        .as_array()
        .into_iter()
        .flatten()
        .filter_map(|one| one.as_str().or_else(|| one["text"].as_str()))
        .map(|text| text.trim().replace('\n', " "))
        .filter(|text| !text.is_empty())
        .collect()
}

/// The British way, else one for everywhere, else the first.
fn pick_pronunciation(said: &[(String, Option<String>)]) -> Option<String> {
    let ipa = [Some("GB"), None]
        .iter()
        .find_map(|wanted| {
            said.iter()
                .find(|(_, variety)| variety.as_deref() == *wanted)
        })
        .or(said.first())?
        .0
        .trim_matches(|c: char| c.is_whitespace() || "/[]".contains(c));
    (!ipa.is_empty()).then(|| format!("/{ipa}/"))
}

fn grammar_word(word: &str) -> Option<DictionaryEntry> {
    static WORDS: LazyLock<Vec<Value>> =
        LazyLock::new(|| serde_json::from_str(GRAMMAR_WORDS).unwrap_or_default());
    let bare = word.trim_matches(|c: char| !c.is_alphanumeric());
    let found = [Some(bare), without_contraction(bare)]
        .into_iter()
        .flatten()
        .find_map(|form| WORDS.iter().find(|one| one["word"] == form))?;
    let text = |value: &Value| value.as_str().unwrap_or_default().to_string();
    Some(DictionaryEntry {
        query: word.to_string(),
        headword: text(&found["word"]),
        senses: found["meanings"]
            .as_array()?
            .iter()
            .map(|one| DictionarySense {
                part_of_speech: text(one.get("kind").unwrap_or(&found["kind"])),
                definition: text(&one["text"]),
                examples: vec![text(&one["example"])],
                synonyms: Vec::new(),
                pronunciation: None,
            })
            .collect(),
        pronunciation: None,
    })
}

/// "who's" and "they're" are looked up as "who" and "they".
fn without_contraction(word: &str) -> Option<&str> {
    ["'s", "'re", "'ll", "'ve", "'d", "'m"]
        .iter()
        .find_map(|ending| word.strip_suffix(ending))
        .filter(|base| base.ends_with(char::is_alphanumeric))
}

pub fn candidate_forms(word: &str) -> Vec<String> {
    const RULES: &[(&str, &str)] = &[
        ("s", ""),
        ("ses", "s"),
        ("xes", "x"),
        ("zes", "z"),
        ("ches", "ch"),
        ("shes", "sh"),
        ("men", "man"),
        ("ies", "y"),
        ("es", "e"),
        ("es", ""),
        ("ed", "e"),
        ("ed", ""),
        ("ing", "e"),
        ("ing", ""),
        ("er", ""),
        ("er", "e"),
        ("est", ""),
        ("est", "e"),
    ];
    let mut result: Vec<String> = without_contraction(word)
        .map(String::from)
        .into_iter()
        .collect();
    for (ending, replacement) in RULES {
        if word.len() > ending.len() + 1 && word.ends_with(ending) {
            let base = &word[..word.len() - ending.len()];
            let candidate = format!("{}{}", base, replacement);
            if !result.contains(&candidate) {
                result.push(candidate);
                if result.len() >= 20 {
                    break;
                }
            }
        }
    }
    result
}

pub fn dict_dir(app_data_dir: &Path) -> PathBuf {
    app_data_dir.join("offline-dictionary")
}

pub fn db_path(app_data_dir: &Path) -> PathBuf {
    dict_dir(app_data_dir).join(format!("{}.sqlite", PACK_ID))
}

pub fn is_installed(app_data_dir: &Path) -> bool {
    db_path(app_data_dir).is_file()
}

pub fn info(app_data_dir: &Path) -> Result<Option<DictionaryPackInfo>> {
    let path = db_path(app_data_dir);
    if !path.is_file() {
        return Ok(None);
    }
    let conn = Connection::open_with_flags(
        &path,
        rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY | rusqlite::OpenFlags::SQLITE_OPEN_NO_MUTEX,
    )
    .map_err(error)?;

    let user_version: i32 = conn
        .pragma_query_value(None, "user_version", |row| row.get(0))
        .map_err(error)?;
    if user_version != PACK_VERSION {
        return Ok(None);
    }

    let sha256: String =
        match conn.query_row("SELECT value FROM metadata WHERE key='sha256'", [], |row| {
            row.get(0)
        }) {
            Ok(v) => v,
            Err(_) => return Ok(None),
        };
    if sha256 != PACK_SHA256 {
        return Ok(None);
    }

    let words: u32 = match conn
        .query_row("SELECT value FROM metadata WHERE key='words'", [], |row| {
            row.get::<_, String>(0)
        })
        .map_err(error)?
        .parse()
    {
        Ok(w) => w,
        Err(_) => return Ok(None),
    };

    let bytes = fs::metadata(&path).map(|m| m.len()).unwrap_or(0);

    Ok(Some(DictionaryPackInfo {
        id: PACK_ID.to_string(),
        title: PACK_TITLE.to_string(),
        words,
        bytes,
        source: SOURCE_URL.to_string(),
        license: LICENSE_URL.to_string(),
        credit: CREDIT.to_string(),
    }))
}

/// The dictionary's meanings together with Vern's own list of grammar words, which come first:
/// WordNet has only the element helium for "he".
pub fn lookup(app_data_dir: &Path, input: &str) -> Result<Option<DictionaryEntry>> {
    let Some(word) = normalize_query(input) else {
        return Ok(None);
    };
    let pack = lookup_pack(app_data_dir, &word)?;
    let Some(mut own) = grammar_word(&word) else {
        return Ok(pack);
    };
    if let Some(pack) = pack.filter(|pack| pack.headword == own.headword) {
        own.senses.extend(pack.senses.into_iter().map(|mut sense| {
            sense.pronunciation = sense.pronunciation.or_else(|| pack.pronunciation.clone());
            sense
        }));
    }
    Ok(Some(own))
}

fn lookup_pack(app_data_dir: &Path, word: &str) -> Result<Option<DictionaryEntry>> {
    let path = db_path(app_data_dir);
    if !path.is_file() {
        return Ok(None);
    }
    let conn = Connection::open_with_flags(
        &path,
        rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY | rusqlite::OpenFlags::SQLITE_OPEN_NO_MUTEX,
    )
    .map_err(error)?;

    let bare = word.trim_matches(|c: char| !c.is_alphanumeric());
    let mut forms = vec![word];
    if !bare.is_empty() && bare != word {
        forms.push(bare);
    }
    for form in forms {
        if let Some(entry) = find_lemma(&conn, word, form)? {
            return Ok(Some(entry));
        }
        let mut candidates = conn
            .prepare("SELECT lemma FROM exceptions WHERE form = ?1 ORDER BY rowid LIMIT 16")
            .and_then(|mut stmt| {
                stmt.query_map(params![form], |row| row.get::<_, String>(0))?
                    .collect::<rusqlite::Result<Vec<_>>>()
            })
            .map_err(error)?;
        candidates.extend(candidate_forms(form));
        for candidate in candidates {
            if let Some(entry) = find_lemma(&conn, word, &candidate)? {
                return Ok(Some(entry));
            }
        }
    }
    Ok(None)
}

fn find_lemma(conn: &Connection, word: &str, lemma: &str) -> Result<Option<DictionaryEntry>> {
    let mut said: HashMap<(String, i64), Vec<(String, Option<String>)>> = HashMap::new();
    let mut stmt = conn
        .prepare("SELECT pos, homograph, ipa, variety FROM pronunciations WHERE lemma = ?1 ORDER BY rowid")
        .map_err(error)?;
    let mut rows = stmt.query(params![lemma]).map_err(error)?;
    while let Some(row) = rows.next().map_err(error)? {
        said.entry((row.get(0).map_err(error)?, row.get(1).map_err(error)?))
            .or_default()
            .push((row.get(2).map_err(error)?, row.get(3).map_err(error)?));
    }
    let mut stmt = conn
        .prepare(
            "SELECT s.pos, s.gloss, s.words, s.examples, e.rank FROM entries e \
             JOIN synsets s ON e.pos = s.pos AND e.offset = s.offset \
             WHERE e.lemma = ?1 \
             ORDER BY CASE e.pos WHEN 'n' THEN 0 WHEN 'v' THEN 1 WHEN 'a' THEN 2 ELSE 3 END, e.rank \
             LIMIT 200",
        )
        .map_err(error)?;
    let mut rows = stmt.query(params![lemma]).map_err(error)?;
    let mut found = Vec::new();
    let mut seen: HashMap<(String, i64), usize> = HashMap::new();
    while let Some(row) = rows.next().map_err(error)? {
        let pos: String = row.get(0).map_err(error)?;
        let words: String = row.get(2).map_err(error)?;
        let examples: String = row.get(3).map_err(error)?;
        let way = (pos, row.get::<_, i64>(4).map_err(error)? / RANKS);
        let mut synonyms: Vec<String> = Vec::new();
        for one in words.lines() {
            if synonyms.len() < 12
                && normalize_query(one).as_deref() != Some(lemma)
                && !synonyms.iter().any(|there| there == one)
            {
                synonyms.push(one.to_string());
            }
        }
        let sense = DictionarySense {
            part_of_speech: part_of_speech(&way.0).to_string(),
            definition: row.get(1).map_err(error)?,
            examples: examples.lines().take(4).map(String::from).collect(),
            synonyms,
            pronunciation: said.get(&way).and_then(|ways| pick_pronunciation(ways)),
        };
        let place = seen.entry(way).or_insert(0);
        *place += 1;
        found.push((*place, sense));
    }
    if found.is_empty() {
        return Ok(None);
    }
    // The first meanings of every kind, so that "to lead" is not lost behind a long row of nouns.
    if found.len() > MOST_MEANINGS {
        let mut places: Vec<usize> = found.iter().map(|(place, _)| *place).collect();
        places.sort_unstable();
        let last = places[MOST_MEANINGS - 1];
        found.retain(|(place, _)| *place <= last);
        found.truncate(MOST_MEANINGS);
    }
    let mut senses: Vec<DictionarySense> = found.into_iter().map(|(_, sense)| sense).collect();
    let mut pronunciation = senses[0].pronunciation.clone();
    if senses
        .iter()
        .all(|sense| sense.pronunciation == pronunciation)
    {
        senses
            .iter_mut()
            .for_each(|sense| sense.pronunciation = None);
    } else {
        pronunciation = None;
    }
    Ok(Some(DictionaryEntry {
        query: word.to_string(),
        headword: lemma.to_string(),
        senses,
        pronunciation,
    }))
}

pub fn suggestions(app_data_dir: &Path, input: &str) -> Result<Vec<String>> {
    let word = match normalize_query(input) {
        Some(w) => w,
        None => return Ok(Vec::new()),
    };
    let path = db_path(app_data_dir);
    if !path.is_file() {
        return Ok(Vec::new());
    }
    let conn = Connection::open_with_flags(
        &path,
        rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY | rusqlite::OpenFlags::SQLITE_OPEN_NO_MUTEX,
    )
    .map_err(error)?;

    let escaped = word
        .replace('\\', "\\\\")
        .replace('%', "\\%")
        .replace('_', "\\_");
    let pattern = format!("{}%", escaped);

    let mut stmt = conn
        .prepare(
            "SELECT DISTINCT lemma FROM entries \
             WHERE lemma LIKE ?1 ESCAPE '\\' \
             ORDER BY lemma LIMIT 8",
        )
        .map_err(error)?;

    let rows = stmt
        .query_map(params![pattern], |row| row.get::<_, String>(0))
        .map_err(error)?;

    let mut results = Vec::new();
    for row in rows {
        results.push(row.map_err(error)?);
    }
    Ok(results)
}

pub fn browse(
    app_data_dir: &Path,
    prefix: &str,
    after: Option<&str>,
    page_size: usize,
) -> Result<DictionaryWordPage> {
    let clamped_size = page_size.clamp(1, 100);
    let normalized_prefix = if prefix.trim().is_empty() {
        String::new()
    } else {
        match normalize_query(prefix) {
            Some(p) => p,
            None => {
                return Ok(DictionaryWordPage {
                    words: Vec::new(),
                    has_more: false,
                })
            }
        }
    };

    let normalized_after = match after {
        Some(a) if !a.trim().is_empty() => match normalize_query(a) {
            Some(v) => Some(v),
            None => {
                return Ok(DictionaryWordPage {
                    words: Vec::new(),
                    has_more: false,
                })
            }
        },
        _ => None,
    };

    let path = db_path(app_data_dir);
    if !path.is_file() {
        return Ok(DictionaryWordPage {
            words: Vec::new(),
            has_more: false,
        });
    }

    let conn = Connection::open_with_flags(
        &path,
        rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY | rusqlite::OpenFlags::SQLITE_OPEN_NO_MUTEX,
    )
    .map_err(error)?;

    let limit = (clamped_size + 1) as i64;
    let mut words = Vec::new();

    if normalized_prefix.is_empty() {
        if let Some(cursor) = normalized_after {
            let mut stmt = conn
                .prepare(
                    "SELECT DISTINCT lemma FROM entries \
                     WHERE lemma > ?1 \
                     ORDER BY lemma LIMIT ?2",
                )
                .map_err(error)?;
            let rows = stmt
                .query_map(params![cursor, limit], |row| row.get::<_, String>(0))
                .map_err(error)?;
            for row in rows {
                words.push(row.map_err(error)?);
            }
        } else {
            let mut stmt = conn
                .prepare(
                    "SELECT DISTINCT lemma FROM entries \
                     ORDER BY lemma LIMIT ?1",
                )
                .map_err(error)?;
            let rows = stmt
                .query_map(params![limit], |row| row.get::<_, String>(0))
                .map_err(error)?;
            for row in rows {
                words.push(row.map_err(error)?);
            }
        }
    } else {
        let escaped = normalized_prefix
            .replace('\\', "\\\\")
            .replace('%', "\\%")
            .replace('_', "\\_");
        let pattern = format!("{}%", escaped);
        if let Some(cursor) = normalized_after {
            let mut stmt = conn
                .prepare(
                    "SELECT DISTINCT lemma FROM entries \
                     WHERE lemma LIKE ?1 ESCAPE '\\' AND lemma > ?2 \
                     ORDER BY lemma LIMIT ?3",
                )
                .map_err(error)?;
            let rows = stmt
                .query_map(params![pattern, cursor, limit], |row| {
                    row.get::<_, String>(0)
                })
                .map_err(error)?;
            for row in rows {
                words.push(row.map_err(error)?);
            }
        } else {
            let mut stmt = conn
                .prepare(
                    "SELECT DISTINCT lemma FROM entries \
                     WHERE lemma LIKE ?1 ESCAPE '\\' \
                     ORDER BY lemma LIMIT ?2",
                )
                .map_err(error)?;
            let rows = stmt
                .query_map(params![pattern, limit], |row| row.get::<_, String>(0))
                .map_err(error)?;
            for row in rows {
                words.push(row.map_err(error)?);
            }
        }
    }

    let has_more = words.len() > clamped_size;
    if has_more {
        words.truncate(clamped_size);
    }

    Ok(DictionaryWordPage { words, has_more })
}

pub fn remove(app_data_dir: &Path) -> Result<()> {
    let path = db_path(app_data_dir);
    if path.exists() {
        fs::remove_file(&path).map_err(error)?;
    }
    clear_interrupted(app_data_dir)?;
    Ok(())
}

pub fn clear_interrupted(app_data_dir: &Path) -> Result<()> {
    let root = dict_dir(app_data_dir);
    if root.is_dir() {
        if let Ok(entries) = fs::read_dir(&root) {
            for entry in entries.flatten() {
                let name = entry.file_name().to_string_lossy().to_string();
                if name.starts_with("staging-") || name.starts_with("download-") {
                    let _ = if entry.path().is_dir() {
                        fs::remove_dir_all(entry.path())
                    } else {
                        fs::remove_file(entry.path())
                    };
                }
            }
        }
    }
    Ok(())
}

/// Makes the database from the archive and closes it.
fn build(
    target: &Path,
    archive_file: &Path,
    check_cancelled: &impl Fn() -> Result<()>,
    on_progress: &impl Fn(u32),
) -> Result<()> {
    let mut conn = Connection::open(target).map_err(error)?;
    conn.execute_batch(
        "PRAGMA synchronous = OFF; \
         PRAGMA journal_mode = MEMORY; \
         CREATE TABLE synsets(pos TEXT NOT NULL, offset INTEGER NOT NULL, gloss TEXT NOT NULL, words TEXT NOT NULL, examples TEXT NOT NULL, PRIMARY KEY(pos, offset)); \
         CREATE TABLE entries(lemma TEXT COLLATE NOCASE NOT NULL, pos TEXT NOT NULL, rank INTEGER NOT NULL, offset INTEGER NOT NULL); \
         CREATE TABLE exceptions(form TEXT NOT NULL, lemma TEXT NOT NULL); \
         CREATE TABLE pronunciations(lemma TEXT COLLATE NOCASE NOT NULL, pos TEXT NOT NULL, homograph INTEGER NOT NULL, ipa TEXT NOT NULL, variety TEXT); \
         CREATE TABLE metadata(key TEXT PRIMARY KEY, value TEXT NOT NULL);",
    )
    .map_err(error)?;

    let mut zip = ZipArchive::new(File::open(archive_file).map_err(error)?).map_err(error)?;
    let mut total = 0;
    if zip.len() > 120 {
        return Err("The dictionary package is not as expected.".into());
    }
    for at in 0..zip.len() {
        let size = zip.by_index(at).map_err(error)?.size();
        total += size;
        if size > MAX_FILE || total > 60 * 1024 * 1024 {
            return Err("The dictionary package is too large.".into());
        }
    }
    let tx = conn.transaction().map_err(error)?;
    let mut done = 0;
    // One file at a time, so that the whole dictionary is never in memory.
    for at in 0..zip.len() {
        check_cancelled()?;
        let file = zip.by_index(at).map_err(error)?;
        let name = file
            .name()
            .map_err(error)?
            .rsplit('/')
            .next()
            .unwrap_or_default()
            .to_string();
        done += file.size();
        if !name.ends_with(".json") || name == "frames.json" {
            continue;
        }
        let root: Map<String, Value> =
            serde_json::from_reader(BufReader::new(file.take(MAX_FILE))).map_err(error)?;
        if name.starts_with("entries-") {
            add_entries(&tx, &root)?;
        } else {
            add_synsets(&tx, &root)?;
        }
        on_progress((done * 95 / total.max(1)) as u32);
    }
    tx.execute_batch(
        "CREATE INDEX entry_lemma ON entries(lemma); \
         CREATE INDEX exception_form ON exceptions(form); \
         CREATE INDEX pronunciation_lemma ON pronunciations(lemma);",
    )
    .map_err(error)?;
    let missing: bool = tx
        .query_row(
            "SELECT EXISTS(SELECT 1 FROM entries e LEFT JOIN synsets s ON e.pos = s.pos AND e.offset = s.offset WHERE s.offset IS NULL)",
            [],
            |row| row.get(0),
        )
        .map_err(error)?;
    let words: u32 = tx
        .query_row("SELECT COUNT(DISTINCT lemma) FROM entries", [], |row| {
            row.get(0)
        })
        .map_err(error)?;
    if missing || !(100_000..=250_000).contains(&words) {
        return Err("The dictionary is not complete.".into());
    }
    for (key, value) in [
        ("sha256", PACK_SHA256),
        ("words", &words.to_string()),
        ("source", SOURCE_URL),
        ("credit", CREDIT),
        ("license", LICENSE_URL),
    ] {
        tx.execute("INSERT INTO metadata VALUES(?1, ?2)", params![key, value])
            .map_err(error)?;
    }
    tx.pragma_update(None, "user_version", PACK_VERSION)
        .map_err(error)?;
    tx.commit().map_err(error)?;
    conn.close().map_err(|(_, reason)| error(reason))
}

fn add_synsets(tx: &Transaction, root: &Map<String, Value>) -> Result<()> {
    let mut insert = tx
        .prepare_cached("INSERT INTO synsets VALUES(?1, ?2, ?3, ?4, ?5)")
        .map_err(error)?;
    for (id, synset) in root {
        let definition = strings(synset, "definition").join("; ");
        let words = strings(synset, "members");
        if definition.is_empty() || words.is_empty() {
            return Err("A dictionary meaning is empty.".into());
        }
        let pos = kind(id.rsplit('-').next().unwrap_or_default())?;
        insert
            .execute(params![
                pos,
                synset_number(id)?,
                definition,
                words.join("\n"),
                strings(synset, "example").join("\n")
            ])
            .map_err(error)?;
    }
    Ok(())
}

fn add_entries(tx: &Transaction, root: &Map<String, Value>) -> Result<()> {
    let mut entry = tx
        .prepare_cached("INSERT INTO entries VALUES(?1, ?2, ?3, ?4)")
        .map_err(error)?;
    let mut exception = tx
        .prepare_cached("INSERT INTO exceptions VALUES(?1, ?2)")
        .map_err(error)?;
    let mut said = tx
        .prepare_cached("INSERT INTO pronunciations VALUES(?1, ?2, ?3, ?4, ?5)")
        .map_err(error)?;
    // "He" the element and "he" the letter are one word here: the small one first.
    let mut spellings: Vec<&String> = root.keys().collect();
    spellings.sort_by_key(|word| (word.chars().any(char::is_uppercase), *word));
    let mut seen: HashMap<String, i64> = HashMap::new();
    for spelling in spellings {
        let lemma = normalize_query(spelling).ok_or("The dictionary has an invalid word.")?;
        let nth = seen
            .entry(lemma.clone())
            .and_modify(|n| *n += 1)
            .or_insert(0);
        for (key, one) in root[spelling].as_object().into_iter().flatten() {
            let synsets: Vec<&str> = one["sense"]
                .as_array()
                .into_iter()
                .flatten()
                .filter_map(|sense| sense["synset"].as_str())
                .collect();
            if synsets.is_empty() {
                continue;
            }
            let (letter, number) = key.split_once('-').unwrap_or((key, "0"));
            let pos = kind(letter)?;
            let homograph = *nth * 10 + number.parse::<i64>().map_err(error)?;
            for (rank, id) in synsets.iter().enumerate() {
                entry
                    .execute(params![
                        lemma,
                        pos,
                        homograph * RANKS + rank as i64,
                        synset_number(id)?
                    ])
                    .map_err(error)?;
            }
            for form in strings(one, "form") {
                if let Some(form) = normalize_query(&form) {
                    exception.execute(params![form, lemma]).map_err(error)?;
                }
            }
            for way in one["pronunciation"].as_array().into_iter().flatten() {
                if let Some(ipa) = way["value"].as_str() {
                    said.execute(params![lemma, pos, homograph, ipa, way["variety"].as_str()])
                        .map_err(error)?;
                }
            }
        }
    }
    Ok(())
}

pub fn install_from_zip(
    app_data_dir: &Path,
    archive_file: &Path,
    check_cancelled: impl Fn() -> Result<()>,
    on_progress: impl Fn(u32),
) -> Result<DictionaryPackInfo> {
    let mut file = File::open(archive_file).map_err(error)?;
    let mut hasher = Sha256::new();
    let mut buffer = [0u8; 65536];
    let mut read_bytes: u64 = 0;
    loop {
        check_cancelled()?;
        let count = file.read(&mut buffer).map_err(error)?;
        if count == 0 {
            break;
        }
        hasher.update(&buffer[..count]);
        read_bytes += count as u64;
    }
    if read_bytes != DOWNLOAD_BYTES {
        return Err("Dictionary download size is invalid.".into());
    }
    let calculated_sha = hex_digest(hasher.finalize());
    if calculated_sha != PACK_SHA256 {
        return Err("Dictionary download verification failed (checksum mismatch).".into());
    }

    let root = dict_dir(app_data_dir);
    // Leftovers are cleared before the download starts: here that would delete the archive itself.
    fs::create_dir_all(&root).map_err(error)?;

    let staging_dir = root.join(format!("staging-{}", uuid::Uuid::new_v4()));
    fs::create_dir_all(&staging_dir).map_err(error)?;
    let built_db_path = staging_dir.join("dictionary.sqlite");

    let install_res = (|| -> Result<DictionaryPackInfo> {
        build(&built_db_path, archive_file, &check_cancelled, &on_progress)?;
        check_cancelled()?;
        // Windows does not move a file that is still open, so `build` has closed the database.
        fs::rename(&built_db_path, db_path(app_data_dir)).map_err(error)?;
        on_progress(100);
        info(app_data_dir)?.ok_or_else(|| "Dictionary verification failed after install.".into())
    })();

    let _ = fs::remove_dir_all(&staging_dir);
    install_res
}

pub struct DictionaryManager {
    app_data_dir: PathBuf,
    active_download: Mutex<Option<Arc<AtomicBool>>>,
    download_state: Mutex<DictionaryDownloadState>,
}

impl DictionaryManager {
    pub fn new(app_data_dir: PathBuf) -> Self {
        Self {
            app_data_dir,
            active_download: Mutex::new(None),
            download_state: Mutex::new(DictionaryDownloadState {
                is_downloading: false,
                progress: 0,
                error: None,
            }),
        }
    }

    pub fn status(&self) -> Result<(Option<DictionaryPackInfo>, DictionaryDownloadState)> {
        let pack_info = info(&self.app_data_dir)?;
        let state = self.download_state.lock().map_err(error)?.clone();
        Ok((pack_info, state))
    }

    pub fn lookup(&self, input: &str) -> Result<Option<DictionaryEntry>> {
        lookup(&self.app_data_dir, input)
    }

    pub fn suggestions(&self, input: &str) -> Result<Vec<String>> {
        suggestions(&self.app_data_dir, input)
    }

    pub fn browse(
        &self,
        prefix: &str,
        after: Option<&str>,
        page_size: usize,
    ) -> Result<DictionaryWordPage> {
        browse(&self.app_data_dir, prefix, after, page_size)
    }

    pub fn remove(&self) -> Result<()> {
        self.cancel_download()?;
        remove(&self.app_data_dir)
    }

    pub fn cancel_download(&self) -> Result<()> {
        let mut active = self.active_download.lock().map_err(error)?;
        if let Some(flag) = active.take() {
            flag.store(true, Ordering::SeqCst);
        }
        let mut state = self.download_state.lock().map_err(error)?;
        state.is_downloading = false;
        state.progress = 0;
        state.error = Some("Download cancelled.".to_string());
        clear_interrupted(&self.app_data_dir)?;
        Ok(())
    }

    pub fn start_download(self: &Arc<Self>) -> Result<()> {
        let mut active = self.active_download.lock().map_err(error)?;
        if active.is_some() {
            return Err("A dictionary download is already in progress.".into());
        }
        let cancelled = Arc::new(AtomicBool::new(false));
        *active = Some(cancelled.clone());

        {
            let mut state = self.download_state.lock().map_err(error)?;
            state.is_downloading = true;
            state.progress = 0;
            state.error = None;
        }

        let mgr = self.clone();
        std::thread::spawn(move || {
            let res = mgr.execute_download(cancelled);
            let mut active = match mgr.active_download.lock() {
                Ok(a) => a,
                Err(_) => return,
            };
            *active = None;
            if let Ok(mut state) = mgr.download_state.lock() {
                state.is_downloading = false;
                match res {
                    Ok(_) => {
                        state.progress = 100;
                        state.error = None;
                    }
                    Err(e) => {
                        state.error = Some(e.to_string());
                    }
                }
            }
        });

        Ok(())
    }

    fn execute_download(&self, cancelled: Arc<AtomicBool>) -> Result<DictionaryPackInfo> {
        let root = dict_dir(&self.app_data_dir);
        fs::create_dir_all(&root).map_err(error)?;
        clear_interrupted(&self.app_data_dir)?;

        let temp_download = root.join(format!("download-{}.zip", uuid::Uuid::new_v4()));

        let download_res = (|| -> Result<DictionaryPackInfo> {
            let _ = rustls::crypto::ring::default_provider().install_default();
            let client = reqwest::blocking::Client::builder()
                .connect_timeout(Duration::from_secs(15))
                .timeout(Duration::from_secs(180))
                .user_agent("Vern-Desktop/0.2 (dictionary)")
                .build()
                .map_err(error)?;

            let mut response = client
                .get(PACK_URL)
                .send()
                .and_then(|r| r.error_for_status())
                .map_err(error)?;

            let mut out = File::create(&temp_download).map_err(error)?;
            let mut downloaded: u64 = 0;
            let mut buffer = [0u8; 32768];

            loop {
                if cancelled.load(Ordering::SeqCst) {
                    return Err("Dictionary download was cancelled.".into());
                }
                let count = response.read(&mut buffer).map_err(error)?;
                if count == 0 {
                    break;
                }
                std::io::Write::write_all(&mut out, &buffer[..count]).map_err(error)?;
                downloaded += count as u64;

                let pct = if DOWNLOAD_BYTES > 0 {
                    ((downloaded as f64 / DOWNLOAD_BYTES as f64) * 40.0) as u32
                } else {
                    10
                };
                if let Ok(mut state) = self.download_state.lock() {
                    state.progress = pct.min(40);
                }
            }

            if downloaded != DOWNLOAD_BYTES {
                return Err("Downloaded archive size does not match expected size.".into());
            }

            let check_cancelled = || {
                if cancelled.load(Ordering::SeqCst) {
                    Err("Dictionary install cancelled.".into())
                } else {
                    Ok(())
                }
            };

            let mgr = self;
            let on_progress = |step_pct: u32| {
                // Mapping 40..100
                let total_pct = 40 + (step_pct * 60 / 100);
                if let Ok(mut state) = mgr.download_state.lock() {
                    state.progress = total_pct.min(100);
                }
            };

            install_from_zip(
                &self.app_data_dir,
                &temp_download,
                check_cancelled,
                on_progress,
            )
        })();

        let _ = fs::remove_file(&temp_download);
        download_res
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn query_normalization_handles_punctuation_and_whitespace() {
        assert_eq!(normalize_query("  Word  "), Some("word".to_string()));
        assert_eq!(normalize_query("it’s"), Some("it's".to_string()));
        assert_eq!(normalize_query("ice_cream"), Some("ice cream".to_string()));
        assert_eq!(normalize_query(""), None);
        assert_eq!(normalize_query("   "), None);
    }

    #[test]
    fn json_files_become_words_with_their_meanings() {
        let dir = std::env::temp_dir().join(format!("vern-dictionary-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(dict_dir(&dir)).unwrap();
        let mut conn = Connection::open(db_path(&dir)).unwrap();
        conn.execute_batch(
            "CREATE TABLE synsets(pos, offset, gloss, words, examples); CREATE TABLE entries(lemma TEXT COLLATE NOCASE, pos, rank, offset); \
             CREATE TABLE exceptions(form, lemma); CREATE TABLE pronunciations(lemma TEXT COLLATE NOCASE, pos, homograph, ipa, variety);",
        )
        .unwrap();
        let tx = conn.transaction().unwrap();
        let read = |text: &str| serde_json::from_str::<Map<String, Value>>(text).unwrap();
        add_synsets(&tx, &read(r#"{"00000001-n":{"definition":["a town of size"],"example":[{"text":"a big city"}],"members":["city","metropolis"]}}"#)).unwrap();
        add_entries(&tx, &read(r#"{"city":{"n":{"form":["citys"],"pronunciation":[{"value":"ˈsɪti"}],"sense":[{"synset":"00000001-n"}]}}}"#)).unwrap();
        tx.commit().unwrap();
        drop(conn);
        for word in ["City", "cities", "citys", "city's"] {
            let entry = lookup(&dir, word).unwrap().expect(word);
            assert_eq!(entry.headword, "city");
            assert_eq!(entry.pronunciation.as_deref(), Some("/ˈsɪti/"));
            assert_eq!(entry.senses[0].examples, ["a big city"]);
            assert_eq!(entry.senses[0].synonyms, ["metropolis"]);
        }
        assert_eq!(
            lookup(&dir, "the").unwrap().unwrap().senses[0].part_of_speech,
            "determiner"
        );
        fs::remove_dir_all(&dir).unwrap();
    }

    #[test]
    fn candidate_forms_generates_standard_inflections() {
        let forms = candidate_forms("boxes");
        assert!(forms.contains(&"box".to_string()));

        let forms = candidate_forms("running");
        assert!(forms.contains(&"runn".to_string()) || forms.contains(&"runne".to_string()));

        let forms = candidate_forms("cities");
        assert!(forms.contains(&"city".to_string()));
    }
}
