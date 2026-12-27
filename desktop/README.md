# Vern PC

Vern for Windows (macOS and Linux should build, but are not tried): the same library, reader, voices, study tools, notes and
insights as Vern Android, laid out for a wide window, a mouse and a keyboard. [How it is put together](../docs/vern-pc.md).

## Build it

You need Git, Node LTS, Rust (stable, MSVC on Windows) and [Tauri's prerequisites](https://v2.tauri.app/start/prerequisites/)
(on Windows: Microsoft C++ Build Tools and WebView2).

```powershell
cd desktop
npm ci
npm run tauri dev      # the app, while developing
npm run tauri build    # the installer
```

`./scripts/native.ps1` does the same with the Rust tools kept in the ignored `.tools/` folder.
`npm run dev` alone shows the interface in a browser, without books, voices or saved data.

## Keys

| Key | What it does |
| --- | --- |
| Ctrl+O | Add books |
| Ctrl+F | Search the page or the book |
| Space | Play or pause |
| Arrows, Page Up / Page Down, Home / End | Turn pages |
| Ctrl + and - | Text size, or zoom on original pages |
| F11 | Full screen |
| Esc | Close or go back |

Every key is listed in Settings, under Keyboard.

## Your data

Books, notes and progress are in one SQLite database in Tauri's data folder for `com.vern.reader.desktop`
(on Windows `%APPDATA%`). Original files are copied and never changed. A backup file from Vern Android can be restored.
