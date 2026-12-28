//! The phone reaches this PC over the same Wi-Fi or its own hotspot. Everything after the greeting is sealed with a key
//! that only the two devices have; the PC never reaches out by itself.
use crate::{
    storage::{error, hex_digest, now, Result},
    sync::Items,
    AppState,
};
use base64::{engine::general_purpose::STANDARD, Engine};
use ring::{
    aead::{Aad, LessSafeKey, Nonce, UnboundKey, AES_256_GCM},
    hmac, pbkdf2,
    rand::{SecureRandom, SystemRandom},
};
use serde::Serialize;
use serde_json::{json, Value};
use std::{
    collections::BTreeSet,
    io::{Read, Write},
    net::{IpAddr, Ipv4Addr, SocketAddr, TcpListener, TcpStream, UdpSocket},
    sync::{
        atomic::{AtomicBool, AtomicU16, Ordering},
        Arc, Mutex,
    },
    time::Duration,
};
use tauri::Emitter;

pub const PORT: u16 = 47823;
const HELLO: &[u8; 5] = b"VERN1";
const PIECE: usize = 1024 * 1024;
/// A book file, or the list of a very large library.
const LARGEST: usize = 96 * 1024 * 1024;
const CODE_LIFE: u64 = 10 * 60_000;
const TRIES: u32 = 8;
// No 0/O, 1/I/L or U: the code can also be typed.
const SIGNS: &[u8; 30] = b"ABCDEFGHJKMNPQRSTVWXYZ23456789";

