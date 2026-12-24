package com.dynova.domain.engine

import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.CallStatus
import com.dynova.domain.model.ConnectivityEventKind
import com.dynova.domain.model.DynovaSettings
import kotlin.math.min

/**
 * Content-sized expanded panel widths shared by the overlay renderer and its regression suite.
 *
 * The matched 393dp Web capture measured the standard Timer panel at 312 CSS px, while the old
 * universal Android width resolved to 338.4dp (360dp safe width × 0.94). Use the measured
 * activity content targets, clamp them to the actual safe viewport, and apply the user's width
 * fraction to the display width (as the setting contract specifies), not to the already inset
 * safe width. This prevents applying the side margins twice and keeps content inside real bounds.
 */
fun resolveExpandedPanelWidthDp(
    category: ActivityVisualCategory?,
    settings: DynovaSettings,
    maxAvailableWidthDp: Float,
    screenWidthDp: Float,
    callStatus: CallStatus? = null,
    notificationHasQuickOtp: Boolean = false,
    connectivityKind: ConnectivityEventKind? = null
): Float {
    val available = maxAvailableWidthDp.takeIf { it.isFinite() && it > 0f } ?: 1f
    val screen = screenWidthDp.takeIf { it.isFinite() && it > 0f } ?: (available + 24f)
    val (contentWidth, sideMargin) = when (category) {
        null -> 352f to 32f // quick-action hub
        ActivityVisualCategory.MUSIC -> 380f to 20f
        ActivityVisualCategory.CALL -> if (callStatus == CallStatus.INCOMING) 344f to 40f else 336f to 44f
        ActivityVisualCategory.NOTIFICATION -> if (notificationHasQuickOtp) 308f to 64f else 360f to 28f
        ActivityVisualCategory.BATTERY -> 336f to 44f
        ActivityVisualCategory.TIMER -> 312f to 68f
        ActivityVisualCategory.VOLUME -> 308f to 72f
        ActivityVisualCategory.CONNECTIVITY -> when (connectivityKind) {
            ConnectivityEventKind.HEADPHONES_CONNECTED,
            ConnectivityEventKind.BLUETOOTH_CONNECTED -> 344f to 56f
            else -> 284f to 88f
        }
        ActivityVisualCategory.DND -> 296f to 80f
        ActivityVisualCategory.RINGER -> 312f to 68f
        ActivityVisualCategory.FLASHLIGHT -> 296f to 80f
    }

    // The same conservative 24dp side guard is used by the preview's phone-stage panel policy.
    val viewportWidth = min(available, (screen - 24f).coerceAtLeast(1f))
    val contentTarget = min(viewportWidth, min(contentWidth, (screen - sideMargin).coerceAtLeast(1f)))
    val fraction = settings.expandedWidthFraction.takeIf { it.isFinite() }?.coerceIn(0.80f, 0.98f) ?: 0.94f
    val configuredMaximum = screen * fraction
    return min(contentTarget, configuredMaximum).coerceAtLeast(1f)
}
