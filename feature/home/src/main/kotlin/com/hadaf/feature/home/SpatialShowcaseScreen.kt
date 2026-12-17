package com.hadaf.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.components.DeckCaption
import com.hadaf.core.designsystem.components.HoloOrbCaption
import com.hadaf.core.designsystem.components.HoloOrbDeck
import com.hadaf.core.designsystem.components.SpatialDeck3D
import com.hadaf.core.designsystem.components.SpatialTiltCard
import com.hadaf.core.designsystem.motion.MotionBudget
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusMotion
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.math.SpatialStage3D
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId

/**
 * The stage: a screen whose entire job is to show what this interface can do with depth.
 *
 * Three things are on it, and they are in order of how much they claim:
 *
 * 1. **The orb** — one number, as a surface rather than a bar. It is a *demonstration* value and the
 *    screen says so on the face of it, because a composite index painted at 68% without a source is
 *    exactly the kind of confident lie this project refuses to tell.
 * 2. **The deck** — the five laboratories as cards on an arc. Each card's row count is derived from
 *    [ExerciseId.byLaboratory], so the deck cannot drift away from what the app actually contains.
 * 3. **The transition table** — the three ways a card can change position, and the distance at which
 *    each one is correct. The rows are *computed* by [SpatialStage3D.focusTravel] rather than written
 *    by hand; if the geometry changes, the table changes with it.
 *
 * And at the bottom, boxed: what this screen is not. The box exists so that a screenshot of the stage
 * cannot be passed off as a screenshot of a result.
 */
