# DYNOVA / LUNA preview — work in progress

## Source and identity
- Based on the user-approved DYNOVA 6.4.5 source archive, not the unavailable Character Lab 0.3 source. Subsequent fixes, including the 0.3 DEX fix, are not assumed to exist in this baseline.
- The LUNA art was supplied by the user. The preview uses the supplied illustration with green-screen removal and downsampling. The top of the ears touches the original image edge; no missing pixels were recreated.
- A separate debug application ID (`com.dynova.island.flagship.preview`) prevents accidental replacement of the existing application. It does not share the original application's private data or permissions.

## Implemented in source
- Home character card and separate Studio page, with Persian and English text and the existing navigation framework.
- Persistent home visibility, gentle whole-image motion, and three gradient scene colors. These are stored using the existing preferences repository. The gentle movement stops when screen interactivity, battery-saver or system animation settings indicate reduced activity.
- Existing 6.4.5 screens, features and services are retained in source, not recreated or deleted. Continued function has not yet been established by testing this work-in-progress branch.
- An added preferences durability test checks new values, scene clamping and retention of an existing setting. It is not a passed test until actually executed.

## Limitations / open work
- No independently drawn frame sequences, facial expressions, costume changes, poses, reactive dance, or avatar within the floating island. Motion is a transform of one still image, not frame animation. No controls for unavailable features are presented.
- Scene choices are colored gradients, not illustrated rooms or environments. No character presets yet.
- The provided artwork is not a layered animation rig. Proper animation requires approved separate pose/expression frames or rig-ready layers that preserve identity.
- No device validation on POCO/Android 12, overlay/permissions/media/calls verification, accessibility review, battery profiling or release qualification. The known historical VerifyError was fixed in another, unavailable branch and remains a risk in the 6.4.5 baseline until verified.
- Existing notification history and backup/privacy behavior remain as in 6.4.5; allowBackup=true is intentionally retained as previously requested. No cloud/account or Internet permission has been added.
- The preview is not a complete flagship redesign, final release, or production-ready APK.

## Build
Use Android Studio with JDK 17+ (tested setup uses 21), Android SDK platform 35 and build-tools 35, with network access for Gradle dependencies. From the project root:

```
./gradlew --no-daemon :app:assembleDebug
./gradlew --no-daemon :testing:testDebugUnitTest :app:lintDebug
```

Debug signing is not release signing. Do not use this separate preview to update the installed app or assume its settings migrate. Never distribute keystore material.
