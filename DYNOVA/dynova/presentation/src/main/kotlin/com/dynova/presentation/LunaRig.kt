package com.dynova.presentation

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import com.dynova.domain.engine.LunaDanceEngine
import kotlin.math.tan

/**
 * LUNA's jointed pixel rig — the preview's `U0` / `fl` draw order, ported onto the Android
 * canvas so the music stage animates her by joint instead of transforming one flat image.
 *
 * Source layers: the five PNGs `luna_rig_{ears,hair,legs,torso,head}.png`, cut from the
 * user-confirmed pixel sprite by `tools/rig/cut_rig.py` on the preview's own 396 x 1232
 * rig canvas with its joint coordinates:
 *
 *     neck (192,312) · earBase (178,170) · hip (176,666) · heel (192,1212)
 *
 * Draw order (preview `U0`):
 *     heel squat/root offset -> legs (rot at hip) ->
 *       [hip shift, torsoRot] -> [headNodY, headRot at neck] -> ears (rot at earBase) ->
 *                                                              hair (skew at neck) ->
 *       torso -> [headNodY, headRot at neck] -> head -> glints
 *
 * Honest limits: the layers are OUR cut of a flat sprite (region split), not the original
 * artist's layered files — large rotations can show seams. The engine amplitudes are small
 * (torso sub-degree, ears single-digit degrees), which is what the preview animates.
 */
internal object LunaRig {
    const val CANVAS_W = 396f
    const val CANVAS_H = 1232f
    const val DL = 192f       // preview `dl` — heel x on the rig canvas
    const val DO = 1212f      // preview `Do` — heel y on the rig canvas
    const val NECK_X = 192f
    const val NECK_Y = 312f
    const val EAR_X = 178f
    const val EAR_Y = 170f
    const val HIP_X = 176f
    const val HIP_Y = 666f

    class Layers(
        val ears: Bitmap,
        val hair: Bitmap,
        val legs: Bitmap,
        val torso: Bitmap,
        val head: Bitmap,
        val glints: Bitmap?
    )

    fun load(context: android.content.Context): Layers {
        fun b(id: Int): Bitmap = BitmapFactory.decodeResource(context.resources, id)
        return Layers(
            ears = b(R.drawable.luna_rig_ears),
            hair = b(R.drawable.luna_rig_hair),
            legs = b(R.drawable.luna_rig_legs),
            torso = b(R.drawable.luna_rig_torso),
            head = b(R.drawable.luna_rig_head),
            glints = runCatching { b(R.drawable.luna_rig_glints) }.getOrNull()
        )
    }

    fun neutral(): LunaDanceEngine.Pose = LunaDanceEngine.Pose()
}

/**
 * Draws LUNA with the rig at `(anchorX, floorY)` at `scale` px-per-rig-px.
 *
 * `anchorX` is the preview's `b`: the horizontal centre of the figure; `floorY` is the
 * floor line; the heel (192,1212) lands on it.
 */
