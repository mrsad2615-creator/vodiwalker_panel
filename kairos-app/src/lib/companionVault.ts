import { db } from '@/lib/db';
import type { CompanionMediaRecord } from '@/types/domain';

const MAX_IMAGE_BYTES = 12 * 1024 * 1024;
const ACCEPTED = new Set(['image/jpeg', 'image/png', 'image/webp']);

async function getVaultKey(): Promise<CryptoKey> {
  if (!globalThis.crypto?.subtle) throw new Error('secure-crypto-unavailable');
  const saved = await db.companionVaultKeys.get('gallery');
  if (saved) return saved.key;
  const key = await crypto.subtle.generateKey({ name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
  await db.companionVaultKeys.put({ id: 'gallery', key });
  return key;
}

export async function encryptCompanionImage(file: File): Promise<CompanionMediaRecord> {
  if (!ACCEPTED.has(file.type)) throw new Error('unsupported-image');
  if (file.size <= 0 || file.size > MAX_IMAGE_BYTES) throw new Error('image-too-large');
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const data = await file.arrayBuffer();
  const ciphertext = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, await getVaultKey(), data);
  return { id: crypto.randomUUID(), createdAt: new Date().toISOString(), mimeType: file.type as CompanionMediaRecord['mimeType'], byteLength: file.size, iv: iv.buffer, ciphertext, isHidden: false, isFeatured: false };
}

export async function decryptCompanionImage(row: CompanionMediaRecord): Promise<Blob> {
  const key = await getVaultKey();
  const bytes = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: new Uint8Array(row.iv) }, key, row.ciphertext);
  return new Blob([bytes], { type: row.mimeType });
}

export async function exportCompanionImagesForEncryptedBackup() {
  const rows = await db.companionMedia.toArray();
  if (rows.reduce((sum, row) => sum + row.byteLength, 0) > 36 * 1024 * 1024) throw new Error('private-gallery-backup-too-large');
  return Promise.all(rows.map(async (row) => {
    const data = new Uint8Array(await (await decryptCompanionImage(row)).arrayBuffer());
    let binary = '';
    for (const byte of data) binary += String.fromCharCode(byte);
    return { id: row.id, createdAt: row.createdAt, mimeType: row.mimeType, byteLength: row.byteLength, imageBase64: btoa(binary), isHidden: row.isHidden, isFeatured: row.isFeatured };
  }));
}

export async function encryptCompanionImagesFromBackup(images: NonNullable<import('@/types/domain').KairosBackupPayload['companionImages']>) {
  const records = await Promise.all(images.map(async (image) => {
    const binary = atob(image.imageBase64);
    const bytes = Uint8Array.from(binary, (char) => char.charCodeAt(0));
    const plaintext = new Blob([bytes], { type: image.mimeType });
    const encrypted = await encryptCompanionImage(new File([plaintext], 'restored-image', { type: image.mimeType }));
    return { ...encrypted, id: image.id, createdAt: image.createdAt, isHidden: image.isHidden, isFeatured: image.isFeatured };
  }));
  return records;
}

export async function requestPersistentLocalStorage(): Promise<boolean> {
  try {
    if (!navigator.storage?.persist) return false;
    return await navigator.storage.persist();
  } catch { return false; }
}
