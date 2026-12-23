package com.sukoon.dhikr.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sukoon.dhikr.core.LocalSukoonStrings
import com.sukoon.dhikr.core.LocalSukoonSurfaces
import com.sukoon.dhikr.core.Radius
import com.sukoon.dhikr.core.Spacing
import com.sukoon.dhikr.core.SukoonType
import com.sukoon.dhikr.domain.logic.SeedContent
import com.sukoon.dhikr.domain.model.Dhikr
import com.sukoon.dhikr.render.Atmosphere
import com.sukoon.dhikr.ui.AppViewModel
import com.sukoon.dhikr.ui.components.Chip
import com.sukoon.dhikr.ui.components.ConfirmDialog
import com.sukoon.dhikr.ui.components.EmptyState
import com.sukoon.dhikr.ui.components.GhostButton
import com.sukoon.dhikr.ui.components.PrimaryButton
import com.sukoon.dhikr.ui.components.SectionHeader
import com.sukoon.dhikr.ui.components.SukoonCard

/**
 * The Dhikr Library: curated content plus full custom-dhikr management.
 */
@Composable
fun LibraryScreen(
    appViewModel: AppViewModel,
    onOpenTasbih: (Dhikr) -> Unit,
) {
    val strings = LocalSukoonStrings.current
    val surfaces = LocalSukoonSurfaces.current
    val dhikrs by appViewModel.dhikrs.collectAsState()
    val query by appViewModel.query.collectAsState()

    var categoryFilter by remember { mutableStateOf("all") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<Dhikr?>(null) }
    var editor by remember { mutableStateOf<Dhikr?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<Dhikr?>(null) }

    val categories = remember(dhikrs) { SeedContent.categories }
    val filtered = dhikrs.filter { d ->
        (categoryFilter == "all" || d.categoryId == categoryFilter) &&
            (!favoritesOnly || d.isFavorite) &&
            (query.isBlank() ||
                d.arabic.contains(query, true) ||
                d.translationFa.contains(query, true) ||
                d.meaningEn.contains(query, true) ||
                d.transliteration.contains(query, true))
    }

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            with(Atmosphere) {
                drawSky()
                drawStars(count = 36)
                drawVignette()
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Spacing.lg),
        ) {
            Spacer(Modifier.height(Spacing.sm))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    strings.libraryTitle,
                    color = surfaces.accentBright,
                    fontFamily = SukoonType.Display,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 28.sp,
                    modifier = Modifier.weight(1f),
                )
                PrimaryButton(strings.addCustom, onClick = {
                    editor = null
                    editorOpen = true
                })
            }

            Spacer(Modifier.height(Spacing.md))

            // Search field
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Radius.sm))
                    .background(surfaces.raised)
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            ) {
                if (query.isEmpty()) {
                    Text(
                        strings.searchHint,
                        color = surfaces.textFaint,
                        fontFamily = SukoonType.Body,
                        fontSize = 14.sp,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = appViewModel::setQuery,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = surfaces.accentBright,
                        fontFamily = SukoonType.Body,
                        fontSize = 14.sp,
                    ),
                    cursorBrush = SolidColor(surfaces.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(Spacing.md))

            // Category chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                item {
                    Chip(strings.categoryAll, selected = categoryFilter == "all") { categoryFilter = "all" }
                }
                item {
                    Chip(strings.favorites, selected = favoritesOnly) { favoritesOnly = !favoritesOnly }
                }
                items(categories) { c ->
                    Chip(
                        if (strings.languageCode == "fa") c.titleFa else c.titleEn,
                        selected = categoryFilter == c.id,
                    ) {
                        categoryFilter = if (categoryFilter == c.id) "all" else c.id
                    }
                }
            }

            Spacer(Modifier.height(Spacing.lg))

            if (filtered.isEmpty()) {
                EmptyState(if (query.isBlank()) strings.emptyLibrary else strings.emptySearch)
            }

            filtered.forEach { d ->
                DhikrCard(
                    dhikr = d,
                    onClick = { detail = d },
                    onFavorite = { appViewModel.toggleFavorite(d) },
                )
                Spacer(Modifier.height(Spacing.sm))
            }

            Spacer(Modifier.height(Spacing.xxl))
        }
    }

    detail?.let { d ->
        DhikrDetailDialog(
            dhikr = d,
            onClose = { detail = null },
            onCount = {
                detail = null
                onOpenTasbih(d)
            },
            onEdit = if (!d.isBuiltIn) {
                {
                    detail = null
                    editor = d
                    editorOpen = true
                }
            } else null,
            onDelete = if (!d.isBuiltIn) {
                {
                    detail = null
                    deleteCandidate = d
                }
            } else null,
        )
    }

    if (editorOpen) {
        DhikrEditorDialog(
            existing = editor,
            onClose = { editorOpen = false },
            onSave = { title, arabic, translit, fa, en, cat, count ->
                appViewModel.saveCustom(editor?.id, title, arabic, translit, fa, en, cat, count)
                editorOpen = false
            },
        )
    }

    deleteCandidate?.let { d ->
        ConfirmDialog(
            title = strings.deleteDhikrTitle,
            body = strings.deleteDhikrBody,
            confirmText = strings.delete,
            cancelText = strings.cancel,
            onConfirm = { appViewModel.deleteCustom(d.id) },
            onDismiss = { deleteCandidate = null },
        )
    }
}

