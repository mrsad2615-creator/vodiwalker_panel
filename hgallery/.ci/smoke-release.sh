#!/bin/sh
# Does the signed release APK actually run?
#
# ## Why this file exists
#
# R8 and resource shrinking are enabled for release, and the release build is the only one
# users get. A minifier that strips something the app needs produces an APK that builds,
# verifies, signs, publishes -- and crashes on its first screen. Every other check in the
# pipeline passes on that APK. This is the only one that runs it.
#
# Before this existed, the release APK was never installed by any job. The build file
# justified `isMinifyEnabled = false` as "until the rules are validated on a real device",
# and no job ran the release build on any device, so that day could not arrive.
#
# ## Why it is a file rather than a `script:` block in the workflow
#
# The emulator action hands `script` to `sh -c`, and a multi-line block there failed three
# times with `The process '/usr/bin/sh' failed with exit code 2` and no output -- the failure
# was in the invocation, before this file would have run a line. As a file, the same code is
# executed the same way locally and in CI, and it can be syntax-checked with `dash -n`.
#
# ## What it asserts
#
#  1. the APK installs;
#  2. the process reaches the foreground;
#  3. the process is still alive afterwards;
#  4. no crash, and no `ClassNotFoundException` / `NoSuchMethodError` / `NoClassDefFoundError`,
#     which are what a stripped class looks like at runtime.
#
# It deliberately does not take a screenshot: the question is "does this binary run", and a
# picture costs minutes without answering it.
#
# ## Failure output
#
# Everything is printed before anything is asserted, so a failure says which check fired. The
# first version printed only the focus line, and the run ended with an exit code and no way to
# tell a crash from a stripped class from a bad activity name.
#
# `set -u` only. Not `-e`: every `adb` call here returns non-zero for reasons worth printing,
# and aborting on the first one would hide the rest. Not `pipefail`: dash does not have it.
set -u

# The workflow records the APK path before this runs, so path discovery is not repeated in a
# shell whose working directory is not guaranteed. The fallback is for local use.
if [ -n "${apk:-}" ]; then
  APK="$apk"
else
  APK=$(find "${GITHUB_WORKSPACE:-.}" -path '*outputs/apk/release/*.apk' 2>/dev/null | head -1)
fi

if [ -z "$APK" ] || [ ! -f "$APK" ]; then
  echo "::error title=r8::no release APK was found"
  find "${GITHUB_WORKSPACE:-.}" -name '*.apk' 2>/dev/null | head -20
  exit 1
fi

echo "apk: $APK ($(stat -c%s "$APK") bytes)"

echo "== installing =="
if ! adb install -r -g "$APK" > install.txt 2>&1; then
  cat install.txt
  # Everything that distinguishes the possible causes, gathered in one run: a device that is
  # not ready, an APK the device will not parse, a signature it rejects, no space to unpack.
  echo "----- device -----"
  adb devices -l
  adb shell getprop ro.build.version.sdk
  adb shell getprop ro.product.cpu.abi
  echo "----- storage -----"
  adb shell df -h /data | tail -2
  echo "----- apk -----"
  ls -l "$APK"
  echo "::error title=r8::install failed::$(tr '\n' ' ' < install.txt | cut -c1-300)"
  exit 1
fi
cat install.txt

echo "== launching =="
adb shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1
adb shell wm dismiss-keyguard >/dev/null 2>&1
adb shell am start -W -n dev.hgallery.app/.MainActivity
sleep 10

echo "----- focus -----"
adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp"
echo "----- process -----"
adb shell ps -A | grep hgallery
echo "----- crashes -----"
adb logcat -d -t 600 > logcat.txt 2>/dev/null
grep -E "FATAL EXCEPTION|ClassNotFoundException|NoSuchMethodError|NoClassDefFoundError|java.lang.VerifyError" logcat.txt > crash.txt
cat crash.txt
echo "----- end -----"

if [ -s crash.txt ]; then
  echo "::error title=r8::the release build crashed at launch; R8 removed something it needs"
  tail -60 logcat.txt
  exit 1
fi

FOCUS=$(adb shell dumpsys window | grep -E "mCurrentFocus" | head -1)
if ! echo "$FOCUS" | grep -q "dev.hgallery.app"; then
  echo "::error title=r8::the release build never reached the foreground"
  tail -80 logcat.txt
  exit 1
fi

# Foreground is not the same as alive: a window keeps focus for a moment after the process
# that owns it has died, so the process is checked separately.
if ! adb shell pidof dev.hgallery.app > /dev/null 2>&1; then
  echo "::error title=r8::the process died after reaching the foreground"
  tail -60 logcat.txt
  exit 1
fi

echo "the release build installed, launched, held focus, and its process is alive"
