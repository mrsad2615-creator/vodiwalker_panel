#!/usr/bin/env bash
set -euo pipefail

./gradlew --no-daemon --stacktrace :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=dev.hgallery.app.ViewerInteractionTest,dev.hgallery.app.ShareIntentTest,dev.hgallery.app.LocalCollectionsTest \
  2>&1 | tee ui-test.log

# Capture an actual rendered app screen. This is not a substitute for a full
# visual or accessibility review. The emulator contains no personal media.
adb shell pm grant dev.hgallery.app.debug android.permission.READ_MEDIA_IMAGES
adb shell pm grant dev.hgallery.app.debug android.permission.READ_MEDIA_VIDEO
adb shell am start -n dev.hgallery.app.debug/dev.hgallery.app.MainActivity
sleep 3
adb exec-out screencap -p > emulator-photos.png
