// Shows one chapter as its book designed it. The book stands in a locked frame that runs no scripts; everything here is done from outside it.
const say = (answer) => globalThis.Vern.say(JSON.stringify(answer));
const frame = document.getElementById('book'), sheet = document.getElementById('sheet');
const xhtml = 'http://www.w3.org/1999/xhtml';
const quiet = 3000, twice = 280;
let path = '', wanted = '', colours = null, spoken = null, letters = null, touched = -quiet, held = null, calm = false;

const page = () => frame.contentDocument;
const part = (path) => `/part/${path.split('/').map(encodeURIComponent).join('/')}`;
const scroller = () => page().scrollingElement ?? page().documentElement;

/** The letters and digits of a text, as PdfSentenceLocator.kt folds them, each with its place in the text. */
function fold(text, each) {
  let folded = '', at = 0;
  for (const sign of text) {
    for (const letter of sign.normalize('NFKC').toLowerCase()) if (/[\p{L}\p{N}]/u.test(letter)) { folded += letter; for (let unit = 0; unit < letter.length; unit++) each?.(at); }
    at += sign.length;
  }
  return folded;
}

/** The letters of the chapter, and for each its piece of text and its place in it. */
function read() {
  if (letters) return letters;
  const pieces = [], piece = [], place = [];
  const walk = page().createTreeWalker(page().body ?? page().documentElement, NodeFilter.SHOW_TEXT, (node) => /^(script|style|title|noscript)$/i.test(node.parentNode.localName) ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT);
  const parts = [];
  for (let node; (node = walk.nextNode());) {
    const index = pieces.push(node) - 1;
    parts.push(fold(node.data, (at) => { piece.push(index); place.push(at); }));
  }
  return (letters = { text: parts.join(''), pieces, piece, place });
}

/** Where the chapter says [sentence]: the first time after [from], or the first of all. */
function find(sentence, from = 0) {
  const { text } = read(), looked = fold(sentence), ends = 24;
  if (looked.length < 2) return null;
  const first = (part) => { const next = text.indexOf(part, from); return next >= 0 ? next : text.indexOf(part); };
  const whole = first(looked);
  if (whole >= 0) return [whole, whole + looked.length];
  if (looked.length < ends * 2) return null;
  const head = first(looked.slice(0, ends)), tail = head < 0 ? -1 : text.indexOf(looked.slice(-ends), head + ends);
  const long = tail + ends - head;
  return tail < 0 || long > looked.length * 1.6 || long < looked.length * 0.6 ? null : [head, tail + ends];
}

/** One box for each line of the letters from [start] to [end], in the page's own places. */
function boxes([start, end]) {
  const { pieces, piece, place } = read(), lines = [], view = page().defaultView;
  for (let at = start; at < end;) {
    let last = at;
    while (last + 1 < end && piece[last + 1] === piece[at]) last++;
    const range = page().createRange();
    range.setStart(pieces[piece[at]], place[at]);
    range.setEnd(pieces[piece[at]], Math.min(place[last] + 1, pieces[piece[at]].length));
    for (const box of range.getClientRects()) {
      if (box.width < 0.5 || box.height < 0.5) continue;
      const line = lines.find((line) => Math.min(line.bottom, box.bottom) - Math.max(line.top, box.top) > Math.min(line.bottom - line.top, box.height) / 2 && box.left < line.right + box.height * 2 && box.right > line.left - box.height * 2);
      if (line) Object.assign(line, { left: Math.min(line.left, box.left), top: Math.min(line.top, box.top), right: Math.max(line.right, box.right), bottom: Math.max(line.bottom, box.bottom) });
      else lines.push({ left: box.left, top: box.top, right: box.right, bottom: box.bottom });
    }
    at = last + 1;
  }
  return lines.map((line) => ({ left: line.left + view.scrollX, top: line.top + view.scrollY, right: line.right + view.scrollX, bottom: line.bottom + view.scrollY }));
}

