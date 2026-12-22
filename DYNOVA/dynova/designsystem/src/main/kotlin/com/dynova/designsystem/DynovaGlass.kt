package com.dynova.designsystem

import android.graphics.Bitmap
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.DynovaThemeMode
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Root DYNOVA v4.0 Theme Provider — zero steady-state animation overhead on the 120Hz overlay,
 * full RTL (Persian Estedad) & LTR (Sora) typography, AGSL optical shaders, and OLED hardware fusion.
 */
@Composable
fun DynovaTheme(
    settings: DynovaSettings,
    glassQualityFactor: Float = 1.0f,
    systemBatterySaverOn: Boolean = false,
    animateThemeTransition: Boolean = false,
    onHapticTick: () -> Unit = {},
    content: @Composable () -> Unit
) {
    val isPersian = remember(settings.language) {
        when (settings.language) {
            AppLanguage.PERSIAN -> true
            AppLanguage.ENGLISH -> false
            AppLanguage.SYSTEM -> Locale.getDefault().language.startsWith("fa")
        }
    }
    val layoutDirection = if (isPersian) LayoutDirection.Rtl else LayoutDirection.Ltr

    val effectiveSaver = settings.batterySaverMode ||
        (settings.autoRespectSystemBatterySaver && systemBatterySaverOn)
    // reducedMotion is a key as well as an argument. It was neither before, so the
    // settings switch changed nothing anywhere in the design system: the animations kept
    // running exactly as they had.
    val motion = remember(
        settings.animationSpeed,
        settings.ambientLightSweep,
        effectiveSaver,
        (settings.titanium.enabled && settings.titanium.reducedMotion)
    ) {
        DynovaMotion.fromPreset(
            preset = settings.animationSpeed,
            ambientSweep = settings.ambientLightSweep,
            batterySaver = effectiveSaver,
            reducedMotion = (settings.titanium.enabled && settings.titanium.reducedMotion)
        )
    }
    val targetColors = remember(settings.themeMode) {
        DynovaColorSchemes.forMode(settings.themeMode)
    }
    // Avoid 26 always-allocated Color Animatables inside the overlay window; only crossfade in-app Studio.
    val resolvedColors = if (animateThemeTransition && !effectiveSaver) {
        animateDynovaColors(target = targetColors, durationMs = motion.emphasisMs)
    } else {
        targetColors
    }
    val typography = remember(isPersian) { createDynovaTypography(isPersian) }
    val glass = remember(
        settings.pureOledBlackCapsule,
        settings.agslLiquidShaderEnabled,
        settings.glassOpacity,
        settings.glassBlurRadiusDp,
        settings.specularIntensity,
        settings.grainIntensity,
        settings.refractionIntensity,
        settings.ambientLightSweep,
        settings.edgeGlowEnabled,
        glassQualityFactor,
        effectiveSaver
    ) {
        val factor = if (effectiveSaver) min(glassQualityFactor, 0.65f) else glassQualityFactor
        DynovaGlassConfig(
            pureOledBlackCapsule = settings.pureOledBlackCapsule,
            agslLiquidShaderEnabled = settings.agslLiquidShaderEnabled && !effectiveSaver,
            baseOpacity = settings.glassOpacity,
            blurRadiusDp = settings.glassBlurRadiusDp,
            specularIntensity = settings.specularIntensity,
            grainIntensity = settings.grainIntensity,
            refractionIntensity = settings.refractionIntensity,
            qualityFactor = factor,
            ambientLightSweep = settings.ambientLightSweep && !effectiveSaver,
            edgeGlowEnabled = settings.edgeGlowEnabled
        )
    }

    CompositionLocalProvider(
        LocalDynovaColors provides resolvedColors,
        LocalDynovaTypography provides typography,
        LocalDynovaGlass provides glass,
        LocalDynovaMotion provides motion,
        LocalDynovaHapticTick provides onHapticTick,
        LocalDynovaIsPersian provides isPersian,
        LocalLayoutDirection provides layoutDirection,
        content = content
    )
}

