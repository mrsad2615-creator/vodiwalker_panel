# Sovereign Security & Encrypted Backup Specification (ASD-STE100)

**Document Version:** 4.0.0  
**Modules:** `:core:security`, `:core:database`

---

## 1. Hardware Air-Gap Guarantee

1. HADAF declares **zero** network permissions (`0` `INTERNET`, `0` `ACCESS_NETWORK_STATE`).
2. `DataSovereigntyViewModel` audits `PackageManager.GET_PERMISSIONS` at runtime and displays live verification in Profile & Settings.
3. CI workflow `.github/workflows/build-hadaf-apk.yml` inspects the final R8-shrunk release APK with `aapt dump permissions` and fails the build if any network permission exists.

---

## 2. AES-256-GCM Vault Format

Follow this cryptographic pipeline for all exported `.hvlt` backup files:

1. Generate a `16-byte` cryptographic salt and a `12-byte` GCM initialization vector via `SecureRandom`.
2. Derive a `256-bit` key from the user passphrase using `PBKDF2WithHmacSHA256` (`120,000` iterations).
3. Serialize the complete Room database snapshot to UTF-8 JSON and compute its `SHA-256` digest.
4. Encrypt and authenticate the payload with `AES/GCM/NoPadding` (`128-bit` authentication tag).
5. Zeroize passphrase character arrays after key derivation.

---

## 3. Atomic Transactional Restore

1. `previewEncryptedVault` decrypts and verifies the `AES-GCM` authentication tag and `SHA-256` payload hash in memory before touching SQLite.
2. `restoreEncryptedVaultTransactionally` executes inside Room `withTransaction { ... }`. If any constraint or write error occurs, SQLite rolls back the entire transaction so existing user data is never partially overwritten.
