package com.dynova.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.view.View
import android.view.WindowInsets
import androidx.compose.ui.geometry.Rect
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.math.ceil
import kotlin.math.floor

/** One shared, checked-in contract read by browser capture, Android capture and inventory gates. */
internal object NativeParityFixture {
    private val fixtureBytes = requireNotNull(javaClass.getResourceAsStream("/parity-fixture.json")) {
        "Missing shared parity-fixture.json test resource"
    }.use { it.readBytes() }
    val json = JSONObject(String(fixtureBytes, Charsets.UTF_8))
    val id = json.getString("fixtureId")
    val sha256 = MessageDigest.getInstance("SHA-256").digest(fixtureBytes).joinToString("") { "%02x".format(it) }
    val apiLevel = json.getJSONObject("native").getInt("apiLevel")
    val maxIslandWidthDp = json.getJSONObject("native").getDouble("maxIslandWidthDp").toFloat()
    val themeModeName = json.getJSONObject("app").getString("theme")
    val widthDp = json.getJSONObject("screen").getInt("widthDp")
    val heightDp = json.getJSONObject("screen").getInt("heightDp")
    val density = json.getJSONObject("screen").getDouble("density").toFloat()
    val contentWidthDp = json.getJSONObject("screen").getInt("contentWidthDp")
    val contentHeightDp = json.getJSONObject("screen").getInt("contentHeightDp")
    val densityDpi = json.getJSONObject("native").getInt("expectedDensityDpi")
    val captureWidthPx = json.getJSONObject("native").getJSONObject("expectedCapturePx").getInt("width")
    val captureHeightPx = json.getJSONObject("native").getJSONObject("expectedCapturePx").getInt("height")
    val fontScale = json.getJSONObject("app").getDouble("fontScale").toFloat()
    val captureWallTimeEpochMs = json.getJSONObject("captureClock").getLong("wallTimeEpochMs")
    val captureElapsedRealtimeMs = json.getJSONObject("captureClock").getLong("elapsedRealtimeMs")

    fun assertHost(view: View, root: String) {
        if (root != "native-parity") return
        check(view.width == captureWidthPx && view.height == captureHeightPx) {
            "Native parity host ${view.width}x${view.height}px; expected ${captureWidthPx}x${captureHeightPx}px for $id"
        }
        check(view.resources.displayMetrics.densityDpi == densityDpi) {
            "Native parity density ${view.resources.displayMetrics.densityDpi}dpi; expected $densityDpi dpi for $id"
        }
        check(kotlin.math.abs(view.resources.configuration.fontScale - fontScale) < 0.001f) {
            "Native parity font scale ${view.resources.configuration.fontScale}; expected $fontScale"
        }
    }
}

/** Review evidence from Robolectric/Skia; not a device screenshot or parity verdict. */
internal fun saveNativeParityCapture(
    view: View, group: String, name: String,
    root: String = "native-parity", cropHeight: Int = Int.MAX_VALUE
) {
    // Capture the Compose host, not decorView/rootView: Robolectric decor includes the synthetic
    // "androidx.activity.ComponentActivity" title bar, which is not part of the app UI.
    check(view.width > 0 && view.height > 0) { "Cannot capture an unmeasured screen: $group/$name" }
    NativeParityFixture.assertHost(view, root)
    val image = Bitmap.createBitmap(view.width, view.height.coerceAtMost(cropHeight), Bitmap.Config.ARGB_8888)
    try {
        view.draw(Canvas(image))
        writeNativeParityBitmap(image, view, group, name, root)
    } finally {
        image.recycle()
    }
}

