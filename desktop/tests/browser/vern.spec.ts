import { expect, test, type Page } from '@playwright/test';

// The whole interface over a pretend backend. It shows that pages open and work together, not that Windows does.
test.beforeEach(async ({ page }) => {
  await page.addInitScript({ path: 'tests/browser/mock.js' });
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(String(error)));
  page.on('console', (line) => line.type() === 'error' && errors.push(line.text()));
  (page as Page & { errors?: string[] }).errors = errors;
  await page.goto('/');
  await expect(page.getByRole('button', { name: 'Home' })).toBeVisible();
});
test.afterEach(({ page }) => expect((page as Page & { errors?: string[] }).errors).toEqual([]));

const rail = (page: Page, name: string) => page.getByRole('navigation').getByRole('button', { name, exact: true }).click();
/** Selects some words of the first sentence that is on screen. */
async function select(page: Page) {
  for (const sentence of await page.locator('[data-s]').all()) {
    const box = await sentence.boundingBox();
    if (!box || box.x < 60 || box.y < 100 || box.y > 480 || box.width < 220) continue;
    await page.mouse.move(box.x + 6, box.y + 10);
    await page.mouse.down();
    await page.mouse.move(box.x + 180, box.y + 10, { steps: 4 });
    await page.mouse.up();
    return;
  }
  throw new Error('No sentence on screen');
}
async function read(page: Page) {
  await rail(page, 'Library');
  await page.locator('.book-grid').getByRole('button', { name: /Pride and Prejudice/ }).first().click();
  await page.locator('.pane-actions').getByRole('button', { name: 'Continue' }).click();
  await expect(page.locator('[data-s]').first()).toBeAttached();
}