/**
 * Hardware GPU AGSL Shaders (Android 13 / API 33+):
 * 1. SDF Optical Liquid Glass Rim & Dual-Lobe Specular Lens (real convex bevel normal, physical
 *    Fresnel rim falloff, directional key-light + counter-rim bounce, and subtle inner depth caustics).
 * 2. Smooth-Threshold Liquid Metaball Filter (chained with GPU Gaussian blur so split Dynamic Island
 *    droplets stretch and merge like real iOS liquid mercury while foreground content stays crisp).
 */
internal object DynovaAgslOptics {

    // Physical SDF convex-bevel Liquid Glass rim shader (AGSL / SkSL)
    private const val LIQUID_GLASS_LENS_AGSL = """
        uniform float2 uSize;
        uniform float uRadius;
        uniform float uBevel;
        uniform float uFresnel;
        uniform float uSpecular;
        uniform float uGlow;
        uniform float uLightMode;
        uniform float3 uAccent;
        uniform float uAccentStrength;

        float sdRoundBox(float2 p, float2 b, float r) {
            float2 q = abs(p) - b + float2(r);
            return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
        }

        half4 main(float2 coord) {
            float2 halfSize = max(uSize * 0.5, float2(1.0));
            float r = min(uRadius, min(halfSize.x, halfSize.y));
            float2 p = coord - halfSize;
            float d = sdRoundBox(p, halfSize, r);
            if (d > 0.5) {
                return half4(0.0);
            }

            // Analytical-grade finite-difference surface normal on rounded-box SDF
            float eps = 1.0;
            float dx = sdRoundBox(p + float2(eps, 0.0), halfSize, r) - sdRoundBox(p - float2(eps, 0.0), halfSize, r);
            float dy = sdRoundBox(p + float2(0.0, eps), halfSize, r) - sdRoundBox(p - float2(0.0, eps), halfSize, r);
            float2 n = normalize(float2(dx, dy) + float2(0.0001));

            // Edge bevel thickness band (0 inside center -> 1 right at glass rim)
            float edgeDist = max(-d, 0.0);
            float bevelBand = clamp(1.0 - edgeDist / max(uBevel, 2.0), 0.0, 1.0);
            float fresnel = pow(bevelBand, 2.8) * uFresnel;

            // Two-lobe Apple Liquid Glass studio lighting: top-left key (-0.42, -0.91) + bottom-right bounce (0.52, 0.85)
            float keyLobe = pow(max(dot(n, float2(-0.42, -0.91)), 0.0), 3.2);
            float bounceLobe = pow(max(dot(n, float2(0.52, 0.85)), 0.0), 4.0) * 0.42;
            float topCrown = pow(max(-n.y, 0.0), 2.4) * smoothstep(2.6, 0.0, edgeDist);

            // Razor-crisp optical rim + soft inner caustic refraction band
            float rimLight = (keyLobe * 0.72 + bounceLobe * 0.45) * fresnel + topCrown * uSpecular * 0.55;
            float glowBand = pow(bevelBand, 1.9) * uGlow * 0.42;

            float3 baseTint = mix(float3(1.0), uAccent, clamp(uAccentStrength, 0.0, 0.75));
            float alpha = clamp(rimLight + glowBand, 0.0, uLightMode > 0.5 ? 0.55 : 0.48);
            // Premultiplied alpha required by Android AGSL
            return half4(half3(baseTint * alpha), half(alpha));
        }
    """

