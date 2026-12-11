package com.dynova.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.ConcertPalette
import com.dynova.designsystem.DynovaColorScheme
import com.dynova.designsystem.DynovaIslandSignals
import com.dynova.designsystem.DynovaPalette
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.ActivityAccent
import com.dynova.domain.model.ConnectivityEventKind
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandActivity

/**
 * Pure color/geometry resolution for the island shell, extracted from [DynovaIslandCapsule] so the
 * root composable does not allocate large multi-branch capture lambdas (historical API 31 ART
 * register pressure in DynovaIslandCapsuleKt).
 */
internal fun resolveIslandAccentColor(
    primary: IslandActivity?,
    adaptiveAlbumAccent: Boolean,
    titaniumEnabled: Boolean,
    titaniumColorfulEffects: Boolean
): Color? {
    val signals = DynovaIslandSignals
    if (titaniumEnabled && !titaniumColorfulEffects && primary != null) return DynovaPalette.ChromeSilver
    return when (primary) {
        is IslandActivity.Music -> {
            val argb = primary.accentColorArgb
            if (adaptiveAlbumAccent && argb != null) Color(argb) else signals.Violet
        }
        is IslandActivity.Call -> signals.Emerald
        is IslandActivity.Battery -> if (primary.isLowBattery && !primary.isCharging) signals.Coral else signals.Emerald
        is IslandActivity.Timer -> signals.Amber
        is IslandActivity.Connectivity -> when (primary.kind) {
            ConnectivityEventKind.RINGER_SILENT -> signals.Coral
            ConnectivityEventKind.RINGER_NORMAL -> signals.Emerald
            ConnectivityEventKind.FLASHLIGHT_ON -> signals.Amber
            ConnectivityEventKind.VOLUME_CHANGED -> signals.Ice
            ConnectivityEventKind.DND_ON -> signals.Violet
            ConnectivityEventKind.DND_OFF -> signals.Ice
            ConnectivityEventKind.BLUETOOTH_CONNECTED,
            ConnectivityEventKind.HEADPHONES_CONNECTED -> signals.Emerald
            else -> null
        }
        is IslandActivity.Notification -> if (primary.otpCode != null) signals.Ice else signals.Violet
        null -> null
    }
}

internal fun resolveIslandConcertPalette(
    primary: IslandActivity?,
    adaptiveAlbumAccent: Boolean,
    titaniumEnabled: Boolean,
    titaniumColorfulEffects: Boolean,
    profileAccent: ActivityAccent?,
    accentColor: Color?
): ConcertPalette {
    val signals = DynovaIslandSignals
    val adaptivePalette = when (primary) {
        is IslandActivity.Music -> ConcertPalette.fromMusic(
            primaryArgb = primary.accentColorArgb,
            secondaryArgb = primary.secondaryAccentArgb,
            tertiaryArgb = primary.tertiaryAccentArgb,
            adaptiveEnabled = adaptiveAlbumAccent
        )
        is IslandActivity.Notification -> {
            if (primary.otpCode != null) {
                ConcertPalette(signals.Ice, signals.Cyan, signals.Violet)
            } else {
                ConcertPalette(signals.Violet, signals.Ice, signals.Rose)
            }
        }
        is IslandActivity.Call -> ConcertPalette(signals.Emerald, signals.Cyan, signals.Ice)
        is IslandActivity.Battery -> {
            if (primary.isLowBattery && !primary.isCharging) {
                ConcertPalette(signals.Coral, signals.Amber, signals.Rose)
            } else {
                ConcertPalette(signals.Emerald, signals.Cyan, signals.Amber)
            }
        }
        is IslandActivity.Timer -> ConcertPalette(signals.Amber, signals.Coral, signals.Rose)
        is IslandActivity.Connectivity -> {
            val base = accentColor ?: signals.Ice
            ConcertPalette(base, signals.Cyan, signals.Violet)
        }
        null -> ConcertPalette.DefaultStudio
    }
    if (titaniumEnabled && !titaniumColorfulEffects) {
        return ConcertPalette(DynovaPalette.ChromeSilver, DynovaPalette.ChromeSilver, DynovaPalette.ChromeSilver)
    }
    return when (profileAccent ?: ActivityAccent.AUTO) {
        ActivityAccent.AUTO -> if (primary is IslandActivity.Music && adaptiveAlbumAccent) adaptivePalette
            else ConcertPalette(adaptivePalette.primary, adaptivePalette.primary, adaptivePalette.primary)
        ActivityAccent.OCEAN -> ConcertPalette(signals.Cyan, signals.Cyan, signals.Cyan)
        ActivityAccent.VIOLET -> ConcertPalette(signals.Violet, signals.Violet, signals.Violet)
        ActivityAccent.SUNSET -> ConcertPalette(signals.Coral, signals.Coral, signals.Coral)
        ActivityAccent.EMERALD -> ConcertPalette(signals.Emerald, signals.Emerald, signals.Emerald)
    }
}