test('every main page opens and fits the smallest window', async ({ page }) => {
  await page.setViewportSize({ width: 900, height: 640 });
  for (const name of ['Library', 'Study', 'Notes', 'Home']) {
    await rail(page, name);
    await expect(page.locator('h1').first()).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), name).toBe(true);
  }
});
test('a passage can be highlighted, and a page turned with the keyboard', async ({ page }) => {
  await read(page);
  await select(page);
  await page.locator('.passage-bar .dot').nth(1).click();
  await expect.poll(() => page.evaluate(() => (window as never as { __mock: { calls: string[] } }).__mock.calls.includes('save_highlight'))).toBe(true);
  const flow = page.locator('.flow');
  const before = await flow.getAttribute('style');
  await page.keyboard.press('ArrowRight');
  await expect(flow).not.toHaveAttribute('style', before!);
});
test('a file becomes a book that can be read', async ({ page }) => {
  await page.keyboard.press('Control+o');
  await page.locator('dialog input[type=file]').setInputFiles({ name: 'Rain.md', mimeType: 'text/markdown', buffer: Buffer.from('# Rain\n\nIt rained all day. Nobody minded.') });
  await page.locator('.pane-actions').getByRole('button', { name: 'Read' }).click();
  await expect(page.getByText('Nobody minded.')).toBeVisible();
});
test('a note is saved while it is written', async ({ page }) => {
  await rail(page, 'Notes');
  await page.getByRole('button', { name: 'New note' }).click();
  await page.getByPlaceholder('Title').fill('Groceries');
  await page.getByPlaceholder('Start writing').fill('Tea and bread');
  await expect(page.locator('.note-card', { hasText: 'Groceries' })).toBeVisible();
});
test('a search in Discover goes on to a book site, which stays inside Vern', async ({ page }) => {
  await rail(page, 'Library');
  await page.getByRole('tab', { name: 'Discover' }).click();
  await page.getByRole('button', { name: 'Search', exact: true }).click();
  await page.getByPlaceholder('Search classics and book sites').fill('Emma');
  await page.getByRole('button', { name: /Standard Ebooks/ }).click();
  await expect(page.getByRole('heading', { name: 'Standard Ebooks' })).toBeVisible();
  await expect(page.getByPlaceholder('Search Standard Ebooks')).toHaveValue('Emma');
  const calls = () => page.evaluate(() => (window as never as { __mock: { calls: string[] } }).__mock.calls);
  await expect.poll(calls).toContain('open_book_site');
  await page.getByRole('button', { name: 'Close' }).click();
  await expect.poll(calls).toContain('close_book_site');
});
/** One page with a coloured picture between two paragraphs. */
function pdfWithPicture() {
  const pixels = Buffer.alloc(100 * 100 * 3);
  for (let n = 0; n < 10_000; n++) pixels.set([240, (n % 100) * 2, 40], n * 3);
  const words = 'BT /F 14 Tf 50 740 Td (The first paragraph ends above the picture.) Tj ET BT /F 14 Tf 50 380 Td (The second paragraph begins under the picture.) Tj ET q 300 0 0 300 150 410 cm /P Do Q';
  const objects = [
    '<< /Type /Catalog /Pages 2 0 R >>',
    '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 800] /Contents 4 0 R /Resources << /Font << /F 5 0 R >> /XObject << /P 6 0 R >> >> >>',
    `<< /Length ${words.length} >>\nstream\n${words}\nendstream`,
    '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
    `<< /Type /XObject /Subtype /Image /Width 100 /Height 100 /ColorSpace /DeviceRGB /BitsPerComponent 8 /Length ${pixels.length} >>\nstream\n${pixels.toString('latin1')}\nendstream`,
  ];
  let file = '%PDF-1.4\n';
  const places = objects.map((object, n) => {
    const at = file.length;
    file += `${n + 1} 0 obj\n${object}\nendobj\n`;
    return at;
  });
  const table = file.length;
  file += `xref\n0 7\n0000000000 65535 f \n${places.map((at) => `${String(at).padStart(10, '0')} 00000 n \n`).join('')}trailer\n<< /Size 7 /Root 1 0 R >>\nstartxref\n${table}\n%%EOF`;
  return Buffer.from(file, 'latin1');
}
test('the pictures of a PDF stand in its text, and keep their colours on dark pages', async ({ page }) => {
  await page.evaluate(() => sessionStorage.setItem('settings', JSON.stringify({ theme: 'dark' })));
  await page.reload();
  await expect(page.getByRole('button', { name: 'Home' })).toBeVisible();
  await page.keyboard.press('Control+o');
  await page.locator('dialog input[type=file]').setInputFiles({ name: 'Rocks.pdf', mimeType: 'application/pdf', buffer: pdfWithPicture() });
  await page.locator('.pane-actions').getByRole('button', { name: 'Read' }).click();
  await expect(page.locator('figure img[data-picture]')).toHaveAttribute('src', /^blob:/, { timeout: 15_000 });
  const order = await page.locator('.text').evaluate((text) => text.textContent.split(/\n+/).length && [...text.querySelectorAll('[data-s], figure')].map((one) => one.tagName));
  expect(order).toEqual(['SPAN', 'FIGURE', 'SPAN']);
  await page.screenshot({ path: 'test-results/pdf-text.png' });
  await page.getByRole('button', { name: 'Original', exact: true }).click();
  await expect(page.locator('.pdf-page.dimmed .patch')).toHaveCount(1);
  await page.screenshot({ path: 'test-results/pdf-dark.png' });
});
test('the speed reader reads aloud and its words follow the voice', async ({ page }) => {
  await read(page);
  await page.getByRole('button', { name: 'More', exact: true }).click();
  await page.getByRole('menuitem', { name: 'Speed read' }).click();
  await page.getByRole('button', { name: 'Read aloud' }).click();
  await expect(page.getByRole('slider', { name: 'Voice speed' })).toBeVisible();
  const word = page.locator('.speed .listen-times span').first();
  const before = await word.innerText();
  await page.getByRole('button', { name: 'Start (Space)' }).click();
  await expect(page.getByRole('button', { name: 'Pause (Space)' })).toBeVisible();
  await expect(word).not.toHaveText(before);
  await page.screenshot({ path: 'test-results/speed.png' });
  await page.getByRole('button', { name: 'Pause (Space)' }).click();
  await expect(page.getByRole('button', { name: 'Start (Space)' })).toBeVisible();
});
test('tips show one at a time and stay away once they were read', async ({ page }) => {
  await page.evaluate(() => sessionStorage.setItem('ui', JSON.stringify({ tips: {} })));
  await page.reload();
  await expect(page.getByRole('button', { name: 'Home' })).toBeVisible();
  const tip = page.locator('.tip');
  await expect(tip).toContainText('Daily goal');
  await page.screenshot({ path: 'test-results/tip.png' });
  await tip.getByRole('button', { name: 'Got it' }).click();
  await expect(tip).toContainText('Add a book');
  await rail(page, 'Library');
  await expect(tip).toContainText('Your library');
  await tip.getByRole('button', { name: 'Got it' }).click();
  await expect(tip).toContainText('Sort');
  await page.getByRole('button', { name: 'Sort' }).click(); // Using the thing is as good as reading about it.
  await page.keyboard.press('Escape');
  await expect(tip).toContainText('Covers or a list');
});
test('a quiz is answered with mouse and keyboard together, and nothing is skipped', async ({ page }) => {
  await rail(page, 'Study');
  await page.locator('.tile', { hasText: 'Quizzes' }).click();
  await page.getByRole('button', { name: 'Try again' }).click();
  await page.keyboard.press('a');
  await page.getByRole('button', { name: 'Check answer' }).click();
  await page.getByRole('button', { name: 'Next question' }).click();
  await page.keyboard.press('a');
  await page.keyboard.press('Enter');
  await expect(page.locator('.why')).toBeVisible();
  await page.getByRole('button', { name: 'See the result' }).click();
  await expect(page.getByText('2 of 2 right')).toBeVisible();
});

test('the home card holds its buttons beside an open book at every window width', async ({ page }) => {
  for (const width of [860, 1000, 1081, 1200, 1300, 1301, 1344, 1361, 1600, 1920]) {
    await page.setViewportSize({ width, height: 760 });
    for (const open of [false, true]) {
      await rail(page, 'Home');
      if (open) await page.locator('.hero .cover').click();
      const outside = await page.locator('.hero').evaluate((card) => {
        const edge = card.getBoundingClientRect().right - 10;
        return [...card.querySelectorAll('.hero-actions > *')].filter((one) => one.getBoundingClientRect().right > edge).length;
      });
      expect(outside, `${width} wide, book ${open ? 'open' : 'closed'}`).toBe(0);
      if (open) await page.getByRole('button', { name: 'Close details' }).click();
    }
  }
});