/** Marks the spoken sentence; the marks lie beside the book's own content, so they scroll with it. */
function mark(follow) {
  const book = page();
  if (!book?.documentElement) return 0;
  book.querySelector('vern-marks')?.remove();
  if (!spoken) return 0;
  const lines = boxes(spoken), layer = book.createElementNS(xhtml, 'vern-marks');
  layer.setAttribute('aria-hidden', 'true');
  const style = (one, rules) => { for (const [name, value] of Object.entries(rules)) one.style.setProperty(name, value, 'important'); };
  style(layer, { all: 'initial', position: 'absolute', left: '0', top: '0', width: '0', height: '0', 'pointer-events': 'none', 'mix-blend-mode': colours?.dark ? 'screen' : 'multiply' });
  for (const line of lines) {
    const box = book.createElementNS(xhtml, 'vern-mark');
    style(box, { all: 'initial', display: 'block', position: 'absolute', left: `${line.left - 2}px`, top: `${line.top - 1}px`, width: `${line.right - line.left + 4}px`, height: `${line.bottom - line.top + 2}px`,
      'background-color': colours?.mark ?? '#ffe08299', 'border-radius': '3px', 'pointer-events': 'none' });
    layer.append(box);
  }
  book.documentElement.append(layer);
  if (follow && lines.length && performance.now() - touched > quiet) {
    const view = book.defaultView, tall = view.innerHeight, top = lines[0].top - view.scrollY, bottom = lines.at(-1).bottom - view.scrollY;
    if (top < tall / 6 || bottom > (tall * 5) / 6) view.scrollTo({ top: lines[0].top - tall / 4, behavior: calm ? 'auto' : 'smooth' });
  }
  return lines.length;
}

function paint() {
  const book = page();
  if (!book?.documentElement || !colours) return;
  document.documentElement.style.background = colours.paper;
  book.querySelector('style[data-vern]')?.remove();
  const style = book.createElementNS(xhtml, 'style');
  style.setAttribute('data-vern', '');
  const pictures = ':not(img):not(svg):not(svg *):not(picture):not(video):not(canvas):not(vern-marks):not(vern-marks *)';
  style.textContent = 'img,svg,video{max-width:100%!important}img{max-height:100vh;object-fit:contain}pre{white-space:pre-wrap!important;overflow-wrap:break-word}html{-webkit-text-size-adjust:none}' +
    (colours.own ? '' : `html,body{background:transparent!important}*${pictures}{color:${colours.ink}!important;background-color:transparent!important;background-image:none!important;border-color:currentColor;text-shadow:none!important}` +
      `a[href]${pictures},a[href] *${pictures}{color:${colours.link}!important}th{background-color:${colours.paper}!important}` +
      // Drawings and equations are often black on nothing.
      (colours.dark ? 'img,svg{background-color:#fff!important}' : ''));
  (book.head ?? book.documentElement).append(style);
}

/** A book with pages of a fixed size is made to fit the width of the screen. */
function fit() {
  const size = page().querySelector('meta[name="viewport" i]')?.getAttribute('content') ?? '';
  const wide = +(/width\s*=\s*(\d+)/.exec(size)?.[1] ?? 0), tall = +(/height\s*=\s*(\d+)/.exec(size)?.[1] ?? 0);
  frame.style.cssText = '';
  if (!wide || !tall) return;
  const scale = sheet.clientWidth / wide;
  frame.style.cssText = `width:${wide}px;height:${sheet.clientHeight / scale}px;transform:scale(${scale})`;
}

/** The text from the touched word on, for finding its sentence. */
function textFrom(x, y) {
  const at = page().caretRangeFromPoint?.(x, y);
  if (!at || at.startContainer.nodeType !== 3) return '';
  const { pieces } = read(), first = pieces.indexOf(at.startContainer);
  if (first < 0) return '';
  const box = page().createRange();
  box.selectNodeContents(at.startContainer);
  if (![...box.getClientRects()].some((one) => x >= one.left - 20 && x <= one.right + 20 && y >= one.top - 12 && y <= one.bottom + 12)) return '';
  let start = at.startOffset;
  while (start > 0 && !/\s/.test(at.startContainer.data[start - 1])) start--;
  let text = at.startContainer.data.slice(start);
  for (let next = first + 1; next < pieces.length && text.length < 200; next++) text += (pieces[next].parentNode.closest('p,li,h1,h2,h3,h4,h5,h6,td,th,div') === at.startContainer.parentNode.closest('p,li,h1,h2,h3,h4,h5,h6,td,th,div') ? '' : ' ') + pieces[next].data;
  return text.replace(/\s+/g, ' ').slice(0, 200);
}

