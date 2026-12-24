import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import { chromium } from 'playwright-core';
import { serve } from '../serve.mjs';

const wrap = (body, head = '') => `<?xml version="1.0"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title/>${head}</head><body>${body}</body></html>`;
const filler = Array.from({ length: 60 }, (_, index) => `<p>Paragraph number ${index} fills the chapter.</p>`).join('');
const dot = '<svg xmlns="http://www.w3.org/2000/svg" width="20" height="20"><rect width="20" height="20" fill="#0a0"/></svg>';
const parts = {
  'text/one.xhtml': wrap(`<h1>One</h1><p style="width:200px" id="long">He sat down. Then <b>the whole</b> question was barely out of my mouth when he started.</p>
    <p id="first">Thank you.</p><p>Something between.</p><p id="second">Thank you.</p><div id="box" style="background:#fff;color:#111">Boxed words</div>${dot}<img src="../dot.svg" id="pic"/>
    <p><a id="in" href="two.xhtml#n2">next</a> <a id="out" href="https://example.com/x">site</a> <a id="same" href="#second">here</a></p>${filler}<p id="end">The very last words stand here.</p>
    <script>document.title = 'ran'; parent.ran = true;</script><img src="missing.png" onerror="parent.ran = true"/>`),
  'text/two.xhtml': wrap('<p id="n2">Second chapter</p>'),
  'text/broken.xhtml': wrap('<p>Bread &nbsp; and <br> butter</p>'),
  'text/fixed.xhtml': wrap('<p>Fixed</p>', '<meta name="viewport" content="width=800, height=1200"/>'),
  'dot.svg': dot,
};
let chrome, server, page, said = [];
const tone = (more) => page.evaluate((more) => vern.tone({ paper: '#161513', ink: '#d9d4ca', link: '#8ab4f8', mark: '#ffe08266', dark: true, own: false, calm: true, ...more }), more);
const until = async (at) => { for (let wait = 0; wait < 100; wait++) { const found = said.find((one) => one.at === at); if (found) { said.splice(said.indexOf(found), 1); return found; } await page.waitForTimeout(20); } throw Error(`no ${at}: ${JSON.stringify(said)}`); };
const show = async (path) => { said = []; await page.evaluate((path) => vern.show(path), path); return until('shown'); };
const inside = (work, more) => page.frames()[1].evaluate(work, more);
const marks = () => inside(() => [...document.querySelectorAll('vern-mark')].map((one) => { const box = one.getBoundingClientRect(); return [box.left, box.top, box.right, box.bottom]; }));

before(async () => {
  const started = await serve(() => Buffer.from(''), parts);
  server = started.server;
  chrome = await chromium.launch({ executablePath: process.env.BROWSER || 'C:/Program Files/Google/Chrome/Application/chrome.exe' });
  page = await chrome.newPage({ viewport: { width: 400, height: 700 }, hasTouch: true });
  await page.exposeFunction('tell', (text) => { said.push(JSON.parse(text)); });
  await page.addInitScript(() => { globalThis.Vern = { say: (text) => globalThis.tell(text) }; });
  await page.goto(`${started.origin}/app/chapter.html`);
  await until('ready');
  await show('text/one.xhtml');
  await tone({});
});
after(async () => { await chrome.close(); server.close(); });

test('a sentence over bold words and lines gets one box a line', async () => {
  const lines = await page.evaluate(() => vern.highlight('Then the whole question was barely out of my mouth when he started.'));
  const found = await marks();
  assert.equal(found.length, lines);
  assert.ok(lines >= 3 && lines <= 5, `${lines}`);
  assert.equal(new Set(found.map((box) => Math.round(box[1]))).size, lines);
});

test('the second of two equal sentences is taken after the first', async () => {
  const top = (id) => inside((id) => document.getElementById(id).getBoundingClientRect().top, id);
  await page.evaluate(() => vern.highlight('Thank you.', null));
  assert.ok(Math.abs((await marks())[0][1] - (await top('first'))) < 8);
  await page.evaluate(() => vern.highlight('Thank you.', 'Something between.'));
  assert.ok(Math.abs((await marks())[0][1] - (await top('second'))) < 8);
});

test('a sentence that is not there gets no box', async () => {
  assert.equal(await page.evaluate(() => vern.highlight('Nobody ever wrote this sentence down.')), 0);
  assert.deepEqual(await marks(), []);
});

test('the chapter scrolls to the sentence', async () => {
  await page.evaluate(() => vern.highlight('The very last words stand here.'));
  const [box] = await marks();
  assert.ok(box[1] > 0 && box[3] < 700, `${box}`);
  await page.evaluate(() => vern.highlight('Thank you.'));
  const [first] = await marks();
  assert.ok(first[1] > 0 && first[3] < 700, `${first}`);
});

test('dark paper changes the text and leaves pictures alone', async () => {
  const look = () => inside(() => { const box = getComputedStyle(document.getElementById('box')); return [box.color, box.backgroundColor, getComputedStyle(document.querySelector('rect')).fill, getComputedStyle(document.getElementById('pic')).filter]; });
  assert.deepEqual(await look(), ['rgb(217, 212, 202)', 'rgba(0, 0, 0, 0)', 'rgb(0, 170, 0)', 'none']);
  await tone({ own: true, dark: false, paper: '#faf8f3' });
  assert.deepEqual((await look()).slice(0, 2), ['rgb(17, 17, 17)', 'rgb(255, 255, 255)']);
  await tone({});
});

test('links are told apart and never followed by the page', async () => {
  const click = async (id) => { said = []; await inside((id) => document.getElementById(id).click(), id); };
  await click('in');
  assert.equal((await until('link')).address, 'part:text/two.xhtml#n2');
  await click('out');
  assert.equal((await until('link')).address, 'https://example.com/x');
  await click('same');
  await page.waitForTimeout(100);
  assert.ok(!said.some((one) => one.at === 'link'));
  assert.ok(Math.abs(await inside(() => document.getElementById('second').getBoundingClientRect().top)) < 40);
});

test('one tap and two taps are different', async () => {
  await inside(() => scrollTo(0, 0));
  const [x, y] = await inside(() => { const box = document.getElementById('first').getBoundingClientRect(); return [box.left + 14 + 60, box.top + box.height / 2]; });
  said = [];
  await page.touchscreen.tap(x, y);
  await until('tap');
  await page.touchscreen.tap(x, y); await page.touchscreen.tap(x, y);
  assert.match((await until('readFrom')).text, /^you\. Something between\. Thank you\./);
  assert.ok(!said.some((one) => one.at === 'tap'));
});

test('scripts of the book do not run', async () => assert.equal(await page.evaluate(() => globalThis.ran), undefined));

test('a chapter with an error in its XML is still shown', async () => {
  await show('text/broken.xhtml');
  assert.match(await inside(() => document.body.textContent), /Bread\s+and\s+butter/);
  assert.equal(await page.evaluate(() => vern.highlight('Bread and butter')), 2);
});

test('a page of a fixed size fits the screen', async () => {
  await show('text/fixed.xhtml');
  assert.equal(await inside(() => innerWidth), 800);
  assert.equal(Math.round((await page.locator('#book').boundingBox()).width), 372);
});
