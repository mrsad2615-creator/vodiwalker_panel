package com.hadaf.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.hadaf.core.database.entity.UserPreference
import com.hadaf.core.database.entity.UserProfile
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.core.designsystem.components.CinematicNavDestination
import com.hadaf.core.designsystem.components.CinematicNavigationBar
import com.hadaf.core.designsystem.components.ContextualControlPanel
import com.hadaf.core.designsystem.components.EnvironmentalBackdrop
import com.hadaf.core.designsystem.components.HadafBrandSymbol
import com.hadaf.core.designsystem.components.LoadingSequence
import com.hadaf.core.designsystem.components.NavIconKind
import com.hadaf.core.designsystem.components.NexusGlyph
import com.hadaf.core.designsystem.components.NexusShadowedIconMedallion
import com.hadaf.core.designsystem.components.PrecisionButton
import com.hadaf.core.designsystem.components.SpatialPanel
import com.hadaf.core.designsystem.theme.HadafNexusTheme
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.goal.UxInstrumentation
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.RenderingTier
import com.hadaf.feature.analytics.PerformanceCenterScreen
import com.hadaf.feature.assessment.StandardizedAssessmentScreen
import com.hadaf.feature.brain.BrainLaboratoryScreen
import com.hadaf.feature.memory.MemoryLaboratoryScreen
import com.hadaf.feature.home.HomeNexusHubScreen
import com.hadaf.feature.home.SpatialShowcaseScreen
import com.hadaf.feature.library.ScientificLibraryAndPlannerScreen
import com.hadaf.feature.read.ReadLaboratoryScreen
import com.hadaf.feature.settings.DataSovereigntySettingsScreen
import com.hadaf.feature.type.TypeLaboratoryScreen
import com.hadaf.feature.vision.VisionLaboratoryScreen
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable object HomeRoute

/**
 * The laboratory routes carry one optional field: the protocol the caller wants opened.
 *
 * The path map knows which protocol it is drawing, so it hands the laboratory that intent instead of
 * an empty room. It is a *string*, not an enum, because a navigation argument is data from outside
 * the type system; the laboratory resolves it against [ExerciseId] and ignores an unknown value.
 */
@Serializable data class VisionRoute(val protocolId: String? = null)
@Serializable data class TypeRoute(val protocolId: String? = null)
@Serializable data class ReadRoute(val protocolId: String? = null)
@Serializable data class BrainRoute(val protocolId: String? = null)
@Serializable data class MemoryRoute(val protocolId: String? = null)
@Serializable object AnalyticsRoute
@Serializable object AssessmentRoute
@Serializable object LibraryRoute
@Serializable object SettingsRoute
@Serializable object ShowcaseRoute

@Immutable
data class RootShellUiState(
    val profile: UserProfile? = null,
    val preferences: UserPreference? = null,
    val isReady: Boolean = false
)

@HiltViewModel
class RootShellViewModel @Inject constructor(
    private val repository: HadafRepository
) : ViewModel() {

    val uiState: StateFlow<RootShellUiState> = combine(
        repository.observePrimaryProfile(),
        repository.observePrimaryPreferences()
    ) { profile, pref ->
        RootShellUiState(
            profile = profile,
            preferences = pref,
            isReady = profile != null && pref != null
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RootShellUiState()
    )

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { repository.updateLanguage(language) }
    }

    fun setDarkTheme(dark: Boolean) {
        viewModelScope.launch { repository.updateDarkTheme(dark) }
    }

    fun finishOnboarding(
        displayName: String,
        language: AppLanguage,
        darkTheme: Boolean,
        focusLab: LaboratoryId
    ) {
        viewModelScope.launch {
            repository.completeOnboarding(
                displayName = displayName.trim(),
                language = language,
                darkTheme = darkTheme,
                focusLab = focusLab
            )
            // Onboarding is the one funnel this app has: seen, then finished. Both are recorded, so
            // the difference between them is a fact rather than an assumption.
            repository.ux().record(UxInstrumentation.Event.ONBOARDING_FINISHED, 1.0)
        }
    }

    /** Called once when the onboarding screen becomes visible. */
    fun noteOnboardingShown() {
        viewModelScope.launch {
            repository.ux().record(UxInstrumentation.Event.ONBOARDING_STEP, 0.0)
        }
    }
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HadafRootApp()
        }
    }
}

