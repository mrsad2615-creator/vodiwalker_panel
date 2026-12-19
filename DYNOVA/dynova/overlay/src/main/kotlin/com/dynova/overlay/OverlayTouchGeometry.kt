package com.dynova.overlay

import android.view.MotionEvent
import android.view.View
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandPresentation
import kotlin.math.roundToInt

/** Bounds of the compact input-only window; the visual window keeps its stable width. */
object OverlayTouchGeometry {
    fun forwardTouch(destination: View, original: MotionEvent, dx: Float, dy: Float): Boolean {
        val forwarded = MotionEvent.obtain(original)
        forwarded.offsetLocation(dx, dy)
        return try { destination.dispatchTouchEvent(forwarded) } finally { forwarded.recycle() }
    }

    fun compactTouchWidthPx(settings: DynovaSettings, presentation: IslandPresentation,
        density: Float, visualWindowWidthPx: Int): Int {
        val scale = settings.compactWidthScale.coerceIn(0.80f, 1.50f)
        val activityDp = settings.compactWidthDp.coerceIn(132, 360) * scale + 48f
        val idleDp = settings.idleWidthDp.coerceIn(72, 260) * scale + 38f
        val mainDp = if (presentation.primaryActivity == null) minOf(idleDp, activityDp) else activityDp
        val splitExtraDp = if (presentation.displayState == IslandDisplayState.MULTI_ACTIVITY && presentation.secondaryActivity != null)
            2f * (settings.compactHeightDp.coerceIn(28, 64) + 8f) else 0f
        return ((mainDp + splitExtraDp) * density).roundToInt().coerceIn(1, visualWindowWidthPx.coerceAtLeast(1))
    }
}
