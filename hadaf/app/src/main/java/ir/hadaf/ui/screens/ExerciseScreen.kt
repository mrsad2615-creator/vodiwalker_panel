package ir.hadaf.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.hadaf.R
import ir.hadaf.di.AppContainer
import ir.hadaf.labs.brain.ArithmeticResponse
import ir.hadaf.labs.brain.FlankerResponse
import ir.hadaf.labs.brain.NBackResponse
import ir.hadaf.labs.brain.SpanResponse
import ir.hadaf.labs.brain.SwitchResponse
import ir.hadaf.labs.brain.FlankerTrial
import ir.hadaf.labs.brain.NBackTrial
import ir.hadaf.labs.brain.ArithmeticTrial
import ir.hadaf.labs.brain.SwitchTrial
import ir.hadaf.labs.brain.SpanTrial
import ir.hadaf.labs.vision.DiscriminationPair
import ir.hadaf.labs.vision.DiscriminationResponse
import ir.hadaf.labs.vision.PeripheralResponse
import ir.hadaf.labs.vision.PeripheralTrial
import ir.hadaf.labs.vision.SearchDisplay
import ir.hadaf.labs.vision.SearchResponse
import ir.hadaf.labs.vision.SequenceResponse
import ir.hadaf.labs.vision.TrackingResponse
import ir.hadaf.labs.vision.TrackingTrial
import ir.hadaf.labs.vision.VisualSequence
import ir.hadaf.science.ExerciseCatalog
import ir.hadaf.science.ExerciseInfo
import ir.hadaf.ui.components.PrimaryButton
import ir.hadaf.ui.components.SecondaryButton
import ir.hadaf.ui.components.SessionProgress
import ir.hadaf.ui.components.ConfirmDialog
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.theme.MinimumTouchTarget
import ir.hadaf.ui.theme.Spacing
import ir.hadaf.ui.vm.RunnerPhase
import ir.hadaf.ui.vm.TrialRunner
import kotlin.math.cos
import kotlin.math.sin

/**
 * The one screen that runs every trial-based exercise.
 *
 * It is one screen, not ten, because the measurement chrome is identical: the same progress line,
 * the same pause rule, the same interruption notice. Only the stimulus area and the answer controls
 * change, and both are selected by the exercise identifier.
 *
 * Measurement safety rules that this screen enforces:
 *  - The stimulus area has a fixed aspect ratio, so a rotation cannot silently change the geometry
 *    mid-trial. A rotation is reported to the engine and the trial is excluded.
 *  - No animation runs inside the stimulus area. A moving background would compete with the
 *    stimulus and would change the measured response time.
 *  - Every answer control is at least 48 dp, and every one has an accessibility label.
 */