struct Pairing {
    code: String,
    until: u64,
    wrong: u32,
}
#[derive(Default)]
pub struct Link {
    running: AtomicBool,
    port: AtomicU16,
    pairing: Mutex<Option<Pairing>>,
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PairingCode {
    pub code: String,
    pub until: u64,
    /// Rows of the QR picture, 1 is dark.
    pub picture: Vec<String>,
}

fn random<const N: usize>() -> Result<[u8; N]> {
    let mut bytes = [0; N];
    SystemRandom::new().fill(&mut bytes).map_err(|_| "No random numbers.")?;
    Ok(bytes)
}
fn code_key(code: &str) -> [u8; 32] {
    let mut key = [0; 32];
    let rounds = std::num::NonZeroU32::new(200_000).unwrap_or(std::num::NonZeroU32::MIN);
    pbkdf2::derive(pbkdf2::PBKDF2_HMAC_SHA256, rounds, b"vern pairing", code.as_bytes(), &mut key);
    key
}
fn direction(key: &[u8], way: &[u8], theirs: &[u8], ours: &[u8]) -> Result<LessSafeKey> {
    let mut context = hmac::Context::with_key(&hmac::Key::new(hmac::HMAC_SHA256, key));
    context.update(way);
    context.update(theirs);
    context.update(ours);
    Ok(LessSafeKey::new(UnboundKey::new(&AES_256_GCM, context.sign().as_ref()).map_err(|_| "No key.")?))
}
fn nonce(count: u64) -> Nonce {
    let mut bytes = [0; 12];
    bytes[4..].copy_from_slice(&count.to_be_bytes());
    Nonce::assume_unique_for_key(bytes)
}
/// One sealed conversation. Each piece is numbered and says whether it is the last, so none can be left out or repeated.
struct Sealed<S> {
    stream: S,
    incoming: LessSafeKey,
    outgoing: LessSafeKey,
    received: u64,
    sent: u64,
}
impl<S: Read + Write> Sealed<S> {
    fn receive(&mut self) -> Result<(Value, Vec<u8>)> {
        let mut message = Vec::new();
        loop {
            let mut head = [0; 5];
            self.stream.read_exact(&mut head).map_err(error)?;
            let size = u32::from_be_bytes([head[0], head[1], head[2], head[3]]) as usize;
            if size > PIECE + 16 || message.len() + size > LARGEST {
                return Err("Too large.".into());
            }
            let mut piece = vec![0; size];
            self.stream.read_exact(&mut piece).map_err(error)?;
            let plain = self.incoming.open_in_place(nonce(self.received), Aad::from([head[4]]), &mut piece).map_err(|_| "wrong key")?;
            self.received += 1;
            message.extend_from_slice(plain);
            if head[4] == 1 {
                break;
            }
        }
        let size = message.get(..4).map(|b| u32::from_be_bytes([b[0], b[1], b[2], b[3]]) as usize).ok_or("Empty message.")?;
        let head = message.get(4..size.saturating_add(4)).ok_or("Broken message.")?;
        let head = serde_json::from_slice(head).map_err(error)?;
        message.drain(..4 + size);
        Ok((head, message))
    }
    fn send(&mut self, head: &Value, body: &[u8]) -> Result<()> {
        let head = serde_json::to_vec(head).map_err(error)?;
        let mut message = Vec::with_capacity(4 + head.len() + body.len());
        message.extend_from_slice(&(head.len() as u32).to_be_bytes());
        message.extend_from_slice(&head);
        message.extend_from_slice(body);
        let pieces = message.chunks(PIECE).count();
        for (at, piece) in message.chunks(PIECE).enumerate() {
            let last = u8::from(at + 1 == pieces);
            let mut piece = piece.to_vec();
            self.outgoing.seal_in_place_append_tag(nonce(self.sent), Aad::from([last]), &mut piece).map_err(|_| "Could not seal.")?;
            self.sent += 1;
            self.stream.write_all(&(piece.len() as u32).to_be_bytes()).map_err(error)?;
            self.stream.write_all(&[last]).map_err(error)?;
            self.stream.write_all(&piece).map_err(error)?;
        }
        self.stream.flush().map_err(error)
    }
}

/// The addresses at which a device on the same network can find this PC.
fn addresses() -> Vec<String> {
    let mut all: Vec<String> = Vec::new();
    // No packet is sent: this only asks Windows which address it would use for each kind of network.
    for target in ["192.168.0.1:9", "192.168.43.1:9", "192.168.137.1:9", "172.20.10.1:9", "10.0.0.1:9", "8.8.8.8:9"] {
        let found = UdpSocket::bind("0.0.0.0:0").and_then(|s| s.connect(target).and_then(|()| s.local_addr()));
        if let Ok(SocketAddr::V4(address)) = found {
            let ip = *address.ip();
            if (ip.is_private() || ip.is_link_local()) && !all.contains(&ip.to_string()) {
                all.push(ip.to_string());
            }
        }
    }
    all
}
fn pc_name() -> String {
    std::env::var("COMPUTERNAME").ok().filter(|n| !n.is_empty()).unwrap_or("PC".into())
}
fn is_near(ip: IpAddr) -> bool {
    let near = |ip: Ipv4Addr| ip.is_private() || ip.is_link_local() || ip.is_loopback();
    match ip {
        IpAddr::V4(ip) => near(ip),
        IpAddr::V6(ip) => ip.to_ipv4_mapped().is_some_and(near),
    }
}

impl Link {
    /// Listens from now on. Called when a phone is paired or being paired, so others never see a firewall question.
    pub(crate) fn start(state: &Arc<AppState>, app: &tauri::AppHandle) -> Result<()> {
        if state.link.running.swap(true, Ordering::SeqCst) {
            return Ok(());
        }
        let listener = TcpListener::bind((Ipv4Addr::UNSPECIFIED, PORT)).or_else(|_| TcpListener::bind((Ipv4Addr::UNSPECIFIED, 0)));
        let listener = match listener {
            Ok(listener) => listener,
            Err(reason) => {
                state.link.running.store(false, Ordering::SeqCst);
                return Err(error(reason));
            }
        };
        let port = listener.local_addr().map_err(error)?.port();
        state.link.port.store(port, Ordering::SeqCst);
        // Answers "is Vern here?" of a phone, so a new address of this PC is no problem.
        if let Ok(socket) = UdpSocket::bind((Ipv4Addr::UNSPECIFIED, PORT)) {
            std::thread::spawn(move || {
                let mut question = [0; 64];
                loop {
                    match socket.recv_from(&mut question) {
                        Ok((5, from)) if &question[..5] == HELLO && is_near(from.ip()) => {
                            let _ = socket.send_to(&[&HELLO[..], &port.to_be_bytes()].concat(), from);
                        }
                        Ok(_) => {}
                        Err(_) => std::thread::sleep(Duration::from_millis(200)),
                    }
                }
            });
        }
        let (state, app) = (state.clone(), app.clone());
        // One after another: two phones never join at the same moment.
        std::thread::spawn(move || {
            for stream in listener.incoming() {
                let Ok(stream) = stream else {
                    std::thread::sleep(Duration::from_millis(200));
                    continue;
                };
                if stream.peer_addr().is_ok_and(|from| is_near(from.ip())) {
                    let _ = answer(&state, &|what| {
                        let _ = app.emit("sync", what);
                    }, stream);
                }
            }
        });
        Ok(())
    }
    pub(crate) fn pair(state: &Arc<AppState>, app: &tauri::AppHandle) -> Result<PairingCode> {
        Self::start(state, app)?;
        // 30 signs, 12 of them: about 59 bits, behind 200,000 rounds.
        let mut code = String::new();
        while code.len() < 12 {
            for byte in random::<32>()? {
                if usize::from(byte) < SIGNS.len() * 8 && code.len() < 12 {
                    code.push(SIGNS[usize::from(byte) % SIGNS.len()] as char);
                }
            }
        }
        let until = now() + CODE_LIFE;
        *state.link.pairing.lock().map_err(error)? = Some(Pairing { code: code.clone(), until, wrong: 0 });
        let port = state.link.port.load(Ordering::SeqCst);
        let content = format!("VERN1 {code} {port} {}", addresses().join(","));
        let picture = qrcode::QrCode::new(content).map_err(error)?;
        let width = picture.width();
        let dark: Vec<char> = picture.to_colors().into_iter().map(|c| if c == qrcode::Color::Dark { '1' } else { '0' }).collect();
        Ok(PairingCode { code, until, picture: dark.chunks(width).map(|row| row.iter().collect()).collect() })
    }
    pub(crate) fn stop_pairing(&self) -> Result<()> {
        *self.pairing.lock().map_err(error)? = None;
        Ok(())
    }
}

fn answer(state: &AppState, tell: &dyn Fn(&str), mut stream: TcpStream) -> Result<()> {
    stream.set_read_timeout(Some(Duration::from_secs(20))).map_err(error)?;
    stream.set_write_timeout(Some(Duration::from_secs(20))).map_err(error)?;
    stream.set_nodelay(true).map_err(error)?;
    // Greeting: VERN1, 16 bytes of the phone's name here (zeros while pairing), 32 random bytes.
    let mut hello = [0; 53];
    stream.read_exact(&mut hello).map_err(error)?;
    if &hello[..5] != HELLO {
        return Err("Not Vern.".into());
    }
    let pairing = hello[5..21].iter().all(|b| *b == 0);
    let device = hex_digest(&hello[5..21]);
    let key = if pairing {
        let mut open = state.link.pairing.lock().map_err(error)?;
        if open.as_ref().is_some_and(|p| p.until < now() || p.wrong >= TRIES) {
            *open = None;
        }
        open.as_ref().map(|p| code_key(&p.code).to_vec())
    } else {
        state.db.lock().map_err(error)?.sync_device_key(&device)?
    };
    let Some(key) = key else {
        // The phone was removed here, or no code is open: say so in the clear, there is nothing secret in it.
        stream.write_all(b"GONE!").map_err(error)?;
        return Ok(());
    };
    let ours = random::<32>()?;
    stream.write_all(&[&HELLO[..], &ours].concat()).map_err(error)?;
    let mut line = Sealed {
        incoming: direction(&key, b"phone", &hello[21..], &ours)?,
        outgoing: direction(&key, b"pc", &hello[21..], &ours)?,
        stream,
        received: 0,
        sent: 0,
    };
    if !pairing {
        // The phone reads through its library between two questions; the first time that takes a while.
        line.stream.set_read_timeout(Some(Duration::from_secs(180))).map_err(error)?;
    }
    loop {
        let (head, body) = match line.receive() {
            Ok(message) => message,
            Err(reason) => {
                if pairing && reason == "wrong key" {
                    if let Some(open) = state.link.pairing.lock().map_err(error)?.as_mut() {
                        open.wrong += 1;
                    }
                }
                return Ok(());
            }
        };
        if pairing {
            return pair_phone(state, tell, &mut line, &head);
        }
        let result = serve(state, tell, &device, &head, body);
        let (head, body) = result.unwrap_or_else(|reason| (json!({"error":reason}), Vec::new()));
        line.send(&head, &body)?;
    }
}
fn pair_phone(state: &AppState, tell: &dyn Fn(&str), line: &mut Sealed<TcpStream>, head: &Value) -> Result<()> {
    // The code works once.
    if state.link.pairing.lock().map_err(error)?.take().is_none() {
        return Ok(());
    }
    let (id, key) = (random::<16>()?, random::<32>()?);
    let id = hex_digest(id);
    let name = head["name"].as_str().filter(|n| !n.trim().is_empty()).unwrap_or("Phone");
    state.db.lock().map_err(error)?.add_sync_device(&id, name, &key)?;
    line.send(&json!({"id":id,"key":STANDARD.encode(key),"name":pc_name()}), &[])?;
    tell("paired");
    Ok(())
}
fn serve(state: &AppState, tell: &dyn Fn(&str), device: &str, head: &Value, body: Vec<u8>) -> Result<(Value, Vec<u8>)> {
    let key = head["key"].as_str().unwrap_or("");
    let mut db = state.db.lock().map_err(error)?;
    // Removed on this PC while the line was open.
    let Some(known) = db.sync_devices()?.into_iter().find(|one| one.id == device) else {
        return Err("removed".into());
    };
    match head["op"].as_str().unwrap_or("") {
        "state" => {
            let state = db.sync_state()?;
            let body = serde_json::to_vec(&state.items).map_err(error)?;
            Ok((json!({"revision":state.revision,"here":state.here,"wanted":state.wanted,"name":pc_name(),"first":known.last_at.is_none()}), body))
        }
        "apply" => {
            let items: Items = serde_json::from_slice(&body).map_err(error)?;
            let here: BTreeSet<String> = serde_json::from_value(head["here"].clone()).map_err(error)?;
            if known.last_at.is_none() {
                crate::transfer::run_auto_backup(&db, &state.data_dir)?;
            }
            let covers = db.sync_apply(head["revision"].as_str().unwrap_or(""), items, here)?;
            db.sync_device_seen(device)?;
            drop(db);
            tell("joined");
            Ok((json!({"covers":covers}), Vec::new()))
        }
        "cover" => Ok((json!({}), db.shared_cover(key)?.unwrap_or_default().into_bytes())),
        "take-cover" => {
            db.save_sync_cover(key, std::str::from_utf8(&body).map_err(error)?)?;
            Ok((json!({}), Vec::new()))
        }
        "book" => {
            let (name, bytes) = db.shared_book(key)?;
            Ok((json!({"name":name}), bytes))
        }
        "take-book" => {
            db.keep_arrived(key, head["name"].as_str().unwrap_or(""), &body)?;
            drop(db);
            tell("book");
            Ok((json!({}), Vec::new()))
        }
        "done" => {
            drop(db);
            tell("done");
            Ok((json!({}), Vec::new()))
        }
        "leave" => {
            db.remove_sync_device(device)?;
            drop(db);
            tell("left");
            Ok((json!({}), Vec::new()))
        }
        _ => Err("Not known here. Is Vern on this PC older?".into()),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Cursor;
    fn line(key: &[u8], bytes: Vec<u8>, phone: bool) -> Sealed<Cursor<Vec<u8>>> {
        let (a, b): (&[u8], &[u8]) = if phone { (b"pc", b"phone") } else { (b"phone", b"pc") };
        Sealed { stream: Cursor::new(bytes), incoming: direction(key, a, &[1; 32], &[2; 32]).unwrap(), outgoing: direction(key, b, &[1; 32], &[2; 32]).unwrap(), received: 0, sent: 0 }
    }
    #[test]
    fn a_message_opens_only_with_its_key_and_only_whole() {
        let mut phone = line(&[7; 32], Vec::new(), true);
        let body = vec![5; PIECE + 10];
        phone.send(&json!({"op":"state"}), &body).unwrap();
        let sent = phone.stream.into_inner();
        let (head, got) = line(&[7; 32], sent.clone(), false).receive().unwrap();
        assert_eq!((head["op"].as_str(), got), (Some("state"), body));
        assert_eq!(line(&[8; 32], sent.clone(), false).receive().unwrap_err(), "wrong key");
        let mut turned = sent.clone();
        turned[4] = 1;
        assert!(line(&[7; 32], turned, false).receive().is_err());
        assert!(line(&[7; 32], sent[..PIECE].to_vec(), false).receive().is_err());
    }
    /// The PC half of a test run by hand: serves the library in VERN_SYNC_TRY to Vern for Android on this computer (docs/vern-sync.md).
    #[test]
    #[ignore = "needs the Android test at the other end"]
    fn answers_the_android_test() {
        let _ = rustls::crypto::ring::default_provider().install_default();
        let root = std::path::PathBuf::from(std::env::var("VERN_SYNC_TRY").unwrap());
        std::fs::create_dir_all(&root).unwrap();
        let mut db = crate::storage::Storage::open(&root.join("vern.sqlite3")).unwrap();
        for (title, chunks, position) in [("Shared", vec!["We left early.", "The road was long. It was hot.", "Then we came home."], 2), ("Only on the PC", vec!["One two three.", "Four five six."], 1)] {
            let text = chunks.join(" ");
            let book = db.import_source(crate::storage::Book {
                id: String::new(), title: title.into(), author: String::new(), format: "TXT".into(), chunks: chunks.into_iter().map(String::from).collect(), position: 0,
                favorite: false, collection: String::new(), text_available: true, updated_at: 0, cover: None,
            }, format!("{title}.txt"), text.into_bytes(), vec![0], true).unwrap();
            db.progress(&book.id, position).unwrap();
        }
        let state = AppState::new(root, db).unwrap();
        *state.link.pairing.lock().unwrap() = Some(Pairing { code: "ABCDEFGH2345".into(), until: u64::MAX, wrong: 0 });
        let listener = TcpListener::bind("127.0.0.1:47899").unwrap();
        for stream in listener.incoming() {
            let told = Mutex::new(Vec::new());
            let end = answer(&state, &|what| told.lock().unwrap().push(what.to_string()), stream.unwrap());
            println!("{:?} {end:?}", told.lock().unwrap());
            if told.lock().unwrap().iter().any(|one| one == "left") {
                break;
            }
        }
        let db = state.db.lock().unwrap();
        println!("cards {:?}", db.flashcards().unwrap().iter().map(|c| c.front.clone()).collect::<Vec<_>>());
    }
    #[test]
    fn keys_are_the_same_as_on_the_phone() {
        // The same numbers stand in SyncLinkTest.kt.
        assert_eq!(hex_digest(code_key("ABCDEFGH2345")), "a167a47e929e4e92e487694a6adcaf1d9bc90fbf62ed354ac4cdf17749ab51a1");
        let mut line = line(&[7; 32], Vec::new(), true);
        line.send(&json!({}), b"x").unwrap();
        assert_eq!(hex_digest(line.stream.into_inner()), "0000001701ed3b553e4d33897655ef3660cae33d7538008d1734778a");
    }
}
