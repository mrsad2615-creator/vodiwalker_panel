import { spawnSync } from 'node:child_process';
import { access, mkdir, readFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const url = process.env.KAIROS_AUDIT_URL ?? 'http://127.0.0.1:4173';
const chrome = process.env.KAIROS_AUDIT_CHROME;
const host = new URL(url).hostname;
if (!['localhost', '127.0.0.1', '::1'].includes(host)) {
  throw new Error('Lighthouse audit accepts only a local preview URL.');
}
if (!chrome) throw new Error('Set KAIROS_AUDIT_CHROME to a compatible Chrome/Chromium executable.');
await access(chrome);

const output = path.resolve(root, 'design-audit-output');
await mkdir(output, { recursive: true });
const cli = path.join(root, 'node_modules/lighthouse/cli/index.js');
const profiles = [
  { name: 'mobile', args: ['--form-factor=mobile'] },
  { name: 'desktop', args: ['--preset=desktop'] },
];

for (const profile of profiles) {
  const reportPath = path.join(output, `lighthouse-${profile.name}.report.json`);
  const result = spawnSync(process.execPath, [
    cli,
    url,
    '--output=json',
    `--output-path=${reportPath}`,
    '--only-categories=performance,accessibility,best-practices,seo',
    '--chrome-flags=--headless --no-sandbox --disable-dev-shm-usage',
    '--quiet',
    '--no-enable-error-reporting',
    ...profile.args,
  ], {
    cwd: root,
    env: { ...process.env, CHROME_PATH: chrome },
    stdio: 'inherit',
  });
  if (result.error) throw result.error;
  if (result.status !== 0) throw new Error(`Lighthouse ${profile.name} audit failed (exit ${result.status}).`);

  const report = JSON.parse(await readFile(reportPath, 'utf8'));
  const scores = Object.fromEntries(
    Object.entries(report.categories).map(([key, category]) => [key, Math.round(category.score * 100)])
  );
  console.log(`${profile.name}: ${Object.entries(scores).map(([key, score]) => `${key} ${score}`).join(' · ')}`);
}
console.log(`Lighthouse JSON reports saved under ${path.relative(root, output)}.`);