@Composable
fun SpatialShowcaseScreen(
    onBack: () -> Unit,
    onOpenLaboratory: (LaboratoryId) -> Unit
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val budget = MotionBudget.current(measurementRunning = false)
    val labs = LaboratoryId.entries
    var focus by remember { mutableIntStateOf(0) }

    // The stage runs itself, which is the point of a stage — but only while the person is not driving.
    // Any touch hands control back, and nothing advances at all when MotionBudget has turned ambient
    // motion off. Apple's HIG is right that a carousel which keeps moving while you read is hostile;
    // it is not hostile when the thing on screen is a demonstration of motion and stops the instant
    // you touch it.
    var touring by remember { mutableStateOf(true) }
    LaunchedEffect(touring, budget.ambientAllowed, focus) {
        if (!touring || !budget.ambientAllowed || labs.isEmpty()) return@LaunchedEffect
        delay(AUTO_TOUR_DWELL_MS)
        focus = (focus + 1) % labs.size
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(colors.canvasPrimary, colors.surfaceRecessed, colors.canvasPrimary)
                )
            ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceMatte)
                        .border(1.dp, colors.metallicBorder, RoundedCornerShape(12.dp))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Text("‹", style = NexusTheme.typography.titleLarge, color = colors.inkPrimary)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (lang == AppLanguage.FA) "صحنه" else "THE STAGE",
                        style = NexusTheme.typography.titleLarge,
                        color = colors.inkPrimary
                    )
                    DeckCaption(
                        if (lang == AppLanguage.FA) {
                            "عمق، حرکت و سکون — همه از یک منبع"
                        } else {
                            "Depth, motion and rest — all from one source"
                        }
                    )
                }
                TourChip(
                    touring = touring && budget.ambientAllowed,
                    enabled = budget.ambientAllowed,
                    onToggle = { touring = !touring }
                )
            }
        }

        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                HoloOrbDeck(
                    value01 = DEMO_READINESS,
                    label = BilingualText("آمادگی ترکیبی", "COMPOSITE READINESS"),
                    sublabel = BilingualText("نمایشی", "DEMONSTRATION"),
                    accentColor = colors.prestigeGold
                )
                Spacer(Modifier.height(6.dp))
                HoloOrbCaption(sessions = DEMO_SESSIONS, lang = lang, demonstration = true)
            }
        }

        item {
            Column {
                DeckCaption(
                    if (lang == AppLanguage.FA) {
                        "پنج آزمایشگاه — بکشید، ← → را بزنید، یا روی کارت بزنید"
                    } else {
                        "Five laboratories — drag, press ← →, or tap a card"
                    }
                )
                Spacer(Modifier.height(8.dp))
                SpatialDeck3D(
                    items = labs,
                    focusIndex = focus,
                    onFocusChange = {
                        // A hand on the deck is a decision; the tour yields to it.
                        touring = false
                        focus = it
                    },
                    accentColor = colors.prestigeGold,
                    cardHeight = 196.dp,
                    // Enter (or a D-pad centre press) opens the focused laboratory, so the deck is
                    // usable with a keyboard and with a TV remote — not only with a thumb.
                    onActivate = { index -> labs.getOrNull(index)?.let(onOpenLaboratory) },
                    card = { index, lab, focusWeight ->
                        LabStageCard(
                            lab = lab,
                            focused = focusWeight > 0.55f,
                            accent = Color(lab.primaryAccentHex),
                            lang = lang,
                            index = index,
                            onOpen = { onOpenLaboratory(lab) }
                        )
                    }
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DeckCaption(
                    if (lang == AppLanguage.FA) {
                        "جدول گذار — فاصله تعیین می‌کند، نه سلیقه"
                    } else {
                        "Transition table — distance decides, not taste"
                    }
                )
                TransitionRow(
                    family = SpatialStage3D.focusTravel(2, 3),
                    title = BilingualText("یک خانه", "One step"),
                    body = BilingualText(
                        "کارت همسایه به مرکز می‌لغزد؛ هر دو دیده می‌شوند.",
                        "The neighbouring card slides to the centre; both stay visible."
                    ),
                    accent = colors.luminousHighlight
                )
                TransitionRow(
                    family = SpatialStage3D.focusTravel(2, 4),
                    title = BilingualText("دو خانه", "Two steps"),
                    body = BilingualText(
                        "مرکز عوض می‌شود، پس دوربین نزدیک می‌شود: کارت بزرگ‌تر می‌شود و کارت‌های میانی کنار می‌روند.",
                        "The centre changes, so the camera dollies: the card grows and the cards between step aside."
                    ),
                    accent = colors.prestigeGold
                )
                TransitionRow(
                    family = SpatialStage3D.focusTravel(0, labs.lastIndex),
                    title = BilingualText("دور", "Far"),
                    body = BilingualText(
                        "هیچ کارتی آن مسیر را روی صفحه طی نمی‌کند؛ صفحه محو می‌شود و بعد پر می‌شود.",
                        "No card travels that far on screen; the surface fades out and fades back."
                    ),
                    accent = colors.inkMuted
                )
                if (!budget.ambientAllowed) {
                    DeckCaption(
                        if (lang == AppLanguage.FA) {
                            "حرکت محیطی خاموش است (کاهش حرکت یا باتری)؛ کره در زاویهٔ ثابت می‌ماند."
                        } else {
                            "Ambient motion is off (reduced motion or battery); the globe holds a fixed angle."
                        }
                    )
                }
            }
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceRecessed)
                    .border(1.dp, colors.metallicBorder, RoundedCornerShape(14.dp))
                    .padding(14.dp)
            ) {
                Text(
                    text = if (lang == AppLanguage.FA) {
                        "§ این صفحه یک نمایش است، نه یک سنجش: عدد کره و تعداد جلسه‌های آن نمایشی‌اند، " +
                            "و کارت‌ها فقط ساختار برنامه را نشان می‌دهند. هیچ نتیجه‌ای در این صفحه اندازه‌گیری نشده است."
                    } else {
                        "§ This screen is a demonstration, not an assessment: the orb's value and its session " +
                            "count are illustrative, and the cards only show how the programme is organised. " +
                            "Nothing here is a measured result."
                    },
                    style = NexusTheme.typography.technicalMetadata,
                    color = colors.inkMuted
                )
            }
        }
    }
}

