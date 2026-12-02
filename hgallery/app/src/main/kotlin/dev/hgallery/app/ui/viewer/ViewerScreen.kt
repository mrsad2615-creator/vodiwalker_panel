package dev.hgallery.app.ui.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.hgallery.app.data.AppContainer
import dev.hgallery.app.ui.icons.HgIcons
import dev.hgallery.app.ui.components.HgDeleteDialog
import dev.hgallery.app.ui.components.HgIconButton
import dev.hgallery.app.ui.components.HgTestTags
import dev.hgallery.core.MediaItem
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import dev.hgallery.app.R
import android.app.Activity
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext

/** One log tag for this screen, so the harness can isolate its lines from logcat. */
private const val TAG = "HGalleryViewer"

/** Exposes zoom state to automated tests without replacing the image description. */
val ViewerZoomKey = SemanticsPropertyKey<Float>("ViewerZoom")
var SemanticsPropertyReceiver.viewerZoom by ViewerZoomKey
val ViewerPageKey = SemanticsPropertyKey<Int>("ViewerPage")
var SemanticsPropertyReceiver.viewerPage by ViewerPageKey
val ViewerChromeKey = SemanticsPropertyKey<Boolean>("ViewerChrome")
var SemanticsPropertyReceiver.viewerChrome by ViewerChromeKey

/**
 * Full-screen viewer.
 *
 * Behaviour taken from the reference and from what a Huawei user expects:
 *  - the photo sits on black, with the status bar hidden while chrome is hidden;
 *  - a single tap toggles the bars, it never closes the viewer;
 *  - horizontal swipes or previous/next controls move between photos;
 *  - a zoomed photo consumes pan gestures rather than changing page;
 *  - pinch and double-tap zoom, with panning only once zoomed in;
 *  - the action row is Share / Favourite / Edit / Delete / More, at the bottom.
 *
 * Reference uncertainty: an exact viewer capture was not secured, so the icon
 * *order* in the bottom row is documented as an inference in
 * `KNOWN_LIMITATIONS.md` rather than presented as verified.
 */
@Composable
fun ViewerScreen(
    container: AppContainer,
    startId: Long,
    items: List<MediaItem>,
    onClose: () -> Unit,
) {
    val coroutine = rememberCoroutineScope()
    val context = LocalContext.current

    // Favouriting a row this app does not own needs the user's consent on Android
    // 11+, and a refused write is reported as "0 rows" rather than as an error. The
    // toggle therefore asks for the grant and retries once; without this the heart
    // simply never filled and nothing anywhere said why.
    var pendingFavouriteId by remember { mutableStateOf<Long?>(null) }
    val favouriteConsent = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val id = pendingFavouriteId
        pendingFavouriteId = null
        Log.w(TAG, "favourite consent result=${result.resultCode} id=$id")
        if (result.resultCode == Activity.RESULT_OK && id != null) {
            coroutine.launch { container.mediaStore.toggleFavorite(id) }
        }
    }

    fun favourite(id: Long) {
        coroutine.launch {
            val direct = container.mediaStore.toggleFavorite(id)
            Log.w(TAG, "favourite id=$id direct=$direct")
            if (direct) return@launch
            val sender = container.mediaStore.favouriteWriteRequest(id)
            Log.w(TAG, "favourite id=$id sender=${sender != null}")
            if (sender == null) {
                // Nothing was written and the platform offers no dialog to ask for.
                // Saying so is the difference between a bug and a mystery.
                Toast.makeText(context, R.string.favourite_failed, Toast.LENGTH_SHORT).show()
            } else {
                pendingFavouriteId = id
                favouriteConsent.launch(IntentSenderRequest.Builder(sender).build())
            }
        }
    }
    val viewerContext = context
    val initialIndex = remember(startId, items) {
        items.indexOfFirst { it.id == startId }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIndex) { items.size }
    var chromeVisible by remember { mutableStateOf(true) }
    val zoomedItems = remember { mutableStateMapOf<Long, Boolean>() }
    var transformingId by remember { mutableStateOf<Long?>(null) }
    var pendingDelete by remember { mutableStateOf<MediaItem?>(null) }
    var detailsVisible by remember { mutableStateOf(false) }
    var awaitingDeleteId by remember { mutableStateOf<Long?>(null) }
    val deleteConsent = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val id = awaitingDeleteId
        awaitingDeleteId = null
        if (result.resultCode == Activity.RESULT_OK && id != null) {
            coroutine.launch {
                val outcome = container.mediaStore.applyDelete(setOf(id), systemApproved = true)
                if (outcome.removed > 0) onClose()
                else Toast.makeText(context, R.string.delete_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val current = items.getOrNull(pagerState.currentPage)

    Box(
        modifier = Modifier
            .testTag(HgTestTags.VIEWER)
            .semantics {
                viewerPage = pagerState.currentPage
                viewerChrome = chromeVisible
            }
            .fillMaxSize()
            .background(Color.Black),
    ) {
        HorizontalPager(
            state = pagerState,
            pageSpacing = 0.dp,
            userScrollEnabled = current?.let { zoomedItems[it.id] != true && transformingId != it.id } ?: true,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = items.getOrNull(page)
            if (item != null) {
                ZoomableImage(
                    item = item,
                    container = container,
                    onTap = { chromeVisible = !chromeVisible },
                    onZoomChanged = { zoomed -> zoomedItems[item.id] = zoomed },
                    onTransformChanged = { active ->
                        if (active) transformingId = item.id
                        else if (transformingId == item.id) transformingId = null
                    },
                    onRemoved = {
                        zoomedItems.remove(item.id)
                        if (transformingId == item.id) transformingId = null
                    },
                )
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                slideInVertically(tween(200, easing = FastOutSlowInEasing)) { -it / 6 },
            exit = fadeOut(tween(160, easing = FastOutSlowInEasing)) +
                slideOutVertically(tween(160, easing = FastOutSlowInEasing)) { -it / 6 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HgIconButton(
                        icon = HgIcons.Close,
                        contentDescription = stringResource(R.string.close),
                        onClick = onClose,
                        tint = Color.White,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = current?.let {
                            stringResource(R.string.viewer_position, pagerState.currentPage + 1, items.size)
                        } ?: "",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                    )
                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.size(48.dp))
                }
                if (current != null) {
                    Text(
                        text = current.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                    )
                }
            }
        }

        if (detailsVisible && current != null) {
            MediaDetailsDialog(current) { detailsVisible = false }
        }

        val queued = pendingDelete
        if (queued != null) {
            // The same dialog the grid uses, so the wording cannot drift between
            // the two places a delete can start.
            HgDeleteDialog(
                count = 1,
                path = container.mediaStore.deletePath(),
                onConfirm = {
                    pendingDelete = null
                    val ids = setOf(queued.id)
                    val sender = runCatching { container.mediaStore.buildDeleteRequest(ids) }.getOrNull()
                    if (sender != null) {
                        awaitingDeleteId = queued.id
                        val launched = runCatching {
                            deleteConsent.launch(IntentSenderRequest.Builder(sender).build())
                        }.isSuccess
                        if (!launched) {
                            awaitingDeleteId = null
                            Toast.makeText(context, R.string.delete_failed, Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        coroutine.launch {
                            val outcome = container.mediaStore.applyDelete(ids)
                            if (outcome.removed > 0) onClose()
                            else Toast.makeText(context, R.string.delete_failed, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onDismiss = { pendingDelete = null },
            )
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                slideInVertically(tween(200, easing = FastOutSlowInEasing)) { it / 6 },
            exit = fadeOut(tween(160, easing = FastOutSlowInEasing)) +
                slideOutVertically(tween(160, easing = FastOutSlowInEasing)) { it / 6 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .navigationBarsPadding(),
            ) {
                if (current != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HgIconButton(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.viewer_previous),
                            onClick = {
                                coroutine.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                            },
                            enabled = pagerState.currentPage > 0,
                            tint = Color.White,
                            modifier = Modifier.testTag(HgTestTags.VIEWER_PREVIOUS),
                        )
                        HgIconButton(
                            icon = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = stringResource(R.string.viewer_next),
                            onClick = {
                                coroutine.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                            },
                            enabled = pagerState.currentPage < items.lastIndex,
                            tint = Color.White,
                            modifier = Modifier.testTag(HgTestTags.VIEWER_NEXT),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        // Edit is disabled until a real editor is available.
                        // Sharing one item is the same code path as sharing a
                        // selection, so it is genuinely wired, not a placeholder.
                        HgIconButton(
                            icon = HgIcons.Share,
                            contentDescription = stringResource(R.string.share),
                            onClick = {
                                val intent = container.mediaStore.buildShareIntent(setOf(current.id))
                                if (intent != null) {
                                    runCatching { viewerContext.startActivity(intent) }
                                }
                            },
                            tint = Color.White,
                        )
                        HgIconButton(
                            icon = if (current.isFavorite) HgIcons.FavoriteFilled else HgIcons.Favorite,
                            contentDescription = stringResource(
                                if (current.isFavorite) R.string.remove_favourite else R.string.add_favourite,
                            ),
                            onClick = { favourite(current.id) },
                            tint = if (current.isFavorite) Color(0xFFFF6B5A) else Color.White,
                        )
                        // Not implemented: disabled rather than misleading.
                        HgIconButton(
                            icon = HgIcons.Edit,
                            contentDescription = stringResource(R.string.edit),
                            onClick = {},
                            enabled = false,
                            tint = Color.White.copy(alpha = 0.35f),
                        )
                        HgIconButton(
                            icon = HgIcons.Delete,
                            contentDescription = stringResource(R.string.delete),
                            // Never delete on a single tap: the reference asks
                            // first, and so must this.
                            onClick = { pendingDelete = current },
                            tint = Color.White,
                        )
                        HgIconButton(
                            icon = HgIcons.Info,
                            contentDescription = stringResource(R.string.details),
                            onClick = { detailsVisible = true },
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}

/** Shows only metadata available from the local media provider. */
@Composable
private fun MediaDetailsDialog(item: MediaItem, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details)) },
        text = {
            Column {
                Text(item.displayName)
                Text(item.mimeType)
                Text(android.text.format.Formatter.formatFileSize(context, item.sizeBytes))
                if (item.width > 0 && item.height > 0) Text("${item.width} × ${item.height}")
                if (item.dateTakenMs > 0L) {
                    val formatted = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(item.dateTakenMs))
                    Text(formatted)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

/**
 * A single zoomable page.
 *
 * The transform is applied with `graphicsLayer` so panning and zooming never
 * re-run layout or re-decode the bitmap — on this class of hardware that is the
 * difference between a smooth pinch and a janky one.
 */
@Composable
private fun ZoomableImage(
    item: MediaItem,
    container: AppContainer,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onTransformChanged: (Boolean) -> Unit,
    onRemoved: () -> Unit,
) {
    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }
    var gestureMoved by remember(item.id) { mutableStateOf(false) }

    DisposableEffect(item.id) { onDispose { onRemoved() } }

    val maxScale = 5f
    val doubleTapScale = 2.5f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .testTag(HgTestTags.viewerImage(item.id))
            .semantics { viewerZoom = scale }
            .pointerInput(item.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    gestureMoved = false
                    var transforming = false
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.count { it.pressed }
                            if (pressed >= 2 || event.changes.any {
                                    (it.position - down.position).getDistance() > viewConfiguration.touchSlop
                                }
                            ) {
                                gestureMoved = true
                            }
                            if (pressed >= 2 || scale > 1.01f || transforming) {
                                if (!transforming) {
                                    transforming = true
                                    onTransformChanged(true)
                                }
                                val next = (scale * event.calculateZoom()).coerceIn(1f, maxScale)
                                val pan = event.calculatePan()
                                scale = next
                                onZoomChanged(next > 1.01f)
                                offset = if (next <= 1.01f) {
                                    Offset.Zero
                                } else {
                                    val maxX = (size.width * (next - 1f)) / 2f
                                    val maxY = (size.height * (next - 1f)) / 2f
                                    Offset(
                                        x = (offset.x + pan.x).coerceIn(-maxX, maxX),
                                        y = (offset.y + pan.y).coerceIn(-maxY, maxY),
                                    )
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        if (transforming) onTransformChanged(false)
                    }
                }
            }
            .pointerInput(item.id) {
                detectTapGestures(
                    onTap = { if (!gestureMoved) onTap() },
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = doubleTapScale
                        }
                        onZoomChanged(scale > 1.01f)
                    },
                )
            },
    ) {
        FullResolutionImage(
            item = item,
            container = container,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
        )
    }
}
