const PENALTIES = Object.freeze({ critical: 25, serious: 12, moderate: 5, minor: 2 });

/**
 * Explicit UI quality heuristic. This is a triage signal, not a WCAG or aesthetic rating.
 * Accessibility 55%, 44px target proxy 25%, overflow 10%, 12px text proxy 10%.
 */
export function scoreScreen(metrics, axe) {
  const accessibility = Math.max(0, 100 - axe.violations.reduce((sum, violation) =>
    sum + (PENALTIES[violation.impact] ?? 0) * Math.max(1, violation.nodes.length), 0));
  const touchTargets = Math.max(0, 100 - Math.min(100, metrics.under44Count * 1.5));
  const overflowPx = Math.max(0, metrics.documentScrollWidth - metrics.documentWidth);
  const responsive = Math.max(0, 100 - Math.min(100, overflowPx * 2));
  const legibility = Math.max(0, 100 - Math.min(100, metrics.fontUnder12 * 0.5));
  const overall = Math.round(accessibility * 0.55 + touchTargets * 0.25 + responsive * 0.1 + legibility * 0.1);
  return {
    overall,
    accessibility: Math.round(accessibility),
    touchTargets: Math.round(touchTargets),
    responsive: Math.round(responsive),
    legibility: Math.round(legibility),
    rubric: 'Accessibility 55%, 44px touch-target proxy 25%, horizontal-overflow proxy 10%, 12px text proxy 10%; heuristic, not a WCAG conformance score.',
  };
}
