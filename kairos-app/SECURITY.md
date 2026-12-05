# Security

## Local data

KAIROS stores application records in IndexedDB inside the app WebView. Browser storage is not equivalent to an encrypted database. Knowledge Vault notes are plain text in that store and are not protected by per-note encryption or an app lock. Android backup behavior must be reviewed for the target release.

## Exported backups

Encrypted backups use PBKDF2-SHA256 to derive a key and AES-GCM for authenticated encryption. The encryption key comes from the user's password; KAIROS does not hardcode an encryption key. Test tampering, wrong passwords, size limits and recovery before release. Unencrypted JSON exports are readable files and must be handled as sensitive data.

## Legacy AI settings

Schema v7 removes old AI endpoint, model, consent and credential settings. Migration logs include only counts. Backup import accepts an allowlist of ordinary preferences and ignores legacy secret fields.

## Network

The Android manifest requests removal of network permissions. Verify the merged release manifest and inspect the final APK before asserting this property.

## Release signing — BLOCKED

The repository currently tracks an Android keystore and contains inline signing credentials in Gradle. This violates the requested secret-handling policy. The key may also be required to update APKs already signed with it. Do not publish another source archive or APK containing the key or credentials. Resolve key continuity first. Then remove the key from version control, rotate it if deployment policy permits, and configure signing through a protected CI secret or an untracked local `keystore.properties` file. Never put the replacement key or passwords in Git, a backup, chat or a public archive.