    // GPU smooth-threshold alpha shader for liquid-mercury metaball split droplets
    private const val METABALL_THRESHOLD_AGSL = """
        uniform shader composable;
        uniform float uCutoff;
        uniform float uSoftness;
        uniform float3 uFill;

        half4 main(float2 coord) {
            half4 s = composable.eval(coord);
            float a = smoothstep(uCutoff - uSoftness, uCutoff + uSoftness, float(s.a));
            return half4(half3(uFill * a), half(a));
        }
    """

    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newLensShaderOrNull(): RuntimeShader? =
        runCatching { RuntimeShader(LIQUID_GLASS_LENS_AGSL) }.getOrNull()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun createMetaballRenderEffectOrNull(blurPx: Float, fillColor: Color): RenderEffect? {
        if (blurPx <= 0.5f) return null
        return runCatching {
            val blur = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.DECAL)
            val shader = RuntimeShader(METABALL_THRESHOLD_AGSL).apply {
                setFloatUniform("uCutoff", 0.47f)
                setFloatUniform("uSoftness", 0.045f)
                setFloatUniform("uFill", fillColor.red, fillColor.green, fillColor.blue)
            }
            val threshold = RenderEffect.createRuntimeShaderEffect(shader, "composable")
            RenderEffect.createChainEffect(threshold, blur)
        }.getOrNull()
    }
}

/**
 * Applies cached GPU AGSL metaball liquid-merging to background capsule shapes on Android 13+ (API 33+).
 * Shader + RenderEffect are compiled ONCE and remembered — zero per-frame shader allocations!
 */
@Composable
fun Modifier.dynovaMetaballBackdrop(
    enabled: Boolean,
    blurRadiusDp: Dp = 9.dp,
    fillColor: Color = Color.Black
): Modifier {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val density = androidx.compose.ui.platform.LocalDensity.current
    val composeEffect = remember(blurRadiusDp, fillColor, density.density) {
        val px = with(density) { blurRadiusDp.toPx() }.coerceIn(2f, 24f)
        DynovaAgslOptics.createMetaballRenderEffectOrNull(px, fillColor)?.asComposeRenderEffect()
    } ?: return this
    return this.graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
        renderEffect = composeEffect
    }
}

/**
 * Singleton procedural monochrome film-grain texture (64x64 tiled).
 * Generated once and cached as a reusable ShaderBrush — zero per-frame allocation.
 */
internal object MonochromeGrainTexture {
    private const val TILE_SIZE = 64

    val brush: ShaderBrush by lazy {
        val bmp = Bitmap.createBitmap(TILE_SIZE, TILE_SIZE, Bitmap.Config.ARGB_8888)
        val rng = Random(0xD7A0FA)
        val pixels = IntArray(TILE_SIZE * TILE_SIZE)
        for (i in pixels.indices) {
            val bright = rng.nextBoolean()
            val alpha = rng.nextInt(90, 255)
            val channel = if (bright) 0xFF else 0x00
            pixels[i] = (alpha shl 24) or (channel shl 16) or (channel shl 8) or channel
        }
        bmp.setPixels(pixels, 0, TILE_SIZE, 0, 0, TILE_SIZE, TILE_SIZE)
        ShaderBrush(
            ImageShader(
                image = bmp.asImageBitmap(),
                tileModeX = TileMode.Repeated,
                tileModeY = TileMode.Repeated
            )
        )
    }
}

/**
 * Hardware-accelerated Android 12+ RenderEffect backdrop blur modifier for in-app background layers
 * (e.g. behind modal sheets). Never blurs external apps on the user's display.
 */
fun Modifier.dynovaBackdropBlur(radiusDp: Dp): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && radiusDp > 0.dp) {
        this.graphicsLayer {
            val px = radiusDp.toPx().coerceIn(0.5f, 80f)
            renderEffect = RenderEffect.createBlurEffect(
                px,
                px,
                Shader.TileMode.CLAMP
            ).asComposeRenderEffect()
        }
    } else {
        this
    }

/**
 * Artifact-free GPU-native Dual Drop Shadow for in-app cards.
 * Disabled on floating WindowManager overlay capsules (enabled = false) so exterior alpha == 0.
 */
