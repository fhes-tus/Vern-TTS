// node try-book.mjs <folder for pictures> <unpacked book> <chapter path> …   Shows chapters of an unpacked EPUB on a phone-sized page. Nothing is sent anywhere.
import fs from 'node:fs';
import path from 'node:path';
import { chromium } from 'playwright-core';
import { serve } from './serve.mjs';

const [out, book, ...chapters] = process.argv.slice(2);
fs.mkdirSync(out, { recursive: true });
const parts = new Proxy({}, { get: (_, name) => { const file = path.join(book, String(name)); return fs.existsSync(file) ? fs.readFileSync(file) : undefined; } });
const { server, origin } = await serve(() => Buffer.from(''), parts);
const chrome = await chromium.launch({ executablePath: process.env.BROWSER || 'C:/Program Files/Google/Chrome/Application/chrome.exe' });
const page = await chrome.newPage({ viewport: { width: 412, height: 780 } });
const said = [], errors = [];
page.on('console', (line) => line.type() === 'error' && errors.push(line.text().slice(0, 160)));
page.on('pageerror', (error) => errors.push(String(error).slice(0, 160)));
await page.exposeFunction('tell', (text) => { said.push(JSON.parse(text)); });
await page.addInitScript(() => { globalThis.Vern = { say: (text) => globalThis.tell(text) }; });
await page.goto(`${origin}/app/chapter.html`);
const until = async (at) => { for (let wait = 0; wait < 500 && !said.some((one) => one.at === at); wait++) await page.waitForTimeout(10); };
await until('ready');
const dark = { paper: '#161513', ink: '#d9d4ca', link: '#8ab4f8', mark: '#ffe08255', dark: true, own: false, calm: true }, own = { paper: '#faf8f3', ink: '#1e1c19', link: '#1a5fb4', mark: '#ffe082aa', dark: false, own: true, calm: true };
for (const chapter of chapters) {
  said.length = 0; errors.length = 0;
  const start = performance.now();
  await page.evaluate((chapter) => vern.open([{ path: chapter }]), chapter);
  await until('shown');
  const time = Math.round(performance.now() - start);
  const sentence = await page.frames().at(-1).evaluate(() => { const one = [...document.querySelectorAll('p,div')].find((one) => !one.querySelector('p,div') && one.textContent.trim().length > 60); return one ? /[^.!?]{30,}[.!?]/.exec(one.textContent.replace(/\s+/g, ' '))?.[0] : null; });
  const started = performance.now(), lines = await page.evaluate((sentence) => vern.highlight(0, sentence), sentence), marked = Math.round(performance.now() - started);
  for (const [name, tone] of [['own', own], ['dark', dark]]) {
    await page.evaluate((tone) => vern.tone(tone), tone);
    await page.waitForTimeout(150);
    await page.screenshot({ path: path.join(out, `${path.basename(book)}-${path.basename(chapter).replace(/\W+/g, '_')}-${name}.png`) });
  }
  console.log(JSON.stringify({ chapter: path.basename(chapter), time, marked, lines, sentence: sentence?.slice(0, 40), errors }));
}
await chrome.close();
server.close();
