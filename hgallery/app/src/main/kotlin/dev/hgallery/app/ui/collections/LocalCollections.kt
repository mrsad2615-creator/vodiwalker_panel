package dev.hgallery.app.ui.collections

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.hgallery.app.R
import dev.hgallery.app.data.AppContainer
import dev.hgallery.app.ui.components.HgChip
import dev.hgallery.app.ui.components.HgScreenTitle
import dev.hgallery.app.ui.photos.ThumbnailCell
import dev.hgallery.app.ui.theme.HgMetrics
import dev.hgallery.app.ui.theme.hgPalette
import dev.hgallery.core.MediaItem
import dev.hgallery.core.Selection
import java.util.Locale

/** A chronological collection of real local media, grouped by month. */
@Composable
fun HighlightsScreen(container: AppContainer, media: List<MediaItem>, onOpenItem: (Long) -> Unit) {
    val locale = Locale.getDefault()
    val months = remember(media, locale) { container.months(media.filter { it.dateTakenMs > 0L }, locale) }
    Column(Modifier.fillMaxSize().background(hgPalette.page)) {
        Spacer(Modifier.statusBarsPadding())
        HgScreenTitle(
            title = stringResource(R.string.tab_highlights),
            subtitle = stringResource(R.string.highlights_description),
        )
        if (months.isEmpty()) {
            EmptyCollection()
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(HgMetrics.PhotosColumns),
                contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(HgMetrics.GridGap),
                verticalArrangement = Arrangement.spacedBy(HgMetrics.GridGap),
            ) {
                months.forEach { month ->
                    item(key = "month-${month.month}", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = month.header,
                            style = MaterialTheme.typography.titleMedium,
                            color = hgPalette.textPrimary,
                            modifier = Modifier.padding(horizontal = HgMetrics.Gutter, vertical = 12.dp),
                        )
                    }
                    items(month.items, key = { "media-${it.id}" }) { item ->
                        CollectionTile(item, container, onOpenItem)
                    }
                }
            }
        }
    }
}

private enum class DiscoveryFilter { ALL, VIDEOS, LARGE, FAVOURITES }

/** Filters local metadata. No network, inferred subjects, or fabricated groups are used. */
@Composable
fun DiscoverScreen(container: AppContainer, media: List<MediaItem>, onOpenItem: (Long) -> Unit) {
    var filter by remember { mutableStateOf(DiscoveryFilter.ALL) }
    val results = remember(media, filter) {
        when (filter) {
            DiscoveryFilter.ALL -> media
            DiscoveryFilter.VIDEOS -> media.filter { it.isVideo }
            DiscoveryFilter.LARGE -> media.filter { it.sizeBytes >= 15L * 1024L * 1024L }
            DiscoveryFilter.FAVOURITES -> media.filter { it.isFavorite }
        }
    }
    Column(Modifier.fillMaxSize().background(hgPalette.page)) {
        Spacer(Modifier.statusBarsPadding())
        HgScreenTitle(
            title = stringResource(R.string.tab_discover),
            subtitle = stringResource(R.string.discover_description),
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = HgMetrics.Gutter, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DiscoveryFilter.entries.forEach { option ->
                val label = when (option) {
                    DiscoveryFilter.ALL -> stringResource(R.string.discover_all)
                    DiscoveryFilter.VIDEOS -> stringResource(R.string.filter_videos)
                    DiscoveryFilter.LARGE -> stringResource(R.string.filter_large)
                    DiscoveryFilter.FAVOURITES -> stringResource(R.string.filter_favourites)
                }
                HgChip(label = label, selected = filter == option, onClick = { filter = option })
            }
        }
        if (results.isEmpty()) {
            EmptyCollection()
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(HgMetrics.PhotosColumns),
                contentPadding = PaddingValues(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(HgMetrics.GridGap),
                verticalArrangement = Arrangement.spacedBy(HgMetrics.GridGap),
            ) {
                items(results, key = { it.id }) { item -> CollectionTile(item, container, onOpenItem) }
            }
        }
    }
}

@Composable
private fun CollectionTile(item: MediaItem, container: AppContainer, onOpenItem: (Long) -> Unit) {
    ThumbnailCell(
        item = item,
        store = container.thumbnails,
        selection = Selection.None,
        onClick = { onOpenItem(item.id) },
        onLongClick = {},
    )
}

@Composable
private fun EmptyCollection() {
    Text(
        text = stringResource(R.string.collection_empty),
        style = MaterialTheme.typography.bodyMedium,
        color = hgPalette.textSecondary,
        modifier = Modifier.padding(HgMetrics.Gutter),
    )
}