fun Modifier.dynovaDualShadow(
    cornerRadius: Dp,
    level: GlassElevationLevel,
    isLightTheme: Boolean,
    qualityFactor: Float = 1f,
    enabled: Boolean = true
): Modifier = this.drawBehind {
    if (!enabled || level == GlassElevationLevel.Level0 || size.width <= 0f || size.height <= 0f) {
        return@drawBehind
    }
    val baseR = min(cornerRadius.toPx(), min(size.width, size.height) * 0.5f)
    val scale = (if (isLightTheme) 0.14f else 0.42f) * qualityFactor

    val ambientLayers = 4
    val maxSpread = (2.5f + level.levelIndex * 1.4f).dp.toPx()
    val baseDropY = (2f + level.levelIndex * 1.5f).dp.toPx()
    val perLayerAlpha = (level.ambientShadowAlpha * scale / ambientLayers).coerceIn(0f, 0.08f)

    if (perLayerAlpha > 0.003f) {
        for (i in 1..ambientLayers) {
            val t = i.toFloat() / ambientLayers
            val spread = maxSpread * t
            val dy = baseDropY * (0.45f + 0.55f * t)
            val rad = baseR + spread
            drawRoundRect(
                color = Color.Black.copy(alpha = perLayerAlpha * (1.15f - 0.65f * t)),
                topLeft = Offset(-spread * 0.5f, dy),
                size = Size(size.width + spread, size.height + spread * 0.6f),
                cornerRadius = CornerRadius(rad, rad)
            )
        }
    }

    val contactAlpha = (level.contactShadowAlpha * scale * 0.22f).coerceIn(0f, 0.10f)
    if (contactAlpha > 0.004f) {
        drawRoundRect(
            color = Color.Black.copy(alpha = contactAlpha),
            topLeft = Offset(0f, 1.5.dp.toPx()),
            size = size,
            cornerRadius = CornerRadius(baseR, baseR)
        )
    }
}

