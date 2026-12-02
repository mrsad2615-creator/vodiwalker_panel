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
    const bounds = await page.locator('.photo-surface').boundingBox();
    const x = bounds.x + bounds.width * 0.3, y = bounds.y + bounds.height / 2;
    const client = await page.context().newCDPSession(page);
    const touch = (type, points) => client.send('Input.dispatchTouchEvent', { type, touchPoints: points.map(([id, x, y]) => ({ id, x, y })) });
    // A diagonal start used to let the browser claim the gesture as page scroll.
    await touch('touchStart', [[1, x, y]]);
    await touch('touchMove', [[1, x + 2, y + 18]]);
    await touch('touchMove', [[1, x + 100, y + 22]]);
    await touch('touchEnd', []);
    assert.notEqual(await name(), first, 'diagonal touch should change photo');
    const second = await name();
    await page.mouse.move(x + 100, y);
    await page.mouse.down();
    await page.mouse.move(x, y, { steps: 8 });
    await page.mouse.up();
    assert.equal(await name(), first, 'mouse drag should return to the first photo');
    // Two-finger pinch must zoom the image, not change page or zoom the browser.
    await touch('touchStart', [[1, x, y], [2, x + 50, y]]);
    await touch('touchMove', [[1, x - 25, y], [2, x + 75, y]]);
    await touch('touchEnd', []);
    assert.equal(await name(), first);
    assert.match(await page.locator('.photo-surface img').getAttribute('style'), /scale\(2\)/);
    await page.mouse.move(x, y); await page.mouse.down(); await page.mouse.move(x + 90, y, { steps: 8 }); await page.mouse.up();
    assert.equal(await name(), first, 'dragging a zoomed image must not page');
    assert.match(await page.locator('.photo-surface img').getAttribute('style'), /translate\((?!0px, 0px)/);
    await page.locator('[data-action="next"]').click();
    assert.equal(await name(), second, 'next button must still work');
    await page.locator('[data-action="previous"]').click();
    assert.equal(await name(), first, 'previous button must still work');
    await page.locator('.photo-surface img').dblclick();
    assert.match(await page.locator('.photo-surface img').getAttribute('style'), /scale\(2\)/);
    await page.locator('.photo-surface img').dblclick();
    assert.equal(await page.locator('.photo-surface img').getAttribute('style'), null, 'second double click resets zoom');
    await touch('touchStart', [[1, x, y]]); await touch('touchEnd', []);
    await touch('touchStart', [[1, x, y]]); await touch('touchEnd', []);
    assert.match(await page.locator('.photo-surface img').getAttribute('style'), /scale\(2\)/, 'double tap zooms');
    // Repeat the diagonal gesture at a phone-sized viewport.
    await page.setViewportSize({ width: 390, height: 844 });
    await page.reload();
    await page.setInputFiles('#files', [
      { name: 'one.png', mimeType: 'image/png', buffer: png },
      { name: 'two.png', mimeType: 'image/png', buffer: png },
    ]);
    await page.locator('.tile').first().click();
    const phoneFirst = await name();
    const phone = await page.locator('.photo-surface').boundingBox();
    const px = phone.x + phone.width * .25, py = phone.y + phone.height * .5;
    await touch('touchStart', [[1, px, py]]);
    await touch('touchMove', [[1, px + 2, py + 18]]);
    await touch('touchMove', [[1, px + 90, py + 20]]);
    await touch('touchEnd', []);
    assert.notEqual(await name(), phoneFirst, 'phone-sized diagonal swipe changes photo');
    const phoneSecond = await name();
    await touch('touchStart', [[1, px, py]]);
    await touch('touchMove', [[1, px + 5, py + 90]]);
    await touch('touchEnd', []);
    assert.equal(await name(), phoneSecond, 'vertical drag must not change photo');
    console.log('Browser gesture checks passed on desktop and phone-sized views.');
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });
