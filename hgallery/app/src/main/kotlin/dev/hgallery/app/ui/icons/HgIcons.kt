package dev.hgallery.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Icons drawn as original geometry to Huawei's optical weight: a 24 dp box, a
 * 1.8 dp stroke, round caps and round joins.
 *
 * Material's default 2 dp stroke reads heavier than the reference, which is why
 * these exist instead of `Icons.Outlined.*`.
 */
object HgIcons {

    private fun icon(name: String, build: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = build,
            )
        }.build()

    private fun solid(name: String, build: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black), pathBuilder = build)
        }.build()

    /** The four navigation icons share a 24 dp grid and rounded strokes. */
    val Photos: ImageVector = icon("HG.Photos") {
        moveTo(5.5f, 5f)
        horizontalLineTo(18.5f)
        curveTo(19.9f, 5f, 21f, 6.1f, 21f, 7.5f)
        verticalLineTo(16.5f)
        curveTo(21f, 17.9f, 19.9f, 19f, 18.5f, 19f)
        horizontalLineTo(5.5f)
        curveTo(4.1f, 19f, 3f, 17.9f, 3f, 16.5f)
        verticalLineTo(7.5f)
        curveTo(3f, 6.1f, 4.1f, 5f, 5.5f, 5f)
        close()
        moveTo(3.5f, 16.5f)
        lineTo(8.2f, 11.9f)
        curveTo(8.8f, 11.3f, 9.7f, 11.3f, 10.3f, 11.9f)
        lineTo(14.1f, 15.6f)
        lineTo(15.8f, 14f)
        curveTo(16.4f, 13.4f, 17.3f, 13.4f, 17.9f, 14f)
        lineTo(20.5f, 16.5f)
        moveTo(16.7f, 9f)
        arcToRelative(1.1f, 1.1f, 0f, true, true, -2.2f, 0f)
        arcToRelative(1.1f, 1.1f, 0f, true, true, 2.2f, 0f)
        close()
    }

    val Albums: ImageVector = icon("HG.Albums") {
        moveTo(7f, 7f)
        verticalLineTo(6f)
        curveTo(7f, 4.9f, 7.9f, 4f, 9f, 4f)
        horizontalLineTo(18f)
        curveTo(19.1f, 4f, 20f, 4.9f, 20f, 6f)
        verticalLineTo(15f)
        curveTo(20f, 16.1f, 19.1f, 17f, 18f, 17f)
        horizontalLineTo(17f)
        moveTo(5f, 8f)
        horizontalLineTo(15f)
        curveTo(16.1f, 8f, 17f, 8.9f, 17f, 10f)
        verticalLineTo(18f)
        curveTo(17f, 19.1f, 16.1f, 20f, 15f, 20f)
        horizontalLineTo(5f)
        curveTo(3.9f, 20f, 3f, 19.1f, 3f, 18f)
        verticalLineTo(10f)
        curveTo(3f, 8.9f, 3.9f, 8f, 5f, 8f)
        close()
    }

    val Highlights: ImageVector = icon("HG.Highlights") {
        moveTo(11f, 3.3f)
        curveTo(11.5f, 7.5f, 13.4f, 9.4f, 17.6f, 9.9f)
        curveTo(13.4f, 10.4f, 11.5f, 12.3f, 11f, 16.5f)
        curveTo(10.5f, 12.3f, 8.6f, 10.4f, 4.4f, 9.9f)
        curveTo(8.6f, 9.4f, 10.5f, 7.5f, 11f, 3.3f)
        close()
        moveTo(18.7f, 15.1f)
        verticalLineTo(20.1f)
        moveTo(16.2f, 17.6f)
        horizontalLineTo(21.2f)
    }

    val Discover: ImageVector = icon("HG.Discover") {
        moveTo(20.8f, 12f)
        arcToRelative(8.8f, 8.8f, 0f, true, true, -17.6f, 0f)
        arcToRelative(8.8f, 8.8f, 0f, true, true, 17.6f, 0f)
        close()
        moveTo(16.2f, 7.8f)
        lineTo(13.7f, 13.7f)
        lineTo(7.8f, 16.2f)
        lineTo(10.3f, 10.3f)
        close()
    }

    val Search: ImageVector = icon("HG.Search") {
        // Lens: a full ring, drawn as two half arcs so the stroke closes.
        moveTo(16.9f, 10.3f)
        arcToRelative(6.6f, 6.6f, 0f, true, true, -13.2f, 0f)
        arcToRelative(6.6f, 6.6f, 0f, true, true, 13.2f, 0f)
        close()
        // Handle.
        moveTo(15.3f, 15.3f)
        lineTo(20.4f, 20.4f)
    }

    val More: ImageVector = solid("HG.More") {
        moveTo(11.1f, 12f)
        arcToRelative(0.95f, 0.95f, 0f, true, false, 1.8f, 0f)
        arcToRelative(0.95f, 0.95f, 0f, true, false, -1.8f, 0f)
        close()
        moveTo(11.1f, 5.6f)
        arcToRelative(0.95f, 0.95f, 0f, true, false, 1.8f, 0f)
        arcToRelative(0.95f, 0.95f, 0f, true, false, -1.8f, 0f)
        close()
        moveTo(11.1f, 18.4f)
        arcToRelative(0.95f, 0.95f, 0f, true, false, 1.8f, 0f)
        arcToRelative(0.95f, 0.95f, 0f, true, false, -1.8f, 0f)
        close()
    }

    val Back: ImageVector = icon("HG.Back") {
        moveTo(14.6f, 4.8f)
        lineTo(7.2f, 12f)
        lineTo(14.6f, 19.2f)
    }

    val Close: ImageVector = icon("HG.Close") {
        moveTo(5.6f, 5.6f)
        lineTo(18.4f, 18.4f)
        moveTo(18.4f, 5.6f)
        lineTo(5.6f, 18.4f)
    }

    val Share: ImageVector = icon("HG.Share") {
        moveTo(12f, 15.4f)
        verticalLineToRelative(-11f)
        moveTo(7.8f, 8.2f)
        lineTo(12f, 4f)
        lineTo(16.2f, 8.2f)
        moveTo(5.4f, 13.4f)
        verticalLineToRelative(5.2f)
        curveTo(5.4f, 19.4f, 6.1f, 20f, 6.9f, 20f)
        horizontalLineToRelative(10.2f)
        curveTo(17.9f, 20f, 18.6f, 19.4f, 18.6f, 18.6f)
        verticalLineToRelative(-5.2f)
    }

    val Delete: ImageVector = icon("HG.Delete") {
        moveTo(4.4f, 6.6f)
        horizontalLineToRelative(15.2f)
        moveTo(9.2f, 6.6f)
        verticalLineToRelative(-1.4f)
        curveTo(9.2f, 4.5f, 9.8f, 4f, 10.4f, 4f)
        horizontalLineToRelative(3.2f)
        curveTo(14.2f, 4f, 14.8f, 4.5f, 14.8f, 5.2f)
        verticalLineToRelative(1.4f)
        moveTo(6.6f, 6.6f)
        verticalLineToRelative(12f)
        curveTo(6.6f, 19.4f, 7.2f, 20f, 8f, 20f)
        horizontalLineToRelative(8f)
        curveTo(16.8f, 20f, 17.4f, 19.4f, 17.4f, 18.6f)
        verticalLineToRelative(-12f)
        moveTo(10.2f, 10f)
        verticalLineToRelative(6.4f)
        moveTo(13.8f, 10f)
        verticalLineToRelative(6.4f)
    }

    val Favorite: ImageVector = icon("HG.Favorite") {
        moveTo(12f, 20f)
        curveTo(12f, 20f, 3.6f, 14.8f, 3.6f, 9.5f)
        curveTo(3.6f, 6.9f, 5.6f, 4.8f, 8.1f, 4.8f)
        curveTo(9.8f, 4.8f, 11.2f, 5.7f, 12f, 7.1f)
        curveTo(12.8f, 5.7f, 14.2f, 4.8f, 15.9f, 4.8f)
        curveTo(18.4f, 4.8f, 20.4f, 6.9f, 20.4f, 9.5f)
        curveTo(20.4f, 14.8f, 12f, 20f, 12f, 20f)
        close()
    }

    val FavoriteFilled: ImageVector = solid("HG.FavoriteFilled") {
        moveTo(12f, 20f)
        curveTo(12f, 20f, 3.6f, 14.8f, 3.6f, 9.5f)
        curveTo(3.6f, 6.9f, 5.6f, 4.8f, 8.1f, 4.8f)
        curveTo(9.8f, 4.8f, 11.2f, 5.7f, 12f, 7.1f)
        curveTo(12.8f, 5.7f, 14.2f, 4.8f, 15.9f, 4.8f)
        curveTo(18.4f, 4.8f, 20.4f, 6.9f, 20.4f, 9.5f)
        curveTo(20.4f, 14.8f, 12f, 20f, 12f, 20f)
        close()
    }

    val Edit: ImageVector = icon("HG.Edit") {
        moveTo(4.2f, 19.8f)
        lineTo(4.9f, 15.6f)
        lineTo(16.2f, 4.3f)
        curveTo(16.9f, 3.6f, 18f, 3.6f, 18.7f, 4.3f)
        lineTo(19.7f, 5.3f)
        curveTo(20.4f, 6f, 20.4f, 7.1f, 19.7f, 7.8f)
        lineTo(8.4f, 19.1f)
        close()
        moveTo(14.6f, 5.9f)
        lineTo(18.1f, 9.4f)
    }

    val Info: ImageVector = icon("HG.Info") {
        moveTo(20.8f, 12f)
        arcToRelative(8.8f, 8.8f, 0f, true, true, -17.6f, 0f)
        arcToRelative(8.8f, 8.8f, 0f, true, true, 17.6f, 0f)
        close()
        moveTo(12f, 11f)
        verticalLineToRelative(5.4f)
        moveTo(12f, 7.8f)
        verticalLineToRelative(0.4f)
    }

    val Play: ImageVector = solid("HG.Play") {
        moveTo(8.4f, 5.6f)
        lineTo(18.6f, 12f)
        lineTo(8.4f, 18.4f)
        close()
    }

    val Check: ImageVector = icon("HG.Check") {
        moveTo(5f, 12.4f)
        lineTo(9.6f, 17f)
        lineTo(19f, 7.4f)
    }

    val Add: ImageVector = icon("HG.Add") {
        moveTo(12f, 5f)
        verticalLineToRelative(14f)
        moveTo(5f, 12f)
        horizontalLineToRelative(14f)
    }

    val Folder: ImageVector = icon("HG.Folder") {
        moveTo(3.4f, 7.2f)
        curveTo(3.4f, 6.3f, 4.1f, 5.6f, 5f, 5.6f)
        horizontalLineToRelative(4.1f)
        lineTo(11f, 7.6f)
        horizontalLineToRelative(8f)
        curveTo(19.9f, 7.6f, 20.6f, 8.3f, 20.6f, 9.2f)
        verticalLineToRelative(8f)
        curveTo(20.6f, 18.1f, 19.9f, 18.8f, 19f, 18.8f)
        horizontalLineTo(5f)
        curveTo(4.1f, 18.8f, 3.4f, 18.1f, 3.4f, 17.2f)
        close()
    }

    val Trash: ImageVector = Delete

    val Restore: ImageVector = icon("HG.Restore") {
        moveTo(4.2f, 12f)
        arcToRelative(7.8f, 7.8f, 0f, true, false, 2.3f, -5.5f)
        moveTo(4.2f, 4.4f)
        verticalLineToRelative(4.4f)
        horizontalLineToRelative(4.4f)
    }

    val Sort: ImageVector = icon("HG.Sort") {
        moveTo(4.6f, 7f)
        horizontalLineToRelative(14.8f)
        moveTo(7.4f, 12f)
        horizontalLineToRelative(9.2f)
        moveTo(10.2f, 17f)
        horizontalLineToRelative(3.6f)
    }

    val SelectAll: ImageVector = icon("HG.SelectAll") {
        moveTo(4.4f, 6.6f)
        curveTo(4.4f, 5.4f, 5.4f, 4.4f, 6.6f, 4.4f)
        horizontalLineToRelative(10.8f)
        curveTo(18.6f, 4.4f, 19.6f, 5.4f, 19.6f, 6.6f)
        verticalLineToRelative(10.8f)
        curveTo(19.6f, 18.6f, 18.6f, 19.6f, 17.4f, 19.6f)
        horizontalLineTo(6.6f)
        curveTo(5.4f, 19.6f, 4.4f, 18.6f, 4.4f, 17.4f)
        close()
        moveTo(8.4f, 12.2f)
        lineTo(11.2f, 15f)
        lineTo(15.8f, 9.4f)
    }

    val Copy: ImageVector = icon("HG.Copy") {
        moveTo(8.4f, 8.4f)
        verticalLineToRelative(-2.2f)
        curveTo(8.4f, 5.2f, 9.2f, 4.4f, 10.2f, 4.4f)
        horizontalLineToRelative(7.4f)
        curveTo(18.6f, 4.4f, 19.4f, 5.2f, 19.4f, 6.2f)
        verticalLineToRelative(7.4f)
        curveTo(19.4f, 14.6f, 18.6f, 15.4f, 17.6f, 15.4f)
        horizontalLineToRelative(-2.2f)
        moveTo(4.6f, 10.2f)
        curveTo(4.6f, 9.2f, 5.4f, 8.4f, 6.4f, 8.4f)
        horizontalLineToRelative(7.4f)
        curveTo(14.8f, 8.4f, 15.6f, 9.2f, 15.6f, 10.2f)
        verticalLineToRelative(7.4f)
        curveTo(15.6f, 18.6f, 14.8f, 19.4f, 13.8f, 19.4f)
        horizontalLineTo(6.4f)
        curveTo(5.4f, 19.4f, 4.6f, 18.6f, 4.6f, 17.6f)
        close()
    }

    /**
     * Month view: a calendar page with a bound top edge and a 3x3 body grid.
     *
     * The previous drawing was five crossing lines, which rendered as a hashtag —
     * the control that switches between month and day grouping looked like a
     * search operator. A bounding outline and the two binding ticks make it read
     * as a calendar at 22 dp, which is the size it is actually used at.
     */
    val GridMonth: ImageVector = icon("HG.GridMonth") {
        moveTo(4.6f, 6.8f)
        verticalLineTo(19.4f)
        arcToRelative(1.4f, 1.4f, 0f, false, false, 1.4f, 1.4f)
        horizontalLineTo(18f)
        arcToRelative(1.4f, 1.4f, 0f, false, false, 1.4f, -1.4f)
        verticalLineTo(6.8f)
        arcToRelative(1.4f, 1.4f, 0f, false, false, -1.4f, -1.4f)
        horizontalLineTo(6f)
        arcToRelative(1.4f, 1.4f, 0f, false, false, -1.4f, 1.4f)
        close()
        // the two-page binding
        moveTo(8.4f, 3.2f)
        verticalLineTo(6.4f)
        moveTo(15.6f, 3.2f)
        verticalLineTo(6.4f)
        // the body grid, inset so it does not touch the outline
        moveTo(4.6f, 10.4f)
        horizontalLineTo(19.4f)
        moveTo(9.6f, 10.4f)
        verticalLineTo(20.8f)
        moveTo(14.4f, 10.4f)
        verticalLineTo(20.8f)
    }

    /**
     * Day view: the same calendar page with one wide cell standing for the day.
     *
     * The pair has to share a silhouette, otherwise the button appears to change
     * shape when it is pressed rather than to change mode.
     */
    val GridDay: ImageVector = icon("HG.GridDay") {
        moveTo(4.6f, 6.8f)
        verticalLineTo(19.4f)
        arcToRelative(1.4f, 1.4f, 0f, false, false, 1.4f, 1.4f)
        horizontalLineTo(18f)
        arcToRelative(1.4f, 1.4f, 0f, false, false, 1.4f, -1.4f)
        verticalLineTo(6.8f)
        arcToRelative(1.4f, 1.4f, 0f, false, false, -1.4f, -1.4f)
        horizontalLineTo(6f)
        arcToRelative(1.4f, 1.4f, 0f, false, false, -1.4f, 1.4f)
        close()
        moveTo(8.4f, 3.2f)
        verticalLineTo(6.4f)
        moveTo(15.6f, 3.2f)
        verticalLineTo(6.4f)
        // one wide band: the day's single strip of photos
        moveTo(4.6f, 11.2f)
        horizontalLineTo(19.4f)
        moveTo(9.6f, 11.2f)
        verticalLineTo(20.8f)
        moveTo(14.4f, 11.2f)
        verticalLineTo(20.8f)
    }

    val Rotate: ImageVector = icon("HG.Rotate") {
        moveTo(12f, 5.4f)
        lineTo(12f, 18.6f)
        moveTo(5.4f, 12f)
        lineTo(18.6f, 12f)
        moveTo(7.2f, 7.2f)
        lineTo(16.8f, 16.8f)
        moveTo(16.8f, 7.2f)
        lineTo(7.2f, 16.8f)
    }

    // ---------------------------------------------------------------- player

    /** Pause: two bars, optically matched to [Play]. */
    val Pause: ImageVector = solid("HG.Pause") {
        moveTo(7.6f, 5.4f)
        lineTo(10.2f, 5.4f)
        lineTo(10.2f, 18.6f)
        lineTo(7.6f, 18.6f)
        close()
        moveTo(13.8f, 5.4f)
        lineTo(16.4f, 5.4f)
        lineTo(16.4f, 18.6f)
        lineTo(13.8f, 18.6f)
        close()
    }

    /** Back 10 s: a circular arrow turning anticlockwise with the digit 10. */
    val Rewind10: ImageVector = icon("HG.Rewind10") {
        moveTo(12f, 2.6f)
        lineTo(7.2f, 2.6f)
        moveTo(12f, 2.6f)
        lineTo(12f, 7.4f)
        moveTo(12f, 2.6f)
        lineTo(8.4f, 6.2f)
        arcTo(9.2f, 9.2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 20.4f, 14.4f)
        arcTo(9.2f, 9.2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 3.6f, 14.4f)
    }

    /** Forward 10 s: the same arrow mirrored. */
    val Forward10: ImageVector = icon("HG.Forward10") {
        moveTo(12f, 2.6f)
        lineTo(16.8f, 2.6f)
        moveTo(12f, 2.6f)
        lineTo(12f, 7.4f)
        moveTo(12f, 2.6f)
        lineTo(15.6f, 6.2f)
        arcTo(9.2f, 9.2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 3.6f, 14.4f)
        arcTo(9.2f, 9.2f, 0f, isMoreThanHalf = false, isPositiveArc = false, 20.4f, 14.4f)
    }

    /** Expand/Maximise: an arrowhead in each corner. */
    val FillScreen: ImageVector = icon("HG.FillScreen") {
        moveTo(4f, 9f)
        lineTo(4f, 4f)
        lineTo(9f, 4f)
        moveTo(15f, 4f)
        lineTo(20f, 4f)
        lineTo(20f, 9f)
        moveTo(20f, 15f)
        lineTo(20f, 20f)
        lineTo(15f, 20f)
        moveTo(9f, 20f)
        lineTo(4f, 20f)
        lineTo(4f, 15f)
    }

    /** Devices: a rotated screen with an arrow, for the orientation control. */
    val Orientation: ImageVector = icon("HG.Orientation") {
        moveTo(6.6f, 4.6f)
        lineTo(14.4f, 4.6f)
        arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = false, isPositiveArc = true, 16.2f, 6.4f)
        lineTo(16.2f, 17.6f)
        arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = false, isPositiveArc = true, 14.4f, 19.4f)
        lineTo(6.6f, 19.4f)
        arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = false, isPositiveArc = true, 4.8f, 17.6f)
        lineTo(4.8f, 6.4f)
        arcTo(1.8f, 1.8f, 0f, isMoreThanHalf = false, isPositiveArc = true, 6.6f, 4.6f)
        close()
        moveTo(19.4f, 8.2f)
        lineTo(21.4f, 12f)
        lineTo(17.4f, 12f)
    }

    // ----------------------------------------------------------- player extra

    /** Lock: gesture lock state. */
    val Lock: ImageVector = icon("HG.Lock") {
        moveTo(12f, 4f)
        verticalLineToRelative(4f)
        horizontalLineToRelative(-4f)
        verticalLineToRelative(8f)
        curveTo(4f, 18f, 4f, 20f, 6f, 20f)
        horizontalLineToRelative(12f)
        curveTo(20f, 20f, 20f, 18f, 20f, 16f)
        verticalLineToRelative(-8f)
        horizontalLineToRelative(-4f)
        verticalLineToRelative(-4f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 10f, 6f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 12f, 4f)
        close()
    }

    /** Audio track: speaker with sound waves. */
    val AudioTrack: ImageVector = icon("HG.AudioTrack") {
        moveTo(3f, 10f)
        horizontalLineToRelative(4f)
        verticalLineToRelative(4f)
        horizontalLineToRelative(-4f)
        close()
        moveTo(10f, 14f)
        arcTo(4f, 4f, 0f, isMoreThanHalf = false, isPositiveArc = true, 16f, 12f)
        arcTo(4f, 4f, 0f, isMoreThanHalf = false, isPositiveArc = true, 10f, 10f)
        close()
        moveTo(11f, 12f)
        horizontalLineToRelative(4f)
        moveTo(11f, 13f)
        horizontalLineToRelative(4f)
    }

    /** Subtitle track: text lines. */
    val SubtitleTrack: ImageVector = icon("HG.SubtitleTrack") {
        moveTo(5f, 10f)
        horizontalLineToRelative(14f)
        moveTo(5f, 12f)
        horizontalLineToRelative(10f)
        moveTo(5f, 14f)
        horizontalLineToRelative(7f)
    }

    /** Frame capture: camera shutter. */
    val FrameCapture: ImageVector = icon("HG.FrameCapture") {
        moveTo(12f, 2f)
        arcTo(10f, 10f, 0f, isMoreThanHalf = true, isPositiveArc = true, 22f, 12f)
        arcTo(10f, 10f, 0f, isMoreThanHalf = true, isPositiveArc = true, 12f, 22f)
        arcTo(10f, 10f, 0f, isMoreThanHalf = true, isPositiveArc = true, 2f, 12f)
        arcTo(10f, 10f, 0f, isMoreThanHalf = true, isPositiveArc = true, 12f, 2f)
        close()
        moveTo(12f, 7f)
        verticalLineToRelative(10f)
        moveTo(7f, 12f)
        horizontalLineToRelative(10f)
    }

    /** Picture in picture: nested rectangles. */
    val PictureInPicture: ImageVector = icon("HG.PictureInPicture") {
        moveTo(4f, 4f)
        horizontalLineToRelative(16f)
        verticalLineToRelative(16f)
        horizontalLineToRelative(-16f)
        close()
        moveTo(7f, 7f)
        horizontalLineToRelative(10f)
        verticalLineToRelative(10f)
        horizontalLineToRelative(-10f)
        close()
    }

    /** Retry: circular arrow. */
    val Retry: ImageVector = icon("HG.Retry") {
        moveTo(12f, 4f)
        arcTo(8f, 8f, 0f, isMoreThanHalf = false, isPositiveArc = true, 16f, 12f)
        arcTo(8f, 8f, 0f, isMoreThanHalf = false, isPositiveArc = true, 12f, 20f)
        moveTo(15f, 12f)
        lineTo(17f, 12f)
        lineTo(15f, 10f)
    }

    /** Previous item: back arrow. */
    val Previous: ImageVector = icon("HG.Previous") {
        moveTo(16f, 6f)
        lineTo(8f, 12f)
        lineTo(16f, 18f)
    }

    /** Next item: forward arrow. */
    val Next: ImageVector = icon("HG.Next") {
        moveTo(8f, 6f)
        lineTo(16f, 12f)
        lineTo(8f, 18f)
    }

    /** Sleep timer: clock face. */
    val SleepTimer: ImageVector = icon("HG.SleepTimer") {
        moveTo(12f, 2f)
        arcTo(10f, 10f, 0f, isMoreThanHalf = false, isPositiveArc = true, 22f, 12f)
        arcTo(10f, 10f, 0f, isMoreThanHalf = false, isPositiveArc = true, 12f, 22f)
        moveTo(12f, 8f)
        verticalLineToRelative(4f)
        moveTo(12f, 12f)
        lineTo(14f, 9f)
    }

    /** A-B repeat: two letters with a repeat arrow. */
    val AbRepeat: ImageVector = icon("HG.AbRepeat") {
        moveTo(6f, 6f)
        lineTo(10f, 6f)
        lineTo(10f, 10f)
        lineTo(6f, 10f)
        close()
        moveTo(14f, 14f)
        lineTo(18f, 14f)
        lineTo(18f, 18f)
        lineTo(14f, 18f)
        close()
        moveTo(12f, 12f)
        arcTo(4f, 4f, 0f, isMoreThanHalf = false, isPositiveArc = true, 10f, 14f)
    }

    // ------------------------------------------------------------------ misc

    /** A heart outline used for favourites in the grid. */
    val HeartSmall: ImageVector = solid("HG.HeartSmall") {
        moveTo(12f, 20.2f)
        lineTo(10.6f, 18.9f)
        arcTo(21f, 21f, 0f, isMoreThanHalf = false, isPositiveArc = true, 4.2f, 12.3f)
        arcTo(4.6f, 4.6f, 0f, isMoreThanHalf = false, isPositiveArc = true, 12f, 6.6f)
        arcTo(4.6f, 4.6f, 0f, isMoreThanHalf = false, isPositiveArc = true, 19.8f, 12.3f)
        arcTo(21f, 21f, 0f, isMoreThanHalf = false, isPositiveArc = true, 13.4f, 18.9f)
        close()
    }

    /** Diamond glyph used in place of a missing thumbnail for a folder. */
    val ImageBroken: ImageVector = icon("HG.ImageBroken") {
        moveTo(4f, 6f)
        lineTo(20f, 6f)
        lineTo(20f, 18f)
        lineTo(4f, 18f)
        close()
        moveTo(4f, 15f)
        lineTo(9f, 10.6f)
        lineTo(13f, 14.2f)
        lineTo(16f, 11.4f)
        lineTo(20f, 15f)
    }
}
