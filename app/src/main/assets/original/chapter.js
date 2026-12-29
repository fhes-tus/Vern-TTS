// Shows chapters as their book designed them, one under the other; a page of the pager is a list of one. Each stands in a locked
// frame that runs no scripts and is as tall as its chapter, so that this page alone scrolls. Everything is done from outside the frames.
const say = (answer) => globalThis.Vern.say(JSON.stringify(answer));
const sheet = document.getElementById('sheet'), aside = document.getElementById('aside');
const xhtml = 'http://www.w3.org/1999/xhtml';
const quiet = 3000, twice = 280, still = 160;
/** What the bar of the app covers at the top while it is shown; the page has as much room there (chapter.html). */
const bar = 56;
/** Screens above and below that are made ready, and that are kept. */
const ahead = 2.5, kept = 7;
let column = [], colours = null, zoom = 1, spoken = null, follows = true, wanted = null, reported = -1;
let touched = -quiet, byHand = false, down = false, rest = 0, tending = 0, visiting = null, left = null, pinching = null, wide = 0, tall = 0;

const page = (chapter) => { try { return chapter?.ready ? chapter.frame?.contentDocument : null; } catch { return null; } };
const part = (path) => `/part/${path.split('/').map(encodeURIComponent).join('/')}`;
const top = (chapter) => chapter.box.getBoundingClientRect().top + scrollY;
const shown = () => (visiting ? [visiting] : column);
const styled = (one, rules) => { for (const [name, value] of Object.entries(rules)) one.style.setProperty(name, value, 'important'); };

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
function read(chapter) {
  if (chapter.letters) return chapter.letters;
  const book = page(chapter), pieces = [], piece = [], place = [];
  const walk = book.createTreeWalker(book.body ?? book.documentElement, NodeFilter.SHOW_TEXT, (node) => /^(script|style|title|noscript)$/i.test(node.parentNode.localName) ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT);
  const parts = [];
  for (let node; (node = walk.nextNode());) {
    const index = pieces.push(node) - 1;
    parts.push(fold(node.data, (at) => { piece.push(index); place.push(at); }));
  }
  return (chapter.letters = { text: parts.join(''), pieces, piece, place });
}

/** Where the chapter says [sentence]: the first time after [from], or the first of all. */
function find(chapter, sentence, from = 0) {
  const { text } = read(chapter), looked = fold(sentence), ends = 24;
  if (looked.length < 2) return null;
  const first = (part) => { const next = text.indexOf(part, from); return next >= 0 ? next : text.indexOf(part); };
  const whole = first(looked);
  if (whole >= 0) return [whole, whole + looked.length];
  if (looked.length < ends * 2) return null;
  const head = first(looked.slice(0, ends)), tail = head < 0 ? -1 : text.indexOf(looked.slice(-ends), head + ends);
  const long = tail + ends - head;
  return tail < 0 || long > looked.length * 1.6 || long < looked.length * 0.6 ? null : [head, tail + ends];
}