@Composable
fun HadafRootApp(
    viewModel: RootShellViewModel = hiltViewModel()
) {
    val shellState by viewModel.uiState.collectAsStateWithLifecycle()
    val pref = shellState.preferences
    val lang = pref?.language ?: AppLanguage.FA
    val darkTheme = pref?.darkThemeEnabled ?: true
    val fontScale = pref?.fontScaleMultiplier ?: 1.0f
    val tier = pref?.renderingTier ?: RenderingTier.ULTRA

    HadafNexusTheme(
        language = lang,
        darkTheme = darkTheme,
        renderingTier = tier,
        fontScaleMultiplier = fontScale
    ) {
        if (!shellState.isReady) {
            LoadingSequence(
                statusText = BilingualText(
                    "در حال کالیبراسیون پایگاه آفلاین و موتور کرونومتریک...",
                    "Calibrating offline psychometric vault & chronometric engine..."
                ).resolve(lang)
            )
            return@HadafNexusTheme
        }

        val navController = rememberNavController()
        val profile = shellState.profile
        val colors = NexusTheme.colors

        if (profile != null && !profile.onboardingCompleted) {
            EnvironmentalBackdrop(accentColor = colors.prestigeGold) {
                LaunchedEffect(Unit) { viewModel.noteOnboardingShown() }
                CinematicOnboardingFlow(
                    currentLanguage = lang,
                    isDarkTheme = darkTheme,
                    onSelectLanguage = viewModel::setLanguage,
                    onSelectDarkTheme = viewModel::setDarkTheme,
                    onCompleteOnboarding = { name, focusLab ->
                        viewModel.finishOnboarding(name, lang, darkTheme, focusLab)
                    }
                )
            }
        } else {
            val backStackEntry by navController.currentBackStackEntryAsState()
            val currentDest = backStackEntry?.destination

            val isImmersiveStudio = currentDest?.hasRoute<VisionRoute>() == true ||
                currentDest?.hasRoute<TypeRoute>() == true ||
                currentDest?.hasRoute<ReadRoute>() == true ||
                currentDest?.hasRoute<BrainRoute>() == true ||
                    currentDest?.hasRoute<MemoryRoute>() == true ||
                currentDest?.hasRoute<AssessmentRoute>() == true

            val ambientAccent = when {
                currentDest?.hasRoute<VisionRoute>() == true -> colors.accentForLab(LaboratoryId.VISION)
                currentDest?.hasRoute<TypeRoute>() == true -> colors.accentForLab(LaboratoryId.TYPE)
                currentDest?.hasRoute<ReadRoute>() == true -> colors.accentForLab(LaboratoryId.READ)
                currentDest?.hasRoute<BrainRoute>() == true -> colors.accentForLab(LaboratoryId.BRAIN)
                currentDest?.hasRoute<MemoryRoute>() == true -> colors.accentForLab(LaboratoryId.MEMORY)
                currentDest?.hasRoute<AnalyticsRoute>() == true -> colors.luminousHighlight
                else -> colors.prestigeGold
            }

            val selectedKey = when {
                currentDest?.hasRoute<AnalyticsRoute>() == true -> "analytics"
                currentDest?.hasRoute<LibraryRoute>() == true -> "library"
                currentDest?.hasRoute<SettingsRoute>() == true -> "settings"
                else -> "home"
            }

            val dockItems = listOf(
                CinematicNavDestination(
                    route = "home",
                    label = BilingualText("فرماندهی", "Command"),
                    iconKind = NavIconKind.HOME_HUB,
                    accentColor = colors.prestigeGold
                ),
                CinematicNavDestination(
                    route = "analytics",
                    label = BilingualText("تحلیل عملکرد", "Analytics"),
                    iconKind = NavIconKind.ANALYTICS,
                    accentColor = colors.luminousHighlight
                ),
                CinematicNavDestination(
                    route = "library",
                    label = BilingualText("مأموریت و برنامه", "Quest & Plan"),
                    iconKind = NavIconKind.QUEST_LIBRARY,
                    accentColor = colors.accentForLab(LaboratoryId.BRAIN)
                ),
                CinematicNavDestination(
                    route = "settings",
                    label = BilingualText("پروفایل و گاوصندوق", "Profile & Vault"),
                    iconKind = NavIconKind.PROFILE_SETTINGS,
                    accentColor = colors.kineticAccent
                )
            )

            EnvironmentalBackdrop(
                accentColor = ambientAccent,
                isChronometricQuarantined = isImmersiveStudio
            ) {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                    containerColor = Color.Transparent,
                    bottomBar = {
                        if (!isImmersiveStudio) {
                            CinematicNavigationBar(
                                items = dockItems,
                                selectedRoute = selectedKey,
                                onSelect = { key ->
                                    when (key) {
                                        "home" -> navController.navigate(HomeRoute) {
                                            popUpTo(HomeRoute) { inclusive = false }
                                            launchSingleTop = true
                                        }
                                        "analytics" -> navController.navigate(AnalyticsRoute) { launchSingleTop = true }
                                        "library" -> navController.navigate(LibraryRoute) { launchSingleTop = true }
                                        "settings" -> navController.navigate(SettingsRoute) { launchSingleTop = true }
                                    }
                                },
                                modifier = Modifier.navigationBarsPadding()
                            )
                        }
                    }
                ) { innerPadding ->
                    val reducedMotion = NexusTheme.isReducedMotion
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = HomeRoute,
                            enterTransition = {
                                if (reducedMotion) fadeIn(tween(0)) else {
                                    fadeIn(animationSpec = tween(220)) +
                                        slideInVertically(animationSpec = tween(240), initialOffsetY = { it / 24 })
                                }
                            },
                            exitTransition = { fadeOut(animationSpec = tween(if (reducedMotion) 0 else 150)) },
                            popEnterTransition = { fadeIn(animationSpec = tween(if (reducedMotion) 0 else 200)) },
                            popExitTransition = { fadeOut(animationSpec = tween(if (reducedMotion) 0 else 150)) }
                        ) {
                            composable<HomeRoute> {
                                HomeNexusHubScreen(
                                    onOpenLaboratory = { lab ->
                                        when (lab) {
                                            LaboratoryId.VISION -> navController.navigate(VisionRoute())
                                            LaboratoryId.TYPE -> navController.navigate(TypeRoute())
                                            LaboratoryId.READ -> navController.navigate(ReadRoute())
                                            LaboratoryId.BRAIN -> navController.navigate(BrainRoute())
                                            LaboratoryId.MEMORY -> navController.navigate(MemoryRoute())
                                        }
                                    },
                                    onOpenAssessment = { navController.navigate(AssessmentRoute) },
                                    onOpenLibrary = { navController.navigate(LibraryRoute) },
                                    onOpenSettings = { navController.navigate(SettingsRoute) },
                                    onOpenShowcase = { navController.navigate(ShowcaseRoute) },
                                    // The today-card names a protocol, so it opens that protocol and
                                    // not merely its laboratory: a suggestion that lands one screen
                                    // short of its promise is the same as a wrong suggestion.
                                    onLaunchProtocol = { ex ->
                                        val id = ex.id
                                        when (ex.laboratory) {
                                            LaboratoryId.VISION -> navController.navigate(VisionRoute(protocolId = id))
                                            LaboratoryId.TYPE -> navController.navigate(TypeRoute(protocolId = id))
                                            LaboratoryId.READ -> navController.navigate(ReadRoute(protocolId = id))
                                            LaboratoryId.BRAIN -> navController.navigate(BrainRoute(protocolId = id))
                                            LaboratoryId.MEMORY -> navController.navigate(MemoryRoute(protocolId = id))
                                        }
                                    }
                                )
                            }
                            composable<VisionRoute> { entry ->
                                val args = entry.toRoute<VisionRoute>()
                                VisionLaboratoryScreen(
                                    onBack = { navController.popBackStack() },
                                    protocolId = args.protocolId
                                )
                            }
                            composable<TypeRoute> { entry ->
                                val args = entry.toRoute<TypeRoute>()
                                TypeLaboratoryScreen(
                                    onBack = { navController.popBackStack() },
                                    protocolId = args.protocolId
                                )
                            }
                            composable<ReadRoute> { entry ->
                                val args = entry.toRoute<ReadRoute>()
                                ReadLaboratoryScreen(
                                    onBack = { navController.popBackStack() },
                                    protocolId = args.protocolId
                                )
                            }
                            composable<BrainRoute> { entry ->
                                val args = entry.toRoute<BrainRoute>()
                                BrainLaboratoryScreen(
                                    onBack = { navController.popBackStack() },
                                    protocolId = args.protocolId
                                )
                            }
                            composable<MemoryRoute> { entry ->
                                val args = entry.toRoute<MemoryRoute>()
                                MemoryLaboratoryScreen(
                                    onBack = { navController.popBackStack() },
                                    protocolId = args.protocolId
                                )
                            }
                            composable<AnalyticsRoute> {
                                PerformanceCenterScreen(
                                    onOpenAssessmentBattery = { navController.navigate(AssessmentRoute) }
                                )
                            }
                            composable<AssessmentRoute> {
                                StandardizedAssessmentScreen(
                                    onBack = { navController.popBackStack() }
                                )
                            }
                            composable<LibraryRoute> {
                                ScientificLibraryAndPlannerScreen(
                                    onLaunchProtocol = { exercise ->
                                        when (exercise.laboratory) {
                                            LaboratoryId.VISION -> navController.navigate(VisionRoute(exercise.id))
                                            LaboratoryId.TYPE -> navController.navigate(TypeRoute(exercise.id))
                                            LaboratoryId.READ -> navController.navigate(ReadRoute(exercise.id))
                                            LaboratoryId.BRAIN -> navController.navigate(BrainRoute(exercise.id))
                                            LaboratoryId.MEMORY -> navController.navigate(MemoryRoute(exercise.id))
                                        }
                                    },
                                    onLaunchProtocolLab = { lab ->
                                        when (lab) {
                                            LaboratoryId.VISION -> navController.navigate(VisionRoute())
                                            LaboratoryId.TYPE -> navController.navigate(TypeRoute())
                                            LaboratoryId.READ -> navController.navigate(ReadRoute())
                                            LaboratoryId.BRAIN -> navController.navigate(BrainRoute())
                                            LaboratoryId.MEMORY -> navController.navigate(MemoryRoute())
                                        }
                                    }
                                )
                            }
                            composable<SettingsRoute> { DataSovereigntySettingsScreen() }
                            composable<ShowcaseRoute> {
                                SpatialShowcaseScreen(
                                    onBack = { navController.popBackStack() },
                                    onOpenLaboratory = { lab ->
                                        when (lab) {
                                            LaboratoryId.VISION -> navController.navigate(VisionRoute())
                                            LaboratoryId.TYPE -> navController.navigate(TypeRoute())
                                            LaboratoryId.READ -> navController.navigate(ReadRoute())
                                            LaboratoryId.BRAIN -> navController.navigate(BrainRoute())
                                            LaboratoryId.MEMORY -> navController.navigate(MemoryRoute())
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CinematicOnboardingFlow(
    currentLanguage: AppLanguage,
    isDarkTheme: Boolean,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectDarkTheme: (Boolean) -> Unit,
    onCompleteOnboarding: (displayName: String, focusLab: LaboratoryId) -> Unit
) {
    val colors = NexusTheme.colors
    var nameInput by remember { mutableStateOf("") }
    var selectedFocus by remember { mutableStateOf(LaboratoryId.VISION) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        HadafBrandSymbol(size = 82.dp, accentColor = colors.prestigeGold)

        Text(
            text = BilingualText("آزمایشگاه شناختی هدف", "HADAF Cognitive Observatory").resolve(currentLanguage),
            style = NexusTheme.typography.displayHero,
            color = colors.inkPrimary,
            textAlign = TextAlign.Center
        )
        Text(
            text = BilingualText(
                "سکوی ۱۰۰٪ آفلاین روان‌سنجی و ارتقای عملکرد دیداری، تایپ دو‌زبانه، تندخوانی کنترل‌شده و کارکردهای اجرایی",
                "100% air-gapped scientific instrument for visual acuity, bilingual typing, anti-skimming speed reading, and executive cognition"
            ).resolve(currentLanguage),
            style = NexusTheme.typography.bodyPrimary,
            color = colors.inkSecondary,
            textAlign = TextAlign.Center
        )

        ContextualControlPanel(
            title = BilingualText("زبان رابط و تایپوگرافی", "Interface Language & Script").resolve(currentLanguage),
            options = listOf(
                AppLanguage.FA to "فارسی (RTL)",
                AppLanguage.EN to "English (LTR)"
            ),
            selected = currentLanguage,
            accentColor = colors.prestigeGold,
            onSelect = onSelectLanguage
        )

        ContextualControlPanel(
            title = BilingualText("پالت معماری نور و سطح", "Material & Lighting Palette").resolve(currentLanguage),
            options = listOf(
                true to BilingualText("ابسیدین و طلای شامپاینی", "OBSIDIAN Dark").resolve(currentLanguage),
                false to BilingualText("عاج تحریری گرم", "WARM IVORY Light").resolve(currentLanguage)
            ),
            selected = isDarkTheme,
            accentColor = colors.prestigeGold,
            onSelect = onSelectDarkTheme
        )

        SpatialPanel(elevated = true, accentRim = colors.prestigeGold) {
            Text(
                text = BilingualText("نام پژوهشگر / کاربر (اختیاری)", "Observer Name (Optional)").resolve(currentLanguage),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceRecessed)
                    .border(1.dp, colors.metallicBorder, RoundedCornerShape(14.dp))
                    .padding(13.dp)
            ) {
                if (nameInput.isEmpty()) {
                    Text(
                        text = BilingualText("مثلاً: سارا، امیر، پژوهشگر...", "e.g. Sara, Amir, Researcher...").resolve(currentLanguage),
                        style = NexusTheme.typography.bodyPrimary,
                        color = colors.inkMuted
                    )
                }
                BasicTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    textStyle = NexusTheme.typography.bodyPrimary.copy(color = colors.inkPrimary),
                    cursorBrush = SolidColor(colors.prestigeGold),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = BilingualText("آزمایشگاه کانونی آغازین", "Primary Starting Laboratory").resolve(currentLanguage),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))
            LaboratoryId.entries.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { lab ->
                        val glyph = when (lab) {
                            LaboratoryId.VISION -> NexusGlyph.VISION
                            LaboratoryId.TYPE -> NexusGlyph.TYPE
                            LaboratoryId.READ -> NexusGlyph.READ
                            LaboratoryId.BRAIN -> NexusGlyph.BRAIN
                            LaboratoryId.MEMORY -> NexusGlyph.MEMORY
                        }
                        val labAccent = colors.accentForLab(lab)
                        val selected = selectedFocus == lab
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) labAccent.copy(alpha = 0.16f) else colors.surfaceRecessed)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) labAccent else colors.metallicBorder,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .selectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = { selectedFocus = lab }
                                )
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            NexusShadowedIconMedallion(
                                glyph = glyph,
                                accentColor = labAccent,
                                boxSize = 36.dp,
                                iconSize = 19.dp,
                                cornerRadius = 12.dp
                            )
                            Text(
                                text = lab.title.resolve(currentLanguage),
                                style = NexusTheme.typography.captionLabel,
                                color = colors.inkPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        PrecisionButton(
            text = BilingualText("ورود به مرکز فرماندهی هدف", "Initialize HADAF Command Center").resolve(currentLanguage),
            accentColor = colors.prestigeGold,
            modifier = Modifier.fillMaxWidth(),
            onClick = { onCompleteOnboarding(nameInput, selectedFocus) }
        )
    }
}
