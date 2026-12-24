import { readFile } from 'node:fs/promises';

const reportPath = 'design-audit-output/results.json';
const report = JSON.parse(await readFile(reportPath, 'utf8'));
if (!Array.isArray(report.rows) || report.rows.length === 0) {
  throw new Error(`Design audit produced no screen results: ${reportPath}`);
}
const failures = [];
const warnings = [];
for (const row of report.rows) {
  const screen = `${row.scenario.sample ? 'sample' : 'empty'} ${row.scenario.width}px ${row.id}`;
  const severe = row.axe.violations.filter((violation) => ['critical', 'serious'].includes(violation.impact));
  if (severe.length) {
    // Name the elements too (first three per rule): CI logs are not always at hand, annotations are.
    const where = severe.map((item) => `${item.id} [${(item.nodes ?? []).slice(0, 3).map((node) => `${[].concat(node.target).join(' ')} ${String(node.html ?? '').slice(0, 90)}`).join(' | ')}]`);
    failures.push(`${screen}: axe critical/serious: ${where.join('; ')}`);
  }
  if (row.metrics.documentScrollWidth > row.metrics.documentWidth) {
    const culprits = (row.metrics.overflowers ?? []).map((item) => `${item.element} ${item.left}..${item.right}px «${item.text}»`).join(' | ');
    failures.push(`${screen}: horizontal overflow ${row.metrics.documentScrollWidth - row.metrics.documentWidth}px${culprits ? ` [${culprits}]` : ''}`);
  }
  if (row.metrics.under24?.length) warnings.push(`${screen}: ${row.metrics.under24.length} interactive target(s) below 24px`);
  if (Number.isFinite(row.score?.overall) && row.score.overall < 75) warnings.push(`${screen}: heuristic design score ${row.score.overall}/100 (<75 review threshold)`);
  if (!Number.isFinite(row.score?.overall)) warnings.push(`${screen}: missing score dimensions; rerun current design audit`);
}
console.log(`Reviewed ${report.rows.length} responsive screen states with axe-core.`);
if (warnings.length) {
  console.warn(`Needs follow-up (not currently a blocking WCAG conclusion):\n${warnings.join('\n')}`);
}
if (failures.length) {
  console.error(`Blocking design/accessibility regressions:\n${failures.join('\n')}`);
  process.exitCode = 1;
  if (process.env.GITHUB_ACTIONS === 'true') {
    // One annotation per failure (GitHub shows up to 10 per step); the last one counts the rest.
    const escape = (text) => String(text).replace(/%/g, '%25').replace(/\r/g, '%0D').replace(/\n/g, '%0A');
    const shown = failures.slice(0, failures.length > 10 ? 9 : 10);
    for (const failure of shown) console.log(`::error title=Design gate::${escape(failure.slice(0, 3000))}`);
    if (failures.length > shown.length) console.log(`::error title=Design gate::${escape(`${failures.length - shown.length} more failing screen states; see the job log or the review bundle.`)}`);
  }
} else {
  console.log('No serious/critical axe violations or horizontal overflow found.');
}
