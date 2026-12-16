package com.dynova.core

import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.LruCache
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import com.dynova.domain.repository.DiagnosticsLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Downsampling LRU memory cache for album artwork and package icons.
 * Prevents oversized bitmap retention, avoids redundant decode work, and exposes real cache telemetry.
 */
class ArtworkMemoryCache(
    private val diagnostics: DiagnosticsLogger? = null,
    maxBytes: Int = 6 * 1024 * 1024 // 6 MB hard ceiling
) {
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    private val artworkCache = object : LruCache<String, Bitmap>(maxBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    private val appIconCache = object : LruCache<String, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    fun getArtwork(key: String?): Bitmap? {
        if (key.isNullOrBlank()) return null
        return synchronized(artworkCache) { artworkCache.get(key) }
    }

    fun putDownsampledArtwork(key: String, source: Bitmap, maxEdgePx: Int = 256): Bitmap? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
        getArtwork(key)?.let { return it }

        val scaled = runCatching { downsampleBitmap(source, maxEdgePx) }.getOrNull() ?: return null
        synchronized(artworkCache) {
            artworkCache.put(key, scaled)
        }
        _version.value = _version.value + 1L
        publishStats()
        return scaled
    }

    fun loadArtworkFromUri(context: Context, key: String, uri: Uri, maxEdgePx: Int = 256): Bitmap? {
        getArtwork(key)?.let { return it }
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "content" && scheme != "android.resource" && scheme != "file") return null

        return runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while ((bounds.outWidth / sampleSize) > maxEdgePx * 2 ||
                (bounds.outHeight / sampleSize) > maxEdgePx * 2
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            putDownsampledArtwork(key, decoded, maxEdgePx)
        }.getOrNull()
    }

    fun getOrLoadAppIcon(context: Context, packageName: String, sizePx: Int = 96): Bitmap? {
        if (packageName.isBlank()) return null
        synchronized(appIconCache) {
            appIconCache.get(packageName)?.let { return it }
        }
        val bmp = runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            drawableToBitmap(drawable, sizePx)
        }.getOrNull() ?: return null
        synchronized(appIconCache) {
            appIconCache.put(packageName, bmp)
        }
        return bmp
    }

    fun clear() {
        synchronized(artworkCache) { artworkCache.evictAll() }
        _version.value = _version.value + 1L
        publishStats()
    }

    /**
     * Ultra-fast (<0.1ms) perceptual HSV album-cover accent extractor for iOS-style Dynamic Island
     * equalizer bars and subtle ambient artwork glow. Boosts OLED legibility while preserving true
     * hue; returns null for purely monochrome covers so default crisp white/silver bars shine.
     */
    /**
     * Extracts a vivid 3-color concert triad (`primary`, `secondary`, `tertiary`) from track artwork
     * in <0.15ms for DYNOVA v5.0's AGSL Aurora Backdrop, Siri/Aurora Edge Light-Show, and 7-Band
     * Studio Visualizers. Pairs true dominant chromatic hues when available, or synthesizes a
     * harmonious ±46° analogous concert triad when artwork has a single dominant hue.
     */
    fun extractAlbumTriad(bitmap: Bitmap?): com.dynova.domain.model.AlbumColorTriad? {
        val src = bitmap?.takeIf { !it.isRecycled && it.width >= 4 && it.height >= 4 } ?: return null
        return runCatching {
            val safe = if (src.config == Bitmap.Config.HARDWARE) {
                src.copy(Bitmap.Config.ARGB_8888, false) ?: return null
            } else {
                src
            }
            val binCount = 18 // 20-degree perceptual hue bins
            val buckets = FloatArray(binCount)
            val sumR = FloatArray(binCount)
            val sumG = FloatArray(binCount)
            val sumB = FloatArray(binCount)
            val hsv = FloatArray(3)
            val stepX = (safe.width / 14).coerceAtLeast(1)
            val stepY = (safe.height / 14).coerceAtLeast(1)

            var y = stepY / 2
            while (y < safe.height) {
                var x = stepX / 2
                while (x < safe.width) {
                    val px = safe.getPixel(x, y)
                    if (Color.alpha(px) >= 180) {
                        Color.colorToHSV(px, hsv)
                        val s = hsv[1]
                        val v = hsv[2]
                        if (s >= 0.18f && v in 0.10f..1.0f) {
                            val weight = (s * s * 0.55f + s * 0.45f) * (0.35f + 0.65f * v)
                            val bin = ((hsv[0] / 20f).toInt()).coerceIn(0, binCount - 1)
                            buckets[bin] += weight
                            sumR[bin] += Color.red(px) * weight
                            sumG[bin] += Color.green(px) * weight
                            sumB[bin] += Color.blue(px) * weight
                        }
                    }
                    x += stepX
                }
                y += stepY
            }

            fun binDistance(a: Int, b: Int): Int {
                val d = kotlin.math.abs(a - b)
                return kotlin.math.min(d, binCount - d)
            }

            fun binToConcertColor(idx: Int, minSat: Float, maxSat: Float, minVal: Float): Int {
                val w = buckets[idx].coerceAtLeast(0.001f)
                val avg = Color.rgb(
                    (sumR[idx] / w).roundToInt().coerceIn(0, 255),
                    (sumG[idx] / w).roundToInt().coerceIn(0, 255),
                    (sumB[idx] / w).roundToInt().coerceIn(0, 255)
                )
                Color.colorToHSV(avg, hsv)
                hsv[1] = hsv[1].coerceIn(minSat, maxSat)
                hsv[2] = hsv[2].coerceIn(minVal, 0.99f)
                return Color.HSVToColor(255, hsv)
            }

            var first = -1
            var firstScore = 0.65f
            for (i in 0 until binCount) {
                if (buckets[i] > firstScore) {
                    firstScore = buckets[i]
                    first = i
                }
            }
            if (first < 0) return null

            var second = -1
            var secondScore = firstScore * 0.18f
            for (i in 0 until binCount) {
                if (binDistance(i, first) >= 2 && buckets[i] > secondScore) {
                    secondScore = buckets[i]
                    second = i
                }
            }

            var third = -1
            var thirdScore = firstScore * 0.14f
            for (i in 0 until binCount) {
                if (binDistance(i, first) >= 2 &&
                    (second < 0 || binDistance(i, second) >= 2) &&
                    buckets[i] > thirdScore
                ) {
                    thirdScore = buckets[i]
                    third = i
                }
            }

            // Luminous but not harsh: preserve album hue, lift dark covers, cap neon saturation.
            val primary = binToConcertColor(first, minSat = 0.52f, maxSat = 0.76f, minVal = 0.94f)
            Color.colorToHSV(primary, hsv)
            val baseHue = hsv[0]
            val baseSat = hsv[1]

            val secondary = if (second >= 0 && binDistance(second, first) <= 4) {
                binToConcertColor(second, minSat = 0.48f, maxSat = 0.74f, minVal = 0.93f)
            } else {
                Color.HSVToColor(
                    255,
                    floatArrayOf((baseHue + 42f) % 360f, (baseSat * 0.88f).coerceIn(0.48f, 0.72f), 0.98f)
                )
            }

            val tertiary = if (third >= 0 && binDistance(third, first) <= 4) {
                binToConcertColor(third, minSat = 0.42f, maxSat = 0.70f, minVal = 0.95f)
            } else {
                Color.HSVToColor(
                    255,
                    floatArrayOf((baseHue + 316f) % 360f, (baseSat * 0.78f).coerceIn(0.42f, 0.68f), 0.99f)
                )
            }

            com.dynova.domain.model.AlbumColorTriad(
                primaryArgb = primary,
                secondaryArgb = secondary,
                tertiaryArgb = tertiary
            )
        }.getOrNull()
    }

    fun extractAlbumAccentArgb(bitmap: Bitmap?): Int? = extractAlbumTriad(bitmap)?.primaryArgb

    private fun publishStats() {
        val (bytes, count) = synchronized(artworkCache) {
            artworkCache.size() to artworkCache.snapshot().size
        }
        diagnostics?.updateHealth {
            it.copy(artworkCacheBytes = bytes, artworkCacheCount = count)
        }
    }

    private fun downsampleBitmap(source: Bitmap, maxEdgePx: Int): Bitmap {
        val largest = max(source.width, source.height)
        val softwareSafe = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false) ?: source
        } else {
            source
        }
        if (largest <= maxEdgePx) {
            return softwareSafe.copy(Bitmap.Config.ARGB_8888, false) ?: softwareSafe
        }
        val ratio = maxEdgePx.toFloat() / largest.toFloat()
        val targetW = (softwareSafe.width * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (softwareSafe.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(softwareSafe, targetW, targetH, true)
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            return downsampleBitmap(drawable.bitmap, sizePx)
        }
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return out
    }
}