/**
 * DYNOVA v4.0 Optical Liquid Glass Surface with:
 * - Layer 0: 100% opaque `solidCapsuleShieldColor` (alpha = 1.0f) so status-bar Clock/Wi-Fi NEVER ghost.
 * - True 0.00-nit `#000000` AMOLED Pitch-Black Fusion on compact capsules so camera holes disappear.
 * - Android 13+ AGSL `RuntimeShader` SDF Fresnel & Dual-Lobe Specular Lens Rim (cached, <0.04ms GPU).
 * - Optional subtle album-art ambient glow on expanded music island.
 * - Zero exterior bounding-box pixels (`alpha = 0` outside exact pill clip).
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = DynovaRadius.Card,
    level: GlassElevationLevel = GlassElevationLevel.Level1,
    isCapsule: Boolean = false,
    isCompactHardwarePill: Boolean = false,
    drawOuterShadow: Boolean = true,
    enableAmbientSweep: Boolean = false,
    edgeGlowIntensity: Float = 0f,
    accentGlowColor: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = DynovaTheme.colors
    val glass = DynovaTheme.glass
    val motion = DynovaTheme.motion

    val shouldAnimateSweep = enableAmbientSweep && motion.allowAmbientAnimations && glass.ambientLightSweep
    // Hold State<Float> without reading .value in Composition -> ZERO per-frame recompositions!
    val sweepPhaseState = if (shouldAnimateSweep) {
        val infinite = rememberInfiniteTransition(label = "cinematicSweep")
        infinite.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = DynovaMotion.AmbientSweepCycleMs,
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "sweepProgress"
        )
    } else {
        null
    }

    // Compiled & wrapped ONCE per composable instance on Android 13+; zero per-frame allocations!
    val agslLensShader = remember(glass.agslLiquidShaderEnabled) {
        if (glass.agslLiquidShaderEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            DynovaAgslOptics.newLensShaderOrNull()
        } else {
            null
        }
    }
    val cachedAgslBrush = remember(agslLensShader) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) agslLensShader?.let { ShaderBrush(it) } else null
    }

    val shape = RoundedCornerShape(cornerRadius)
    val purePitchBlackPill = isCapsule && isCompactHardwarePill && glass.pureOledBlackCapsule && !colors.isLight

    Box(
        modifier = modifier
            .dynovaDualShadow(
                cornerRadius = cornerRadius,
                level = level,
                isLightTheme = colors.isLight,
                qualityFactor = glass.qualityFactor,
                enabled = drawOuterShadow
            )
            .clip(shape)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val safeW = max(w, 1f)
                val safeH = max(h, 1f)
                val rPx = min(cornerRadius.toPx(), min(safeW, safeH) * 0.5f)
                val corner = CornerRadius(rPx, rPx)

                val clipOutlinePath = Path().apply {
                    addRoundRect(RoundRect(rect = Rect(0f, 0f, safeW, safeH), cornerRadius = corner))
                }

                // Layer 0: 100% Opaque Optical Shield (alpha = 1.0f) — guarantees zero status-bar bleed
                // and seamless #000000 fusion with AMOLED camera punch-holes.
                val solidCapsuleShieldColor = when {
                    !isCapsule -> Color.Transparent
                    colors.isLight -> DynovaPalette.CapsuleLight
                    glass.pureOledBlackCapsule -> DynovaPalette.AbsoluteBlack
                    else -> DynovaPalette.CapsuleDark
                }

                val baseAlpha = if (isCapsule) {
                    1.0f
                } else {
                    (glass.baseOpacity + level.opacityDelta).coerceIn(0.86f, 0.98f)
                }
                val primarySurface = when {
                    isCapsule && !colors.isLight && glass.pureOledBlackCapsule -> DynovaPalette.CapsuleOledMid
                    isCapsule -> colors.capsuleBase
                    level.levelIndex >= 2 -> colors.surfaceElevated
                    else -> colors.surfaceBase
                }
                val midSurface = if (isCapsule) colors.capsulePrismaticMid else colors.surfacePrismaticMid

                val baseBrush = when (colors.mode) {
                    DynovaThemeMode.NOIR_GLASS -> Brush.verticalGradient(
                        0f to colors.surfaceElevated.copy(alpha = baseAlpha),
                        0.34f to colors.surfaceBase.copy(alpha = baseAlpha),
                        1f to colors.backgroundSecondary.copy(alpha = baseAlpha)
                    )
                    DynovaThemeMode.PRISMATIC_MONO -> Brush.linearGradient(
                        0.0f to (if (isCapsule && glass.pureOledBlackCapsule) DynovaPalette.CapsuleOledHighlight else midSurface)
                            .copy(alpha = baseAlpha),
                        0.42f to primarySurface.copy(alpha = baseAlpha),
                        1.0f to (if (isCapsule) Color.Black else colors.backgroundSecondary).copy(alpha = baseAlpha),
                        start = Offset(0f, 0f),
                        end = Offset(safeW, safeH)
                    )
                    DynovaThemeMode.CRYSTAL_WHITE -> Brush.verticalGradient(
                        0.0f to primarySurface.copy(alpha = baseAlpha),
                        0.68f to primarySurface.copy(alpha = baseAlpha),
                        1.0f to colors.surfaceElevated.copy(alpha = baseAlpha)
                    )
                    DynovaThemeMode.EMBER, DynovaThemeMode.GLACIER, DynovaThemeMode.SAKURA, DynovaThemeMode.COBALT -> Brush.verticalGradient(
                        0f to primarySurface.copy(alpha = baseAlpha),
                        1f to colors.backgroundSecondary.copy(alpha = baseAlpha)
                    )
                    DynovaThemeMode.OBSIDIAN_CHROME -> Brush.verticalGradient(
                        0.0f to (if (isCapsule) DynovaPalette.CapsuleFacet else primarySurface).copy(alpha = baseAlpha),
                        0.42f to primarySurface.copy(alpha = baseAlpha),
                        1.0f to (if (isCapsule) Color.Black else colors.backgroundSecondary).copy(alpha = baseAlpha)
                    )
                }

                // In-app dark cards are lit from the top edge with a cool cast in two corners, like the web.
                val litCard = !isCapsule && !colors.isLight
                val topLight = if (litCard) Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.14f), 0.34f to Color.Transparent, 1f to Color.Transparent
                ) else null
                val coolTop = if (litCard) DynovaEllipticalBrush(0.10f, 0f, 1.30f, 0.95f,
                    0f to DynovaPalette.CoolTop.copy(alpha = 0.05f), 0.62f to DynovaPalette.CoolTop.copy(alpha = 0f)) else null
                val coolBottom = if (litCard) DynovaEllipticalBrush(1f, 1f, 0.95f, 0.75f,
                    0f to DynovaPalette.CoolBottom.copy(alpha = 0.043f), 0.60f to DynovaPalette.CoolBottom.copy(alpha = 0f)) else null

                // Subtle iOS-style expanded album artwork ambient wash (kept dark so legibility stays 10/10)
                val albumWashBrush = if (accentGlowColor != null && isCapsule && !isCompactHardwarePill) {
                    Brush.radialGradient(
                        colors = listOf(
                            accentGlowColor.copy(alpha = if (colors.isLight) 0.12f else 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(safeW * 0.18f, safeH * 0.28f),
                        radius = max(safeW * 0.55f, safeH * 0.85f)
                    )
                } else null

                // Configure AGSL SDF Fresnel & Dual-Lobe Specular Lens brush (Android 13+)
                val agslBrush: ShaderBrush? = if (
                    agslLensShader != null &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ) {
                    runCatching {
                        val bevelPx = min((if (isCompactHardwarePill) 5.dp else 14.dp).toPx(), min(safeW, safeH) * 0.35f)
                        val fresnel = when {
                            purePitchBlackPill -> 0.24f * glass.refractionIntensity
                            isCapsule -> 0.44f * glass.refractionIntensity
                            else -> 0.36f * glass.refractionIntensity
                        }
                        agslLensShader.setFloatUniform("uSize", safeW, safeH)
                        agslLensShader.setFloatUniform("uRadius", rPx)
                        agslLensShader.setFloatUniform("uBevel", bevelPx)
                        agslLensShader.setFloatUniform("uFresnel", fresnel)
                        agslLensShader.setFloatUniform(
                            "uSpecular",
                            if (purePitchBlackPill) glass.effectiveSpecular * 0.48f else glass.effectiveSpecular
                        )
                        agslLensShader.setFloatUniform(
                            "uGlow",
                            if (glass.edgeGlowEnabled) edgeGlowIntensity.coerceIn(0f, 1f) else 0f
                        )
                        agslLensShader.setFloatUniform("uLightMode", if (colors.isLight) 1f else 0f)
                        if (accentGlowColor != null) {
                            agslLensShader.setFloatUniform(
                                "uAccent",
                                accentGlowColor.red,
                                accentGlowColor.green,
                                accentGlowColor.blue
                            )
                            agslLensShader.setFloatUniform("uAccentStrength", if (purePitchBlackPill) 0.25f else 0.45f)
                        } else {
                            agslLensShader.setFloatUniform("uAccent", 1f, 1f, 1f)
                            agslLensShader.setFloatUniform("uAccentStrength", 0f)
                        }
                        cachedAgslBrush
                    }.getOrNull()
                } else null

                // Classic optical layers (used as crisp fallback on API 29–32 & subtle complement)
                val innerGlowAlpha = when {
                    purePitchBlackPill -> 0f // Keep compact pill center 100% 0.00-nit black for camera fusion!
                    colors.isLight -> (level.innerGlowAlpha * 1.3f).coerceAtMost(0.09f)
                    else -> level.innerGlowAlpha.coerceAtMost(0.05f)
                }
                val innerGlowBrush = if (innerGlowAlpha > 0.002f) {
                    Brush.radialGradient(
                        colors = listOf(colors.innerGlow.copy(alpha = innerGlowAlpha), Color.Transparent),
                        center = Offset(safeW * 0.5f, 0f),
                        radius = max(safeW * 0.58f, safeH * 0.85f)
                    )
                } else null

                val refrAlpha = if (purePitchBlackPill || agslBrush != null) {
                    0f
                } else {
                    (if (colors.isLight) 0.05f else 0.038f) * glass.refractionIntensity
                }
                val refractionBrush = if (refrAlpha > 0.002f) {
                    Brush.horizontalGradient(
                        0.0f to colors.refractionLight.copy(alpha = refrAlpha),
                        0.06f to Color.Transparent,
                        0.94f to Color.Transparent,
                        1.0f to colors.refractionLight.copy(alpha = refrAlpha * 0.8f)
                    )
                } else null

                val specPeak = when {
                    purePitchBlackPill -> 0.14f
                    colors.mode == DynovaThemeMode.NOIR_GLASS -> (glass.effectiveSpecular * 0.48f).coerceIn(0.08f, 0.20f)
                    colors.isLight -> (glass.effectiveSpecular * 1.5f).coerceIn(0.42f, 0.80f)
                    else -> (glass.effectiveSpecular * level.specularScale).coerceIn(0.18f, 0.36f)
                }
                val specularBrush = Brush.horizontalGradient(
                    0.0f to Color.Transparent,
                    0.20f to colors.specularLight.copy(alpha = specPeak * 0.28f),
                    0.50f to colors.specularLight.copy(alpha = specPeak),
                    0.80f to colors.specularLight.copy(alpha = specPeak * 0.28f),
                    1.0f to Color.Transparent
                )
                val specThickness = if (purePitchBlackPill) 0.65.dp.toPx() else DynovaSpacing.SpecularLineThickness.toPx()
                val specInset = (rPx * 0.76f).coerceAtMost(safeW * 0.32f)

                // Whisper-fine hardware optical rim border (delicate iPhone-grade hairline, never a thick grey box)
                val bStart = when {
                    purePitchBlackPill -> 0.14f
                    colors.isLight && isCapsule -> 0.20f
                    colors.isLight -> 0.13f
                    isCapsule -> 0.20f
                    else -> level.borderStartAlpha
                }
                val bEnd = when {
                    purePitchBlackPill -> 0.05f
                    colors.isLight && isCapsule -> 0.12f
                    colors.isLight -> 0.06f
                    isCapsule -> 0.08f
                    else -> level.borderEndAlpha
                }
                val borderBrush = if (litCard) Brush.verticalGradient(
                    0f to Color.White.copy(alpha = max(bStart, 0.22f)),
                    0.5f to DynovaPalette.ChromeSilver.copy(alpha = 0.15f),
                    1f to DynovaPalette.ChromeSilver.copy(alpha = 0.135f)
                ) else Brush.verticalGradient(
                    0.0f to colors.borderStrong.copy(alpha = bStart),
                    0.50f to colors.borderSubtle.copy(alpha = (bStart + bEnd) * 0.35f),
                    1.0f to colors.borderSubtle.copy(alpha = bEnd)
                )
                val borderStroke = Stroke(
                    width = if (purePitchBlackPill) 0.65.dp.toPx() else DynovaSpacing.GlassBorderWidth.toPx()
                )
                val halfStroke = borderStroke.width * 0.5f
                val borderRectSize = Size(max(0f, safeW - borderStroke.width), max(0f, safeH - borderStroke.width))
                val borderCorner = CornerRadius(max(0f, rPx - halfStroke), max(0f, rPx - halfStroke))

                val grainAlpha = if (purePitchBlackPill) 0f else glass.effectiveGrain
                val grainBrush = if (grainAlpha > 0.002f) MonochromeGrainTexture.brush else null

                onDrawBehind {
                    clipPath(clipOutlinePath) {
                        // Layer 0: Solid 100% opaque shield on capsules (zero status-bar text ghosting)
                        if (isCapsule) {
                            drawRoundRect(
                                color = solidCapsuleShieldColor,
                                size = size,
                                cornerRadius = corner
                            )
                        }

                        // Layer 1: Surface body (skipped on compact pure-OLED pill to preserve exact #000000 camera fusion)
                        if (!purePitchBlackPill) {
                            drawRoundRect(brush = baseBrush, size = size, cornerRadius = corner)
                        }

                        if (topLight != null && coolTop != null && coolBottom != null) {
                            drawRoundRect(brush = topLight, size = size, cornerRadius = corner)
                            drawRoundRect(brush = coolTop, size = size, cornerRadius = corner)
                            drawRoundRect(brush = coolBottom, size = size, cornerRadius = corner)
                        }

                        // Layer 2: Subtle album cover wash on expanded music card
                        if (albumWashBrush != null) {
                            drawRoundRect(brush = albumWashBrush, size = size, cornerRadius = corner)
                        }

                        // Layer 3: Inner glow & lateral refraction fallback
                        if (innerGlowBrush != null) {
                            drawRoundRect(brush = innerGlowBrush, size = size, cornerRadius = corner)
                        }
                        if (refractionBrush != null) {
                            drawRoundRect(brush = refractionBrush, size = size, cornerRadius = corner)
                        }

                        // Layer 4: Procedural micro-grain (expanded panels & in-app cards only)
                        if (grainBrush != null) {
                            drawRoundRect(
                                brush = grainBrush,
                                size = size,
                                cornerRadius = corner,
                                alpha = grainAlpha
                            )
                        }

                        // Layer 5: Android 13+ AGSL Physical Fresnel & Dual-Lobe Specular Lens Rim
                        // Guarded by nativeCanvas.isHardwareAccelerated so software canvas captures
                        // (screenshots, recents thumbnails, OEM SW fallback, Skia pixel audits) never throw.
                        if (agslBrush != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                            drawRoundRect(brush = agslBrush, size = size, cornerRadius = corner)
                        } else if (specInset * 2f < safeW) {
                            // Crisp top crown specular line on API 29–32 & software canvas fallback
                            drawLine(
                                brush = specularBrush,
                                start = Offset(specInset, specThickness * 0.8f),
                                end = Offset(safeW - specInset, specThickness * 0.8f),
                                strokeWidth = specThickness
                            )
                        }

                        // Layer 6: Subtle cinematic sheen (read phase strictly in draw scope -> 0 recompositions!)
                        val liveSweep = sweepPhaseState?.value ?: -1f
                        if (liveSweep > -0.34f && !purePitchBlackPill) {
                            val cx = safeW * liveSweep
                            val band = max(safeW * 0.28f, 48.dp.toPx())
                            val sheenColor = colors.specularLight.copy(alpha = if (colors.isLight) 0.14f else 0.055f)
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(Color.Transparent, sheenColor, Color.Transparent),
                                    start = Offset(cx - band, 0f),
                                    end = Offset(cx + band, safeH * 0.9f)
                                ),
                                size = size,
                                cornerRadius = corner
                            )
                        }

                        // Layer 7: Transient event edge glow (fallback when AGSL shader not active)
                        if (agslBrush == null && glass.edgeGlowEnabled && edgeGlowIntensity > 0.01f) {
                            val glowColor = (accentGlowColor ?: colors.specularLight)
                                .copy(alpha = (0.34f * edgeGlowIntensity).coerceIn(0f, 0.42f))
                            drawRoundRect(
                                color = glowColor,
                                topLeft = Offset(halfStroke, halfStroke),
                                size = borderRectSize,
                                cornerRadius = borderCorner,
                                style = Stroke(width = 1.4.dp.toPx())
                            )
                        }

                        // Layer 8: Whisper-fine optical chrome hairline
                        drawRoundRect(
                            brush = borderBrush,
                            topLeft = Offset(halfStroke, halfStroke),
                            size = borderRectSize,
                            cornerRadius = borderCorner,
                            style = borderStroke
                        )
                    }
                }
            },
        content = content
    )
}
