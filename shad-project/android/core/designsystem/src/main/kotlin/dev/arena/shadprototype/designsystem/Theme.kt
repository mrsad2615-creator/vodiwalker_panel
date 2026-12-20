package dev.arena.shadprototype.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object ShadTokens {
    val spacing = 16.dp
    val radius = 16.dp
    val accent = Color(0xFF099B7C)
    val mint = Color(0xFFC7FFF3)
    val surface = Color(0xFFFFFFFF)
    val background = Color(0xFFFFFFFF)
    val text = Color(0xFF30383C)
    val secondaryText = Color(0xFF7A8487)
    val divider = Color(0xFFE9EEEE)
    val incomingMessage = Color(0xFFF0F0F0)
    val outgoingStart = Color(0xFF2D7ED5)
    val outgoingEnd = Color(0xFF5CB6E0)
}

@Composable
fun ShadTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = lightColorScheme(primary = ShadTokens.accent, surface = ShadTokens.surface, background = ShadTokens.background), content = content)
}