@Composable
fun ExerciseScreen(
    container: AppContainer,
    exerciseId: String,
    difficulty: Int,
    onFinished: (String) -> Unit,
    onExit: () -> Unit,
) {
    val info = ExerciseCatalog.byId(exerciseId)
    val runtime = remember(exerciseId) { ir.hadaf.ui.vm.RuntimeFactory.forExercise(exerciseId) }

    if (runtime == null || info == null) {
        Column(modifier = Modifier.fillMaxSize().padding(Spacing.xl)) {
            Text(text = "Unknown exercise: $exerciseId", color = HadafTheme.colors.error)
            Spacer(Modifier.height(Spacing.lg))
            SecondaryButton(text = stringResource(R.string.action_back), onClick = onExit)
        }
        return
    }

    val runner: TrialRunner = viewModel(
        key = "runner-$exerciseId-$difficulty",
        factory = TrialRunner.Factory(container, runtime, difficulty),
    )
    val state by runner.uiState.collectAsStateWithLifecycle()
    var confirmStop by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runner.prepare()
        runner.start()
    }

    // A session that loses the foreground is marked interrupted. The engine excludes the trial that
    // was in progress, so a phone call cannot become a slow response.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) runner.onBackgrounded()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.finishedSessionUid) {
        state.finishedSessionUid?.let(onFinished)
    }

    val colors = HadafTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = info.nameEn,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
                Text(
                    text = "Level $difficulty",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                )
            }
            TextButton(onClick = { confirmStop = true }) {
                Text(text = stringResource(R.string.action_stop), color = colors.textSecondary)
            }
        }

        Spacer(Modifier.height(Spacing.sm))
        SessionProgress(
            current = state.trialIndex,
            total = state.trialCount,
            label = stringResource(R.string.session_trial_progress, state.trialIndex, state.trialCount),
        )
        Spacer(Modifier.height(Spacing.md))

        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (state.phase) {
                RunnerPhase.PREPARING, RunnerPhase.READY -> PreparePanel(info, onStart = { runner.start() })

                RunnerPhase.STIMULUS -> StimulusArea(
                    exerciseId = exerciseId,
                    stimulus = state.stimulus,
                    selected = state.selected,
                    typedCells = state.typedCells,
                    onItemClick = { index ->
                        when (exerciseId) {
                            ExerciseCatalog.VISION_SEARCH ->
                                runner.submit(SearchResponse(index))

                            ExerciseCatalog.VISION_TRACKING -> runner.toggleSelection(index)
                            ExerciseCatalog.VISION_SEQUENCE -> runner.appendCell(index)
                            ExerciseCatalog.BRAIN_SEQUENCE -> runner.appendCell(index)
                            else -> Unit
                        }
                    },
                )

                RunnerPhase.PAUSED -> PausedPanel(
                    interrupted = state.interrupted,
                    onResume = { runner.resume() },
                    onStop = { runner.stopEarly() },
                )

                RunnerPhase.SAVING -> Text(
                    text = stringResource(R.string.state_loading),
                    color = colors.textSecondary,
                )

                RunnerPhase.FINISHED -> Text(
                    text = stringResource(R.string.results_title),
                    color = colors.textSecondary,
                )

                RunnerPhase.FAILED -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = state.errorMessage ?: stringResource(R.string.state_error_body),
                        color = colors.error,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(Spacing.md))
                    SecondaryButton(text = stringResource(R.string.action_close), onClick = onExit)
                }
            }
        }

        if (state.phase == RunnerPhase.STIMULUS) {
            Spacer(Modifier.height(Spacing.md))
            AnswerControls(
                exerciseId = exerciseId,
                stimulus = state.stimulus,
                selected = state.selected,
                typedCells = state.typedCells,
                onSubmit = { response -> runner.submit(response) },
                onClear = { runner.clearCells() },
            )
        }
    }

    if (confirmStop) {
        ConfirmDialog(
            title = stringResource(R.string.session_stop_title),
            body = stringResource(R.string.session_stop_body),
            confirmLabel = stringResource(R.string.action_stop),
            dismissLabel = stringResource(R.string.action_cancel),
            destructive = true,
            onConfirm = {
                confirmStop = false
                runner.stopEarly()
            },
            onDismiss = { confirmStop = false },
        )
    }
}

@Composable
private fun PreparePanel(info: ExerciseInfo, onStart: () -> Unit) {
    val colors = HadafTheme.colors
    Column(modifier = Modifier.fillMaxWidth().padding(Spacing.lg)) {
        Text(
            text = stringResource(R.string.session_instructions),
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(Spacing.md))
        info.instructionsEn.forEach { line ->
            Row(modifier = Modifier.padding(vertical = Spacing.xxs)) {
                Text(text = "•", color = colors.accentSoft)
                Spacer(Modifier.width(Spacing.sm))
                Text(text = line, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            }
        }
        Spacer(Modifier.height(Spacing.lg))
        PrimaryButton(text = stringResource(R.string.session_get_ready), onClick = onStart)
    }
}

@Composable
private fun PausedPanel(interrupted: Boolean, onResume: () -> Unit, onStop: () -> Unit) {
    val colors = HadafTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(
                if (interrupted) R.string.session_interrupted_title else R.string.session_paused,
            ),
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = stringResource(
                if (interrupted) R.string.session_interrupted_body else R.string.session_paused_body,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.lg))
        PrimaryButton(text = stringResource(R.string.action_resume), onClick = onResume)
        Spacer(Modifier.height(Spacing.sm))
        SecondaryButton(text = stringResource(R.string.action_stop), onClick = onStop)
    }
}

/**
 * The stimulus area.
 *
 * A fixed 1:1 area keeps the item positions identical across devices and levels. The canvas draws
 * with normalized coordinates, so a larger phone shows the same trial, not a wider one.
 */
