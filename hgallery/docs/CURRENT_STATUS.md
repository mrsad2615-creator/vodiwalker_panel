# Current status

The source was restored from commit `67e6302cedb146c1f1691a1030d4a2143ac1022d`.
The previous documents describe the original project. They are historical and
may not reflect later changes. This file records the current development status.

## Available

- Photos and albums display media from the local Android media provider.
- Search filters local metadata. It does not upload files.
- Highlights groups dated local media by month. It does not infer memories.
- Discover filters local media by type, size, and favourite status.
- The image viewer supports horizontal swipes and previous/next buttons.
  When zoomed, drags pan the image instead of changing photos.
- The viewer displays basic metadata. It does not provide EXIF editing.
- Video playback uses Media3. It pauses when the activity stops.
- Deletion requires system approval where Android provides a trash request.
- Single and multiple media sharing use the matching Android intent types.

## Not complete

- The editor, private vault, custom albums, backup, advanced discovery, and
  full settings are not implemented.
- The current CI produces a debug APK for testing. It is not a production
  release and it may not update an existing installation with a different key.
- A production release requires an appropriate signing key and release checks.
- Physical-device performance, battery, memory, and complete visual and
  accessibility reviews have not been verified.
- An emulator screenshot is only a record of that device and state. It is not
  evidence for every locale, screen size, or interaction.

## Verification

The GitHub Actions workflow runs unit tests, a debug build, Android lint,
Detekt, and targeted emulator tests. It uploads the APK and reports to the run.
Read the result for the exact commit being evaluated. Do not assume a later
commit has passed based on an earlier run.