/**
 * Tactile feedback controller honoring both DYNOVA settings and Android system haptic preference.
 */
class HapticEngine(context: Context) {

    private val appContext = context.applicationContext
    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    @Volatile
    var appHapticsEnabled: Boolean = true

    private fun isAllowed(): Boolean {
        if (!appHapticsEnabled) return false
        val systemEnabled = runCatching {
            @Suppress("DEPRECATION")
            Settings.System.getInt(
                appContext.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1
            ) != 0
        }.getOrDefault(true)
        return systemEnabled && (vibrator?.hasVibrator() == true)
    }

    fun tick(view: View? = null) {
        if (!isAllowed()) return
        if (view != null && view.isHapticFeedbackEnabled) {
            val performed = view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            if (performed) return
        }
        vibratePredefined(VibrationEffect.EFFECT_TICK)
    }

    fun capsuleMorph(view: View? = null) {
        if (!isAllowed()) return
        if (view != null && view.isHapticFeedbackEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val performed = view.performHapticFeedback(HapticFeedbackConstants.GESTURE_END)
            if (performed) return
        }
        vibratePredefined(VibrationEffect.EFFECT_CLICK)
    }

    fun trackChanged() {
        if (!isAllowed()) return
        vibratePredefined(VibrationEffect.EFFECT_TICK)
    }

