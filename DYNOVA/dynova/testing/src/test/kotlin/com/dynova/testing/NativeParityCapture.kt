package com.dynova.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.geometry.Rect
import java.io.File
import kotlin.math.ceil
import kotlin.math.floor

/** Review evidence from Robolectric/Skia; not a device screenshot or parity verdict. */
internal fun saveNativeParityCapture(
    view: View, group: String, name: String,
    root: String = "native-parity", cropHeight: Int = Int.MAX_VALUE
) {
    // Capture the Compose host, not decorView/rootView: Robolectric decor includes the synthetic
    // "androidx.activity.ComponentActivity" title bar, which is not part of the app or web UI.
    check(view.width > 0 && view.height > 0) { "Cannot capture an unmeasured screen: $group/$name" }
    val image = Bitmap.createBitmap(view.width, view.height.coerceAtMost(cropHeight), Bitmap.Config.ARGB_8888)
    try {
        view.draw(Canvas(image))
        writeNativeParityBitmap(image, group, name, root)
    } finally {
        image.recycle()
    }
}

internal fun saveNativeParityCapture(
    view: View, bounds: Rect, group: String, name: String,
    root: String = "native-parity"
) {
    check(view.width > 0 && view.height > 0) { "Cannot capture an unmeasured screen: $group/$name" }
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
        writeNativeParityBitmap(image, group, name, root)
    } finally {
        image.recycle()
    }
}

private fun writeNativeParityBitmap(image: Bitmap, group: String, name: String, root: String) {
    val output = File("build/reports/$root/$group/$name.png")
    output.parentFile?.mkdirs()
    output.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
}
