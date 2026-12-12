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

async function makeCompactPreview(source: Blob): Promise<Blob> {
  if (typeof createImageBitmap !== 'function') return source;
  try {
    const bitmap = await createImageBitmap(source);
    const scale = Math.min(1, 720 / Math.max(bitmap.width, bitmap.height));
    const canvas = document.createElement('canvas');
    canvas.width = Math.max(1, Math.round(bitmap.width * scale));
    canvas.height = Math.max(1, Math.round(bitmap.height * scale));
    const context = canvas.getContext('2d');
    if (!context) { bitmap.close(); return source; }
    context.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    bitmap.close();
    return await new Promise<Blob>((resolve) => canvas.toBlob((blob) => resolve(blob ?? source), 'image/webp', 0.78));
  } catch { return source; }
}

export async function encryptCompanionImage(file: File): Promise<CompanionMediaRecord> {
  if (!ACCEPTED.has(file.type)) throw new Error('unsupported-image');
  if (file.size <= 0 || file.size > MAX_IMAGE_BYTES) throw new Error('image-too-large');
  const key = await getVaultKey();
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ciphertext = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, await file.arrayBuffer());
  const preview = await makeCompactPreview(file);
  const record: CompanionMediaRecord = { id: crypto.randomUUID(), createdAt: new Date().toISOString(), mimeType: file.type as CompanionMediaRecord['mimeType'], byteLength: file.size, iv: iv.buffer, ciphertext, isHidden: false, isFeatured: false };
  if (preview !== file) {
    const previewIv = crypto.getRandomValues(new Uint8Array(12));
    record.previewCiphertext = await crypto.subtle.encrypt({ name: 'AES-GCM', iv: previewIv }, key, await preview.arrayBuffer());
    record.previewIv = previewIv.buffer;
    record.previewMimeType = ACCEPTED.has(preview.type) ? preview.type as CompanionMediaRecord['mimeType'] : file.type as CompanionMediaRecord['mimeType'];
  }
  return record;
}

export async function decryptCompanionImage(row: CompanionMediaRecord): Promise<Blob> {
  const key = await getVaultKey();
  const bytes = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: new Uint8Array(row.iv) }, key, row.ciphertext);
  return new Blob([bytes], { type: row.mimeType });
}

export async function decryptCompanionPreview(row: CompanionMediaRecord): Promise<Blob> {
  if (row.previewIv && row.previewCiphertext && row.previewMimeType) {
    const key = await getVaultKey();
    const bytes = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: new Uint8Array(row.previewIv) }, key, row.previewCiphertext);
    return new Blob([bytes], { type: row.previewMimeType });
  }
  const original = await decryptCompanionImage(row);
  const preview = await makeCompactPreview(original);
  if (preview !== original) {
    try {
      const key = await getVaultKey();
      const previewIv = crypto.getRandomValues(new Uint8Array(12));
      const previewCiphertext = await crypto.subtle.encrypt({ name: 'AES-GCM', iv: previewIv }, key, await preview.arrayBuffer());
      const previewMimeType = ACCEPTED.has(preview.type) ? preview.type as CompanionMediaRecord['mimeType'] : row.mimeType;
      await db.companionMedia.update(row.id, { previewMimeType, previewIv: previewIv.buffer, previewCiphertext });
    } catch { /* Keep the usable in-memory preview even if its cache cannot be persisted. */ }
  }
  return preview;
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
