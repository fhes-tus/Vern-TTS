// Copies the parts of the renderer that Vern uses into the app, with a list of versions and checksums.
// Run by hand after changing a version in package.json: npm ci && npm run build
import { createHash } from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const app = path.resolve(here, '../../app/src/main/assets');
const target = path.join(app, 'original/renderer');
const library = path.join(here, 'node_modules/@silurus/ooxml');
const old = path.join(here, 'node_modules/@silurus/ooxml-legacy-office');

/** Every file that [file] loads, itself included. */
function reach(file, seen = new Set()) {
  file = path.normalize(file);
  if (seen.has(file) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) return seen;
  seen.add(file);
  if (!/\.m?js$/.test(file)) return seen;
  const text = fs.readFileSync(file, 'utf8');
  const names = /["'`]((?:\.{1,2}\/|assets\/)?[\w./-]+\.(?:m?js|wasm))["'`]/g;
  for (const [, name] of text.matchAll(names)) reach(path.join(path.dirname(file), name), seen);
  return seen;
}

const dist = (name) => fs.readFileSync(path.join(library, 'dist', name), 'utf8');
const slides = fs.readdirSync(path.join(library, 'dist')).find((name) => /^presentation-/.test(name) && /render-worker-host/.test(dist(name)));
const slideWorker = dist(dist(slides).match(/render-worker-host-[\w-]+\.js/)[0]).match(/render-worker-[\w-]+\.js/)[0];
const files = new Map(); // served name -> file
for (const start of ['pptx.mjs', 'docx.mjs', 'math.mjs', 'internal-companion.mjs'])
  for (const file of reach(path.join(library, 'dist', start)))
    // Slides are drawn without the worker (page.js), which is large.
    if (!/xlsx/.test(path.basename(file)) && path.basename(file) !== slideWorker) files.set(path.relative(path.join(library, 'dist'), file), file);
for (const file of [...reach(path.join(old, 'dist/ppt.mjs')), path.join(old, 'dist/legacy_ppt_direct_bg.wasm')])
  files.set(path.join('legacy', path.relative(path.join(old, 'dist'), file)), file);

fs.rmSync(target, { recursive: true, force: true });
const sums = {};
for (const [name, file] of [...files].sort(([a], [b]) => (a < b ? -1 : 1))) {
  let bytes = fs.readFileSync(file);
  // The page may not hold an import map: its Content-Security-Policy allows no script inside the page.
  if (/\.m?js$/.test(name)) bytes = Buffer.from(bytes.toString('utf8').replaceAll('"@silurus/ooxml/internal/companion"', '"../internal-companion.mjs"'));
  if (/^assets.render-worker/.test(name)) bytes = Buffer.concat([fs.readFileSync(path.join(app, 'original/picture-places.js')), fs.readFileSync(path.join(here, 'picture-places.js')), bytes]);
  fs.mkdirSync(path.dirname(path.join(target, name)), { recursive: true });
  fs.writeFileSync(path.join(target, name), bytes);
  sums[name.replaceAll('\\', '/')] = createHash('sha256').update(bytes).digest('hex');
}
const version = (folder) => JSON.parse(fs.readFileSync(path.join(folder, 'package.json'), 'utf8')).version;
fs.writeFileSync(path.join(target, 'versions.json'), JSON.stringify({ '@silurus/ooxml': version(library), '@silurus/ooxml-legacy-office': version(old), sha256: sums }, null, 1) + '\n');
const licence = (folder) => ['LICENSE', 'THIRD_PARTY_NOTICES.md'].map((name) => fs.readFileSync(path.join(folder, name), 'utf8')).join('\n\n');
fs.writeFileSync(path.join(app, 'licenses/OfficePageRenderer-NOTICES.txt'), `@silurus/ooxml\n\n${licence(library)}\n\n@silurus/ooxml-legacy-office\n\n${licence(old)}`);
console.log(Object.keys(sums).length, 'files', (Object.keys(sums).reduce((all, name) => all + fs.statSync(path.join(target, name)).size, 0) / 1e6).toFixed(1), 'MB');