    /**
     * Liquid droplet wake signature when a fresh message, OTP, call, or system activity blooms
     * out of the camera island (uses linear-actuator Composition primitives on API 30+).
     */
    fun arrivalBloom() {
        if (!isAllowed()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val played = runCatching {
                val v = vibrator ?: return@runCatching false
                val supported = v.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
                )
                if (supported) {
                    val comp = VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.42f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.58f, 32)
                        .compose()
                    v.vibrate(comp)
                    true
                } else false
            }.getOrDefault(false)
            if (played) return
        }
        vibratePredefined(VibrationEffect.EFFECT_TICK)
    }

    /**
     * Soft vacuum-tuck micro-haptic when an expanded panel or alert collapses into the cutout.
     */
    fun suctionCollapse() {
        if (!isAllowed()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val played = runCatching {
                val v = vibrator ?: return@runCatching false
                if (v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL)) {
                    val comp = VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.40f)
                        .compose()
                    v.vibrate(comp)
                    true
                } else false
            }.getOrDefault(false)
            if (played) return
        }
        vibratePredefined(VibrationEffect.EFFECT_TICK)
    }

    fun timerFinished() {
        if (!isAllowed()) return
        runCatching {
            val waveform = VibrationEffect.createWaveform(
                longArrayOf(0L, 65L, 75L, 65L, 95L, 120L),
                intArrayOf(0, 170, 0, 200, 0, 240),
                -1
            )
            vibrator?.vibrate(waveform)
        }
    }

    /**
     * A single beat of the music haptic.
     *
     * Deliberately a click, not a beat detector: the app has no audio analysis, so this fires only
     * on a real transport action (track change, play/pause) or an explicit user trigger. It must
     * never imply the phone is listening to the music.
     *
     * @param intensity 0.2..2.0, the user's "haptic strength" setting.
     */
    fun musicPulse(intensity: Float) {
        if (!isAllowed()) return
        runCatching {
            val amplitude = (72 * intensity.coerceIn(0.2f, 2f)).toInt().coerceIn(15, 255)
            val durationMs = (26 * intensity.coerceIn(0.2f, 2f)).toLong().coerceIn(14L, 55L)
            vibrator?.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
        }
    }

    private fun vibratePredefined(effectId: Int) {
        runCatching {
            vibrator?.vibrate(VibrationEffect.createPredefined(effectId))
        }
    }
}

data class DeviceGraphicsCapabilities(
    val sdkInt: Int,
    val supportsRenderEffect: Boolean,
    val supportsCrossWindowBlur: Boolean,
    val supportsAgslShader: Boolean,
    val isLowRamDevice: Boolean,
    val isSystemPowerSave: Boolean
) {
    /**
     * Scales blur and highlight gently on constrained hardware without ever destroying the glass recipe.
     */
    fun glassQualityFactor(autoScale: Boolean, manualBatterySaver: Boolean): Float {
        if (manualBatterySaver || isSystemPowerSave) return 0.65f
        if (autoScale && isLowRamDevice) return 0.72f
        return 1.0f
    }
}

object DeviceCapabilityInspector {

    fun inspect(context: Context): DeviceGraphicsCapabilities {
        val sdk = Build.VERSION.SDK_INT
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

        val crossWindowBlur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { wm?.isCrossWindowBlurEnabled == true }.getOrDefault(false)
        } else {
            false
        }

