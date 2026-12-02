package dev.hgallery.app.ui.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.hgallery.app.ui.components.HgTestTags
import dev.hgallery.app.ui.icons.HgIcons
import dev.hgallery.app.ui.theme.HgMetrics
import dev.hgallery.app.ui.theme.hgPalette
import androidx.compose.ui.res.stringResource
import dev.hgallery.app.R
import androidx.annotation.StringRes

/** The four destinations of the reference's bottom bar, in order. */
enum class HgTab(@StringRes val label: Int, val icon: ImageVector) {
    Photos(R.string.tab_photos, HgIcons.Photos),
    Albums(R.string.tab_albums, HgIcons.Albums),
    Highlights(R.string.tab_highlights, HgIcons.Highlights),
    Discover(R.string.tab_discover, HgIcons.Discover),
}

/** Navigation with a visible selected state and standard touch feedback. */
@Composable
fun HgBottomBar(
    selected: HgTab,
    onSelect: (HgTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = hgPalette
    Column(modifier = modifier.fillMaxWidth().background(palette.page)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(0.6.dp)
                .background(palette.divider),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(HgMetrics.BottomBarHeight)
                .navigationBarsPadding(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            HgTab.entries.forEach { tab ->
                TabItem(
                    tab = tab,
                    selected = tab == selected,
                    onClick = { onSelect(tab) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TabItem(
    tab: HgTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = hgPalette
    val tint by animateColorAsState(
        targetValue = if (selected) palette.accent else palette.textSecondary,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "tabTint",
    )
    val indicator by animateColorAsState(
        targetValue = if (selected) palette.accentMuted else Color.Transparent,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "tabIndicator",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.94f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "tabIconScale",
    )

    Column(
        modifier = modifier
            .testTag(HgTestTags.tab(tab.name))
            .height(HgMetrics.MinTouchTarget + 8.dp)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
            )
            .padding(top = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
    ) {
        Box(
            modifier = Modifier.width(48.dp).height(28.dp).background(indicator, RoundedCornerShape(50)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = tab.icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp).graphicsLayer(scaleX = iconScale, scaleY = iconScale),
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(tab.label),
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
        )
    }
}
