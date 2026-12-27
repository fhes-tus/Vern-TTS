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