/** One box for each line of the letters from [start] to [end], in the chapter's own places. */
function boxes(chapter, [start, end]) {
  const { pieces, piece, place } = read(chapter), lines = [], book = page(chapter), view = book.defaultView;
  for (let at = start; at < end;) {
    let last = at;
    while (last + 1 < end && piece[last + 1] === piece[at]) last++;
    const range = book.createRange();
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

const chapterSpoken = () => (visiting ? null : column.find((one) => one.index === spoken?.index));

/** The place of the spoken sentence on the screen; null while its chapter is not there. */
function spokenPlace() {
  const chapter = chapterSpoken();
  if (!spoken?.lines?.length || !page(chapter)) return null;
  const from = chapter.box.getBoundingClientRect().top;
  return { top: from + spoken.lines[0].top * chapter.scale, bottom: from + spoken.lines.at(-1).bottom * chapter.scale };
}
const inView = (place) => !!place && place.bottom > 0 && place.top < innerHeight;

/** Marks the spoken sentence; the marks lie beside the book's own content, so they move with it. */
function mark() {
  for (const chapter of column) page(chapter)?.querySelector('vern-marks')?.remove();
  const chapter = chapterSpoken(), book = page(chapter);
  if (spoken) spoken.lines = null;
  if (!book?.documentElement || !spoken.range) return 0;
  const lines = (spoken.lines = boxes(chapter, spoken.range)), layer = book.createElementNS(xhtml, 'vern-marks');
  layer.setAttribute('aria-hidden', 'true');
  styled(layer, { all: 'initial', position: 'absolute', left: '0', top: '0', width: '0', height: '0', 'pointer-events': 'none', 'mix-blend-mode': colours?.dark ? 'screen' : 'multiply' });
  for (const line of lines) {
    const box = book.createElementNS(xhtml, 'vern-mark');
    styled(box, { all: 'initial', display: 'block', position: 'absolute', left: `${line.left - 2}px`, top: `${line.top - 1}px`, width: `${line.right - line.left + 4}px`, height: `${line.bottom - line.top + 2}px`,
      'background-color': colours?.mark ?? '#ffe08299', 'border-radius': '3px', 'pointer-events': 'none' });
    layer.append(box);
  }
  book.documentElement.append(layer);
  return lines.length;
}

const move = (to) => scrollTo({ top: to, behavior: colours?.calm || Math.abs(to - scrollY) > innerHeight * 1.5 ? 'instant' : 'smooth' });

/** Brings the spoken sentence into sight, unless the reader has gone elsewhere: then the page stays until the voice comes there. */
function keepUp() {
  const place = spokenPlace();
  if (!spoken || visiting) return;
  if (!follows && inView(place)) follows = true;
  if (!follows || down || performance.now() - touched < quiet) return;
  byHand = false;
  tell(chapterSpoken());
  if (!place) {
    const chapter = chapterSpoken(), box = chapter?.box.getBoundingClientRect();
    // Not here yet: its chapter is fetched, and this is asked again when it stands. Words that are not found leave its first page.
    if (chapter && !chapter.ready) { if (!wanted) wanted = { index: spoken.index, id: '' }; reach(chapter); }
    else if (chapter && (box.bottom <= 0 || box.top >= innerHeight)) go(chapter);
    return;
  }
  if (place.top < innerHeight / 6 || place.bottom > (innerHeight * 5) / 6) move(scrollY + place.top - innerHeight / 4);
}

function locate() {
  const chapter = chapterSpoken();
  if (!spoken || spoken.range || !page(chapter)) return;
  const start = (spoken.before && find(chapter, spoken.before, 0)?.[1]) || spoken.from || 0;
  spoken.range = find(chapter, spoken.sentence, start);
}

function paint(chapter) {
  const book = page(chapter);
  if (!book?.documentElement || !colours) return;
  book.querySelector('style[data-vern]')?.remove();
  const style = book.createElementNS(xhtml, 'style');
  style.setAttribute('data-vern', '');
  const pictures = ':not(img):not(svg):not(svg *):not(picture):not(video):not(canvas):not(vern-marks):not(vern-marks *)';
  style.textContent = 'img,svg,video{max-width:100%!important}img{max-height:calc(100*var(--vern-vh));object-fit:contain}pre{white-space:pre-wrap!important;overflow-wrap:break-word}html{-webkit-text-size-adjust:none}' +
    // The frame is as tall as the chapter, so nothing in it may take its height from the frame.
    (chapter.fixed ? '' : 'html,body{height:auto!important;min-height:0!important;max-height:none!important}html{overflow-x:auto!important;overflow-y:hidden!important}body{overflow:visible!important}') +
    (colours.own ? '' : `html,body{background:transparent!important}*${pictures}{color:${colours.ink}!important;background-color:transparent!important;background-image:none!important;border-color:currentColor;text-shadow:none!important}` +
      `a[href]${pictures},a[href] *${pictures}{color:${colours.link}!important}th{background-color:${colours.paper}!important}` +
      // Drawings and equations are often black on nothing.
      (colours.dark ? 'img,svg{background-color:#fff!important}' : ''));
  (book.head ?? book.documentElement).append(style);
}

/** Sizes counted in screens would be counted in whole chapters inside the tall frame. */
function screens(chapter) {
  const book = page(chapter), high = /(-?\d*\.?\d+)(?:[sld]?v(?:h|b|max))\b/g;
  const change = (style) => {
    for (const name of [...(style ?? [])]) {
      const value = style.getPropertyValue(name);
      if (value.search(high) >= 0) style.setProperty(name, value.replace(high, 'calc($1*var(--vern-vh))'), style.getPropertyPriority(name));
    }
  };
  const visit = (rules) => { for (const rule of rules) { if (rule.style) change(rule.style); try { if (rule.cssRules) visit(rule.cssRules); if (rule.styleSheet) visit(rule.styleSheet.cssRules); } catch { /* a sheet from elsewhere */ } } };
  for (const one of book.styleSheets) try { visit(one.cssRules); } catch { /* a sheet from elsewhere */ }
  for (const one of book.querySelectorAll('[style*="v"]')) change(one.style);
}

/** Gives the frame its width for the size of the text, and the box the height of the chapter. True when that changed. */
function measure(chapter) {
  const book = page(chapter);
  if (!book?.documentElement) return false;
  const root = book.documentElement, before = chapter.height;
  if (chapter.fixed) {
    chapter.scale = (wide / chapter.fixed[0]) * zoom;
    styled(chapter.frame, { width: `${chapter.fixed[0]}px`, height: `${chapter.fixed[1]}px`, transform: `scale(${chapter.scale})` });
    chapter.height = chapter.fixed[1] * chapter.scale;
  } else {
    chapter.scale = zoom;
    root.style.setProperty('--vern-vh', `${tall / zoom / 100}px`);
    styled(chapter.frame, { width: `${wide / zoom}px`, height: `${tall / zoom}px`, transform: zoom === 1 ? 'none' : `scale(${zoom})` });
    // Content that is placed freely reaches out of the page's own box.
    const inside = root.scrollHeight > root.clientHeight + 1 ? root.scrollHeight : Math.max(1, Math.min(root.getBoundingClientRect().height, root.scrollHeight));
    chapter.height = Math.ceil(inside * zoom);
    chapter.frame.style.setProperty('height', `${chapter.height / zoom}px`, 'important');
  }
  chapter.known = true;
  styled(chapter.box, { width: chapter.fixed ? `${wide * zoom}px` : '100%', height: `${chapter.height}px` });
  return Math.abs((before ?? 0) - chapter.height) > 0.5;
}

/** Chapters that were not seen yet take the room their length of text asks for. */
function guess() {
  const seen = column.filter((one) => one.known && one.size > 400);
  const each = seen.length ? seen.reduce((sum, one) => sum + one.height, 0) / seen.reduce((sum, one) => sum + one.size, 0) : (190 * zoom * zoom) / Math.max(1, wide);
  for (const one of column) if (!one.known) {
    one.height = Math.max(tall / 3, one.size * each);
    styled(one.box, { width: '100%', height: `${one.height}px` });
  }
}

/** What is at the top of the screen, so that it can be put back there after everything changed its size. */
function hold(x = innerWidth / 2, y = bar + 8) {
  const chapter = under(y) ?? shown()[0];
  if (!chapter) return null;
  const box = chapter.box.getBoundingClientRect(), inside = point(chapter, x, Math.max(y, box.top + 1));
  const range = page(chapter)?.caretRangeFromPoint?.(inside.x, inside.y) ?? null, line = range?.getClientRects()[0];
  return { chapter, range: line ? range : null, off: line ? line.top * chapter.scale + box.top - y : 0, y, part: (y - box.top) / Math.max(1, box.height) };
}
function settle(held) {
  if (!held) return;
  const box = held.chapter.box.getBoundingClientRect(), line = page(held.chapter) ? held.range?.getClientRects()[0] : null;
  scrollBy({ top: line ? box.top + line.top * held.chapter.scale - held.y - held.off : box.top + held.part * box.height - held.y, behavior: 'instant' });
}

function resize(held = hold()) {
  wide = document.documentElement.clientWidth - 28; tall = innerHeight;
  if (wide <= 0 || !tall) return;
  if (!visiting) for (const one of column) one.known = one.ready;
  // Hidden chapters have no size; they are measured when they are back.
  for (const one of shown()) if (one.ready) measure(one);
  if (!visiting) { guess(); mark(); }
  settle(held);
  tend();
}

/** The chapter at this height of the screen. */
function under(y) {
  return shown().find((one) => { const box = one.box.getBoundingClientRect(); return box.top <= y && box.bottom > y; });
}
function point(chapter, x, y) {
  const box = chapter.box.getBoundingClientRect();
  return { x: (x - box.left) / chapter.scale, y: (y - box.top) / chapter.scale };
}

/** The text from the touched word on, for finding its sentence. */
function textFrom(chapter, x, y) {
  const book = page(chapter), at = book?.caretRangeFromPoint?.(x, y);
  if (!at || at.startContainer.nodeType !== 3) return '';
  const { pieces } = read(chapter), first = pieces.indexOf(at.startContainer);
  if (first < 0) return '';
  const box = book.createRange();
  box.selectNodeContents(at.startContainer);
  if (![...box.getClientRects()].some((one) => x >= one.left - 20 && x <= one.right + 20 && y >= one.top - 12 && y <= one.bottom + 12)) return '';
  let start = at.startOffset;
  while (start > 0 && !/\s/.test(at.startContainer.data[start - 1])) start--;
  const block = 'p,li,h1,h2,h3,h4,h5,h6,td,th,div';
  let text = at.startContainer.data.slice(start);
  for (let next = first + 1; next < pieces.length && text.length < 200; next++) text += (pieces[next].parentNode.closest(block) === at.startContainer.parentNode.closest(block) ? '' : ' ') + pieces[next].data;
  return text.replace(/\s+/g, ' ').slice(0, 200);
}

function open(chapter, link) {
  const address = link.getAttribute('href') ?? link.getAttributeNS('http://www.w3.org/1999/xlink', 'href');
  let target;
  try { target = new URL(address, page(chapter).baseURI); } catch { return; }
  if (target.origin !== location.origin) return say({ at: 'link', address: target.href });
  const book = target.pathname.startsWith('/part/') ? decodeURIComponent(target.pathname.slice(6)) : '';
  if (!book) return;
  const id = decodeURIComponent(target.hash.slice(1)), here = shown().find((one) => one.path === book);
  if (here) { follows = false; go(here, id); } else say({ at: 'link', address: `part:${book}${id && `#${id}`}` });
}

/** Puts the chapter, or the place [id] in it, at the top of the screen. */
function go(chapter, id = '') {
  const book = page(chapter);
  if (!book) { wanted = { index: chapter.index, id }; return reach(chapter); }
  const place = id && (book.getElementById(id) ?? book.getElementsByName?.(id)[0]);
  const from = top(chapter);
  scrollTo({ top: from + (place ? place.getBoundingClientRect().top * chapter.scale - 8 : 0) - bar, behavior: 'instant' });
  tend();
}

/** Goes to a chapter that is still to be fetched. */
function reach(chapter) {
  scrollTo({ top: top(chapter) - bar, behavior: 'instant' });
  tend();
}

function tell(chapter) {
  if (visiting || column.length < 2 || !chapter || chapter.index === reported) return;
  reported = chapter.index;
  say({ at: 'chapter', index: reported });
}
/** The chapter the reader looks at; the last ones may be too short to reach the middle. */
function current() {
  return scrollY + innerHeight >= document.documentElement.scrollHeight - 2 ? shown().at(-1) : under(innerHeight * 0.4) ?? under(innerHeight * 0.1);
}

/** The finger has left and the page has come to rest. It may still go on by itself, when it was only held up: it is the reader's until the page moves for the voice. */
function rested() {
  if (down || !byHand) return;
  const chapter = current();
  tell(chapter);
  tend();
  if (visiting || !chapter) return;
  follows = inView(spokenPlace());
  if (follows || !page(chapter)) return;
  const box = chapter.box.getBoundingClientRect();
  let text = '';
  for (let y = Math.max(box.top, 0) + 14; !text && y < Math.min(box.bottom, innerHeight * 0.7); y += 18) for (const x of [0.12, 0.5]) { const at = point(chapter, box.left + box.width * x, y); text ||= textFrom(chapter, at.x, at.y); }
  say({ at: 'seen', index: chapter.index, text });
}

function listen(chapter) {
  const book = page(chapter);
  let last = null, timer = 0, chosen = false;
  book.addEventListener('touchstart', (event) => {
    touched = performance.now(); down = true; chosen = !book.getSelection().isCollapsed;
    // Only on what is wide itself: beside a wide table a finger still turns the page.
    if (book.documentElement.scrollWidth > book.documentElement.clientWidth + 1 && (event.target.closest?.('table,pre,figure,svg,img,math')?.getBoundingClientRect().width ?? 0) > book.defaultView.innerWidth) say({ at: 'sideways' });
  }, { passive: true });
  book.addEventListener('click', (event) => {
    event.preventDefault();
    const link = event.target.closest?.('a[href]') ?? event.target.closest?.('a');
    if (link && (link.hasAttribute('href') || link.hasAttributeNS('http://www.w3.org/1999/xlink', 'href'))) return open(chapter, link);
    if (chosen) return void (chosen = false);
    const now = performance.now();
    if (last && now - last.at < twice && Math.hypot(event.clientX - last.x, event.clientY - last.y) < 40) {
      clearTimeout(timer);
      last = null;
      const text = textFrom(chapter, event.clientX, event.clientY);
      if (text) say({ at: 'readFrom', index: chapter.index, text });
      return;
    }
    last = { at: now, x: event.clientX, y: event.clientY };
    timer = setTimeout(() => say({ at: 'tap' }), twice);
  }, true);
  moves(book);
}
/** Tells a scroll of the reader's from one of ours. */
function moves(book) {
  const pass = { passive: true };
  book.addEventListener('touchmove', () => { touched = performance.now(); byHand = true; }, pass);
  for (const end of ['touchend', 'touchcancel']) book.addEventListener(end, (event) => { touched = performance.now(); down = event.touches.length > 0; calm(); }, pass);
  book.addEventListener('wheel', () => { touched = performance.now(); byHand = true; calm(); }, pass);
}
const calm = () => { clearTimeout(rest); rest = setTimeout(rested, still); };

function make(chapter, into) {
  chapter.box = document.createElement('section');
  into.append(chapter.box);
  return chapter;
}

function load(chapter) {
  if (chapter.frame) return;
  const frame = (chapter.frame = document.createElement('iframe'));
  // Vern reads the chapter from outside; nothing in it may run.
  frame.setAttribute('sandbox', 'allow-same-origin');
  frame.title = chapter.title ?? '';
  frame.addEventListener('load', () => {
    if (chapter.frame !== frame) return;
    const book = frame.contentDocument;
    if (!book?.documentElement || book.URL === 'about:blank') return;
    // A chapter with an error in its XML is read as forgiving HTML instead.
    if (book.querySelector('parsererror') && !book.location.search) return void book.location.replace(`${part(chapter.path)}?as=html`);
    chapter.ready = true;
    const size = book.querySelector('meta[name="viewport" i]')?.getAttribute('content') ?? '';
    const across = +(/width\s*=\s*(\d+)/.exec(size)?.[1] ?? 0), high = +(/height\s*=\s*(\d+)/.exec(size)?.[1] ?? 0);
    chapter.fixed = across && high ? [across, high] : null;
    paint(chapter); screens(chapter); listen(chapter);
    stand(chapter);
    chapter.watch = new ResizeObserver(() => { if (chapter.ready && !pinching && shown().includes(chapter) && measure(chapter) && !visiting) { mark(); guess(); } });
    chapter.watch.observe(book.documentElement);
    book.fonts?.ready.then(() => { if (chapter.frame === frame && shown().includes(chapter)) { measure(chapter); if (!visiting) mark(); } });
  });
  frame.src = part(chapter.path);
  chapter.box.append(frame);
}

/** The chapter is there: it takes its place, and what waited for it goes on. */
function stand(chapter) {
  // The browser keeps the page in its place when a chapter above the screen finds its height (scroll anchoring).
  measure(chapter);
  if (!visiting) guess();
  frameShown(chapter);
  if (spoken?.index === chapter.index && !visiting) { locate(); mark(); }
  if (wanted && !visiting && wanted.index === chapter.index) { const { id } = wanted; wanted = null; go(chapter, id); if (follows && !id) keepUp(); }
  else if (chapter === visiting) go(chapter, chapter.id);
  else keepUp();
  tend();
}
function frameShown(chapter) {
  styled(chapter.frame, { visibility: 'visible' });
  say({ at: 'shown', index: chapter.index, path: chapter.path });
}

function drop(chapter) {
  chapter.watch?.disconnect();
  chapter.frame?.remove();
  Object.assign(chapter, { frame: null, ready: false, letters: null, watch: null });
  if (spoken?.index === chapter.index) { spoken.range = null; spoken.lines = null; }
}

/** Fetches the chapters on the screen and near it, nearest first and one at a time, and lets the far ones go. */
function tend() {
  if (tending) return;
  tending = requestAnimationFrame(() => {
    tending = 0;
    if (visiting || !tall) return;
    const away = (one) => { const box = one.box.getBoundingClientRect(); return Math.max(0, box.top - innerHeight, -box.bottom) / innerHeight; };
    const far = column.map((one) => [away(one), one]).sort((a, b) => a[0] - b[0]);
    for (const [screens, one] of far) if (one.frame && screens > kept && !down) drop(one);
    const loading = column.some((one) => one.frame && !one.ready);
    for (const [screens, one] of far) {
      if (one.frame || screens > ahead) continue;
      if (screens > 0 && loading) break;
      load(one);
      if (screens > 0) break;
    }
  });
}

addEventListener('scroll', () => {
  if (visiting) return;
  if (byHand) { touched = performance.now(); tell(current()); }
  tend();
  calm();
}, { passive: true });
moves(document);
document.addEventListener('touchstart', () => { touched = performance.now(); down = true; }, { passive: true });
new ResizeObserver(() => { if (document.documentElement.clientWidth - 28 !== wide && !pinching) resize(); }).observe(document.documentElement);
addEventListener('resize', () => { if (innerHeight !== tall && !pinching) resize(); });

globalThis.vern = {
  /** The [chapters] to show, [{path, title, size, index}], and the one to begin with. */
  open: (chapters, index = 0, id = '') => {
    vern.back();
    if (column.length !== chapters.length || column.some((one, at) => one.path !== chapters[at].path)) {
      column.forEach(drop);
      sheet.replaceChildren();
      wide = document.documentElement.clientWidth - 28; tall = innerHeight;
      column = chapters.map((one, at) => make({ index: at, size: 0, scale: zoom, ...one }, sheet));
      spoken = null;
      guess();
    }
    const first = column.find((one) => one.index === index);
    reported = index; follows = true; byHand = false; wanted = null; touched = -quiet;
    if (first?.ready) say({ at: 'shown', index, path: first.path });
    if (first) go(first, id);
  },
  /** To the top of a chapter, or to a place in it. */
  go: (index, id = '') => {
    vern.back();
    const chapter = column.find((one) => one.index === index);
    if (!chapter) return;
    follows = false; byHand = false; reported = index;
    go(chapter, id);
  },
  /** A part that the book keeps out of its order, such as its notes, stands in for the chapters until [back]. */
  aside: (path, id = '') => {
    if (visiting) drop(visiting); else left = hold();
    aside.replaceChildren();
    sheet.hidden = true; aside.hidden = false;
    visiting = make({ index: -1, path, id, size: 0, scale: zoom }, aside);
    load(visiting);
  },
  back: () => {
    if (!visiting) return false;
    drop(visiting);
    visiting = null;
    aside.replaceChildren();
    aside.hidden = true; sheet.hidden = false;
    resize(left);
    return true;
  },
  /** Marks [sentence] of a chapter, the one after [before] when the chapter says it more than once. Null takes the mark away. */
  highlight: (index, sentence, before = null) => {
    const from = spoken?.index === index ? spoken.range?.[1] ?? 0 : 0;
    spoken = sentence ? { index, sentence, before, from, range: null, lines: null } : null;
    locate();
    const lines = mark();
    keepUp();
    return lines;
  },
  /** The reader asks for the place that is read. */
  follow: () => { vern.back(); follows = true; touched = -quiet; byHand = false; keepUp(); },
  tone: (next) => { colours = next; document.documentElement.style.background = next.paper; for (const one of [...column, visiting]) paint(one); mark(); },
  selection: () => { for (const one of shown()) { const text = String(page(one)?.getSelection() ?? ''); if (text) return { index: one.index, text }; } return null; },
  clearSelection: () => { for (const one of shown()) page(one)?.getSelection().removeAllRanges(); },
  /** The size of the text; the line at the top stays there. */
  size: (next) => { if (Math.abs(next - zoom) < 0.001) return; const held = hold(); zoom = next; resize(held); },
  /** Two fingers: the page grows between them at once, and is laid out anew when they leave. */
  pinch: (times, x, y) => {
    pinching ??= { held: hold(x, y), x: x + scrollX, y: y + scrollY };
    pinching.times = times;
    const all = visiting ? aside : sheet;
    all.style.transformOrigin = `${pinching.x}px ${pinching.y}px`;
    all.style.transform = `scale(${times})`;
  },
  pinched: () => {
    if (!pinching) return zoom;
    const { held, times } = pinching;
    pinching = null;
    sheet.style.transform = aside.style.transform = '';
    zoom *= times;
    resize(held);
    follows = inView(spokenPlace());
    return zoom;
  },
};
say({ at: 'ready' });
