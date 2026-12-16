/** Narrow keyword screen, not a medical or crisis classifier. */
export function needsSpecialistSupport(input: string): boolean {
  const text = input.replace(/[يى]/g, 'ی').replace(/ك/g, 'ک').replace(/[\u064b-\u065f\u0670\u0640]/g, '')
    .replace(/[\u200c\u200d]/g, ' ').toLowerCase();
  return /(دارو|دوز|قرص|بیمار|تشخیص|درمان|خودکشی|خود.?آزاری|خود.?زنی|drugs?|medic|dosage|suicide)/i.test(text);
}
