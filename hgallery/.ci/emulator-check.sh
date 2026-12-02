#!/usr/bin/env bash
set -euo pipefail

./gradlew --no-daemon --stacktrace :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=dev.hgallery.app.ViewerInteractionTest,dev.hgallery.app.ShareIntentTest,dev.hgallery.app.LocalCollectionsTest \
  2>&1 | tee ui-test.log

# Capture an actual rendered app screen. This is not a substitute for a full
# visual or accessibility review. The emulator contains no personal media.
# The connected-test task can uninstall its target after instrumentation.
# Install the tested APK again before attempting a launcher intent.
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant dev.hgallery.app.debug android.permission.READ_MEDIA_IMAGES
adb shell pm grant dev.hgallery.app.debug android.permission.READ_MEDIA_VIDEO
adb logcat -c
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN \
  -c android.intent.category.LAUNCHER dev.hgallery.app.debug | tee activity-resolved.log
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER \
  -p dev.hgallery.app.debug | tee activity-start.log
sleep 3
adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | tee activity-focus.log || true
adb logcat -d -s AndroidRuntime:E ActivityTaskManager:I > activity-logcat.log
adb exec-out screencap -p > emulator-photos.png
if ! grep -q 'dev.hgallery.app.debug' activity-focus.log; then
  echo "The app did not retain foreground focus" >&2
  exit 1
fi
