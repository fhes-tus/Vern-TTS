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
  'text/screens.xhtml': wrap('<div id="cover">Cover</div><p>After the cover.</p>', '<link rel="stylesheet" href="../screens.css"/>'),
  'text/free.xhtml': wrap('<div style="position:absolute;top:1500px;left:10px;height:100px">Far down</div>'),
  'text/wide.xhtml': wrap(`<table><tr>${'<td style="min-width:200px">cell</td>'.repeat(6)}</tr></table>`),
  'screens.css': 'html,body{height:100%;overflow:auto}#cover{height:100vh}',
  'dot.svg': dot,
};
for (let index = 0; index < 12; index++) parts[`book/${index}.xhtml`] = wrap(`<h2 id="top">Chapter ${index}</h2>` + Array.from({ length: 12 + (index % 3) * 14 }, (_, line) => `<p>Line ${line} of chapter ${index} says something.</p>`).join('') + `<p id="last">Chapter ${index} ends here.</p>`);
const column = Array.from({ length: 12 }, (_, index) => ({ path: `book/${index}.xhtml`, title: `Chapter ${index}`, size: 500 + (index % 3) * 600 }));

let chrome, server, page, said = [], failures = [];
const tone = (more) => page.evaluate((more) => vern.tone({ paper: '#161513', ink: '#d9d4ca', link: '#8ab4f8', mark: '#ffe08266', dark: true, own: false, calm: true, ...more }), more);
const until = async (at, fits = () => true) => { for (let wait = 0; wait < 150; wait++) { const found = said.find((one) => one.at === at && fits(one)); if (found) { said.splice(said.indexOf(found), 1); return found; } await page.waitForTimeout(20); } throw Error(`no ${at}: ${JSON.stringify(said)}`); };
const show = async (path) => { said = []; await page.evaluate((path) => vern.open([{ path }]), path); return until('shown'); };
const openBook = async (index = 0) => { said = []; await page.evaluate(([column, index]) => vern.open(column, index), [column, index]); await until('shown', (one) => one.index === index); await page.waitForTimeout(150); };
const frameOf = (path) => page.frames().find((one) => decodeURIComponent(one.url()).includes(`/part/${path}`));
let here = 'text/one.xhtml';
const inside = (work, more) => frameOf(here).evaluate(work, more);
/** Boxes of the marks on the screen. */
const marks = () => page.evaluate(() => [...document.querySelectorAll('iframe')].flatMap((frame) => { const from = frame.getBoundingClientRect(); return [...frame.contentDocument.querySelectorAll('vern-mark')].map((one) => { const box = one.getBoundingClientRect(); return [box.left + from.left, box.top + from.top, box.right + from.left, box.bottom + from.top]; }); }));
const topOf = (path, id) => page.evaluate(([path, id]) => { const frame = [...document.querySelectorAll('iframe')].find((one) => one.src.includes(path)); return frame ? frame.getBoundingClientRect().top + (id ? frame.contentDocument.getElementById(id).getBoundingClientRect().top : 0) : null; }, [path, id]);
/** At the top of the screen, but not under the bar of the app. */
const clear = (at) => at >= 56 && at < 100;
/** The reader's finger draws the page up by [by] and leaves; a quick one lets it glide on. */
const drag = async (by, quick = false) => {
  const client = await page.context().newCDPSession(page), send = (type, y) => client.send('Input.dispatchTouchEvent', { type, touchPoints: y == null ? [] : [{ x: 200, y }] });
  const from = by > 0 ? 650 : 50, steps = quick ? 5 : 10;
  await send('touchStart', from);
  for (let step = 1; step <= steps; step++) await send('touchMove', from - (by * step) / steps);
  if (!quick) { await page.waitForTimeout(120); await send('touchMove', from - by); }
  await send('touchEnd');
  await client.detach();
  for (let last = -1, now = 0; last !== now;) { last = now; await page.waitForTimeout(220); now = await page.evaluate(() => scrollY); }
};

before(async () => {
  const started = await serve(() => Buffer.from(''), parts);
  server = started.server;
  chrome = await chromium.launch({ executablePath: process.env.BROWSER || 'C:/Program Files/Google/Chrome/Application/chrome.exe' });
  page = await (await chrome.newContext({ viewport: { width: 400, height: 700 }, hasTouch: true, isMobile: true })).newPage();
  page.on('pageerror', (error) => failures.push(String(error)));
  await page.exposeFunction('tell', (text) => { said.push(JSON.parse(text)); });
  await page.addInitScript(() => { globalThis.Vern = { say: (text) => globalThis.tell(text) }; });
  await page.goto(`${started.origin}/app/chapter.html`);
  await until('ready');
  await show('text/one.xhtml');
  await tone({});
});
after(async () => { await chrome.close(); server.close(); });

test('a sentence over bold words and lines gets one box a line', async () => {
  const lines = await page.evaluate(() => vern.highlight(0, 'Then the whole question was barely out of my mouth when he started.'));
  const found = await marks();
  assert.equal(found.length, lines);
  assert.ok(lines >= 3 && lines <= 5, `${lines}`);
  assert.equal(new Set(found.map((box) => Math.round(box[1]))).size, lines);
});

