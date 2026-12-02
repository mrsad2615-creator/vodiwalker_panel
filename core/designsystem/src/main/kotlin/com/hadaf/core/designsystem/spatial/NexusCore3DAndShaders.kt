package com.hadaf.core.designsystem.spatial

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import com.hadaf.core.designsystem.theme.NexusMotion
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.RenderingTier
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * AGSL (Android Graphics Shading Language) Procedural Neural Field Shader (API 33+).
 * Renders a subtle, zero-blur obsidian/ivory harmonic interference field behind the 3D Nexus Core.
 */
private const val NEXUS_AGSL_SHADER_SRC = """
    uniform float2 uResolution;
    uniform float uTime;
    uniform float4 uAccentColor;
    uniform float4 uBaseColor;

    half4 main(float2 fragCoord) {
        float2 uv = (fragCoord - 0.5 * uResolution) / min(uResolution.x, uResolution.y);
        float r = length(uv);
        float angle = atan(uv.y, uv.x);
        float wave = 0.5 + 0.5 * sin(10.0 * r - uTime * 1.4 + 3.0 * cos(angle * 3.0));
        float radialMask = smoothstep(0.68, 0.04, r);
        float intensity = radialMask * (0.14 + 0.16 * wave);
        float3 mixed = mix(uBaseColor.rgb, uAccentColor.rgb, intensity);
        return half4(half3(mixed), 1.0);
    }
"""

@Immutable
data class Vec3(val x: Float, val y: Float, val z: Float)

@Immutable
data class ProjectedEdge(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val depthZ: Float,
    val isInnerCore: Boolean
)

/**
 * Pure 3D Matrix Projection Math for the NEXUS CORE icosahedral-octahedral neural crystal.
 * Testable deterministically on JVM without GPU dependencies.
 */
object NexusGeodesicLatticeMath {
    private val PHI = ((1.0 + sqrt(5.0)) / 2.0).toFloat()

    // 12 unit-normalized vertices of a regular icosahedron + 6 inner octahedral nodes
    val outerVertices: List<Vec3> = listOf(
        Vec3(-1f, PHI, 0f), Vec3(1f, PHI, 0f), Vec3(-1f, -PHI, 0f), Vec3(1f, -PHI, 0f),
        Vec3(0f, -1f, PHI), Vec3(0f, 1f, PHI), Vec3(0f, -1f, -PHI), Vec3(0f, 1f, -PHI),
        Vec3(PHI, 0f, -1f), Vec3(PHI, 0f, 1f), Vec3(-PHI, 0f, -1f), Vec3(-PHI, 0f, 1f)
    ).map { v ->
        val len = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
        Vec3(v.x / len, v.y / len, v.z / len)
    }

    val innerVertices: List<Vec3> = listOf(
        Vec3(0.45f, 0f, 0f), Vec3(-0.45f, 0f, 0f),
        Vec3(0f, 0.45f, 0f), Vec3(0f, -0.45f, 0f),
        Vec3(0f, 0f, 0.45f), Vec3(0f, 0f, -0.45f)
    )

    val outerEdgePairs: List<Pair<Int, Int>> = buildList {
        for (i in outerVertices.indices) {
            for (j in i + 1 until outerVertices.size) {
                val dx = outerVertices[i].x - outerVertices[j].x
                val dy = outerVertices[i].y - outerVertices[j].y
                val dz = outerVertices[i].z - outerVertices[j].z
                val dist = sqrt(dx * dx + dy * dy + dz * dz)
                if (dist < 1.15f) add(i to j)
            }
        }
    }

    val innerEdgePairs: List<Pair<Int, Int>> = buildList {
        for (i in innerVertices.indices) {
            for (j in i + 1 until innerVertices.size) {
                val dot = innerVertices[i].x * innerVertices[j].x +
                    innerVertices[i].y * innerVertices[j].y +
                    innerVertices[i].z * innerVertices[j].z
                if (kotlin.math.abs(dot) < 0.01f) add(i to j)
            }
        }
    }