internal fun DrawScope.drawLunaRig(
    layers: LunaRig.Layers,
    pose: LunaDanceEngine.Pose,
    anchorX: Float,
    floorY: Float,
    scale: Float,
    glintColorArgb: Int = 0xFFA477FF.toInt()
) {
    val canvas = drawContext.canvas.nativeCanvas
    val paint = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    val glintPaint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        colorFilter = PorterDuffColorFilter(glintColorArgb, PorterDuff.Mode.SRC_IN)
    }

    fun rotated(px: Float, py: Float, degreesDeg: Double, block: () -> Unit) {
        val a = degreesDeg.toFloat()
        if (a == 0f) { block(); return }
        val sv = canvas.save()
        canvas.rotate(a, px, py)
        block()
        canvas.restoreToCount(sv)
    }

    fun skewed(px: Float, py: Float, degreesDeg: Double, block: () -> Unit) {
        val k = tan(Math.toRadians(degreesDeg)).toFloat()
        if (k == 0f) { block(); return }
        val sv = canvas.save()
        canvas.translate(px, py)
        canvas.skew(k, 0f)
        canvas.translate(-px, -py)
        block()
        canvas.restoreToCount(sv)
    }

    fun draw(bmp: Bitmap?) {
        if (bmp != null) canvas.drawBitmap(bmp, 0f, 0f, paint)
    }

    val p = pose
    val sv = canvas.save()
    canvas.translate(anchorX - LunaRig.DL * scale, floorY - LunaRig.DO * scale)
    canvas.scale(scale, scale)
    // root squat: translate(heel.x + hipX*.3, heel.y + rootY + airY), scale(1+squash*.7, 1-squash)
    canvas.translate(
        LunaRig.DL + p.hipX.toFloat() * 0.3f,
        LunaRig.DO + (p.rootY + p.airY).toFloat()
    )
    canvas.scale((1.0 + p.squash * 0.7).toFloat(), (1.0 - p.squash).toFloat())
    canvas.translate(-LunaRig.DL, -LunaRig.DO)

    // legs rotate at the hip
    rotated(LunaRig.HIP_X, LunaRig.HIP_Y, p.legRot) { draw(layers.legs) }

    // torso group: shift by hipX*.45, rotate torsoRot at hip
    val torsoGroup = canvas.save()
    canvas.translate(p.hipX.toFloat() * 0.45f, 0f)
    rotated(LunaRig.HIP_X, LunaRig.HIP_Y, p.torsoRot) {
        // head-rotation group (ears + hair) is painted UNDER the torso, as in the preview
        val headGroup = canvas.save()
        canvas.translate(0f, p.headNodY.toFloat())
        rotated(LunaRig.NECK_X, LunaRig.NECK_Y, p.headRot) {
            rotated(LunaRig.EAR_X, LunaRig.EAR_Y, p.earRot) { draw(layers.ears) }
            skewed(LunaRig.NECK_X, LunaRig.NECK_Y, p.hairSkew) { draw(layers.hair) }
        }
        canvas.restoreToCount(headGroup)

        draw(layers.torso)

        // head + glints, painted last
        val headTop = canvas.save()
        canvas.translate(0f, p.headNodY.toFloat())
        rotated(LunaRig.NECK_X, LunaRig.NECK_Y, p.headRot) {
            draw(layers.head)
            val glints = layers.glints
            if (glints != null && p.glint > 0.02) {
                val alpha = (p.glint * 1.15).coerceIn(0.0, 1.0).toFloat()
                glintPaint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
                canvas.drawBitmap(glints, 0f, 0f, glintPaint)
            }
        }
        canvas.restoreToCount(headTop)
    }
    canvas.restoreToCount(torsoGroup)
    canvas.restoreToCount(sv)
}

/**
 * Full-area Canvas drawing LUNA's rig. The caller positions it: it fills its bounds and the
 * rig is anchored with `anchorX` (px), `floorY` (px) and `scale` (px per rig px).
 */
@Composable
internal fun LunaRigCanvas(
    pose: LunaDanceEngine.Pose,
    anchorX: Float,
    floorY: Float,
    scale: Float,
    modifier: Modifier = Modifier,
    glintColor: Color = com.dynova.designsystem.DynovaStudioPalette.StudioViolet
) {
    val context = LocalContext.current
    val layers = remember { LunaRig.load(context.applicationContext) }
    Canvas(modifier.fillMaxSize()) {
        drawLunaRig(layers, pose, anchorX, floorY, scale, glintColor.toArgbInt())
    }
}

private fun Color.toArgbInt(): Int = android.graphics.Color.argb(
    (alpha * 255f + 0.5f).toInt(),
    (red * 255f + 0.5f).toInt(),
    (green * 255f + 0.5f).toInt(),
    (blue * 255f + 0.5f).toInt()
)