test('the second of two equal sentences is taken after the first', async () => {
  await page.evaluate(() => vern.highlight(0, 'Thank you.', null));
  assert.ok(Math.abs((await marks())[0][1] - (await topOf(here, 'first'))) < 8);
  await page.evaluate(() => vern.highlight(0, 'Thank you.', 'Something between.'));
  assert.ok(Math.abs((await marks())[0][1] - (await topOf(here, 'second'))) < 8);
});

test('a sentence that is not there gets no box', async () => {
  assert.equal(await page.evaluate(() => vern.highlight(0, 'Nobody ever wrote this sentence down.')), 0);
  assert.deepEqual(await marks(), []);
});

test('the chapter scrolls to the sentence', async () => {
  await page.evaluate(() => vern.highlight(0, 'The very last words stand here.'));
  const [box] = await marks();
  assert.ok(box[1] > 0 && box[3] < 700, `${box}`);
  await page.evaluate(() => vern.highlight(0, 'Thank you.'));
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
  assert.ok(clear(await topOf(here, 'second')));
});

test('one tap and two taps are different', async () => {
  await page.evaluate(() => scrollTo(0, 0));
  const y = (await topOf(here, 'first')) + 10, x = 14 + 8 + 60;
  said = [];
  await page.touchscreen.tap(x, y);
  await until('tap');
  await page.touchscreen.tap(x, y); await page.touchscreen.tap(x, y);
  assert.match((await until('readFrom')).text, /^you\. Something between\. Thank you\./);
  assert.ok(!said.some((one) => one.at === 'tap'));
});

test('scripts of the book do not run', async () => assert.equal(await page.evaluate(() => globalThis.ran), undefined));

test('bigger text is laid out anew and stays in its place', async () => {
  await page.evaluate(() => vern.go(0, 'end'));
  const before = await topOf(here, 'end'), high = await page.evaluate(() => document.documentElement.scrollHeight);
  await page.evaluate(() => { vern.go(0, 'second'); });
  const second = await topOf(here, 'second');
  await page.evaluate(() => { vern.pinch(1.5, 200, 70); vern.pinch(2, 200, 70); });
  assert.equal(await page.evaluate(() => vern.pinched()), 2);
  const look = await page.evaluate(() => { const frame = document.querySelector('iframe'); return [document.documentElement.scrollHeight, document.documentElement.scrollWidth, frame.getBoundingClientRect().width, frame.contentWindow.innerWidth]; });
  assert.ok(look[0] > high * 1.7, `${look[0]} after ${high}`);
  assert.deepEqual(look.slice(1), [400, 372, 186]);
  const now = await page.evaluate(() => { const frame = document.querySelector('iframe'); return frame.getBoundingClientRect().top + frame.contentDocument.getElementById('second').getBoundingClientRect().top * 2; });
  assert.ok(Math.abs(now - second) < 24, `${second} to ${now}, ${before}`);
  await page.evaluate(() => vern.size(1));
  assert.ok(Math.abs((await topOf(here, 'second')) - second) < 24);
});

test('a chapter with an error in its XML is still shown', async () => {
  await show(here = 'text/broken.xhtml');
  assert.match(await inside(() => document.body.textContent), /Bread\s+and\s+butter/);
  assert.equal(await page.evaluate(() => vern.highlight(0, 'Bread and butter')), 2);
});

test('a page of a fixed size fits the screen', async () => {
  await show(here = 'text/fixed.xhtml');
  assert.equal(await inside(() => innerWidth), 800);
  const box = await page.locator('iframe').boundingBox();
  assert.equal(Math.round(box.width), 372);
  assert.equal(Math.round(box.height), 558);
});

test('sizes counted in screens, free places and wide tables keep their size', async () => {
  const high = () => page.evaluate(() => document.querySelector('section').getBoundingClientRect().height);
  await show('text/screens.xhtml');
  const cover = await high();
  assert.ok(cover > 700 && cover < 800, `${cover}`);
  await page.evaluate(() => vern.size(1.5)); await page.evaluate(() => vern.size(1));
  assert.equal(await high(), cover);
  await show('text/free.xhtml');
  assert.equal(await high(), 1600);
  await show(here = 'text/wide.xhtml');
  await page.touchscreen.tap(100, (await topOf(here)) + 20);
  await until('sideways');
  assert.ok(await inside(() => { document.scrollingElement.scrollLeft = 300; return document.scrollingElement.scrollLeft; }) > 200);
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), 400);
});