@Composable
private fun LabStageCard(
    lab: LaboratoryId,
    focused: Boolean,
    accent: Color,
    lang: AppLanguage,
    index: Int,
    onOpen: () -> Unit
) {
    val colors = NexusTheme.colors
    val protocols = remember(lab) { ExerciseId.byLaboratory(lab).size }
    SpatialTiltCard(modifier = Modifier.fillMaxSize(), accentColor = accent) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surfaceElevated)
                .border(
                    width = if (focused) 1.dp else 1.dp,
                    color = if (focused) accent.copy(alpha = 0.85f) else colors.metallicBorder,
                    shape = RoundedCornerShape(20.dp)
                )
                .clickable(onClick = onOpen)
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = NexusFormat.digits("%02d".format(index + 1), lang),
                    style = NexusTheme.typography.metricTabularSmall,
                    color = accent.copy(alpha = 0.9f)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = lab.title.resolve(lang),
                        style = NexusTheme.typography.titleMedium,
                        color = colors.inkPrimary
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = lab.subtitle.resolve(lang),
                        style = NexusTheme.typography.technicalMetadata,
                        color = colors.inkMuted,
                        maxLines = 2
                    )
                }
            }
            Column {
                // A decorative depth bar rather than a fake metric: it says "this is the near card".
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent.copy(alpha = if (focused) 0.9f else 0.28f))
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (lang == AppLanguage.FA) {
                        "${NexusFormat.int(protocols, lang)} پروتکل · ${lab.code}"
                    } else {
                        "${NexusFormat.int(protocols, lang)} protocols · ${lab.code}"
                    },
                    style = NexusTheme.typography.technicalMetadata,
                    color = colors.inkSecondary
                )
            }
        }
    }
}

@Composable
private fun TransitionRow(
    family: SpatialStage3D.Travel,
    title: BilingualText,
    body: BilingualText,
    accent: Color
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceMatte)
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        // The family name is text, never a colour: colour here is a hint, the word is the label.
        Text(
            text = family.family.name,
            style = NexusTheme.typography.metricTabularSmall,
            color = accent
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title.resolve(lang), style = NexusTheme.typography.captionLabel, color = colors.inkPrimary)
            Spacer(Modifier.height(2.dp))
            Text(body.resolve(lang), style = NexusTheme.typography.technicalMetadata, color = colors.inkMuted)
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (lang == AppLanguage.FA) {
                    "${NexusFormat.int(durationMsFor(family.family), lang)} میلی‌ثانیه · ${NexusFormat.int(family.cards, lang)} خانه فاصله"
                } else {
                    "${NexusFormat.int(durationMsFor(family.family), lang)} ms · ${NexusFormat.int(family.cards, lang)} cards of distance"
                },
                style = NexusTheme.typography.technicalMetadata,
                color = colors.inkSecondary,
                textAlign = TextAlign.Start
            )
        }
    }
}

/**
 * How long each family is allowed to take.
 *
 * Read from the theme's own motion tokens rather than from a freshly invented table: if the motion
 * system is retuned, this screen retunes with it and cannot advertise a duration the app no longer
 * uses.
 */
private fun durationMsFor(family: SpatialStage3D.TravelFamily): Int = when (family) {
    SpatialStage3D.TravelFamily.NONE -> NexusMotion.instant
    SpatialStage3D.TravelFamily.SLIDE -> NexusMotion.small
    SpatialStage3D.TravelFamily.DOLLY -> NexusMotion.medium
    SpatialStage3D.TravelFamily.FADE -> NexusMotion.large
}

@Composable
private fun TourChip(touring: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val label = when {
        !enabled -> if (lang == AppLanguage.FA) "خودکار خاموش" else "AUTO OFF"
        touring -> if (lang == AppLanguage.FA) "توقف" else "PAUSE"
        else -> if (lang == AppLanguage.FA) "پخش" else "PLAY"
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (touring) colors.luminousHighlight.copy(alpha = 0.16f) else colors.surfaceMatte)
            .border(1.dp, if (touring) colors.luminousHighlight else colors.metallicBorder, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = NexusTheme.typography.technicalMetadata,
            color = if (enabled) (if (touring) colors.luminousHighlight else colors.inkSecondary) else colors.inkMuted
        )
    }
}

/** Demonstration values, named so that no reader can mistake them for a result. */
private const val DEMO_READINESS = 0.68f
private const val DEMO_SESSIONS = 12

/**
 * How long the stage dwells on a card before moving on.
 *
 * 3.6 s is deliberately above Nielsen's 1–2 s "attention" band and well below the point where a
 * moving carousel becomes something to fight: long enough to read a card's label, short enough that
 * the screen does not look frozen. It is also not a period anyone could mistake for a measurement —
 * nothing is being timed here, and the deck says so.
 */
private const val AUTO_TOUR_DWELL_MS = 3_600L