@Composable
private fun DhikrCard(
    dhikr: Dhikr,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
) {
    val strings = LocalSukoonStrings.current
    val surfaces = LocalSukoonSurfaces.current
    SukoonCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        dhikr.arabic,
                        color = surfaces.accentBright,
                        fontFamily = SukoonType.Arabic,
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!dhikr.isBuiltIn) {
                        Spacer(Modifier.width(Spacing.sm))
                        Text(
                            strings.customBadge,
                            color = surfaces.copper,
                            fontFamily = SukoonType.Body,
                            fontSize = 10.sp,
                        )
                    }
                }
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    dhikr.translationFa,
                    color = surfaces.textMuted,
                    fontFamily = SukoonType.Body,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    dhikr.recommendedCount?.let { "${strings.recommendedCount}: $it" }
                        ?: strings.noCount,
                    color = surfaces.textFaint,
                    fontFamily = SukoonType.Body,
                    fontSize = 11.sp,
                )
            }
            Spacer(Modifier.width(Spacing.md))
            Box(
                Modifier
                    .clip(RoundedCornerShape(Radius.pill))
                    .background(
                        if (dhikr.isFavorite) surfaces.accent.copy(alpha = 0.2f)
                        else surfaces.raised
                    )
                    .clickable(onClick = onFavorite)
                    .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            ) {
                Text(
                    if (dhikr.isFavorite) "★" else "☆",
                    color = if (dhikr.isFavorite) surfaces.accentBright else surfaces.textFaint,
                    fontSize = 16.sp,
                )
            }
        }
    }
}

@Composable
private fun DhikrDetailDialog(
    dhikr: Dhikr,
    onClose: () -> Unit,
    onCount: () -> Unit,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    val strings = LocalSukoonStrings.current
    val surfaces = LocalSukoonSurfaces.current
    Dialog(onDismissRequest = onClose) {
        SukoonCard {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    dhikr.arabic,
                    color = surfaces.accentBright,
                    fontFamily = SukoonType.Arabic,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    lineHeight = 48.sp,
                )
                Spacer(Modifier.height(Spacing.md))
                if (dhikr.transliteration.isNotBlank()) {
                    Text(
                        dhikr.transliteration,
                        color = surfaces.copper,
                        fontFamily = SukoonType.Body,
                        fontSize = 13.sp,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    )
                }
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    dhikr.translationFa,
                    color = surfaces.accentBright,
                    fontFamily = SukoonType.Body,
                    fontSize = 15.sp,
                    lineHeight = 24.sp,
                )
                if (dhikr.meaningEn.isNotBlank()) {
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        dhikr.meaningEn,
                        color = surfaces.textMuted,
                        fontFamily = SukoonType.Body,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                    )
                }
                Spacer(Modifier.height(Spacing.md))
                Text(
                    "${strings.recommendedCount}: " + (dhikr.recommendedCount?.toString() ?: strings.noCount),
                    color = surfaces.textMuted,
                    fontFamily = SukoonType.Body,
                    fontSize = 12.sp,
                )
                if (dhikr.sourceNoteEn.isNotBlank() || dhikr.sourceNoteFa.isNotBlank()) {
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        strings.source,
                        color = surfaces.textFaint,
                        fontFamily = SukoonType.Body,
                        fontSize = 11.sp,
                    )
                    Text(
                        if (strings.languageCode == "fa" && dhikr.sourceNoteFa.isNotBlank())
                            dhikr.sourceNoteFa else dhikr.sourceNoteEn,
                        color = surfaces.textMuted,
                        fontFamily = SukoonType.Body,
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                    )
                }
                Spacer(Modifier.height(Spacing.xl))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    PrimaryButton(strings.startCounting, modifier = Modifier.weight(1f), onClick = onCount)
                    if (onEdit != null) {
                        GhostButton(strings.edit, onClick = onEdit)
                    }
                    if (onDelete != null) {
                        GhostButton(strings.delete, tint = surfaces.danger, onClick = onDelete)
                    }
                }
                Spacer(Modifier.height(Spacing.sm))
                GhostButton(strings.close, modifier = Modifier.fillMaxWidth(), onClick = onClose)
            }
        }
    }
}

