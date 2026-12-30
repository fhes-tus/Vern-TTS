// Copies what Vern Android and Vern PC share, so there is one source for it.
import { cpSync, mkdirSync, rmSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
const here = (path) => fileURLToPath(new URL(path, import.meta.url));
const android = here('../../app/src/main/assets/original');
const target = here('../public/original');
rmSync(target, { recursive: true, force: true });
mkdirSync(target, { recursive: true });
for (const part of ['page.js', 'words.js', 'picture-places.js', 'renderer', 'fonts'])
  cpSync(`${android}/${part}`, `${target}/${part}`, { recursive: true });