test('chapters follow each other without a gap or a pull', async () => {
  await openBook(0);
  said = [];
  for (let pull = 0; pull < 12; pull++) {
    await drag(500, pull % 2 === 1);
    const gaps = await page.evaluate(() => { const all = [...document.querySelectorAll('section')].map((one) => one.getBoundingClientRect()); const seen = [...document.querySelectorAll('section')].filter((one) => { const box = one.getBoundingClientRect(); return box.bottom > 0 && box.top < innerHeight; });
      return [Math.max(...all.slice(1).map((box, at) => Math.abs(box.top - all[at].bottom))), seen.every((one) => one.querySelector('iframe')?.style.visibility === 'visible')]; });
    assert.ok(gaps[0] < 1, `${gaps}`);
    assert.ok(gaps[1], `an empty chapter after ${pull}: ${await page.evaluate(() => JSON.stringify([scrollY, ...[...document.querySelectorAll('section')].map((one) => [Math.round(one.getBoundingClientRect().top), one.querySelector('iframe')?.style.visibility])]))}`);
  }
  const chapters = said.filter((one) => one.at === 'chapter').map((one) => one.index);
  assert.ok(chapters.at(-1) >= 4, `${chapters}`);
  assert.deepEqual(chapters, [...new Set(chapters)].sort((a, b) => a - b));
  const seen = said.filter((one) => one.at === 'seen').at(-1);
  assert.match(seen?.text ?? '', /chapter \d+/i);
});

test('a page that goes on moving after it stood still for a moment still tells its chapter', async () => {
  await openBook(2);
  await drag(300);
  await page.waitForTimeout(500);
  said = [];
  await page.evaluate(() => scrollTo({ top: document.querySelectorAll('section')[4].getBoundingClientRect().top + scrollY, behavior: 'instant' }));
  await until('chapter', (one) => one.index === 4);
  await until('seen', (one) => one.index === 4);
});

test('a chapter that finds its height above the screen does not move the page', async () => {
  await openBook(8);
  let before = await topOf('book/8.xhtml', 'top');
  assert.ok(clear(before), `${before}`);
  await page.waitForTimeout(500);
  assert.ok(Math.abs((await topOf('book/8.xhtml', 'top')) - before) < 2, `${before} to ${await topOf('book/8.xhtml', 'top')}`);
  for (let pull = 0; pull < 6; pull++) {
    const spot = () => page.evaluate(() => { for (const frame of document.querySelectorAll('iframe')) { const from = frame.getBoundingClientRect().top; for (const one of frame.contentDocument.querySelectorAll('p')) { const at = one.getBoundingClientRect().top + from; if (at >= 100 && at < 600) return [one.textContent, at]; } } return null; });
    await drag(-400);
    const [text, at] = await spot();
    await page.waitForTimeout(250);
    const [later, then] = await spot();
    assert.equal(later, text);
    assert.ok(Math.abs(then - at) < 2, `${text}: ${at} to ${then}`);
  }
});

test('far chapters are given back', async () => {
  await openBook(0);
  await page.evaluate(() => vern.go(11));
  await until('shown', (one) => one.index === 11);
  await page.waitForTimeout(300);
  assert.equal(await topOf('book/0.xhtml'), null);
  assert.ok((await page.locator('iframe').count()) < 8);
});

test('the voice leads into the next chapter, and a page turned by hand is left alone', async () => {
  await openBook(2);
  await page.evaluate(() => vern.highlight(2, 'Chapter 2 ends here.'));
  said = [];
  await page.evaluate(() => vern.highlight(3, 'Line 0 of chapter 3 says something.'));
  assert.equal((await until('chapter')).index, 3);
  await page.waitForTimeout(400);
  const seen = async () => (await marks()).some((box) => box[1] > 0 && box[3] < 700);
  assert.ok(await seen());
  await drag(600); await drag(600); await drag(600);
  assert.ok(!(await seen()));
  const from = await page.evaluate(() => scrollY);
  await page.waitForTimeout(3200);
  await page.evaluate(() => vern.highlight(3, 'Line 1 of chapter 3 says something.'));
  await page.waitForTimeout(200);
  assert.ok(Math.abs((await page.evaluate(() => scrollY)) - from) < 2);
  await page.evaluate(() => vern.follow());
  await page.waitForTimeout(200);
  assert.ok(await seen());
  await page.evaluate(() => vern.highlight(9, 'Line 4 of chapter 9 says something.'));
  await until('shown', (one) => one.index === 9);
  await page.waitForTimeout(200);
  assert.ok(await seen());
});

test('notes kept apart open over the book and leave it where it was', async () => {
  await openBook(4);
  await drag(300);
  const top = await topOf('book/4.xhtml', 'top');
  await page.evaluate(() => vern.aside('text/one.xhtml', 'second'));
  await until('shown', (one) => one.path === 'text/one.xhtml');
  assert.ok(clear(await topOf('text/one.xhtml', 'second')));
  assert.equal(await page.evaluate(() => vern.back()), true);
  await page.waitForTimeout(100);
  assert.ok(Math.abs((await topOf('book/4.xhtml', 'top')) - top) < 2);
  assert.equal(await page.evaluate(() => vern.back()), false);
});

test('a turned phone keeps the place', async () => {
  await openBook(5);
  await page.evaluate(() => vern.go(5, 'last'));
  await page.setViewportSize({ width: 780, height: 360 });
  await page.waitForTimeout(300);
  const at = await topOf('book/5.xhtml', 'last');
  await page.setViewportSize({ width: 400, height: 700 });
  assert.ok(at > 20 && at < 116, `${at}`);
});

test('nothing went wrong on the way', () => assert.deepEqual(failures, []));