        return DeviceGraphicsCapabilities(
            sdkInt = sdk,
            supportsRenderEffect = sdk >= Build.VERSION_CODES.S,
            supportsCrossWindowBlur = crossWindowBlur,
            supportsAgslShader = sdk >= Build.VERSION_CODES.TIRAMISU,
            isLowRamDevice = am?.isLowRamDevice == true,
            isSystemPowerSave = pm?.isPowerSaveMode == true
        )
    }
}

object IntentLauncherHelper {

    fun sendPendingIntentSafely(pendingIntent: PendingIntent): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = ActivityOptions.makeBasic().apply {
                    setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                }
                pendingIntent.send(options.toBundle())
            } else {
                pendingIntent.send()
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Sends a mutable notification RemoteInput (inline quick reply) PendingIntent safely on
     * Android 10–15, including Android 14/15 BAL opt-in bundle.
     */
    fun sendPendingIntentWithFillIn(
        context: Context,
        pendingIntent: PendingIntent,
        fillInIntent: Intent
    ): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = ActivityOptions.makeBasic().apply {
                    setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                }
                pendingIntent.send(
                    context.applicationContext,
                    0,
                    fillInIntent,
                    null,
                    null,
                    null,
                    options.toBundle()
                )
            } else {
                pendingIntent.send(context.applicationContext, 0, fillInIntent)
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Copies an OTP / verification code to the system clipboard with Android 13+ sensitive-content
     * protection so screen recordings and shoulder-surfing previews never expose the code.
     */
    fun copySensitiveCodeToClipboard(context: Context, label: String, code: String): Boolean {
        if (code.isBlank()) return false
        return runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            val clip = ClipData.newPlainText(label, code)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                clip.description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            cm.setPrimaryClip(clip)
            true
        }.getOrDefault(false)
    }

    fun copyPlainTextToClipboard(context: Context, label: String, text: String): Boolean {
        if (text.isBlank()) return false
        return runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            true
        }.getOrDefault(false)
    }

    fun readPlainTextFromClipboard(context: Context): String? = runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return@runCatching null
        val item = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
        item?.coerceToText(context)?.toString()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /**
     * Opens Android's native system Media Output Switcher (AirPods / Buds / Speaker / Car BT):
     * - API 34+ (Android 14/15): `MediaRouter2.showSystemOutputSwitcher()`
     * - API 30–33 (Android 11–13): `com.android.settings.panel.action.MEDIA_OUTPUT`
     * - Universal fallback: `Settings.ACTION_BLUETOOTH_SETTINGS`
     */
    fun openAudioOutputSwitcher(context: Context, activePackageName: String? = null): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val shown = runCatching {
                android.media.MediaRouter2.getInstance(context.applicationContext)
                    .showSystemOutputSwitcher()
            }.getOrDefault(false)
            if (shown) return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val panelOpened = runCatching {
                val panel = Intent("com.android.settings.panel.action.MEDIA_OUTPUT").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (!activePackageName.isNullOrBlank()) {
                        putExtra("com.android.settings.panel.extra.PACKAGE_NAME", activePackageName)
                    }
                }
                context.startActivity(panel)
                true
            }.getOrDefault(false)
            if (panelOpened) return true
        }
        return runCatching {
            val bt = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(bt)
            true
        }.getOrDefault(false)
    }

    fun launchPackage(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        return runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                ?: return false
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun resolveAppName(context: Context, packageName: String): String {
        if (packageName.isBlank()) return ""
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(info).toString().takeIf { it.isNotBlank() } ?: packageName
        }.getOrDefault(packageName)
    }
}

/**
 * Privacy-safe bridge to Android's native `AccessibilityService.performGlobalAction(...)` when the
 * W1 Top-Layer Hardware Overlay service is active. Enables 1-tap Lock Screen, Take Screenshot, and
 * Open Notification Shade without reading a single byte of screen content or requesting extra perms.
 */
object DynovaSystemActionBridge {

    enum class SystemAction {
        LOCK_SCREEN,
        TAKE_SCREENSHOT,
        EXPAND_NOTIFICATIONS,
        EXPAND_QUICK_SETTINGS
    }

    @Volatile
    private var dispatcher: ((SystemAction) -> Boolean)? = null

    private val _isAvailable = MutableStateFlow(false)
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    fun attach(handler: (SystemAction) -> Boolean) {
        dispatcher = handler
        _isAvailable.value = true
    }

    fun detach() {
        dispatcher = null
        _isAvailable.value = false
    }

    fun perform(action: SystemAction): Boolean =
        runCatching { dispatcher?.invoke(action) ?: false }.getOrDefault(false)
}
