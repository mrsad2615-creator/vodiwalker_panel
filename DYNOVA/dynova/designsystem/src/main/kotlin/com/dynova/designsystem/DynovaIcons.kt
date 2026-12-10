package com.dynova.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * DYNOVA Bespoke Monochrome Geometric Icon System (Section 2.8).
 * Single unified architectural style: 24x24dp grid, 1.7dp uniform stroke,
 * rounded caps & joins, zero stock Material icons, zero emojis.
 */
object DynovaIcons {

    private fun strokeIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block
            )
        }.build()

    private fun filledIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White),
                stroke = null,
                pathBuilder = block
            )
        }.build()

    // Minimal geometric outlines: one visual weight on the 24dp optical grid.
    val Island: ImageVector by lazy {
        strokeIcon("DynovaIsland") {
            moveTo(7f, 8f); lineTo(17f, 8f)
            arcTo(4f, 4f, 0f, false, true, 17f, 16f)
            lineTo(7f, 16f)
            arcTo(4f, 4f, 0f, false, true, 7f, 8f)
            close()
        }
    }

    val Appearance: ImageVector by lazy {
        strokeIcon("DynovaAppearance") {
            moveTo(12f, 3.5f); lineTo(20f, 11f); lineTo(12f, 20.5f)
            lineTo(4f, 11f); close()
            moveTo(4.5f, 11f); lineTo(19.5f, 11f)
        }
    }

    val MusicNote: ImageVector by lazy {
        filledIcon("DynovaMusicNoteV2") {
            moveTo(10f, 6.2f); curveTo(10f, 5.5f, 10.4f, 5f, 11.1f, 4.85f)
            lineTo(18.4f, 3.4f); curveTo(19.2f, 3.25f, 19.8f, 3.8f, 19.8f, 4.6f)
            lineTo(19.8f, 15.5f); curveTo(19.8f, 17.3f, 18.3f, 18.6f, 16.3f, 18.6f)
            curveTo(14.7f, 18.6f, 13.6f, 17.7f, 13.6f, 16.4f); curveTo(13.6f, 14.8f, 15.1f, 13.6f, 17.1f, 13.6f)
            curveTo(17.5f, 13.6f, 17.8f, 13.65f, 18f, 13.7f); lineTo(18f, 8f); lineTo(11.8f, 9.2f)
            lineTo(11.8f, 17.7f); curveTo(11.8f, 19.5f, 10.3f, 20.8f, 8.3f, 20.8f)
            curveTo(6.7f, 20.8f, 5.6f, 19.9f, 5.6f, 18.6f); curveTo(5.6f, 17f, 7.1f, 15.8f, 9.1f, 15.8f)
            curveTo(9.45f, 15.8f, 9.75f, 15.85f, 10f, 15.9f); close()
        }
    }

    val Waveform: ImageVector by lazy {
        strokeIcon("DynovaWaveform") {
            moveTo(4.5f, 10.5f); lineTo(4.5f, 13.5f)
            moveTo(8.25f, 7.5f); lineTo(8.25f, 16.5f)
            moveTo(12f, 4.5f); lineTo(12f, 19.5f)
            moveTo(15.75f, 8.5f); lineTo(15.75f, 15.5f)
            moveTo(19.5f, 10.5f); lineTo(19.5f, 13.5f)
        }
    }

    val Play: ImageVector by lazy {
        filledIcon("DynovaPlay") {
            moveTo(8.2f, 5.8f)
            curveTo(8.2f, 5.0f, 9.1f, 4.5f, 9.8f, 4.95f)
            lineTo(18.8f, 11.15f)
            curveTo(19.4f, 11.55f, 19.4f, 12.45f, 18.8f, 12.85f)
            lineTo(9.8f, 19.05f)
            curveTo(9.1f, 19.5f, 8.2f, 19.0f, 8.2f, 18.2f)
            close()
        }
    }

    val Pause: ImageVector by lazy {
        filledIcon("DynovaPause") {
            // Left rounded bar
            moveTo(7.2f, 5.5f)
            lineTo(9.6f, 5.5f)
            arcTo(1f, 1f, 0f, false, true, 10.6f, 6.5f)
            lineTo(10.6f, 17.5f)
            arcTo(1f, 1f, 0f, false, true, 9.6f, 18.5f)
            lineTo(7.2f, 18.5f)
            arcTo(1f, 1f, 0f, false, true, 6.2f, 17.5f)
            lineTo(6.2f, 6.5f)
            arcTo(1f, 1f, 0f, false, true, 7.2f, 5.5f)
            close()
            // Right rounded bar
            moveTo(14.4f, 5.5f)
            lineTo(16.8f, 5.5f)
            arcTo(1f, 1f, 0f, false, true, 17.8f, 6.5f)
            lineTo(17.8f, 17.5f)
            arcTo(1f, 1f, 0f, false, true, 16.8f, 18.5f)
            lineTo(14.4f, 18.5f)
            arcTo(1f, 1f, 0f, false, true, 13.4f, 17.5f)
            lineTo(13.4f, 6.5f)
            arcTo(1f, 1f, 0f, false, true, 14.4f, 5.5f)
            close()
        }
    }

    // Compact transport glyphs: solid, optically centered silhouettes stay legible at 16dp.
    val SkipNext: ImageVector by lazy {
        filledIcon("DynovaSkipNext") {
            moveTo(5.8f, 6.3f)
            curveTo(5.8f, 5.5f, 6.7f, 5.0f, 7.4f, 5.5f)
            lineTo(15.3f, 11.2f)
            curveTo(15.8f, 11.6f, 15.8f, 12.4f, 15.3f, 12.8f)
            lineTo(7.4f, 18.5f)
            curveTo(6.7f, 19.0f, 5.8f, 18.5f, 5.8f, 17.7f)
            close()
            moveTo(17f, 5.5f)
            curveTo(16.4f, 5.5f, 16f, 5.9f, 16f, 6.5f)
            lineTo(16f, 17.5f)
            curveTo(16f, 18.1f, 16.4f, 18.5f, 17f, 18.5f)
            curveTo(17.6f, 18.5f, 18f, 18.1f, 18f, 17.5f)
            lineTo(18f, 6.5f)
            curveTo(18f, 5.9f, 17.6f, 5.5f, 17f, 5.5f)
            close()
        }
    }

    val SkipPrevious: ImageVector by lazy {
        filledIcon("DynovaSkipPrevious") {
            moveTo(18.2f, 6.3f)
            curveTo(18.2f, 5.5f, 17.3f, 5.0f, 16.6f, 5.5f)
            lineTo(8.7f, 11.2f)
            curveTo(8.2f, 11.6f, 8.2f, 12.4f, 8.7f, 12.8f)
            lineTo(16.6f, 18.5f)
            curveTo(17.3f, 19.0f, 18.2f, 18.5f, 18.2f, 17.7f)
            close()
            moveTo(7f, 5.5f)
            curveTo(7.6f, 5.5f, 8f, 5.9f, 8f, 6.5f)
            lineTo(8f, 17.5f)
            curveTo(8f, 18.1f, 7.6f, 18.5f, 7f, 18.5f)
            curveTo(6.4f, 18.5f, 6f, 18.1f, 6f, 17.5f)
            lineTo(6f, 6.5f)
            curveTo(6f, 5.9f, 6.4f, 5.5f, 7f, 5.5f)
            close()
        }
    }

    val Bell: ImageVector by lazy {
        strokeIcon("DynovaBell") {
            moveTo(18f, 9.5f)
            arcTo(6f, 6f, 0f, false, false, 6f, 9.5f)
            curveTo(6f, 15f, 4f, 16.5f, 4f, 16.5f)
            lineTo(20f, 16.5f)
            curveTo(20f, 16.5f, 18f, 15f, 18f, 9.5f)
            moveTo(10.2f, 19.5f)
            arcTo(2f, 2f, 0f, false, false, 13.8f, 19.5f)
        }
    }

    val FocusMoon: ImageVector by lazy {
        strokeIcon("DynovaFocusMoon") {
            moveTo(19.5f, 14.2f)
            arcTo(7.5f, 7.5f, 0f, true, true, 9.8f, 4.5f)
            arcTo(5.8f, 5.8f, 0f, false, false, 19.5f, 14.2f)
            close()
        }
    }

    val Lock: ImageVector by lazy {
        strokeIcon("DynovaLock") {
            moveTo(6.5f, 11f)
            lineTo(17.5f, 11f)
            arcTo(1.5f, 1.5f, 0f, false, true, 19f, 12.5f)
            lineTo(19f, 18.5f)
            arcTo(1.5f, 1.5f, 0f, false, true, 17.5f, 20f)
            lineTo(6.5f, 20f)
            arcTo(1.5f, 1.5f, 0f, false, true, 5f, 18.5f)
            lineTo(5f, 12.5f)
            arcTo(1.5f, 1.5f, 0f, false, true, 6.5f, 11f)
            close()
            moveTo(8.5f, 11f)
            lineTo(8.5f, 7.8f)
            arcTo(3.5f, 3.5f, 0f, false, true, 15.5f, 7.8f)
            lineTo(15.5f, 11f)
            moveTo(12f, 14.8f)
            lineTo(12f, 16.5f)
        }
    }

    val Layers: ImageVector by lazy {
        strokeIcon("DynovaLayers") {
            moveTo(12f, 4f)
            lineTo(20.5f, 8.5f)
            lineTo(12f, 13f)
            lineTo(3.5f, 8.5f)
            close()
            moveTo(3.5f, 12.5f)
            lineTo(12f, 17f)
            lineTo(20.5f, 12.5f)
            moveTo(3.5f, 16.2f)
            lineTo(12f, 20.5f)
            lineTo(20.5f, 16.2f)
        }
    }

    val Sliders: ImageVector by lazy {
        strokeIcon("DynovaSliders") {
            moveTo(4f, 7f); lineTo(12f, 7f)
            moveTo(16f, 7f); lineTo(20f, 7f)
            moveTo(16f, 7f)
            arcTo(2f, 2f, 0f, true, true, 12f, 7f)
            arcTo(2f, 2f, 0f, true, true, 16f, 7f)

            moveTo(4f, 12f); lineTo(7f, 12f)
            moveTo(11f, 12f); lineTo(20f, 12f)
            moveTo(11f, 12f)
            arcTo(2f, 2f, 0f, true, true, 7f, 12f)
            arcTo(2f, 2f, 0f, true, true, 11f, 12f)

            moveTo(4f, 17f); lineTo(13f, 17f)
            moveTo(17f, 17f); lineTo(20f, 17f)
            moveTo(17f, 17f)
            arcTo(2f, 2f, 0f, true, true, 13f, 17f)
            arcTo(2f, 2f, 0f, true, true, 17f, 17f)
        }
    }

    val Shield: ImageVector by lazy {
        strokeIcon("DynovaShield") {
            moveTo(12f, 3.5f)
            lineTo(19f, 6.5f)
            lineTo(19f, 12f)
            curveTo(19f, 16.5f, 15.8f, 19.4f, 12f, 20.8f)
            curveTo(8.2f, 19.4f, 5f, 16.5f, 5f, 12f)
            lineTo(5f, 6.5f)
            close()
            moveTo(9.2f, 12.2f)
            lineTo(11.2f, 14.2f)
            lineTo(15.2f, 10.2f)
        }
    }

    val Diagnostics: ImageVector by lazy {
        strokeIcon("DynovaDiagnostics") {
            moveTo(3.5f, 12f)
            lineTo(7.5f, 12f)
            lineTo(10f, 6f)
            lineTo(13.8f, 18f)
            lineTo(16.2f, 12f)
            lineTo(20.5f, 12f)
        }
    }

    val Battery: ImageVector by lazy {
        strokeIcon("DynovaBatteryV2") {
            moveTo(5.2f, 6.8f); lineTo(17.2f, 6.8f); curveTo(18.7f, 6.8f, 19.4f, 7.6f, 19.4f, 9f)
            lineTo(19.4f, 15f); curveTo(19.4f, 16.4f, 18.7f, 17.2f, 17.2f, 17.2f)
            lineTo(5.2f, 17.2f); curveTo(3.7f, 17.2f, 3f, 16.4f, 3f, 15f)
            lineTo(3f, 9f); curveTo(3f, 7.6f, 3.7f, 6.8f, 5.2f, 6.8f); close()
            moveTo(21.2f, 10.4f); lineTo(21.2f, 13.6f)
            moveTo(10.3f, 9.1f); lineTo(8.7f, 12.3f); lineTo(11.2f, 12.3f); lineTo(10.3f, 15f)
        }
    }

    val Bolt: ImageVector by lazy {
        filledIcon("DynovaBoltV2") {
            moveTo(13.7f, 2.8f); curveTo(14.4f, 2.8f, 14.8f, 3.4f, 14.6f, 4.1f)
            lineTo(13.2f, 9.7f); lineTo(18.2f, 9.7f); curveTo(19f, 9.7f, 19.4f, 10.6f, 18.9f, 11.2f)
            lineTo(10.4f, 21.1f); curveTo(9.7f, 21.9f, 8.4f, 21.2f, 8.7f, 20.2f)
            lineTo(10.1f, 14f); lineTo(5.8f, 14f); curveTo(5f, 14f, 4.6f, 13.1f, 5.1f, 12.5f)
            lineTo(12.9f, 3.2f); curveTo(13.1f, 2.95f, 13.4f, 2.8f, 13.7f, 2.8f); close()
        }
    }

    val Phone: ImageVector by lazy {
        filledIcon("DynovaPhoneV2") {
            moveTo(6.4f, 3.2f); curveTo(5f, 3.2f, 3.8f, 4.4f, 3.8f, 5.9f)
            curveTo(3.8f, 13.8f, 10.2f, 20.2f, 18.1f, 20.2f); curveTo(19.6f, 20.2f, 20.8f, 19f, 20.8f, 17.6f)
            lineTo(20.8f, 15.9f); curveTo(20.8f, 15.3f, 20.5f, 14.8f, 20f, 14.6f); lineTo(16.6f, 13.1f)
            curveTo(16.1f, 12.9f, 15.5f, 13f, 15.1f, 13.4f); lineTo(13.9f, 14.7f)
            curveTo(11.8f, 13.6f, 10.4f, 12.2f, 9.3f, 10.1f); lineTo(10.6f, 8.9f)
            curveTo(11f, 8.5f, 11.1f, 7.9f, 10.9f, 7.4f); lineTo(9.4f, 4f)
            curveTo(9.2f, 3.5f, 8.7f, 3.2f, 8.1f, 3.2f); close()
        }
    }

    val PhoneOff: ImageVector by lazy {
        strokeIcon("DynovaPhoneOff") {
            moveTo(4f, 14.5f)
            curveTo(7.5f, 10.8f, 16.5f, 10.8f, 20f, 14.5f)
            lineTo(18.2f, 16.8f)
            lineTo(15.4f, 15.2f)
            lineTo(15.4f, 13.2f)
            moveTo(8.6f, 13.2f)
            lineTo(8.6f, 15.2f)
            lineTo(5.8f, 16.8f)
            lineTo(4f, 14.5f)
        }
    }

    val Timer: ImageVector by lazy {
        strokeIcon("DynovaTimerV2") {
            moveTo(9.6f, 3.2f); lineTo(14.4f, 3.2f); moveTo(12f, 3.2f); lineTo(12f, 5.4f)
            moveTo(18.8f, 6.5f); lineTo(20.1f, 7.8f)
            moveTo(19.4f, 13f); arcTo(7.4f, 7.4f, 0f, true, true, 4.6f, 13f)
            arcTo(7.4f, 7.4f, 0f, true, true, 19.4f, 13f)
            moveTo(12f, 8.7f); lineTo(12f, 13f); lineTo(15.2f, 14.8f)
        }
    }

    val Headphones: ImageVector by lazy {
        strokeIcon("DynovaHeadphones") {
            moveTo(4.5f, 14f)
            lineTo(4.5f, 12f)
            arcTo(7.5f, 7.5f, 0f, false, true, 19.5f, 12f)
            lineTo(19.5f, 14f)
            // Left ear cup
            moveTo(4.5f, 13.5f)
            lineTo(6.8f, 13.5f)
            arcTo(1.2f, 1.2f, 0f, false, true, 8f, 14.7f)
            lineTo(8f, 17.8f)
            arcTo(1.2f, 1.2f, 0f, false, true, 6.8f, 19f)
            lineTo(5.7f, 19f)
            arcTo(1.2f, 1.2f, 0f, false, true, 4.5f, 17.8f)
            close()
            // Right ear cup
            moveTo(17.2f, 13.5f)
            lineTo(19.5f, 13.5f)
            lineTo(19.5f, 17.8f)
            arcTo(1.2f, 1.2f, 0f, false, true, 18.3f, 19f)
            lineTo(17.2f, 19f)
            arcTo(1.2f, 1.2f, 0f, false, true, 16f, 17.8f)
            lineTo(16f, 14.7f)
            arcTo(1.2f, 1.2f, 0f, false, true, 17.2f, 13.5f)
            close()
        }
    }

    val Bluetooth: ImageVector by lazy {
        strokeIcon("DynovaBluetooth") {
            moveTo(7.5f, 7.5f)
            lineTo(16.5f, 16.5f)
            lineTo(12f, 20.5f)
            lineTo(12f, 3.5f)
            lineTo(16.5f, 7.5f)
            lineTo(7.5f, 16.5f)
        }
    }

    val Flashlight: ImageVector by lazy {
        strokeIcon("DynovaFlashlight") {
            moveTo(8f, 4f)
            lineTo(16f, 4f)
            lineTo(16f, 7.2f)
            lineTo(14.2f, 10f)
            lineTo(14.2f, 19.5f)
            arcTo(1f, 1f, 0f, false, true, 13.2f, 20.5f)
            lineTo(10.8f, 20.5f)
            arcTo(1f, 1f, 0f, false, true, 9.8f, 19.5f)
            lineTo(9.8f, 10f)
            lineTo(8f, 7.2f)
            close()
            moveTo(8f, 7.2f); lineTo(16f, 7.2f)
            moveTo(12f, 12.5f); lineTo(12f, 14.2f)
        }
    }

    val Volume: ImageVector by lazy {
        strokeIcon("DynovaVolume") {
            moveTo(5f, 9.5f)
            lineTo(8.5f, 9.5f)
            lineTo(13f, 6f)
            lineTo(13f, 18f)
            lineTo(8.5f, 14.5f)
            lineTo(5f, 14.5f)
            close()
            moveTo(16f, 9.2f)
            arcTo(4f, 4f, 0f, false, true, 16f, 14.8f)
            moveTo(18.2f, 7f)
            arcTo(7f, 7f, 0f, false, true, 18.2f, 17f)
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("DynovaCheck") {
            moveTo(5f, 12.5f)
            lineTo(9.8f, 17.2f)
            lineTo(19f, 7.2f)
        }
    }

    val Warning: ImageVector by lazy {
        strokeIcon("DynovaWarning") {
            moveTo(12f, 4f)
            lineTo(20.5f, 19f)
            lineTo(3.5f, 19f)
            close()
            moveTo(12f, 9.5f)
            lineTo(12f, 13.8f)
            moveTo(12f, 16.5f)
            lineTo(12.01f, 16.5f)
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("DynovaClose") {
            moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f)
            moveTo(17.5f, 6.5f); lineTo(6.5f, 17.5f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("DynovaChevronRight") {
            moveTo(9.5f, 6f)
            lineTo(15.5f, 12f)
            lineTo(9.5f, 18f)
        }
    }

    val ChevronLeft: ImageVector by lazy {
        strokeIcon("DynovaChevronLeft") {
            moveTo(14.5f, 6f)
            lineTo(8.5f, 12f)
            lineTo(14.5f, 18f)
        }
    }

    val ArrowUp: ImageVector by lazy {
        strokeIcon("DynovaArrowUp") {
            moveTo(12f, 18.5f); lineTo(12f, 5.5f)
            moveTo(7f, 10.5f); lineTo(12f, 5.5f); lineTo(17f, 10.5f)
        }
    }

    val ArrowDown: ImageVector by lazy {
        strokeIcon("DynovaArrowDown") {
            moveTo(12f, 5.5f); lineTo(12f, 18.5f)
            moveTo(7f, 13.5f); lineTo(12f, 18.5f); lineTo(17f, 13.5f)
        }
    }

    val ExternalLink: ImageVector by lazy {
        strokeIcon("DynovaExternalLink") {
            moveTo(14f, 5f); lineTo(19f, 5f); lineTo(19f, 10f)
            moveTo(19f, 5f); lineTo(10.5f, 13.5f)
            moveTo(17f, 13.5f)
            lineTo(17f, 18f)
            arcTo(1.5f, 1.5f, 0f, false, true, 15.5f, 19.5f)
            lineTo(6f, 19.5f)
            arcTo(1.5f, 1.5f, 0f, false, true, 4.5f, 18f)
            lineTo(4.5f, 8.5f)
            arcTo(1.5f, 1.5f, 0f, false, true, 6f, 7f)
            lineTo(10.5f, 7f)
        }
    }

    val Refresh: ImageVector by lazy {
        strokeIcon("DynovaRefresh") {
            moveTo(19.5f, 12f)
            arcTo(7.5f, 7.5f, 0f, true, true, 17.2f, 6.6f)
            moveTo(19.5f, 4.5f)
            lineTo(19.5f, 8.5f)
            lineTo(15.5f, 8.5f)
        }
    }

    val Trash: ImageVector by lazy {
        strokeIcon("DynovaTrash") {
            moveTo(4.5f, 7f); lineTo(19.5f, 7f)
            moveTo(9.5f, 7f); lineTo(9.5f, 4.8f); lineTo(14.5f, 4.8f); lineTo(14.5f, 7f)
            moveTo(6.8f, 7f)
            lineTo(7.6f, 19f)
            arcTo(1.4f, 1.4f, 0f, false, false, 9f, 20.2f)
            lineTo(15f, 20.2f)
            arcTo(1.4f, 1.4f, 0f, false, false, 16.4f, 19f)
            lineTo(17.2f, 7f)
            moveTo(10.2f, 10.5f); lineTo(10.2f, 16.5f)
            moveTo(13.8f, 10.5f); lineTo(13.8f, 16.5f)
        }
    }

    val Plus: ImageVector by lazy {
        strokeIcon("DynovaPlus") {
            moveTo(12f, 5.5f); lineTo(12f, 18.5f)
            moveTo(5.5f, 12f); lineTo(18.5f, 12f)
        }
    }

    val Minus: ImageVector by lazy {
        strokeIcon("DynovaMinus") {
            moveTo(5.5f, 12f); lineTo(18.5f, 12f)
        }
    }

    val Eye: ImageVector by lazy {
        strokeIcon("DynovaEye") {
            moveTo(2.8f, 12f)
            curveTo(5.2f, 7.2f, 8.5f, 5.5f, 12f, 5.5f)
            curveTo(15.5f, 5.5f, 18.8f, 7.2f, 21.2f, 12f)
            curveTo(18.8f, 16.8f, 15.5f, 18.5f, 12f, 18.5f)
            curveTo(8.5f, 18.5f, 5.2f, 16.8f, 2.8f, 12f)
            close()
            moveTo(14.5f, 12f)
            arcTo(2.5f, 2.5f, 0f, true, true, 9.5f, 12f)
            arcTo(2.5f, 2.5f, 0f, true, true, 14.5f, 12f)
        }
    }

    val EyeOff: ImageVector by lazy {
        strokeIcon("DynovaEyeOff") {
            moveTo(4f, 4f); lineTo(20f, 20f)
            moveTo(9.8f, 5.8f)
            curveTo(10.5f, 5.6f, 11.2f, 5.5f, 12f, 5.5f)
            curveTo(15.5f, 5.5f, 18.8f, 7.2f, 21.2f, 12f)
            curveTo(20.2f, 14f, 19f, 15.5f, 17.5f, 16.6f)
            moveTo(6.5f, 7.5f)
            curveTo(5f, 8.6f, 3.8f, 10.1f, 2.8f, 12f)
            curveTo(5.2f, 16.8f, 8.5f, 18.5f, 12f, 18.5f)
            curveTo(13.2f, 18.5f, 14.4f, 18.3f, 15.4f, 17.8f)
        }
    }

    val Search: ImageVector by lazy {
        strokeIcon("DynovaSearch") {
            moveTo(16.5f, 11f)
            arcTo(5.5f, 5.5f, 0f, true, true, 5.5f, 11f)
            arcTo(5.5f, 5.5f, 0f, true, true, 16.5f, 11f)
            moveTo(15f, 15f)
            lineTo(19.5f, 19.5f)
        }
    }

    val History: ImageVector by lazy {
        strokeIcon("DynovaHistory") {
            moveTo(4.5f, 12f)
            arcTo(7.5f, 7.5f, 0f, true, false, 6.7f, 6.7f)
            lineTo(4.5f, 8.8f)
            moveTo(4.5f, 4.8f); lineTo(4.5f, 8.8f); lineTo(8.5f, 8.8f)
            moveTo(12f, 8.2f); lineTo(12f, 12f); lineTo(14.8f, 13.8f)
        }
    }

    val Sparkle: ImageVector by lazy {
        strokeIcon("DynovaSparkle") {
            moveTo(12f, 3.5f)
            curveTo(12.5f, 8.5f, 15.5f, 11.5f, 20.5f, 12f)
            curveTo(15.5f, 12.5f, 12.5f, 15.5f, 12f, 20.5f)
            curveTo(11.5f, 15.5f, 8.5f, 12.5f, 3.5f, 12f)
            curveTo(8.5f, 11.5f, 11.5f, 8.5f, 12f, 3.5f)
            close()
        }
    }

    val Move: ImageVector by lazy {
        strokeIcon("DynovaMove") {
            moveTo(12f, 3.5f); lineTo(12f, 20.5f)
            moveTo(3.5f, 12f); lineTo(20.5f, 12f)
            moveTo(9.5f, 6f); lineTo(12f, 3.5f); lineTo(14.5f, 6f)
            moveTo(9.5f, 18f); lineTo(12f, 20.5f); lineTo(14.5f, 18f)
            moveTo(6f, 9.5f); lineTo(3.5f, 12f); lineTo(6f, 14.5f)
            moveTo(18f, 9.5f); lineTo(20.5f, 12f); lineTo(18f, 14.5f)
        }
    }

    val Globe: ImageVector by lazy {
        strokeIcon("DynovaGlobe") {
            moveTo(20f, 12f)
            arcTo(8f, 8f, 0f, true, true, 4f, 12f)
            arcTo(8f, 8f, 0f, true, true, 20f, 12f)
            moveTo(4f, 12f); lineTo(20f, 12f)
            moveTo(12f, 4f)
            curveTo(14.8f, 6.5f, 14.8f, 17.5f, 12f, 20f)
            curveTo(9.2f, 17.5f, 9.2f, 6.5f, 12f, 4f)
        }
    }

    val TestLab: ImageVector by lazy {
        strokeIcon("DynovaTestLab") {
            moveTo(9f, 4f); lineTo(15f, 4f)
            moveTo(10f, 4f); lineTo(10f, 9.5f); lineTo(5.5f, 17.5f)
            arcTo(1.8f, 1.8f, 0f, false, false, 7.1f, 20f)
            lineTo(16.9f, 20f)
            arcTo(1.8f, 1.8f, 0f, false, false, 18.5f, 17.5f)
            lineTo(14f, 9.5f); lineTo(14f, 4f)
            moveTo(7.5f, 14.5f); lineTo(16.5f, 14.5f)
        }
    }

    val Grid: ImageVector by lazy {
        strokeIcon("DynovaGrid") {
            // 4 rounded square modules
            moveTo(5.5f, 4.5f); lineTo(9.5f, 4.5f); arcTo(1f, 1f, 0f, false, true, 10.5f, 5.5f)
            lineTo(10.5f, 9.5f); arcTo(1f, 1f, 0f, false, true, 9.5f, 10.5f); lineTo(5.5f, 10.5f)
            arcTo(1f, 1f, 0f, false, true, 4.5f, 9.5f); lineTo(4.5f, 5.5f)
            arcTo(1f, 1f, 0f, false, true, 5.5f, 4.5f); close()

            moveTo(14.5f, 4.5f); lineTo(18.5f, 4.5f); arcTo(1f, 1f, 0f, false, true, 19.5f, 5.5f)
            lineTo(19.5f, 9.5f); arcTo(1f, 1f, 0f, false, true, 18.5f, 10.5f); lineTo(14.5f, 10.5f)
            arcTo(1f, 1f, 0f, false, true, 13.5f, 9.5f); lineTo(13.5f, 5.5f)
            arcTo(1f, 1f, 0f, false, true, 14.5f, 4.5f); close()

            moveTo(5.5f, 13.5f); lineTo(9.5f, 13.5f); arcTo(1f, 1f, 0f, false, true, 10.5f, 14.5f)
            lineTo(10.5f, 18.5f); arcTo(1f, 1f, 0f, false, true, 9.5f, 19.5f); lineTo(5.5f, 19.5f)
            arcTo(1f, 1f, 0f, false, true, 4.5f, 18.5f); lineTo(4.5f, 14.5f)
            arcTo(1f, 1f, 0f, false, true, 5.5f, 13.5f); close()

            moveTo(14.5f, 13.5f); lineTo(18.5f, 13.5f); arcTo(1f, 1f, 0f, false, true, 19.5f, 14.5f)
            lineTo(19.5f, 18.5f); arcTo(1f, 1f, 0f, false, true, 18.5f, 19.5f); lineTo(14.5f, 19.5f)
            arcTo(1f, 1f, 0f, false, true, 13.5f, 18.5f); lineTo(13.5f, 14.5f)
            arcTo(1f, 1f, 0f, false, true, 14.5f, 13.5f); close()
        }
    }

    val Copy: ImageVector by lazy {
        strokeIcon("DynovaCopy") {
            moveTo(10f, 8.5f); lineTo(17.5f, 8.5f); arcTo(1.5f, 1.5f, 0f, false, true, 19f, 10f)
            lineTo(19f, 18.5f); arcTo(1.5f, 1.5f, 0f, false, true, 17.5f, 20f); lineTo(10f, 20f)
            arcTo(1.5f, 1.5f, 0f, false, true, 8.5f, 18.5f); lineTo(8.5f, 10f)
            arcTo(1.5f, 1.5f, 0f, false, true, 10f, 8.5f); close()
            moveTo(6f, 15.5f); lineTo(5.5f, 15.5f); arcTo(1.5f, 1.5f, 0f, false, true, 4f, 14f)
            lineTo(4f, 5.5f); arcTo(1.5f, 1.5f, 0f, false, true, 5.5f, 4f); lineTo(13.5f, 4f)
            arcTo(1.5f, 1.5f, 0f, false, true, 15f, 5.5f); lineTo(15f, 6f)
        }
    }

    val Send: ImageVector by lazy {
        strokeIcon("DynovaSend") {
            moveTo(4f, 11.5f); lineTo(20f, 4.5f); lineTo(14f, 19.5f)
            lineTo(10.8f, 13.2f); lineTo(4f, 11.5f); close()
            moveTo(10.8f, 13.2f); lineTo(20f, 4.5f)
        }
    }

    val Reply: ImageVector by lazy {
        strokeIcon("DynovaReply") {
            moveTo(9.5f, 7f); lineTo(4.5f, 11.5f); lineTo(9.5f, 16f)
            moveTo(5f, 11.5f); lineTo(14f, 11.5f)
            curveTo(17.5f, 11.5f, 19.5f, 13.5f, 19.5f, 17.5f)
        }
    }

    val Silent: ImageVector by lazy {
        strokeIcon("DynovaSilent") {
            moveTo(11f, 6f); lineTo(7.5f, 9f); lineTo(4.5f, 9f); lineTo(4.5f, 15f)
            lineTo(7.5f, 15f); lineTo(11f, 18f); close()
            moveTo(15.5f, 9.5f); lineTo(20f, 14.5f)
            moveTo(20f, 9.5f); lineTo(15.5f, 14.5f)
        }
    }

    val Vibrate: ImageVector by lazy {
        strokeIcon("DynovaVibrate") {
            moveTo(9f, 5.5f); lineTo(15f, 5.5f); arcTo(1.5f, 1.5f, 0f, false, true, 16.5f, 7f)
            lineTo(16.5f, 17f); arcTo(1.5f, 1.5f, 0f, false, true, 15f, 18.5f); lineTo(9f, 18.5f)
            arcTo(1.5f, 1.5f, 0f, false, true, 7.5f, 17f); lineTo(7.5f, 7f)
            arcTo(1.5f, 1.5f, 0f, false, true, 9f, 5.5f); close()
            moveTo(4.5f, 8.5f); lineTo(4.5f, 15.5f)
            moveTo(19.5f, 8.5f); lineTo(19.5f, 15.5f)
        }
    }

    val Screenshot: ImageVector by lazy {
        strokeIcon("DynovaScreenshot") {
            moveTo(4.5f, 8.5f); lineTo(4.5f, 6f); arcTo(1.5f, 1.5f, 0f, false, true, 6f, 4.5f); lineTo(8.5f, 4.5f)
            moveTo(15.5f, 4.5f); lineTo(18f, 4.5f); arcTo(1.5f, 1.5f, 0f, false, true, 19.5f, 6f); lineTo(19.5f, 8.5f)
            moveTo(19.5f, 15.5f); lineTo(19.5f, 18f); arcTo(1.5f, 1.5f, 0f, false, true, 18f, 19.5f); lineTo(15.5f, 19.5f)
            moveTo(8.5f, 19.5f); lineTo(6f, 19.5f); arcTo(1.5f, 1.5f, 0f, false, true, 4.5f, 18f); lineTo(4.5f, 15.5f)
            moveTo(15f, 12f); arcTo(3f, 3f, 0f, true, true, 9f, 12f); arcTo(3f, 3f, 0f, true, true, 15f, 12f)
        }
    }

    val LockScreen: ImageVector by lazy {
        strokeIcon("DynovaLockScreen") {
            moveTo(12f, 3.5f); lineTo(12f, 11f)
            moveTo(16.6f, 6.2f)
            arcTo(7.2f, 7.2f, 0f, true, true, 7.4f, 6.2f)
        }
    }

    val Moon: ImageVector by lazy {
        strokeIcon("DynovaMoon") {
            moveTo(19.2f, 14.6f)
            arcTo(7.5f, 7.5f, 0f, true, true, 9.4f, 4.8f)
            arcTo(5.8f, 5.8f, 0f, false, false, 19.2f, 14.6f)
            close()
        }
    }

    val VolumeUp: ImageVector by lazy {
        strokeIcon("DynovaVolumeUp") {
            moveTo(11f, 6f); lineTo(7.4f, 9.1f); lineTo(4.5f, 9.1f); lineTo(4.5f, 14.9f)
            lineTo(7.4f, 14.9f); lineTo(11f, 18f); close()
            moveTo(14.5f, 9.3f); arcTo(3.8f, 3.8f, 0f, false, true, 14.5f, 14.7f)
            moveTo(17.1f, 6.8f); arcTo(7.2f, 7.2f, 0f, false, true, 17.1f, 17.2f)
        }
    }

    val SpeakerOutput: ImageVector by lazy {
        strokeIcon("DynovaSpeakerOutput") {
            moveTo(6f, 10f); arcTo(6f, 6f, 0f, true, true, 18f, 10f)
            moveTo(8.8f, 11.4f); arcTo(3.2f, 3.2f, 0f, true, true, 15.2f, 11.4f)
            moveTo(12f, 13.5f); lineTo(7.5f, 19.5f); lineTo(16.5f, 19.5f); close()
        }
    }

    val Aurora: ImageVector by lazy {
        strokeIcon("DynovaAurora") {
            moveTo(3.5f, 14.5f)
            curveTo(6.5f, 8.5f, 9.5f, 17.5f, 12.5f, 11.5f)
            curveTo(15f, 6.8f, 17.8f, 13.5f, 20.5f, 8.5f)
            moveTo(17.5f, 4.2f); lineTo(17.5f, 6.8f)
            moveTo(16.2f, 5.5f); lineTo(18.8f, 5.5f)
            moveTo(6.5f, 17.2f); lineTo(6.5f, 19.4f)
            moveTo(5.4f, 18.3f); lineTo(7.6f, 18.3f)
        }
    }

    val Vinyl: ImageVector by lazy {
        strokeIcon("DynovaVinyl") {
            moveTo(20f, 12f); arcTo(8f, 8f, 0f, true, true, 4f, 12f); arcTo(8f, 8f, 0f, true, true, 20f, 12f)
            moveTo(14.6f, 12f); arcTo(2.6f, 2.6f, 0f, true, true, 9.4f, 12f); arcTo(2.6f, 2.6f, 0f, true, true, 14.6f, 12f)
            moveTo(7.4f, 9.2f); arcTo(5.4f, 5.4f, 0f, false, true, 10.2f, 6.9f)
        }
    }

    val Heart: ImageVector by lazy {
        strokeIcon("DynovaHeart") {
            moveTo(12f, 19.4f)
            curveTo(12f, 19.4f, 4.5f, 14.6f, 4.5f, 9.4f)
            curveTo(4.5f, 6.8f, 6.5f, 5f, 8.8f, 5f)
            curveTo(10.3f, 5f, 11.4f, 5.8f, 12f, 6.9f)
            curveTo(12.6f, 5.8f, 13.7f, 5f, 15.2f, 5f)
            curveTo(17.5f, 5f, 19.5f, 6.8f, 19.5f, 9.4f)
            curveTo(19.5f, 14.6f, 12f, 19.4f, 12f, 19.4f)
            close()
        }
    }

    val Rewind: ImageVector by lazy {
        strokeIcon("DynovaRewind") {
            moveTo(11.5f, 7.5f); lineTo(5.5f, 12f); lineTo(11.5f, 16.5f); close()
            moveTo(18.5f, 7.5f); lineTo(12.5f, 12f); lineTo(18.5f, 16.5f); close()
        }
    }

    val FastForward: ImageVector by lazy {
        strokeIcon("DynovaFastForward") {
            moveTo(5.5f, 7.5f); lineTo(11.5f, 12f); lineTo(5.5f, 16.5f); close()
            moveTo(12.5f, 7.5f); lineTo(18.5f, 12f); lineTo(12.5f, 16.5f); close()
        }
    }

    val Download: ImageVector by lazy {
        strokeIcon("DynovaDownload") {
            moveTo(12f, 4.5f); lineTo(12f, 15f)
            moveTo(8f, 11.2f); lineTo(12f, 15.2f); lineTo(16f, 11.2f)
            moveTo(5f, 19f); lineTo(19f, 19f)
        }
    }

    val Upload: ImageVector by lazy {
        strokeIcon("DynovaUpload") {
            moveTo(12f, 15f); lineTo(12f, 4.8f)
            moveTo(8f, 8.8f); lineTo(12f, 4.8f); lineTo(16f, 8.8f)
            moveTo(5f, 19f); lineTo(19f, 19f)
        }
    }

    val Shuffle: ImageVector by lazy {
        strokeIcon("DynovaShuffle") {
            moveTo(16.5f, 5.5f); lineTo(20f, 5.5f); lineTo(20f, 9f)
            moveTo(4f, 18.5f); lineTo(20f, 5.5f)
            moveTo(20f, 15f); lineTo(20f, 18.5f); lineTo(16.5f, 18.5f)
            moveTo(14.5f, 14f); lineTo(20f, 18.5f)
            moveTo(4f, 5.5f); lineTo(9.2f, 9.7f)
        }
    }

    val Repeat: ImageVector by lazy {
        strokeIcon("DynovaRepeat") {
            moveTo(17f, 4f); lineTo(20f, 7f); lineTo(17f, 10f)
            moveTo(4f, 11f); lineTo(4f, 9.5f); arcTo(2.5f, 2.5f, 0f, false, true, 6.5f, 7f); lineTo(20f, 7f)
            moveTo(7f, 20f); lineTo(4f, 17f); lineTo(7f, 14f)
            moveTo(20f, 13f); lineTo(20f, 14.5f); arcTo(2.5f, 2.5f, 0f, false, true, 17.5f, 17f); lineTo(4f, 17f)
        }
    }

    val ChevronUp: ImageVector by lazy {
        strokeIcon("DynovaChevronUp") {
            moveTo(6.5f, 14.5f); lineTo(12f, 9f); lineTo(17.5f, 14.5f)
        }
    }
}
