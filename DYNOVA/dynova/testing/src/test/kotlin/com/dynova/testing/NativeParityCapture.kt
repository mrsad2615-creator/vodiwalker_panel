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
    val window = view.rootView
    check(window.width > 0 && window.height > 0) { "Cannot capture an unmeasured screen: $group/$name" }
    val output = File("build/reports/$root/$group/$name.png")
    output.parentFile?.mkdirs()
    val image = Bitmap.createBitmap(window.width, window.height.coerceAtMost(cropHeight), Bitmap.Config.ARGB_8888)
    try {
        window.draw(Canvas(image))
        output.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    } finally {
        image.recycle()
    }
}