function follow(link) {
  const address = link.getAttribute('href') ?? link.getAttributeNS('http://www.w3.org/1999/xlink', 'href');
  let target;
  try { target = new URL(address, page().baseURI); } catch { return; }
  if (target.origin !== location.origin) return say({ at: 'link', address: target.href });
  const book = target.pathname.startsWith('/part/') ? decodeURIComponent(target.pathname.slice(6)) : '';
  if (book === path) go(decodeURIComponent(target.hash.slice(1)));
  else if (book) say({ at: 'link', address: `part:${book}${decodeURIComponent(target.hash)}` });
}

function go(id) {
  const place = id && (page().getElementById(id) ?? page().getElementsByName?.(id)[0]);
  if (place) place.scrollIntoView(); else page().defaultView.scrollTo(0, 0);
}

function listen() {
  const book = page();
  let last = null, timer = 0, down = null;
  const touch = () => { touched = performance.now(); };
  book.addEventListener('touchstart', (event) => {
    touch();
    const point = event.touches[0], place = scroller();
    down = { x: point.screenX, y: point.screenY, top: place.scrollTop <= 1, end: place.scrollTop + place.clientHeight >= place.scrollHeight - 2, chosen: !book.getSelection().isCollapsed };
  }, { passive: true });
  book.addEventListener('touchmove', touch, { passive: true });
  book.addEventListener('touchend', (event) => {
    touch();
    const point = event.changedTouches[0], moved = down && point.screenY - down.y, across = down && Math.abs(point.screenX - down.x);
    // Pulling on past the end of a chapter asks for the next one.
    if (down && !down.chosen && Math.abs(moved) > 90 && Math.abs(moved) > across * 2 && (moved < 0 ? down.end : down.top)) say({ at: 'edge', step: moved < 0 ? 1 : -1 });
  }, { passive: true });
  book.addEventListener('scroll', touchIfHeld, { passive: true });
  function touchIfHeld() { if (performance.now() - touched < 400) touch(); }
  book.addEventListener('click', (event) => {
    event.preventDefault();
    const link = event.target.closest?.('a[href]') ?? event.target.closest?.('a');
    if (link && (link.hasAttribute('href') || link.hasAttributeNS('http://www.w3.org/1999/xlink', 'href'))) return follow(link);
    if (down?.chosen) return void (down = null);
    const now = performance.now();
    if (last && now - last.at < twice && Math.hypot(event.clientX - last.x, event.clientY - last.y) < 40) {
      clearTimeout(timer);
      last = null;
      const text = textFrom(event.clientX, event.clientY);
      if (text) say({ at: 'readFrom', text });
      return;
    }
    last = { at: now, x: event.clientX, y: event.clientY };
    timer = setTimeout(() => say({ at: 'tap' }), twice);
  }, true);
}

frame.addEventListener('load', () => {
  if (!path || !page()) return;
  // A chapter with an error in its XML is read as forgiving HTML instead.
  if (page().querySelector('parsererror') && !page().location.search) return void page().location.replace(`${part(path)}?as=html`);
  letters = null; spoken = null; held = null; touched = -quiet;
  fit(); paint(); listen(); go(wanted);
  say({ at: 'shown', path });
  page().fonts?.ready.then(() => mark(false));
});
new ResizeObserver(() => { if (path && page()?.documentElement) { fit(); mark(false); } }).observe(sheet);

globalThis.vern = {
  show: (chapter, id = '') => {
    if (chapter === path) { go(id); return say({ at: 'shown', path }); }
    path = chapter; wanted = id;
    frame.contentWindow.location.replace(part(chapter));
  },
  /** Marks [sentence], the one after [before] when the chapter says it more than once. Null takes the mark away. */
  highlight: (sentence, before = null) => {
    const start = (before && find(before, 0)?.[1]) || spoken?.[1] || 0;
    spoken = sentence ? find(sentence, start) : null;
    return mark(true);
  },
  tone: (next) => { colours = next; calm = !!next.calm; paint(); mark(false); },
  selection: () => String(page().getSelection()),
  clearSelection: () => page().getSelection().removeAllRanges(),
  /** Before and after the text changes its size: the text at the top stays there. */
  hold: () => { held = page().caretRangeFromPoint?.(frame.clientWidth / 2, 8) ?? null; },
  settle: () => {
    if (spoken) touched = -quiet;
    const top = held?.getClientRects()[0]?.top;
    if (top != null) page().defaultView.scrollBy(0, top - 8);
    held = null;
    mark(true);
  },
};
say({ at: 'ready' });
