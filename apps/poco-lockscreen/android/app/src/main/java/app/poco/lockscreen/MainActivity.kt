package app.poco.lockscreen

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * PHASE 3 GATE STUB — not a feature.
 *
 * Displays a static notice only. There is intentionally no Keyguard
 * handling, no biometric prompt, no overlay, no notification access, and
 * no wallpaper logic here. Real behaviour starts in Phase 4, gated by
 * docs/BUILD_AND_TESTING.md and a physical POCO X3 Pro test.
 */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            TextView(this).apply {
                text = getString(R.string.phase3_gate_message)
                textSize = 18f
                setPadding(48, 48, 48, 48)
            }
        )
    }
}