    fun rotateAndProject(
        yawRad: Float,
        pitchRad: Float,
        cameraDistance: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        orthographicLock: Boolean
    ): Pair<List<ProjectedEdge>, List<Offset>> {
        val cy = cos(yawRad)
        val sy = sin(yawRad)
        val cp = cos(pitchRad)
        val sp = sin(pitchRad)

        val cx = viewportWidth * 0.5f
        val centerY = viewportHeight * 0.5f
        val scale = minOf(viewportWidth, viewportHeight) * 0.36f

        fun transformPoint(v: Vec3): Triple<Float, Float, Float> {
            // Yaw around Y, then Pitch around X
            val x1 = v.x * cy + v.z * sy
            val z1 = -v.x * sy + v.z * cy
            val y2 = v.y * cp - z1 * sp
            val z2 = v.y * sp + z1 * cp

            val factor = if (orthographicLock) {
                1.0f
            } else {
                val safeDist = (cameraDistance - z2).coerceAtLeast(1.35f)
                cameraDistance / safeDist
            }
            return Triple(cx + x1 * scale * factor, centerY + y2 * scale * factor, z2)
        }

        val projectedOuter = outerVertices.map { transformPoint(it) }
        val projectedInner = innerVertices.map { transformPoint(it * 1.0f) }

        val edges = ArrayList<ProjectedEdge>(outerEdgePairs.size + innerEdgePairs.size)
        for ((a, b) in outerEdgePairs) {
            val pa = projectedOuter[a]
            val pb = projectedOuter[b]
            edges.add(
                ProjectedEdge(
                    x1 = pa.first,
                    y1 = pa.second,
                    x2 = pb.first,
                    y2 = pb.second,
                    depthZ = (pa.third + pb.third) * 0.5f,
                    isInnerCore = false
                )
            )
        }
        for ((a, b) in innerEdgePairs) {
            val pa = projectedInner[a]
            val pb = projectedInner[b]
            edges.add(
                ProjectedEdge(
                    x1 = pa.first,
                    y1 = pa.second,
                    x2 = pb.first,
                    y2 = pb.second,
                    depthZ = (pa.third + pb.third) * 0.5f,
                    isInnerCore = true
                )
            )
        }
        edges.sortBy { it.depthZ }
        val nodeOffsets = projectedOuter.map { Offset(it.first, it.second) }
        return edges to nodeOffsets
    }

    private operator fun Vec3.times(scalar: Float): Vec3 = Vec3(x * scalar, y * scalar, z * scalar)
}

/**
 * Interactive 3D + AGSL Spatial NEXUS CORE Renderer.
 *
 * Automatically transitions to a locked 2D orthographic projection whenever `isPrecision2DLocked`
 * is active (during timed cognitive trials) or when `RenderingTier.CHRONOMETRIC_PURE` is selected.
 */
