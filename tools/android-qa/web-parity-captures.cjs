const { chromium } = require('playwright');
const { mkdirSync, writeFileSync } = require('node:fs');
const path = require('node:path');
const coverage = require('../../docs/android-parity-status.json');

(async () => {
  const browser = await chromium.launch();
  const output = 'qa-output/web-parity';
  const images = [];
  try {
    const page = await browser.newPage({
      viewport: { width: 393, height: 873 }, deviceScaleFactor: 1, isMobile: true,
      hasTouch: true, reducedMotion: 'reduce'
    });
    const errors = [];
    page.on('pageerror', error => errors.push(error.message));
    await page.goto('http://127.0.0.1:8000/', { waitUntil: 'domcontentloaded' });
    await page.waitForFunction(() => Boolean(window.__dynovaStore));
    const dispatch = action => page.evaluate(event => window.__dynovaStore.dispatch(event), action);
    const shot = async (target, file) => {
      await target.waitFor({ state: 'visible' });
      const fullPath = path.join(output, file);
      mkdirSync(path.dirname(fullPath), { recursive: true });
      await target.screenshot({ path: fullPath, animations: 'disabled' });
      images.push(file);
    };
    for (const language of ['PERSIAN', 'ENGLISH']) {
      await dispatch({ type: 'SET_SETTING', key: 'language', value: language });
      const locale = language === 'PERSIAN' ? 'fa' : 'en';
      for (const route of Object.keys(coverage.routes)) {
        await dispatch({ type: 'NAVIGATE', screen: route });
        await page.waitForFunction(screen => window.__dynovaStore.screen === screen, route);
        const name = route === 'ACTIVITY_LIBRARY' ? 'ACTIVITY_HUB' : route;
        // Capture only the app viewport. #app also contains the preview workbench toolbar,
        // phone bezel and device chrome, none of which exist in the native Compose host.
        await shot(page.locator('.phone-app-body'), `routes-${locale}/${name}.png`);
      }
    }
    await dispatch({ type: 'NAVIGATE', screen: 'DASHBOARD' });
    for (const entry of Object.keys(coverage.panels)) {
      const [mode, scenario] = entry.split('/');
      await dispatch({ type: 'SET_TITANIUM', key: 'enabled', value: mode === 'titanium' });
      await dispatch({ type: 'RUN_SCENARIO', scenario, size: 'LARGE' });
      await page.waitForFunction(value => window.__dynovaStore.scenario === value, scenario);
      await shot(page.locator(`[data-studio-engine="${mode}"]`).last(), `panels-${entry}.png`);
    }
    if (errors.length) throw new Error(`Browser exceptions: ${errors.join('; ')}`);
    const expected = Object.keys(coverage.routes).length * 2 + Object.keys(coverage.panels).length;
    if (new Set(images).size !== expected) throw new Error(`Expected ${expected} distinct web references`);
    writeFileSync(path.join(output, 'inventory.json'), JSON.stringify({ images, status: 'review reference, not parity verdict' }, null, 2));
    console.log(`${images.length} web references match the native capture inventory by name.`);
  } finally {
    await browser.close();
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
