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
  if (severe.length) failures.push(`${screen}: axe critical/serious: ${severe.map((item) => item.id).join(', ')}`);
  if (row.metrics.documentScrollWidth > row.metrics.documentWidth) {
    failures.push(`${screen}: horizontal overflow ${row.metrics.documentScrollWidth - row.metrics.documentWidth}px`);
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
} else {
  console.log('No serious/critical axe violations or horizontal overflow found.');
}