@Composable
fun NexusCore3DViewport(
    modifier: Modifier = Modifier,
    focusedLab: LaboratoryId? = null,
    masteryNormalized: Float = 0.65f,
    isPrecision2DLocked: Boolean = false
) {
    val colors = NexusTheme.colors
    val tier = NexusTheme.renderingTier
    val pureMode = isPrecision2DLocked || tier == RenderingTier.CHRONOMETRIC_PURE

    val accentColor = if (focusedLab != null) {
        colors.accentForLab(focusedLab)
    } else {
        colors.kineticAccent
    }
    val coreGold = colors.prestigeGold

    var dragYaw by remember { mutableFloatStateOf(0.35f) }
    var dragPitch by remember { mutableFloatStateOf(0.22f) }
    var shaderClockSec by remember { mutableFloatStateOf(0f) }

    val targetCameraDist = when {
        pureMode -> 4.0f
        focusedLab != null -> 2.35f // Cinematic camera sweep into selected Laboratory's geometric core
        else -> 3.10f
    }
    val cameraDistance by animateFloatAsState(
        targetValue = targetCameraDist,
        animationSpec = NexusMotion.criticallyDampedSpring(),
        label = "nexusCameraSweep"
    )

    LaunchedEffect(pureMode, tier) {
        if (!pureMode) {
            var startNs = 0L
            while (true) {
                withFrameNanos { ns ->
                    if (startNs == 0L) startNs = ns
                    val elapsedSec = (ns - startNs) / 1_000_000_000f
                    shaderClockSec = elapsedSec
                }
            }
        }
    }

    val runtimeShader = remember(tier) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && tier == RenderingTier.ULTRA) {
            runCatching { RuntimeShader(NEXUS_AGSL_SHADER_SRC) }.getOrNull()
        } else {
            null
        }
    }

    val interactiveModifier = if (pureMode) {
        modifier
    } else {
        modifier.pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
                change.consume()
                dragYaw += dragAmount.x * 0.008f
                dragPitch = (dragPitch + dragAmount.y * 0.008f).coerceIn(-1.1f, 1.1f)
            }
        }
    }

    Canvas(modifier = interactiveModifier) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        // 1. Background Atmospheric Field (AGSL RuntimeShader on API 33+ Ultra, else Radial Specular Brush)
        if (!pureMode && Build.VERSION_CODES.TIRAMISU <= Build.VERSION.SDK_INT && runtimeShader != null) {
            runtimeShader.setFloatUniform("uResolution", w, h)
            runtimeShader.setFloatUniform("uTime", shaderClockSec)
            runtimeShader.setFloatUniform(
                "uAccentColor",
                accentColor.red,
                accentColor.green,
                accentColor.blue,
                1f
            )
            runtimeShader.setFloatUniform(
                "uBaseColor",
                colors.surfaceElevated.red,
                colors.surfaceElevated.green,
                colors.surfaceElevated.blue,
                1f
            )
            drawRect(brush = ShaderBrush(runtimeShader))
        } else {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (pureMode) 0.06f else 0.18f),
                        colors.surfaceElevated
                    ),
                    center = Offset(w * 0.5f, h * 0.5f),
                    radius = hypot(w, h) * 0.48f
                )
            )
        }

        // 2. 3D Geodesic Neural Lattice Projection
        val effectiveYaw = if (pureMode) 0.4f else dragYaw + shaderClockSec * 0.32f
        val effectivePitch = if (pureMode) 0.25f else dragPitch + sin(shaderClockSec * 0.5f) * 0.12f

        val (edges, outerNodes) = NexusGeodesicLatticeMath.rotateAndProject(
            yawRad = effectiveYaw,
            pitchRad = effectivePitch,
            cameraDistance = cameraDistance,
            viewportWidth = w,
            viewportHeight = h,
            orthographicLock = pureMode
        )

        for (edge in edges) {
            val depthAlpha = ((edge.depthZ + 1.2f) / 2.4f).coerceIn(0.18f, 0.95f)
            val edgeColor = if (edge.isInnerCore) {
                coreGold.copy(alpha = depthAlpha * (0.55f + 0.45f * masteryNormalized))
            } else {
                accentColor.copy(alpha = depthAlpha * 0.85f)
            }
            drawLine(
                color = edgeColor,
                start = Offset(edge.x1, edge.y1),
                end = Offset(edge.x2, edge.y2),
                strokeWidth = if (edge.isInnerCore) 2.4f else 1.8f,
                cap = StrokeCap.Round
            )
        }

        for (node in outerNodes) {
            drawCircle(
                color = colors.luminousHighlight.copy(alpha = 0.88f),
                radius = 3.6f,
                center = node
            )
        }

        // Central optical precision reticle
        drawCircle(
            color = coreGold,
            radius = 5.0f + masteryNormalized * 3.0f,
            center = Offset(w * 0.5f, h * 0.5f)
        )
    }
}
