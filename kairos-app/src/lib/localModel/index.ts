import { Capacitor, registerPlugin } from '@capacitor/core';

interface ModelBridge {
  status(): Promise<{ available: boolean }>;
  generate(options: { text: string }): Promise<{ text: string }>;
  cancel(): Promise<void>;
  release(): Promise<void>;
}
const Model = registerPlugin<ModelBridge>('KairosLocalModel');

/** Normalize spelling variants for the guard only; do not modify the original prompt. */
function normalizeForRouting(input: string): string {
  return input.replace(/[يى]/g, 'ی').replace(/ك/g, 'ک').replace(/[\u064b-\u065f\u0670\u0640]/g, '')
    .replace(/[\u200c\u200d]/g, ' ').toLowerCase();
}

/** Conservative input routing, not a promise that a small model follows instructions. */
export function domainDecision(input: string): 'allowed' | 'medical' | 'outside' {
  const text = normalizeForRouting(input);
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

/** Detect obvious corruption or repeated loops. This cannot verify correctness. */
export function looksBrokenModelReply(reply: string): boolean {
  const text = reply.trim();
  if (text.length < 5 || text.length > 3000 || text.includes('�') || [...text].some((character) => character.charCodeAt(0) < 9)) return true;
  // Unexpected special role tokens and scripts commonly seen in corrupt output.
  if (/<\|(?:im_start|im_end)/i.test(text) || /[\u3040-\u30ff\u4e00-\u9fff]/.test(text)) return true;
  const words = text.toLowerCase().replace(/[يى]/g, 'ی').replace(/ك/g, 'ک')
    .replace(/[^\p{L}\p{N}\s]/gu, ' ').split(/\s+/).filter(Boolean);
  if (words.length < 3) return true;
  // Repeated adjacent phrases and runs (not occasional repeated common words).
  for (let size = 1; size <= 8; size += 1) {
    for (let start = 0; start + size * 3 <= words.length; start += 1) {
      const block = words.slice(start, start + size).join(' ');
      if (block === words.slice(start + size, start + size * 2).join(' ')
        && block === words.slice(start + size * 2, start + size * 3).join(' ')) return true;
    }
  }
  // Detect interspersed repetition of an unusual word, avoiding function words.
  const counts = new Map<string, number>();
  for (const word of words) if (word.length >= 4) counts.set(word, (counts.get(word) ?? 0) + 1);
  return words.length >= 16 && [...counts.values()].some((count) => count >= 6 && count / words.length >= 0.18);
}

/** Narrow check for a model falsely claiming that it changed local data.
 * Not a general truth or safety classifier. Do not turn generated text into tools.
 */
export function claimsCompletedAction(reply: string): boolean {
  const text = normalizeForRouting(reply);
  return /(?:حذف|پاک|ثبت|اضافه|ویرایش|ایجاد|تکمیل|ذخیره)\s+(?:کردم|شدند|شد)(?=$|[\s.!؟،])/u.test(text);
}

/** These suggestions are authored rules, not model output or personalized advice. */
export function quickAdvice(input: string): string | null {
  const text = normalizeForRouting(input);
  if (/(حواس.?پرت|حواسم|تمرکز|focus)/.test(text)) return '۱. فقط یک کار کوچک و مشخص انتخاب کن.\n۲. اعلان‌ها را کنار بگذار و یک بازهٔ ۱۰ دقیقه‌ای شروع کن.\n۳. اگر حواست پرت شد، موضوع را یادداشت کن و به همان کار برگرد؛ بعد از پایان بازه کمی استراحت کن.';
  if (/(عادت|habit)/.test(text)) return '۱. عادتی را انتخاب کن که در چند دقیقه قابل انجام باشد.\n۲. آن را به یک کار ثابت روزانه وصل کن؛ مثلاً بعد از صبحانه.\n۳. انجامش را ثبت کن. اگر یک روز جا افتاد، روز بعد با همان قدم کوچک ادامه بده.';
  if (/(مطالعه|درس|خواندن)/.test(text)) return '۱. یک بخش کوتاه و هدف مشخص برای مطالعه انتخاب کن.\n۲. ده دقیقه بخوان و نکته‌های اصلی را به زبان خودت یادداشت کن.\n۳. در پایان بدون نگاه‌کردن، مهم‌ترین نکته را مرور کن.';
  if (/(برنامه.?ریز|برنامه|اولویت|کارها|وظایف|پروژه)/.test(text)) return '۱. کارها را فهرست کن و موعد یا اهمیت هر کدام را مشخص کن.\n۲. یک تا سه کار اصلی را برای زمانی که واقعاً در اختیار داری انتخاب کن.\n۳. نخستین قدم هر کار را کوچک و روشن بنویس؛ برای کارهای باقی‌مانده زمان جداگانه در نظر بگیر.';
  return null;
}

/** Do not ask a model without app access to claim that it changed or read data. */
export function needsCommandCenter(input: string): boolean {
  const text = normalizeForRouting(input);
  const data = /(وظیفه|وظایف|کار|پروژه|عادت|هدف|داده|اطلاعات|تنظیمات|یادداشت)/.test(text);
  const action = /(حذف|پاک|بساز|ایجاد|اضافه|ثبت|ویرایش|تغییر|تکمیل|انجام شد|منتقل|ببند)/.test(text);
  const personal = /(من|دارم|هام|هایم|چند|تعداد|وضعیت)/.test(text);
  return data && (action || personal);
}

export async function releaseLocalModel(): Promise<void> {
  if (Capacitor.isNativePlatform() && Capacitor.getPlatform() === 'android') await Model.release();
}