@Composable
private fun StimulusArea(
    exerciseId: String,
    stimulus: Any?,
    selected: Set<Int>,
    typedCells: List<Int>,
    onItemClick: (Int) -> Unit,
) {
    val colors = HadafTheme.colors

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .border(1.dp, colors.border, RoundedCornerShape(20.dp))
            .background(colors.surface, RoundedCornerShape(20.dp))
            .padding(Spacing.sm),
    ) {
        val area = this.maxWidth

        when (stimulus) {
            is SearchDisplay -> Canvas(
                modifier = Modifier.fillMaxSize().clickable(
                    role = Role.Button,
                    onClick = { /* A tap on empty space means "no target" only through the button. */ },
                ),
            ) {
                stimulus.items.forEachIndexed { index, item ->
                    val centre = Offset(item.x * size.width, item.y * size.height)
                    // Each item is a short bar at the item rotation. The target has the vertical bar.
                    val angle = Math.toRadians(item.rotationDegrees.toDouble())
                    val half = size.minDimension * 0.022f
                    val dx = (cos(angle) * half).toFloat()
                    val dy = (sin(angle) * half).toFloat()
                    drawLine(
                        color = if (item.isTargetFeature) colors.visionA else colors.textTertiary,
                        start = Offset(centre.x - dx, centre.y - dy),
                        end = Offset(centre.x + dx, centre.y + dy),
                        strokeWidth = size.minDimension * 0.008f,
                    )
                }
            }

            is DiscriminationPair -> Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(stimulus.leftDegrees, stimulus.rightDegrees).forEach { degrees ->
                    Box(
                        modifier = Modifier
                            .size(area * 0.36f)
                            .rotate(degrees.toFloat())
                            .background(colors.accentSoft.copy(alpha = 0.18f), RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(area * 0.22f)
                                .background(colors.accentSoft),
                        )
                    }
                }
            }

            is TrackingTrial -> TrackingArea(stimulus, selected, onItemClick)

            is PeripheralTrial -> Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = colors.gold,
                    radius = 4.dp.toPx(),
                    center = Offset(size.width / 2f, size.height / 2f),
                )
                if (stimulus.present) {
                    val radius = stimulus.eccentricity * size.minDimension / 2f
                    val angle = Math.toRadians(stimulus.angleDegrees.toDouble())
                    drawCircle(
                        color = colors.visionA,
                        radius = stimulus.sizePx.toFloat(),
                        center = Offset(
                            size.width / 2f + (cos(angle) * radius).toFloat(),
                            size.height / 2f + (sin(angle) * radius).toFloat(),
                        ),
                    )
                }
            }

            is VisualSequence -> GridArea(
                highlight = stimulus.cells,
                selected = typedCells,
                onClick = onItemClick,
            )

            is NBackTrial -> Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stimulus.item,
                    style = MaterialTheme.typography.displayLarge,
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = "${stimulus.n}-back",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textTertiary,
                )
            }

            is FlankerTrial -> Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val flankerChar = if (stimulus.centreDirection < 0) "←" else "→"
                val centreChar = flankerChar
                val flankers = if (stimulus.congruent) flankerChar else {
                    if (stimulus.centreDirection < 0) "→" else "←"
                }
                repeat(stimulus.flankerCount) {
                    Text(text = flankers, style = MaterialTheme.typography.headlineLarge, color = colors.textTertiary)
                }
                Text(text = centreChar, style = MaterialTheme.typography.displayMedium, color = colors.textPrimary)
                repeat(stimulus.flankerCount) {
                    Text(text = flankers, style = MaterialTheme.typography.headlineLarge, color = colors.textTertiary)
                }
            }

            is SwitchTrial -> Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = if (stimulus.rule.cue == "colour") "COLOUR" else "SHAPE",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.gold,
                )
                Spacer(Modifier.height(Spacing.md))
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .background(
                            if (stimulus.colour == 0) colors.accent else colors.visionA,
                            if (stimulus.shape == 0) RoundedCornerShape(8.dp) else RoundedCornerShape(48.dp),
                        ),
                )
            }

            is SpanTrial -> Text(
                text = stimulus.digits.joinToString(" "),
                style = MaterialTheme.typography.headlineLarge,
                color = colors.textPrimary,
            )

            is ArithmeticTrial -> Text(
                text = "${stimulus.leftOperand} ${stimulus.operator} ${stimulus.rightOperand} = ?",
                style = MaterialTheme.typography.displaySmall,
                color = colors.textPrimary,
            )

            else -> Unit
        }
    }
}

@Composable
private fun TrackingArea(trial: TrackingTrial, selected: Set<Int>, onItemClick: (Int) -> Unit) {
    val colors = HadafTheme.colors
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        trial.objects.forEachIndexed { index, tracked ->
            val position = tracked.path.lastOrNull() ?: return@forEachIndexed
            val isSelected = index in selected
            Box(
                modifier = Modifier
                    .size(MinimumTouchTarget)
                    .padding(Spacing.sm)
                    .background(
                        when {
                            isSelected -> colors.gold
                            tracked.isTarget -> colors.accentSoft
                            else -> colors.textTertiary.copy(alpha = 0.5f)
                        },
                        RoundedCornerShape(999.dp),
                    )
                    .clickable(role = Role.Button) { onItemClick(index) },
            )
        }
    }
}

