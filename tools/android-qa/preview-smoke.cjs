const { chromium } = require('playwright');
const fs = require('fs');
(async () => {
  fs.mkdirSync('qa-output/preview', { recursive: true });
  const browser = await chromium.launch({headless: true});
  const page = await browser.newPage({viewport: {width: 393, height: 852}, deviceScaleFactor: 1, isMobile: true, hasTouch: true});
  const exceptions = [];
  page.on('pageerror', e => exceptions.push(e.message));
  await page.goto('http://127.0.0.1:8000/', {waitUntil: 'domcontentloaded', timeout: 45000});
  await page.locator('#app').waitFor({state: 'visible'});
  await page.waitForTimeout(2500);
  await page.screenshot({path: 'qa-output/preview/home.png'});
  const state = await page.evaluate(() => ({
    bodyText: document.body.innerText.slice(0, 10000),
    islandShells: document.querySelectorAll('[data-comp="DynovaIslandCapsule"]').length,
    hasStore: !!window.__dynovaStore,
    skinOverride: !!window.__dynovaCapsuleSkin
  }));
  fs.writeFileSync('qa-output/preview/state.json', JSON.stringify({ ...state, exceptions }, null, 2));
  if (!state.hasStore || !state.islandShells || state.skinOverride || exceptions.length) {
    throw new Error(`Preview smoke failed: ${JSON.stringify({ ...state, bodyText: undefined, exceptions })}`);
  }
  console.log(`Preview initialized: ${state.islandShells} island shells; no page exceptions`);
  // Each image is reference evidence, not a claim that the native page is identical.
  const routes = ['DASHBOARD', 'ACTIVITIES', 'SETTINGS', 'APPEARANCE', 'MUSIC',
    'NOTIFICATIONS', 'TITANIUM', 'LEGACY_ADDITIONS', 'PROFILES', 'CUSTOMIZATION',
    'PERMISSIONS', 'DIAGNOSTICS'];
  const captures = {};
  for (const route of routes) {
    await page.evaluate(screen => window.__dynovaStore.dispatch({type: 'NAVIGATE', screen}), route);
    await page.waitForTimeout(350);
    const result = await page.evaluate(() => ({
      screen: window.__dynovaStore.screen,
      text: document.querySelector('#app').innerText.slice(0, 2000)
    }));
    if (result.screen !== route || !result.text.trim()) throw new Error(`Preview route failed: ${route}`);
    captures[route] = result.text;
    await page.screenshot({path: `qa-output/preview/${route.toLowerCase()}.png`});
  }
  fs.writeFileSync('qa-output/preview/routes.json', JSON.stringify({captures, exceptions}, null, 2));
  if (exceptions.length) throw new Error(`Preview route errors: ${exceptions.join('; ')}`);
  await browser.close();
})().catch(e => { console.error(e); process.exitCode = 1; });
