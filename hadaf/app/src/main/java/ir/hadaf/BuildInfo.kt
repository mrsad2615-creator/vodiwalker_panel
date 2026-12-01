package ir.hadaf

import android.content.Context
import android.os.Build
import android.view.WindowManager

/**
 * Build facts that are needed at run time.
 *
 * The version name is duplicated here because `buildFeatures.buildconfig` is disabled: the
 * generated BuildConfig class is one more generated file to keep in sync with the release checklist.
 * [VERSION_NAME] must be updated together with `app/build.gradle.kts`, and the release script
 * `tools/verify_release.py` compares the two.
 */
object BuildInfo {
    const val VERSION_NAME: String = "1.0.0"
    const val VERSION_CODE: Int = 1

    /**
     * The maximum refresh rate, recorded with every session.
     *
     * The value is stored, not used: it tells a future reader why two sessions on different phones
     * have different timing floors. A 120 Hz panel has a 8.3 ms frame, so the physical floor of a
     * response is lower there.
     */
    fun maxRefreshRateHz(context: Context): Float {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 60f
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            ?: return 60f
        val display = windowManager.defaultDisplay ?: return 60f
        val rate = display.refreshRate
        return if (rate > 0f) rate else 60f
    }
}
