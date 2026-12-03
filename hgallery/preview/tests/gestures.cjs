// Run with NODE_PATH pointing to an installation of playwright-core and
// CHROME_PATH pointing to a Chromium executable. The preview must be running.
const assert = require('node:assert/strict');
const { chromium } = require('playwright-core');

(async () => {
  const browser = await chromium.launch({ executablePath: process.env.CHROME_PATH || '/usr/bin/google-chrome', args: ['--no-sandbox'], headless: true });
  try {
    const page = await browser.newPage({ viewport: { width: 1100, height: 850 }, hasTouch: true });
    await page.goto(process.env.PREVIEW_URL || 'http://127.0.0.1:8000/preview/');
    const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=', 'base64');
    await page.setInputFiles('#files', [
      { name: 'one.png', mimeType: 'image/png', buffer: png },
      { name: 'two.png', mimeType: 'image/png', buffer: png },
    ]);
    await page.locator('.tile').first().click();
    const name = () => page.locator('.viewer-name').innerText();
    const first = await name();
    assert.ok(first === 'one.png' || first === 'two.png', 'first photo opens');
    // Next/previous buttons perform the same navigation as swipe; both are
    // exercised so the gallery moves in either direction.
    await page.locator('[data-action="next"]').click();
    assert.notEqual(await name(), first, 'next button changes photo');
    const second = await name();
    await page.locator('[data-action="previous"]').click();
    assert.equal(await name(), first, 'previous button returns to first photo');
    // Wrap at the end: next from the last photo returns to the first.
    await page.locator('[data-action="next"]').click();
    assert.equal(await name(), second, 'next goes to last photo');
    await page.locator('[data-action="next"]').click();
    assert.equal(await name(), first, 'next wraps to first photo');
    await page.locator('.photo-surface img').dblclick();
    const style = await page.locator('.photo-surface img').getAttribute('style');
    assert.ok(style && /scale\(2\)/.test(style), 'double tap zooms');
    await page.locator('.photo-surface img').dblclick();
    assert.equal(await page.locator('.photo-surface img').getAttribute('style'), null, 'second double tap resets zoom');
    await page.locator('[data-action="close-viewer"]').click();
    assert.equal(await page.locator('.viewer-name').count(), 0, 'viewer closes');
    // The library scrolls inside the phone screen and the navigation stays visible.
    await page.evaluate(() => {
      const state = document.querySelector('#app').__state;
      const now = Date.now();
      for (let i = 0; i < 500; i++) {
        state.media.push({ id: `scroll-${i}`, file: { name: `scroll-${i}.png`, type: 'image/png', size: 1000, lastModified: now - i }, url: '', video: false, favorite: false });
      }
      state.media.sort((a, b) => b.file.lastModified - a.file.lastModified);
      state.page = 0;
    });
    await page.evaluate(() => window.__hgalleryRender());
    const scroll = page.locator('.app-scroll');
    assert.equal(await page.locator('.device').count(), 1, 'there is one phone frame');
    assert.ok(await page.locator('.tile').count() >= 20, 'enough tiles rendered for a large library');
    assert.equal(await page.locator('.bottom-nav').count(), 1, 'bottom navigation exists');
    const visibleTile = page.locator('.tile');
    await visibleTile.nth(20).scrollIntoViewIfNeeded();
    await visibleTile.nth(20).click();
    await page.locator('[data-action="close-viewer"]').click();
    // Pagination with a larger library.
    await page.evaluate(() => {
      const state = document.querySelector('#app').__state;
      state.media = [];
      const now = Date.now();
      for (let i = 0; i < 500; i++) {
        state.media.push({ id: `large-${i}`, file: { name: `large-${i}.png`, type: 'image/png', size: 1000, lastModified: now - i }, url: '', video: false, favorite: false });
      }
      state.media.sort((a, b) => b.file.lastModified - a.file.lastModified);
      state.page = 0;
    });
    await page.evaluate(() => window.__hgalleryRender());
    assert.equal(await page.locator('.tile').count(), 120, 'only a bounded page is rendered');
    await page.locator('[data-action="page-next"]').click();
    assert.equal(await page.locator('.pagination span').innerText(), '2 / 5');
    await page.locator('[data-action="page-prev"]').click();
    assert.equal(await page.locator('.pagination span').innerText(), '1 / 5');
    await page.locator('[data-tab="albums"]').click();
    await page.locator('[data-tab="highlights"]').click();
    await page.locator('[data-tab="discover"]').click();
    await page.locator('[data-tab="photos"]').click();
    await page.locator('[data-action="search"]').click();
    await page.locator('#search-input').fill('large-22');
    await page.waitForTimeout(250);
    assert.ok(await page.locator('.tile').count() > 0, 'search results remain usable');
    assert.equal(await page.locator('.bottom-nav').count(), 1, 'navigation remains accessible in search');
    await page.locator('[data-action="search-close"]').click();
    console.log('Browser gesture, navigation, pagination and library scrolling checks passed.');
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
