// node try.mjs <folder for pictures> <file.pptx|.docx|.ppt> …   Draws the first pages of files and prints times. Nothing is sent anywhere.
import fs from 'node:fs';
import path from 'node:path';
import { chromium } from 'playwright-core';
import { serve } from './serve.mjs';

const [out, ...files] = process.argv.slice(2);
const most = +process.env.PAGES || 4, wide = +process.env.WIDE || 1080, browser = process.env.BROWSER || 'C:/Program Files/Google/Chrome/Application/chrome.exe';
fs.mkdirSync(out, { recursive: true });
let current;
const { server, origin } = await serve(() => fs.readFileSync(current));
const chrome = await chromium.launch({ executablePath: browser });
for (const file of files) {
  current = file;
  const page = await chrome.newPage(), wait = [], got = [], errors = [];
  page.on('pageerror', (error) => errors.push(String(error).slice(0, 200)));
  page.on('console', (line) => line.type() === 'error' && errors.push(line.text().slice(0, 200)));
  await page.exposeFunction('tell', (text) => { const answer = JSON.parse(text); const next = wait.findIndex((one) => one.at.includes(answer.at)); if (next >= 0) wait.splice(next, 1)[0].resolve(answer); else got.push(answer); });
  const next = (...at) => new Promise((resolve, reject) => { const early = got.findIndex((one) => at.includes(one.at)); if (early >= 0) return resolve(got.splice(early, 1)[0]); wait.push({ at, resolve }); setTimeout(() => reject(Error('no answer: ' + at + ' ' + errors.join(' | '))), 60000); });
  await page.addInitScript(() => { globalThis.Vern = { say: (text) => globalThis.tell(text) }; });
  const line = { file: path.basename(file).slice(0, 40) };
  try {
    await page.goto(origin + '/app/page.html');
    await next('ready');
    const kind = /\.docx$/i.test(file) ? 'word' : /\.ppt$/i.test(file) ? 'oldSlides' : 'slides';
    let start = performance.now();
    await page.evaluate((kind) => void vern.open({ kind }), kind);
    let opened = await next('opened', 'failed');
    line.open = Math.round(performance.now() - start);
    if (opened.at === 'failed') throw Error(opened.message);
    while (!opened.final && process.env.ALL) opened = await next('opened', 'failed');
    line.pages = opened.pages; line.final = opened.final; line.all = Math.round(performance.now() - start); line.draw = []; line.words = [];
    const pages = process.env.ONLY ? process.env.ONLY.split(',').map(Number) : [...Array(Math.min(opened.pages, most)).keys()];
    for (const index of pages) {
      start = performance.now();
      await page.evaluate(([index, wide]) => void vern.draw(index, wide), [index, wide]);
      const drawn = await next('page', 'failed');
      if (drawn.at === 'failed') { line.draw.push(drawn.message); continue; }
      line.draw.push(Math.round(performance.now() - start)); line.words.push(drawn.words.length); (line.pictures ??= []).push(drawn.pictures.length);
      if (drawn.links.length) line.links = (line.links || 0) + drawn.links.length;
      if (drawn.blank) line.blank = (line.blank || 0) + 1;
      if (drawn.hidden) line.hidden = (line.hidden || 0) + 1;
      if (drawn.notes) line.notes = (line.notes || 0) + 1;
      const name = path.join(out, `${path.basename(file).replace(/\W+/g, '_').slice(0, 30)}-${index + 1}`);
      const picture = await page.evaluate(async (drawn) => {
        const image = new Image(); image.src = 'data:image/jpeg;base64,' + drawn.jpeg; await image.decode();
        const canvas = new OffscreenCanvas(image.width, image.height), pen = canvas.getContext('2d'); pen.drawImage(image, 0, 0); pen.strokeStyle = 'red';
        for (const [, x, y, w, h] of drawn.words) pen.strokeRect(x * image.width, y * image.height, w * image.width, h * image.height);
        pen.strokeStyle = 'lime'; pen.lineWidth = 6; for (const [l, t, r, b] of drawn.pictures) pen.strokeRect(l * image.width, t * image.height, (r - l) * image.width, (b - t) * image.height);
        const bytes = new Uint8Array(await (await canvas.convertToBlob({ type: 'image/jpeg', quality: 0.8 })).arrayBuffer()); let text = ''; for (const byte of bytes) text += String.fromCharCode(byte); return btoa(text);
      }, drawn);
      fs.writeFileSync(name + '.jpg', Buffer.from(picture, 'base64'));
      if (process.env.TEXT) fs.writeFileSync(name + '.txt', drawn.words.map((word) => word[0]).join(' '));
    }
  } catch (error) { line.failed = String(error).slice(0, 300); }
  if (errors.length) line.errors = [...new Set(errors)].slice(0, 3);
  console.log(JSON.stringify(line));
  await page.close();
}
await chrome.close();
server.close();
