# Privacy and security

## Data map

| Data | Where it lives | Leaves the device? |
| --- | --- | --- |
| Trial events | Room `trial_event` | only in a backup the user creates |
| Session summaries | Room `exercise_session` | same |
| Profile and baseline | Room `user_profile`, `baseline_record` | same |
| Adaptive decisions | Room `adaptation_decision` | same |
| Settings | DataStore `hadaf_settings` | no |
| Reading content and references | app assets, read-only | no |

There is no account, no identifier, no advertising id, no analytics SDK, no crash reporter, and no
server. The application does not request `INTERNET`, so it cannot transmit anything even if a future
change tried to.

## Permissions

The manifest declares no permission beyond what the platform implies. Backup uses the Storage Access
Framework: the user picks the file location in the system picker, so `READ_EXTERNAL_STORAGE`,
`WRITE_EXTERNAL_STORAGE`, and `MANAGE_EXTERNAL_STORAGE` are all absent.

## Backup cryptography

- Key derivation: PBKDF2-HMAC-SHA256, 310 000 iterations, 32-byte salt. A file that declares fewer
  than 100 000 iterations is rejected before derivation.
- Encryption: AES-256-GCM with a 12-byte nonce and a 128-bit tag. The nonce is regenerated for every
  export.
- Integrity: a SHA-256 checksum of the plaintext payload is stored in the header and verified after
  decryption.
- Authentication failure is reported as a wrong passphrase or a damaged file. The two are not
  distinguished, because distinguishing them would leak information about the ciphertext.

## Threat model

| Threat | Control | Residual risk |
| --- | --- | --- |
| Lost device, unlocked | Android lock screen, app sandbox | a rooted device with the app unlocked exposes the database |
| Backup file stolen | AES-256-GCM + PBKDF2 | a weak passphrase is still weak; the minimum is enforced, but 12 characters is not 12 bits of entropy |
| Backup file tampered | GCM tag + checksum | none beyond a forced restore refusal |
| Malicious backup from another source | schema and iteration floors, checksum, additive merge | a valid backup from another user could be restored; it only adds data |
| Shoulder surfing | no sensitive values on the home screen | — |
| Reverse engineering | R8 obfuscation in release | obfuscation is not secrecy |

## MASVS alignment

| Control area | Status |
| --- | --- |
| Storage: no secrets in plaintext prefs | done — passphrases are never written |
| Crypto: no custom cipher, no ECB | done — platform AES-GCM and PBKDF2 |
| Network: no traffic | satisfied by construction — no INTERNET permission |
| Platform: no exported components without need | done — one launcher activity |
| Code: no dynamic code loading, no reflection loaders | done |
| Resilience: debuggable false in release, backup disabled | done |
| Resilience: root/tamper detection | **not implemented**, and not claimed |
| Resilience: certificate pinning | not applicable, there is no network |

No formal MASVS audit has been performed. This table records design intent and code inspection, not a
certification.
