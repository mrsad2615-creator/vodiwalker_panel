# Backup format

## Purpose

A backup is the only way data leaves HADAF, and the user starts every export and every import. The
container is designed so that a wrong passphrase, a truncated file, and a file from a newer schema all
fail before a single table is touched.

## Byte layout

All integers are big-endian.

| Offset | Size | Field |
| --- | --- | --- |
| 0 | 4 | magic `HDBK` (`0x48 0x44 0x42 0x4B`) |
| 4 | 2 | format version (currently `1`) |
| 6 | 2 | database schema version |
| 8 | 2 | app version length, then that many UTF-8 bytes |
| … | 8 | creation timestamp, epoch milliseconds |
| … | 2 | salt length, then the salt bytes (32) |
| … | 2 | iteration count |
| … | 2 | nonce length, then the nonce (12) |
| … | 4 | session count in the payload |
| … | 4 | trial count in the payload |
| … | 2 | checksum length, then the SHA-256 of the plaintext payload (32) |
| … | 4 | ciphertext length, then the ciphertext |

The header is readable without the passphrase. That is what makes an honest restore preview possible:
the screen can show how many sessions and trials a file holds, and when it was made, before asking for
the passphrase.

## Encryption

The payload is JSON, gzip-compressed as needed, encrypted with AES-256-GCM under a key derived by
PBKDF2-HMAC-SHA256 from the passphrase and the header salt. The additional authenticated data is the
header bytes, so a header cannot be altered without the decryption failing.

## Failure reasons

| Reason | When |
| --- | --- |
| `BAD_MAGIC` | the first four bytes are not present or not `HDBK` |
| `TRUNCATED` | a declared length runs past the end of the file |
| `UNSUPPORTED_FORMAT` | format version not understood |
| `SCHEMA_FROM_FUTURE` | the file was written by a newer application schema |
| `WEAK_KDF` | the declared iteration count is below the floor |
| `CHECKSUM_MISMATCH` | the payload does not match its checksum |
| `AUTHENTICATION_FAILED` | the GCM tag did not verify |
| `MALFORMED_PAYLOAD` | the decrypted payload is not valid JSON for this schema |

Each reason maps to a user-facing sentence in both languages. None of them is reported as "unknown
error", and none of them silently imports a partial file.

## Restore semantics

1. Parse the header, check magic, lengths, format, schema, and the iteration floor.
2. Show the preview. Nothing has been written.
3. Derive the key, decrypt, verify the checksum.
4. Open one transaction and merge: sessions are deduplicated by `sessionUid`, trials by their foreign
   key, profile only if no profile exists, and the science tables are left alone because they are
   rebuilt from assets.
5. Commit. A failure at any point rolls back the whole merge.

A restore never deletes. It is additive. The screen says so before the user confirms, and it says so
before the duplicate count is known, because the count cannot be known before decryption.
