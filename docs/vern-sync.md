# Sync between Vern on a phone and Vern on a PC

The two devices talk directly over one Wi-Fi or the phone's hotspot. There is no server and no account. The phone does
the joining; the PC describes its library, takes the joined list over and never reaches out by itself. This file is the
agreement between the two apps: change it, the Kotlin side and the Rust side together.

| | Android | PC (`desktop/src-tauri/src`) |
| --- | --- | --- |
| Library to items and back | `SyncLibrary.kt` | `sync.rs` |
| Joining, three ways | `SyncJoin.kt` | none |
| Line, keys, pairing | `SyncLink.kt` | `sync_link.rs` |
| When it runs | `SyncCenter.kt` | `src/app/sync.ts` (shows what changed) |

## Rules

- Both lists are compared with `base`, the list after the last sync. Something that is missing on one side was deleted
  there only when `base` had it. An item deleted on one side and changed on the other stays.
- Place in a book: the most recent reading wins. A book that was never read does not take the other's place away.
- Finished books, reading time and streak days are joined without counting twice. The same book finished on both within
  30 days was read once.
- A note that changed on both sides keeps both texts. For everything else the newer change wins, field by field.
- Removed items can be restored for 30 days. A book deleted on one device stays on the other and is not offered again.
- A book is the same book when its file has the same SHA-256, or the same number in the Discover catalogue.
- Places and marks travel as words, not as sentence numbers, because the two apps cut sentences differently.
- A book comes over when it is opened; its cover and title are shown at once.
- The first sync shows what will be joined and asks. Both sides make a backup first. Taking a list over is all or nothing;
  if the PC's library changed meanwhile it answers `changed` and the phone starts again.
- An item or a field that one app cannot show is kept and sent back unchanged.
- Never sent: look, sound and voice settings, AI keys, and pictures and recordings in notes.
- It runs when Vern is opened, when a book is closed and on "Sync now". Never while reading aloud in the background.

## Items

One flat JSON object, `"<kind>:<id>": {...}`. Times are milliseconds since 1970; `part` is a place in ten-thousandths of
the book; `book` is a shared book name.

| Kind | Fields |
| --- | --- |
| `book` | `title author format catalog file letters favorite collection` (`file` is the SHA-256) |
| `place` | `book words part at` |
| `done` (`done:<book>@<day>`) | `book title at done` |
| `booknote` | `book text` |
| `mark` | `book kind words part note color`, and `created updated` for bookmarks and highlights |
| `card` | `book deck front back sched{recall due days reps ease}` (`ease` times 1000) |
| `quiz` | `book title questions best tries created` |
| `note` | `title content color pinned checklist labels reminder created updated deleted` |
| `notebook` | `name created` |
| `list` | `title description archived sort books[{book at}] created updated` |
| `session` | `book title mode start updated days{date: ms} corrected excluded manual` |
| `word` | `book word meaning` |
| `day` | `opens usage ms read` |

## Pairing

The PC shows a code of 12 signs and the same code as a QR picture: `VERN1 <code> <port> <address,address,...>`. The code
works once, for a few minutes, and closes after some wrong tries. Its key is PBKDF2-HMAC-SHA256(code, `vern pairing`,
200,000 rounds, 32 bytes). Inside that line the phone sends its name and gets an id (16 bytes) and a key (32 bytes) of its
own. Either side can end it; a phone that was removed gets `GONE!`.

## The line

TCP port 47823, or any free one. A phone that does not find the PC at its last address asks by UDP on 47823 with `VERN1`;
the answer is `VERN1` and the port (2 bytes, big end first).

1. Phone: `VERN1`, 16 bytes id (zeros while pairing), 32 random bytes. PC: `VERN1`, 32 random bytes, or `GONE!`.
2. One key per direction: HMAC-SHA256(key, `phone` or `pc`, phone's random bytes, PC's random bytes).
3. A frame: length of the sealed part (u32), one byte `last`, the sealed part. AES-256-GCM; nonce is four zero bytes and
   the frame's number (u64); `last` is the extra data. A piece holds up to 1 MiB.
4. A message: length of the head (u32), the head as JSON, then a body (list, cover or book file).

Questions of the phone (`op`): `state`, `apply`, `cover`, `take-cover`, `book`, `take-book`, `done`, `leave`. An answer
with `error` means nothing was changed. An unknown `op` gets an error too, so an older app stays safe.

## Trying both halves together

`cargo test --lib` and `*SyncJoinTest` check each half. To run the real phone code against the real PC code, build the
Rust tests, then start the test program itself with `VERN_SYNC_TRY=<empty folder>` and
`--ignored --nocapture answers_the_android_test`. It listens on 127.0.0.1:47899 with the code `ABCDEFGH2345`, serving two
small books. The phone's half is a Robolectric test that is kept outside the repository (`SyncWithPc.kt`).
