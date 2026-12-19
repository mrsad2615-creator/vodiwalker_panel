package io.github.immaghzbad.aetherst.shared.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import io.github.immaghzbad.aetherst.shared.i18n.LocalAppStrings
import io.github.immaghzbad.aetherst.shared.model.ConnectStrategy
import io.github.immaghzbad.aetherst.shared.ui.theme.Design

private data class StrategyOption(
    val strategy: ConnectStrategy,
    val label: String,
    val icon: ImageVector,
)

/**
 * A single, localized choice between the three mutually exclusive connect strategies.
 * The control is intentionally still visible while a session is live, but disabled: Turbo's
 * fast-first route and Strong's pre-connect comparison are both decisions about a new connect.
 */
@Composable
fun ConnectStrategySelector(
    selectedStrategy: ConnectStrategy,
    enabled: Boolean,
    onSelect: (ConnectStrategy) -> Unit,
    modifier: Modifier = Modifier,
    scaleFactor: Float = 1f,
) {
    val strings = LocalAppStrings.current
    val s = scaleFactor.coerceIn(0.65f, 1.1f)
    val options = remember(strings) {
        listOf(
            StrategyOption(ConnectStrategy.NORMAL, strings.CONNECT_STRATEGY_NORMAL, Icons.Default.Speed),
            StrategyOption(ConnectStrategy.TURBO, strings.CONNECT_STRATEGY_TURBO, Icons.Default.Bolt),
            StrategyOption(ConnectStrategy.STRONG, strings.CONNECT_STRATEGY_STRONG, Icons.Default.Radar),
        )
    }

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("connect_strategy_selector"),
        cornerRadius = Design.radiusLg,
        containerColor = Design.glassFillStrong,
        elevation = 12.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = (12 * s).dp, vertical = (10 * s).dp),
        ) {
            Text(
                text = strings.CONNECT_STRATEGY_TITLE,
                color = Design.white,
                fontWeight = FontWeight.Bold,
                fontSize = (12.5f * s).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (enabled) strings.CONNECT_STRATEGY_SUBTITLE else strings.CONNECT_STRATEGY_LOCKED,
                color = Design.white.copy(alpha = 0.68f),
                fontSize = (10 * s).sp,
                lineHeight = (13 * s).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height((8 * s).dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy((6 * s).dp),
            ) {
                options.forEach { option ->
                    val selected = selectedStrategy == option.strategy
                    val shape = RoundedCornerShape((11 * s).dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .clip(shape)
                            .background(
                                if (selected) Design.accent.copy(alpha = if (enabled) 0.22f else 0.14f)
                                else Design.inset.copy(alpha = 0.72f),
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) Design.accent.copy(alpha = if (enabled) 0.8f else 0.4f)
                                else Color.White.copy(alpha = 0.06f),
                                shape = shape,
                            )
                            .selectable(
                                selected = selected,
                                enabled = enabled,
                                role = Role.RadioButton,
                                onClick = { onSelect(option.strategy) },
                            )
                            .testTag("connect_strategy_${option.strategy.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = option.icon,
                            contentDescription = null,
                            tint = if (selected) Design.accent else Design.white.copy(alpha = 0.72f),
                            modifier = Modifier.size((15 * s).dp),
                        )
                        Spacer(modifier = Modifier.height((3 * s).dp))
                        Text(
                            text = option.label,
                            color = Design.white.copy(alpha = if (enabled || selected) 1f else 0.55f),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = (10.5f * s).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height((7 * s).dp))
            AnimatedContent(
                targetState = selectedStrategy,
                transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(100)) },
                label = "connectStrategyDescription",
            ) { strategy ->
                val description = when (strategy) {
                    ConnectStrategy.NORMAL -> strings.CONNECT_STRATEGY_NORMAL_DETAIL
                    ConnectStrategy.TURBO -> strings.CONNECT_STRATEGY_TURBO_DETAIL
                    ConnectStrategy.STRONG -> strings.CONNECT_STRATEGY_STRONG_DETAIL
                }
                Text(
                    text = description,
                    color = Design.white.copy(alpha = 0.76f),
                    fontSize = (10 * s).sp,
                    lineHeight = (13 * s).sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
