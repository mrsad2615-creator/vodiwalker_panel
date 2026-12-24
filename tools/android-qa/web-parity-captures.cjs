const { chromium } = require('playwright');
const { createHash } = require('node:crypto');
const { mkdirSync, readFileSync, writeFileSync } = require('node:fs');
const path = require('node:path');
const coverage = require('../../docs/android-parity-status.json');

const fixturePath = path.resolve(__dirname, '../../DYNOVA/dynova/testing/src/test/resources/parity-fixture.json');
const fixtureBytes = readFileSync(fixturePath);
const fixture = JSON.parse(fixtureBytes.toString('utf8'));
const fixtureSha256 = createHash('sha256').update(fixtureBytes).digest('hex');
const sha256 = value => createHash('sha256').update(value).digest('hex');
const stable = value => Array.isArray(value)
  ? `[${value.map(stable).join(',')}]`
  : value && typeof value === 'object'
    ? `{${Object.keys(value).sort().map(key => `${JSON.stringify(key)}:${stable(value[key])}`).join(',')}}`
    : JSON.stringify(value);

(async () => {
  const browser = await chromium.launch({
    ...(process.env.CHROMIUM_EXECUTABLE_PATH ? { executablePath: process.env.CHROMIUM_EXECUTABLE_PATH } : {})
  });
  const output = 'qa-output/web-parity';
  const images = [];
  try {
    const context = await browser.newContext({
      // The preview frame uses a fit-to-stage transform. A deliberately roomy workbench
      // prevents that presentation-only transform from shrinking the simulated device.
      viewport: fixture.web.viewportCssPx,
      deviceScaleFactor: fixture.web.deviceScaleFactor,
      hasTouch: true,
      reducedMotion: 'reduce',
      timezoneId: 'UTC'
    });
    const page = await context.newPage();
    const errors = [];
    page.on('pageerror', error => errors.push(error.message));
    // Keep Date aligned to the fixture without stopping real elapsed-time behavior. Product
    // actions (for example Movie-mode expiry) continue to advance from the fixture epoch; only
    // the instant of each screenshot is frozen so dynamic clock text is deterministic.
    await page.addInitScript(epochMs => {
      const NativeDate = Date;
      const startedAt = performance.now();
      const fixtureNow = () => epochMs + (globalThis.__dynovaCaptureClockFrozen
        ? 0
        : performance.now() - startedAt);
      class FixtureDate extends NativeDate {
        constructor(...args) { super(...(args.length ? args : [fixtureNow()])); }
        static now() { return fixtureNow(); }
      }
      Object.setPrototypeOf(FixtureDate, NativeDate);
      Object.defineProperty(globalThis, '__dynovaCaptureClockFrozen', { value: false, writable: true });
      globalThis.Date = FixtureDate;
    }, fixture.captureClock.wallTimeEpochMs);
    await page.goto('http://127.0.0.1:8000/', { waitUntil: 'domcontentloaded' });
    await page.waitForFunction(() => Boolean(window.__dynovaStore));
    const dispatch = action => page.evaluate(event => window.__dynovaStore.dispatch(event), action);
    const captureAtFixtureTime = async capture => {
      await page.evaluate(() => { window.__dynovaCaptureClockFrozen = true; });
      try {
        return await capture();
      } finally {
        await page.evaluate(() => { window.__dynovaCaptureClockFrozen = false; });
      }
    };

    // Use the API-31 screen/content geometry from the shared fixture, not the preview's
    // default Pixel 420 device or the workbench's scale-to-fit screenshot dimensions.
    await dispatch({ type: 'SET_DEVICE', deviceId: fixture.web.deviceProfile });
    await page.evaluate(contract => {
      const store = window.__dynovaStore;
      // The named profile contributes cutout/device styling only. Geometry and scale are
      // explicitly driven by the shared Android test-display fixture (no bitmap resizing).
      store.device = {
        ...store.device,
        widthDp: contract.screen.widthDp,
        heightDp: contract.screen.heightDp,
        density: contract.screen.density,
        statusBarDp: contract.screen.statusBarDp,
        navBarDp: contract.screen.navigationBarDp,
        cutoutTopDp: contract.screen.statusBarDp,
        cutoutCenterXDp: contract.screen.widthDp / 2,
        cutoutCenterYDp: contract.screen.statusBarDp / 2,
        hasCutout: true
      };
      store.emit('device');
    }, fixture);
    await dispatch({ type: 'SET_SETTING', key: 'themeMode', value: fixture.app.theme });
    await dispatch({ type: 'SET_TITANIUM', key: 'reducedMotion', value: fixture.app.reducedMotion });
    await page.addStyleTag({ content: '.phone-frame { transform: scale(1) !important; }' });
    await page.evaluate(() => document.fonts.ready);

    const geometry = await page.evaluate(() => {
      const screen = document.querySelector('.phone-screen');
      const body = document.querySelector('.phone-app-body');
      const rect = screen.getBoundingClientRect();
      const bodyRect = body.getBoundingClientRect();
      const device = window.__dynovaStore.device;
      return {
        dpr: window.devicePixelRatio,
        device: { id: window.__dynovaStore.deviceId, widthDp: device.widthDp, heightDp: device.heightDp,
          density: device.density, statusBarDp: device.statusBarDp, navBarDp: device.navBarDp },
        screenRect: { x: rect.x, y: rect.y, width: rect.width, height: rect.height },
        bodyRect: { x: bodyRect.x, y: bodyRect.y, width: bodyRect.width, height: bodyRect.height },
        scale: rect.width / device.widthDp,
        statusBarOverlayHeight: document.querySelector('.android-statusbar').getBoundingClientRect().height
      };
    });
    const expectedScreen = fixture.screen;
    if (Math.abs(geometry.scale - 1) > 0.002 ||
        Math.abs(geometry.screenRect.width - expectedScreen.widthDp) > 0.5 ||
        Math.abs(geometry.screenRect.height - expectedScreen.heightDp) > 0.5 ||
        Math.abs(geometry.bodyRect.width - expectedScreen.widthDp) > 0.5 ||
        Math.abs(geometry.bodyRect.height - expectedScreen.heightDp) > 0.5 ||
        geometry.dpr !== fixture.web.deviceScaleFactor) {
      throw new Error(`Web viewport contract mismatch: ${JSON.stringify(geometry)}`);
    }
    const routeClip = {
      x: Math.round(geometry.bodyRect.x),
      y: Math.round(geometry.bodyRect.y + fixture.web.systemInsetsDp.top),
      width: expectedScreen.contentWidthDp,
      height: expectedScreen.contentHeightDp
    };
    if (routeClip.height !== expectedScreen.heightDp - fixture.web.systemInsetsDp.top - fixture.web.systemInsetsDp.bottom) {
      throw new Error('Fixture content bounds are inconsistent with its top and bottom system insets.');
    }
    const expectedRaster = fixture.native.expectedCapturePx;
    if (routeClip.width * geometry.dpr !== expectedRaster.width || routeClip.height * geometry.dpr !== expectedRaster.height) {
      throw new Error('Web raster dimensions differ from the shared native content capture fixture.');
    }

    const settleCaptureTarget = async (target, label) => target.evaluate(element => new Promise((resolve, reject) => {
      let previous = null;
      let stableFrames = 0;
      let sampledFrames = 0;
      const sample = () => {
        const rect = element.getBoundingClientRect();
        const style = getComputedStyle(element);
        const current = {
          x: rect.x, y: rect.y, width: rect.width, height: rect.height,
          transform: style.transform, opacity: style.opacity
        };
        const unchanged = previous &&
          Math.abs(current.x - previous.x) <= 0.1 && Math.abs(current.y - previous.y) <= 0.1 &&
          Math.abs(current.width - previous.width) <= 0.1 && Math.abs(current.height - previous.height) <= 0.1 &&
          current.transform === previous.transform && current.opacity === previous.opacity;
        stableFrames = unchanged ? stableFrames + 1 : 0;
        previous = current;
        sampledFrames += 1;
        if (stableFrames >= 5) {
          resolve({ ...current, stableFrames, sampledFrames });
        } else if (sampledFrames >= 240) {
          reject(new Error(`Capture target did not settle after ${sampledFrames} animation frames: ${JSON.stringify(current)}`));
        } else {
          requestAnimationFrame(sample);
        }
      };
      requestAnimationFrame(sample);
    })).catch(error => { throw new Error(`${label}: ${error.message}`); });

    const record = async (file, state, captureBoundsCssPx = routeClip, captureDetails = null) => {
      const bytes = readFileSync(path.join(output, file));
      if (bytes.toString('ascii', 1, 4) !== 'PNG') throw new Error(`Invalid PNG capture: ${file}`);
      const widthPx = bytes.readUInt32BE(16);
      const heightPx = bytes.readUInt32BE(20);
      const stateId = sha256(stable({ fixtureId: fixture.fixtureId, ...state }));
      if (state.kind === 'route' && (widthPx !== expectedRaster.width || heightPx !== expectedRaster.height)) {
        throw new Error(`Route capture ${file} is ${widthPx}x${heightPx}px; expected ${expectedRaster.width}x${expectedRaster.height}px.`);
      }
      images.push({
        file, widthPx, heightPx, sha256: sha256(bytes), fixtureId: fixture.fixtureId, fixtureSha256,
        stateId, state, geometry: { source: 'browser-css-px', dpr: geometry.dpr,
          device: geometry.device, screenScale: geometry.scale, routeClip, captureBoundsCssPx, captureDetails }
      });
    };

    for (const language of ['PERSIAN', 'ENGLISH']) {
      await dispatch({ type: 'SET_SETTING', key: 'language', value: language });
      const locale = language === 'PERSIAN' ? 'fa' : 'en';
      for (const route of fixture.routes) {
        const webRoute = route === 'ACTIVITY_LIBRARY' ? 'ACTIVITY_HUB' : route;
        await dispatch({ type: 'NAVIGATE', screen: route });
        await page.waitForFunction(screen => window.__dynovaStore.screen === screen, route);
        if (route === 'DASHBOARD') {
          const dashboard = await page.evaluate(() => {
            const home = document.querySelector('.dynova-home');
            const children = [...home.children];
            return {
              stageIndex: children.findIndex(node => node.classList.contains('home-stage')),
              movieIndex: children.findIndex(node => node.classList.contains('home-cinema')),
              previewTitle: home.querySelector('.home-stage h3')?.textContent?.trim(),
              statusText: home.querySelector('.home-status')?.textContent?.trim()
            };
          });
          const expectedPreviewTitle = locale === 'fa' ? 'استودیوی پیش‌نمایش' : 'Preview studio';
          const expectedStatus = locale === 'fa' ? 'جزیره آماده است' : 'Island ready';
          if (dashboard.stageIndex < 0 || dashboard.movieIndex <= dashboard.stageIndex ||
              dashboard.previewTitle !== expectedPreviewTitle || dashboard.statusText !== expectedStatus) {
            throw new Error(`Dashboard Movie/Preview parity regression: ${JSON.stringify(dashboard)}`);
          }
        }
        const file = `routes-${locale}/${webRoute}.png`;
        const fullPath = path.join(output, file);
        mkdirSync(path.dirname(fullPath), { recursive: true });
        await captureAtFixtureTime(() => page.screenshot({ path: fullPath, clip: routeClip, animations: 'disabled' }));
        await record(file, {
          kind: 'route', locale, route: webRoute, theme: fixture.app.theme,
          panelMode: null, scenario: null, size: null
        });
      }
    }

    // Exercise the product state text that was previously different on the two implementations.
    await dispatch({ type: 'SET_SETTING', key: 'language', value: 'ENGLISH' });
    await dispatch({ type: 'NAVIGATE', screen: 'DASHBOARD' });
    await dispatch({ type: 'SET_MOVIE_DURATION', minutes: 0 });
    await dispatch({ type: 'START_MOVIE' });
    await page.waitForFunction(() => document.querySelector('.home-status')?.textContent?.trim() === 'Movie mode active');
    const movieCopy = await page.locator('.home-cinema-copy p').textContent();
    if (movieCopy?.trim() !== 'Island temporarily hidden; phone calls and notifications continue.') {
      throw new Error(`Movie mode copy differs from native dashboard: ${movieCopy}`);
    }
    await dispatch({ type: 'STOP_MOVIE' });
    await dispatch({ type: 'SET_SETTING', key: 'temporarilyHidden', value: true });
    await page.waitForFunction(() => document.querySelector('.home-status')?.textContent?.trim() === 'Island hidden or off');
    await dispatch({ type: 'SET_SETTING', key: 'temporarilyHidden', value: false });
    await dispatch({ type: 'SET_SETTING', key: 'islandEnabled', value: false });
    await page.waitForFunction(() => document.querySelector('.home-status')?.textContent?.trim() === 'Island hidden or off');
    await dispatch({ type: 'SET_SETTING', key: 'islandEnabled', value: fixture.app.islandEnabled });

    // The approved panel matrix is paired in English in the viewport QA set; localized full-page
    // review captures are kept separately by NativeFullPageCaptureTests.

    await dispatch({ type: 'NAVIGATE', screen: 'DASHBOARD' });
    for (const mode of fixture.panelModes) for (const scenario of fixture.panelScenes) {
      await dispatch({ type: 'SET_TITANIUM', key: 'enabled', value: mode === 'titanium' });
      await dispatch({ type: 'RUN_SCENARIO', scenario, size: 'LARGE' });
      await page.waitForFunction(value => window.__dynovaStore.scenario === value, scenario);
      const target = page.locator(`[data-studio-engine="${mode}"]`).last();
      await target.waitFor({ state: 'visible' });
      const settled = await settleCaptureTarget(target, `${mode}/${scenario}`);
      const rect = await target.boundingBox();
      if (!rect || rect.width < 100 || rect.height < 100) throw new Error(`Invalid panel bounds: ${mode}/${scenario}`);
      const captureDetails = await target.evaluate((element, settled) => {
        const styleOf = node => {
          const style = getComputedStyle(node);
          const rect = node.getBoundingClientRect();
          return {
            tag: node.tagName.toLowerCase(),
            id: node.id || null,
            className: typeof node.className === 'string' ? node.className : null,
            component: node.getAttribute('data-comp'),
            studioEngine: node.getAttribute('data-studio-engine'),
            boundsCssPx: { x: rect.x, y: rect.y, width: rect.width, height: rect.height },
            offsetWidthCssPx: node.offsetWidth,
            offsetHeightCssPx: node.offsetHeight,
            display: style.display,
            position: style.position,
            boxSizing: style.boxSizing,
            width: style.width,
            minWidth: style.minWidth,
            maxWidth: style.maxWidth,
            flex: style.flex,
            alignSelf: style.alignSelf,
            transform: style.transform
          };
        };
        const ancestors = [];
        let ancestor = element.parentElement;
        while (ancestor && ancestors.length < 8) {
          ancestors.push(styleOf(ancestor));
          if (ancestor.classList.contains('phone-screen')) break;
          ancestor = ancestor.parentElement;
        }
        const rootBounds = element.getBoundingClientRect();
        const componentSelector = [
          '[data-comp]', '.chrono-console', '.chrono-console > *', '.chrono-console .chrono-reading',
          '.chrono-digits', '.chrono-track', '.chrono-ruler', '.chrono-hero', '.chrono-actions > *'
        ].join(',');
        const components = [...new Set(element.querySelectorAll(componentSelector))].map((node, index) => {
          const rect = node.getBoundingClientRect();
          const style = getComputedStyle(node);
          return {
            index,
            tag: node.tagName.toLowerCase(),
            component: node.getAttribute('data-comp'),
            testTag: node.getAttribute('data-testtag'),
            className: typeof node.className === 'string' ? node.className : null,
            boundsCssPx: {
              x: rect.x - rootBounds.x, y: rect.y - rootBounds.y,
              width: rect.width, height: rect.height
            },
            minHeight: style.minHeight,
            maxHeight: style.maxHeight,
            padding: style.padding,
            margin: style.margin,
            gap: style.gap,
            overflowY: style.overflowY,
            clientHeight: node.clientHeight,
            scrollHeight: node.scrollHeight,
            scrollTop: node.scrollTop
          };
        });
        const style = getComputedStyle(element);
        return {
          offsetWidthCssPx: element.offsetWidth,
          offsetHeightCssPx: element.offsetHeight,
          transform: style.transform,
          transformOrigin: style.transformOrigin,
          opacity: style.opacity,
          maxHeight: style.maxHeight,
          overflowY: style.overflowY,
          clientHeight: element.clientHeight,
          scrollHeight: element.scrollHeight,
          scrollTop: element.scrollTop,
          settledBoundsCssPx: { x: settled.x, y: settled.y, width: settled.width, height: settled.height },
          components,
          parentBoundsCssPx: ancestors[0]?.boundsCssPx ?? null,
          phoneScreenAncestor: ancestors.find(node => node.className?.split(' ').includes('phone-screen')) ?? null,
          ancestors,
          stableFrames: settled.stableFrames,
          sampledFrames: settled.sampledFrames
        };
      }, settled);
      const file = `panels-${mode}/${scenario}.png`;
      const fullPath = path.join(output, file);
      mkdirSync(path.dirname(fullPath), { recursive: true });
      await captureAtFixtureTime(() => target.screenshot({ path: fullPath, animations: 'disabled' }));
      await record(file, {
        kind: 'panel', locale: 'en', route: null, theme: fixture.app.theme,
        panelMode: mode, scenario, size: 'LARGE'
      }, { x: rect.x, y: rect.y, width: rect.width, height: rect.height }, captureDetails);
    }
    if (errors.length) throw new Error(`Browser exceptions: ${errors.join('; ')}`);
    const expected = fixture.routes.length * fixture.locales.length + fixture.panelModes.length * fixture.panelScenes.length;
    if (new Set(images.map(image => image.file)).size !== expected) {
      throw new Error(`Expected ${expected} distinct web references; got ${images.length}`);
    }
    writeFileSync(path.join(output, 'inventory.json'), JSON.stringify({
      fixtureId: fixture.fixtureId, fixtureSha256, geometry, routeClip,
      images, status: 'capture evidence only; visual acceptance requires the comparison gate'
    }, null, 2) + '\n');
    console.log(`${images.length} web references captured at scale ${geometry.scale}; app content ${routeClip.width}x${routeClip.height} CSS px.`);
  } finally {
    await browser.close();
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
