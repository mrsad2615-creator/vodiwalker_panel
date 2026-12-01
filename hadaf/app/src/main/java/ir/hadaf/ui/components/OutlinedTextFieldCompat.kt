package ir.hadaf.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ir.hadaf.ui.theme.HadafTheme

/**
 * A labelled single-line field.
 *
 * Wrapping the Material field keeps the label, the placeholder, and the border colour consistent in
 * both themes, and keeps the screen files short enough to read.
 */
@Composable
fun OutlinedTextFieldCompat(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    singleLine: Boolean = true,
    enabled: Boolean = true,
) {
    val colors = HadafTheme.colors
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = singleLine,
        label = { Text(text = label, style = MaterialTheme.typography.labelMedium) },
        placeholder = hint?.let {
            { Text(text = it, style = MaterialTheme.typography.bodySmall, color = colors.textTertiary) }
        },
        textStyle = MaterialTheme.typography.bodyMedium,
    )
}