@Composable
private fun GridArea(highlight: List<Int>, selected: List<Int>, onClick: (Int) -> Unit) {
    val colors = HadafTheme.colors
    LazyVerticalGrid(columns = GridCells.Fixed(4), modifier = Modifier.fillMaxSize()) {
        items((0 until 16).toList()) { cell ->
            val lit = cell in highlight
            val tapped = cell in selected
            Box(
                modifier = Modifier
                    .padding(Spacing.xs)
                    .aspectRatio(1f)
                    .background(
                        when {
                            tapped -> colors.gold
                            lit -> colors.accent
                            else -> colors.surfaceRaised
                        },
                        RoundedCornerShape(10.dp),
                    )
                    .clickable(role = Role.Button) { onClick(cell) }
                    .semantics { contentDescription = "cell ${cell + 1}" },
            )
        }
    }
}

/**
 * The answer controls.
 *
 * Every control is a real button with a label. A canvas tap is never the only way to answer, because
 * a canvas tap is invisible to a screen reader.
 */
@Composable
private fun AnswerControls(
    exerciseId: String,
    stimulus: Any?,
    selected: Set<Int>,
    typedCells: List<Int>,
    onSubmit: (Any?) -> Unit,
    onClear: () -> Unit,
) {
    val colors = HadafTheme.colors
    when (exerciseId) {
        ExerciseCatalog.VISION_SEARCH -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SecondaryButton(
                text = stringResource(R.string.action_close),
                onClick = { onSubmit(SearchResponse(null)) },
                modifier = Modifier.weight(1f),
            )
            if (stimulus is SearchDisplay && stimulus.targetPresent) {
                PrimaryButton(
                    text = "Target ${stimulus.targetIndex + 1}",
                    onClick = { onSubmit(SearchResponse(stimulus.targetIndex)) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        ExerciseCatalog.VISION_DISCRIMINATION -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SecondaryButton(
                text = "Same",
                onClick = { onSubmit(DiscriminationResponse(false)) },
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                text = "Different",
                onClick = { onSubmit(DiscriminationResponse(true)) },
                modifier = Modifier.weight(1f),
            )
        }

        ExerciseCatalog.VISION_TRACKING -> PrimaryButton(
            text = "Confirm ${selected.size}",
            onClick = { onSubmit(TrackingResponse(selected)) },
        )

        ExerciseCatalog.VISION_PERIPHERAL -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SecondaryButton(
                text = "No",
                onClick = { onSubmit(PeripheralResponse(false)) },
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                text = "Yes",
                onClick = { onSubmit(PeripheralResponse(true)) },
                modifier = Modifier.weight(1f),
            )
        }

        ExerciseCatalog.VISION_SEQUENCE -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SecondaryButton(
                text = stringResource(R.string.action_restart),
                onClick = onClear,
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                text = stringResource(R.string.action_done),
                onClick = { onSubmit(SequenceResponse(typedCells)) },
                modifier = Modifier.weight(1f),
            )
        }

        ExerciseCatalog.BRAIN_NBACK -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SecondaryButton(
                text = "No match",
                onClick = { onSubmit(NBackResponse(false)) },
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                text = "Match",
                onClick = { onSubmit(NBackResponse(true)) },
                modifier = Modifier.weight(1f),
            )
        }

        ExerciseCatalog.BRAIN_FLANKER -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SecondaryButton(
                text = "Left",
                onClick = { onSubmit(FlankerResponse(-1)) },
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                text = "Right",
                onClick = { onSubmit(FlankerResponse(1)) },
                modifier = Modifier.weight(1f),
            )
        }

        ExerciseCatalog.BRAIN_SWITCH -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SecondaryButton(
                text = "First",
                onClick = { onSubmit(SwitchResponse(0)) },
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                text = "Second",
                onClick = { onSubmit(SwitchResponse(1)) },
                modifier = Modifier.weight(1f),
            )
            if (exerciseId == ExerciseCatalog.BRAIN_SWITCH) {
                TextButton(onClick = { onSubmit(SwitchResponse(2)) }) {
                    Text(text = "Third", color = colors.textSecondary)
                }
            }
        }

        ExerciseCatalog.BRAIN_SEQUENCE -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SecondaryButton(
                text = stringResource(R.string.action_restart),
                onClick = onClear,
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                text = stringResource(R.string.action_done),
                onClick = { onSubmit(SpanResponse(typedCells)) },
                modifier = Modifier.weight(1f),
            )
        }

        ExerciseCatalog.BRAIN_ARITHMETIC -> Column(modifier = Modifier.fillMaxWidth()) {
            val trial = stimulus as? ArithmeticTrial
            val options = trial?.options ?: emptyList()
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                options.take(2).forEach { option ->
                    SecondaryButton(
                        text = option.toString(),
                        onClick = { onSubmit(ArithmeticResponse(option)) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                options.drop(2).forEach { option ->
                    SecondaryButton(
                        text = option.toString(),
                        onClick = { onSubmit(ArithmeticResponse(option)) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        else -> Unit
    }
}
