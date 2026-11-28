import { Capacitor, registerPlugin } from '@capacitor/core';

interface ModelBridge {
  status(): Promise<{ available: boolean }>;
  generate(options: { text: string }): Promise<{ text: string }>;
  cancel(): Promise<void>;
}
const Model = registerPlugin<ModelBridge>('KairosLocalModel');

/** Conservative input routing, not a promise that a small model follows instructions. */
export function domainDecision(input: string): 'allowed' | 'medical' | 'outside' {
  const text = input.replace(/[يى]/g, 'ی').replace(/ك/g, 'ک').toLowerCase();
  if (/(دارو|دوز|قرص|بیمار|تشخیص|درمان|خودکشی|خودآزاری|خودزنی|drugs?|medic|dosage|suicide)/i.test(text)) return 'medical';
  if (/(تمرکز|عادت|برنامه.?ریز|برنامه.?ریزی|بهره.?ور|وظیفه|وظایف|کار|پروژه|زمان|مطالعه|هدف|تایمر|استراحت|کایروس|kairos|productiv|focus|habit|task|schedule)/i.test(text)) return 'allowed';
  return 'outside';
}

export async function localModelAvailable(): Promise<boolean> {
  if (!Capacitor.isNativePlatform() || Capacitor.getPlatform() !== 'android') return false;
  try { return (await Model.status()).available; } catch { return false; }
}
export async function generateLocalAdvice(text: string): Promise<string> {
  return (await Model.generate({ text })).text;
}
export async function cancelLocalAdvice(): Promise<void> {
  if (Capacitor.isNativePlatform() && Capacitor.getPlatform() === 'android') await Model.cancel();
}