internal fun resolveCompactTargetWidth(
    settings: DynovaSettings,
    primary: IslandActivity?,
    cutoutBoost: Dp,
    maxAvailableWidth: Dp
): Dp {
    val scale = settings.compactWidthScale.coerceIn(0.80f, 1.50f)
    val baseCompactDp = settings.compactWidthDp.coerceIn(132, 360).dp * scale
    val idleDp = settings.idleWidthDp.coerceIn(72, 260).dp * scale
    return when {
        primary == null -> {
            if (settings.showClockWhenIdle) (idleDp + 34.dp).coerceAtMost(baseCompactDp) else idleDp
        }
        primary is IslandActivity.Notification && primary.otpCode != null ->
            (baseCompactDp + 16.dp + cutoutBoost).coerceAtMost(maxAvailableWidth)
        primary is IslandActivity.Music ->
            (baseCompactDp + cutoutBoost).coerceAtMost(maxAvailableWidth)
        else -> (baseCompactDp + cutoutBoost).coerceAtMost(maxAvailableWidth)
    }.coerceAtMost(maxAvailableWidth)
}

/** Pre-resolved capsule glass fill, rim and top sheen (zero allocations per draw frame). */
@Immutable
internal class CapsuleSurfaceColors(
    val compactCoreFill: Color,
    val expandedCoreFill: Color,
    val compactRimColor: Color,
    val expandedRimColor: Color,
    val sheenBrush: Brush
)

@Composable
internal fun rememberCapsuleSurfaceColors(pureOledBlackCapsule: Boolean): CapsuleSurfaceColors {
    val colors = DynovaTheme.colors
    val densityScale = LocalDensity.current.density
    return remember(colors, pureOledBlackCapsule, densityScale) {
        buildCapsuleSurfaceColors(colors, pureOledBlackCapsule, densityScale)
    }
}

internal fun buildCapsuleSurfaceColors(
    colors: DynovaColorScheme,
    pureOledBlackCapsule: Boolean,
    densityScale: Float
): CapsuleSurfaceColors {
    val compactCoreFill = when {
        colors.isLight -> colors.surfaceElevated.copy(alpha = 0.985f)
        pureOledBlackCapsule -> Color.Black
        else -> colors.surfaceBase.copy(alpha = 0.992f)
    }
    val expandedCoreFill = when {
        colors.isLight -> colors.surfaceElevated.copy(alpha = 0.99f)
        pureOledBlackCapsule -> Color.Black
        else -> colors.surfaceElevated.copy(alpha = 0.992f)
    }
    val topSheenColor = if (colors.isLight) {
        Color.White.copy(alpha = 0.55f)
    } else {
        colors.textHeadline.copy(alpha = 0.055f)
    }
    val sheenBrush = Brush.verticalGradient(
        colors = listOf(topSheenColor, Color.Transparent),
        startY = 0f,
        endY = 88.dp.value * densityScale
    )
    val compactRimColor = if (colors.isLight) {
        colors.borderStrong.copy(alpha = 0.24f)
    } else {
        colors.borderStrong.copy(alpha = 0.14f)
    }
    val expandedRimColor = if (colors.isLight) {
        colors.borderStrong.copy(alpha = 0.30f)
    } else {
        colors.borderStrong.copy(alpha = 0.24f)
    }
    return CapsuleSurfaceColors(
        compactCoreFill = compactCoreFill,
        expandedCoreFill = expandedCoreFill,
        compactRimColor = compactRimColor,
        expandedRimColor = expandedRimColor,
        sheenBrush = sheenBrush
    )
}
