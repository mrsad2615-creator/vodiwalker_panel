package com.dynova.domain.model

/**
 * Which overlay engine is currently attached.
 *
 * This lived in the `overlay` module, next to the Android window code that uses it — which
 * meant the placement maths that reasons about it could not be compiled or tested without
 * the Android SDK. It is a plain enum with no platform meaning, so it belongs here.
 *
 * - [SUPER_STATUS_BAR] — `TYPE_ACCESSIBILITY_OVERLAY`, drawn above the status bar and the
 *   camera hole. Can only exist when an accessibility service is connected.
 * - [FLOATING_SAFE] — `TYPE_APPLICATION_OVERLAY`, docked below the status bar. Survives an
 *   accessibility disconnect, and never overlaps the punch-hole.
 */
enum class ActiveOverlayEngine {
    NONE,
    SUPER_STATUS_BAR,
    FLOATING_SAFE
}
