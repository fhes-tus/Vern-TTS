// Serves the page as OriginalPageServer.kt does, to try it in a browser on the computer.
import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const assets = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../app/src/main/assets/original');
export const types = { '.html': 'text/html', '.js': 'text/javascript', '.mjs': 'text/javascript', '.wasm': 'application/wasm', '.ttf': 'font/ttf', '.css': 'text/css', '.xhtml': 'application/xhtml+xml', '.png': 'image/png', '.svg': 'image/svg+xml' };
export const policy = "default-src 'none'; script-src 'self' 'wasm-unsafe-eval' blob:; worker-src 'self' blob:; connect-src 'self' blob: data:; img-src 'self' blob: data:; font-src 'self' blob: data:; style-src 'self' 'unsafe-inline'; frame-src 'self'";
const bookPolicy = "default-src 'none'; img-src 'self' blob: data:; font-src 'self' blob: data:; style-src 'self' 'unsafe-inline'";

/** [book]: the bytes of /book. [parts]: name -> text or bytes for /part/<name>. */
export function serve(book, parts = {}) {
  return new Promise((resolve) => {
    const server = http.createServer((request, reply) => {
      const name = decodeURIComponent(new URL(request.url, 'http://x').pathname);
      if (name === '/favicon.ico') return reply.writeHead(204).end();
      const file = path.join(assets, name.slice(5));
      const body = name === '/book' ? book() : name.startsWith('/part/') ? parts[name.slice(6)] : name.startsWith('/app/') && file.startsWith(assets) && fs.existsSync(file) ? fs.readFileSync(file) : null;
      if (body == null) return reply.writeHead(403).end();
      // An empty <title/> is not closed for HTML and would swallow the page.
      const text = request.url.endsWith('?as=html') ? String(body).replace(/<(?!(?:area|base|br|col|embed|hr|img|input|link|meta|source|track|wbr)\b)([a-zA-Z][\w:-]*)([^<>]*)\/>/gi, '<$1$2></$1>') : body;
      const type = name === '/book' ? 'application/octet-stream' : request.url.endsWith('?as=html') ? 'text/html' : types[path.extname(name)] ?? 'application/octet-stream';
      reply.writeHead(200, { 'content-type': type, ...(/html/.test(type) ? { 'content-security-policy': name.startsWith('/part/') ? bookPolicy : policy } : {}) }).end(text);
    }).listen(0, '127.0.0.1', () => resolve({ server, origin: `http://127.0.0.1:${server.address().port}` }));
  });
}
