# Vern PC conventions

- Read `../docs/vern-pc.md` first. Android's source is the reference for how a feature looks, behaves and is worded.
- Rust owns all saved data, settings, file access, voice downloads and speech. No localStorage, IndexedDB or second store.
- Studio means Kokoro, Lite means Piper; Windows voices are a third choice. Never replace one by another without saying so.
- Keep imports and speech off the UI thread. Never insert book markup as HTML. Check sizes, paths and positions from files and pages.
- Pages use `src/kit` and the variables of `src/theme`. Class names are global: before adding a short one, search for it.
- Keep keyboard use, visible focus and reduced motion working. Keep the font and licence notices.
- From this folder: `npm ci`, `npm run build`, `npm test`, `npm run lint`, `npm run test:e2e` (uses the pretend backend in `tests/browser/mock.js`).
- Rust on this machine: `./scripts/native.ps1 cargo test --release --lib --manifest-path src-tauri/Cargo.toml`. The app: `./scripts/native.ps1`.
- `public/original/` is copied from Android by `scripts/assets.mjs` before each build; do not edit it.
- Browser checks do not prove native behaviour. Write in `../progress.md` what was really run.
- Never commit keys, models, build output or generated sound. Do not publish releases unasked.