@Composable
private fun DhikrEditorDialog(
    existing: Dhikr?,
    onClose: () -> Unit,
    onSave: (title: String, arabic: String, translit: String, fa: String, en: String, cat: String, count: Int?) -> Unit,
) {
    val strings = LocalSukoonStrings.current
    val surfaces = LocalSukoonSurfaces.current

    var title by remember { mutableStateOf(existing?.translationFa ?: "") }
    var arabic by remember { mutableStateOf(existing?.arabic ?: "") }
    var translit by remember { mutableStateOf(existing?.transliteration ?: "") }
    var fa by remember { mutableStateOf(existing?.translationFa ?: "") }
    var en by remember { mutableStateOf(existing?.meaningEn ?: "") }
    var count by remember { mutableStateOf(existing?.recommendedCount?.toString() ?: "") }
    var cat by remember { mutableStateOf(existing?.categoryId ?: SeedContent.CAT_TASBIH) }
    var showError by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onClose) {
        SukoonCard {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    if (existing == null) strings.addCustom else strings.edit,
                    color = surfaces.accentBright,
                    fontFamily = SukoonType.Body,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                )
                Spacer(Modifier.height(Spacing.lg))

                EditorField(strings.arabicField, arabic, { arabic = it }, showError && arabic.isBlank(), isArabic = true)
                EditorField(strings.titleField, title, { title = it }, false)
                EditorField(strings.transliteration, translit, { translit = it }, false)
                EditorField(strings.translation, fa, { fa = it }, false)
                EditorField(strings.meaning, en, { en = it }, false)
                EditorField(strings.recommendedCount, count, { count = it }, false, numeric = true)

                Spacer(Modifier.height(Spacing.sm))
                Text(strings.source, color = surfaces.textFaint, fontFamily = SukoonType.Body, fontSize = 11.sp)
                Spacer(Modifier.height(Spacing.xs))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    items(SeedContent.categories) { c ->
                        Chip(
                            if (strings.languageCode == "fa") c.titleFa else c.titleEn,
                            selected = cat == c.id,
                        ) { cat = c.id }
                    }
                }

                Spacer(Modifier.height(Spacing.xl))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    GhostButton(strings.cancel, onClick = onClose)
                    PrimaryButton(strings.save, onClick = {
                        if (arabic.isBlank()) {
                            showError = true
                        } else {
                            onSave(
                                title.ifBlank { fa.ifBlank { arabic } },
                                arabic, translit, fa, en, cat,
                                count.toIntOrNull()?.takeIf { it > 0 },
                            )
                        }
                    })
                }
            }
        }
    }
}

@Composable
private fun EditorField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    error: Boolean,
    isArabic: Boolean = false,
    numeric: Boolean = false,
) {
    val surfaces = LocalSukoonSurfaces.current
    val strings = LocalSukoonStrings.current
    Column {
        Text(
            label,
            color = if (error) surfaces.danger else surfaces.textFaint,
            fontFamily = SukoonType.Body,
            fontSize = 11.sp,
        )
        Spacer(Modifier.height(Spacing.xs))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.sm))
                .background(surfaces.raised)
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        ) {
            BasicTextField(
                value = value,
                onValueChange = { if (!numeric || it.all { c -> c.isDigit() }) onChange(it) },
                singleLine = true,
                textStyle = TextStyle(
                    color = surfaces.accentBright,
                    fontFamily = if (isArabic) SukoonType.Arabic else SukoonType.Body,
                    fontSize = if (isArabic) 20.sp else 14.sp,
                ),
                cursorBrush = SolidColor(surfaces.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (error) {
            Text(strings.requiredField, color = surfaces.danger, fontSize = 10.sp)
        }
        Spacer(Modifier.height(Spacing.sm))
    }
}
