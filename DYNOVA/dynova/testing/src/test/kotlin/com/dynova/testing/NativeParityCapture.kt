package com.dynova.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import java.io.File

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
    source: Bitmap, group: String, name: String,
    root: String = "native-parity", cropHeight: Int = Int.MAX_VALUE
) {
    check(source.width > 0 && source.height > 0) { "Cannot capture an empty bitmap: $group/$name" }
    val height = source.height.coerceAtMost(cropHeight)
    val image = Bitmap.createBitmap(source, 0, 0, source.width, height)
    try {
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
