package com.dynova.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import java.io.File

/** Review evidence from Robolectric/Skia; not a device screenshot or parity verdict. */
internal fun saveNativeParityCapture(view: View, group: String, name: String) {
    val root = view.rootView
    check(root.width > 0 && root.height > 0) { "Cannot capture an unmeasured screen: $group/$name" }
    val output = File("build/reports/native-parity/$group/$name.png")
    output.parentFile?.mkdirs()
    val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
    try {
        root.draw(Canvas(image))
        output.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    } finally {
        image.recycle()
    }
}
