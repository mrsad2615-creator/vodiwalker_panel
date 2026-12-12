# KAIROS architecture

## Status

This file describes the current source tree. It does not describe planned modules as completed.

## Runtime layers

- **UI:** React 19, TypeScript, Vite, Tailwind CSS 4 and Framer Motion.
- **Local data:** Dexie over IndexedDB. The Android WebView stores app data on the device.
- **Android bridge:** Capacitor 8 plugins provide notifications, haptics, files, sharing, widgets, focus timing and native audio.
- **Domain services:** `src/lib` contains date, task, project, planner, analytics, audio, backup, permission, event and undo logic.
- **Offline assets:** fonts, images and sound recordings are bundled under `public` and Android resources.

## Data flow

UI components call local services in `src/lib`. Services validate and update Dexie records. Important task and assistant changes use the event/undo services. Native functionality crosses a typed Capacitor plugin boundary. There is no configured application server.

## Current limits

The current product has no finance, notes vault, routine builder or user-authored automation workflow engine. These are not represented by empty navigation stubs. The project still contains a tracked Android signing keystore and inline signing configuration. Release packaging is blocked until the signing continuity decision is resolved and the signing process is made safe.