internal fun saveNativeParityCapture(
    view: View, bounds: Rect, group: String, name: String,
    root: String = "native-parity",
    componentGeometry: JSONObject? = null
) {
    check(view.width > 0 && view.height > 0) { "Cannot capture an unmeasured screen: $group/$name" }
    NativeParityFixture.assertHost(view, root)
    check(bounds.width > 0f && bounds.height > 0f) { "Cannot capture an empty region: $group/$name" }
    val left = floor(bounds.left).toInt()
    val top = floor(bounds.top).toInt()
    val right = ceil(bounds.right).toInt()
    val bottom = ceil(bounds.bottom).toInt()
    val image = Bitmap.createBitmap(right - left, bottom - top, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(image)
        canvas.translate(-left.toFloat(), -top.toFloat())
        canvas.clipRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
        view.draw(canvas)
        writeNativeParityBitmap(image, view, group, name, root, intArrayOf(left, top, right, bottom), componentGeometry)
    } finally {
        image.recycle()
    }
}

private fun writeNativeParityBitmap(
    image: Bitmap, view: View, group: String, name: String, root: String,
    captureBoundsPx: IntArray? = null,
    componentGeometry: JSONObject? = null
) {
    val output = File("build/reports/$root/$group/$name.png")
    output.parentFile?.mkdirs()
    output.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }

    val density = view.resources.displayMetrics.density
    val insets = view.rootWindowInsets
    val systemBars = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && insets != null) {
        insets.getInsets(WindowInsets.Type.systemBars())
    } else null
    val statusBars = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && insets != null) {
        insets.getInsets(WindowInsets.Type.statusBars())
    } else null
    val navigationBars = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && insets != null) {
        insets.getInsets(WindowInsets.Type.navigationBars())
    } else null
    val isRoute = group.startsWith("routes-")
    val isPanel = group.startsWith("panels-")
    val locale = when {
        group.endsWith("-fa") -> "fa"
        else -> "en"
    }
    val state = JSONObject()
        .put("kind", if (isPanel) "panel" else "route")
        .put("locale", locale)
        .put("route", if (isRoute) name else JSONObject.NULL)
        .put("theme", NativeParityFixture.themeModeName)
        .put("panelMode", if (isPanel) group.removePrefix("panels-") else JSONObject.NULL)
        .put("scenario", if (isPanel) name else JSONObject.NULL)
        .put("size", if (isPanel) "LARGE" else JSONObject.NULL)
    val sidecar = JSONObject()
        .put("fixtureId", NativeParityFixture.id)
        .put("fixtureSha256", NativeParityFixture.sha256)
        .put("file", output.name)
        .put("group", group)
        .put("case", name)
        .put("state", state)
        .put("source", "Robolectric/Skia; not a physical-device capture")
        .put("apiLevel", Build.VERSION.SDK_INT)
        .put("density", density)
        .put("densityDpi", view.resources.displayMetrics.densityDpi)
        .put("fontScale", view.resources.configuration.fontScale.toDouble())
        .put("maxIslandWidthDp", NativeParityFixture.maxIslandWidthDp.toDouble())
        .put("systemInsetsAvailable", insets != null)
        .put("contentRootPx", JSONObject().put("width", view.width).put("height", view.height))
        .put("contentRootDp", JSONObject().put("width", view.width / density).put("height", view.height / density))
        .put("capturePx", JSONObject().put("width", image.width).put("height", image.height))
    if (componentGeometry != null) sidecar.put("componentGeometry", componentGeometry)
    if (systemBars != null) sidecar.put("systemBarsInsetsPx", insetsObject(systemBars))
    if (statusBars != null) sidecar.put("statusBarsInsetsPx", insetsObject(statusBars))
    if (navigationBars != null) sidecar.put("navigationBarsInsetsPx", insetsObject(navigationBars))
    if (captureBoundsPx != null) sidecar.put(
        "captureBoundsPx",
        JSONObject().put("left", captureBoundsPx[0]).put("top", captureBoundsPx[1])
            .put("right", captureBoundsPx[2]).put("bottom", captureBoundsPx[3])
    )
    File(output.parentFile, "${output.nameWithoutExtension}.viewport.json")
        .writeText(sidecar.toString(2) + "\n")
}

private fun insetsObject(insets: android.graphics.Insets) = JSONObject()
    .put("left", insets.left).put("top", insets.top).put("right", insets.right).put("bottom", insets.bottom)
