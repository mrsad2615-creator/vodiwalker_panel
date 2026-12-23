# HADAF (هدف) — Security & Data Sovereignty Threat Model

**Document Standard:** ASD-STE100 Simplified Technical English  
**Compliance Baseline:** OWASP MASVS (`MASVS-STORAGE`, `MASVS-CRYPTO`, `MASVS-NETWORK`)

## 1. Zero-Network Air-Gap Architecture (`MASVS-NETWORK`)

1. **Compile-Time Manifest Quarantine:** None of the 15 `AndroidManifest.xml` files declare `android.permission.INTERNET`, `ACCESS_NETWORK_STATE`, or `ACCESS_WIFI_STATE`. The only hardware permission declared is `android.permission.VIBRATE` for tactile feedback.
2. **Cloud Backup Exclusion:** `app/src/main/AndroidManifest.xml` sets `android:allowBackup="false"`, `android:fullBackupContent="false"`, and binds `@xml/data_extraction_rules` excluding `root`, `database`, `sharedpref`, and `file` domains from unconsented OS cloud sync.
3. **Runtime Self-Audit:** On `HadafApplication.onCreate()`, `AirGapSecurityAuditor.auditInstalledContext(this)` inspects `PackageManager.GET_PERMISSIONS` and aborts execution if any forbidden network permission was injected downstream.

## 2. Cryptographic Backup Envelope (`HDF1` Format, `MASVS-CRYPTO`)

User-initiated Storage Access Framework (`SAF`) backups (`*.hdfbak`) never write plaintext JSON or raw SQLite files to shared storage. `HadafEncryptedBackupCodec` constructs an authenticated binary envelope:

```text
Offset  Size   Field
0       4 B    Magic Signature: ASCII "HDF1"
4       4 B    Envelope Format Version (Big-Endian Int = 1)
8       4 B    Room Schema Version (Big-Endian Int = 2)
12      8 B    Export Timestamp Epoch Millis (Big-Endian Long)
20      32 B   Plaintext SHA-256 Digest
52      16 B   Cryptographic Random Salt (SecureRandom)
68      12 B   AES-GCM Initialization Vector (96-bit Nonce)
80      N B    AES-256-GCM Ciphertext + 128-bit Authentication Tag
```

- **Key Derivation:** `PBKDF2WithHmacSHA256` with `210,000` iterations (OWASP 2023+ recommendation), `128-bit` random salt, deriving a `256-bit` AES key. Passphrase `CharArray` buffers are zeroed (`Arrays.fill(..., '\u0000')`) inside `finally` blocks.
- **Header Authentication (AAD):** All `80 bytes` of the `HDF1` header are bound into `Cipher.updateAAD(headerBytes)` prior to `doFinal`. Modifying a single byte of the schema version, timestamp, SHA-256 digest, salt, IV, or ciphertext causes `AEADBadTagException` (`GCM_AUTH_TAG_FAILED`) before any JSON parser executes.
- **Two-Phase Transactional Restore:** `TransactionalBackupManager.previewEncryptedBackupInMemory` decrypts, authenticates, and parses the snapshot strictly in memory (`RestorePreviewOutcome.ReadyForRestore`) so the user inspects record counts and SHA-256 digest before `commitTransactionalRestore` replaces database state inside a single ACID Room transaction.
