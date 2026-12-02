package com.hadaf.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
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
import com.hadaf.core.database.entity.UserPreference
import com.hadaf.core.database.entity.UserProfile
import com.hadaf.core.database.repository.HadafRepository
import com.hadaf.core.designsystem.components.NavDestinationItem
import com.hadaf.core.designsystem.components.NexusActionButton
import com.hadaf.core.designsystem.components.NexusFloatingNavigationBar
import com.hadaf.core.designsystem.components.NexusGlyph
import com.hadaf.core.designsystem.components.NexusSpecularCard
import com.hadaf.core.designsystem.spatial.NexusCore3DViewport
import com.hadaf.core.designsystem.theme.HadafNexusTheme
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.RenderingTier
import com.hadaf.feature.analytics.PerformanceCenterScreen
import com.hadaf.feature.assessment.StandardizedAssessmentScreen
import com.hadaf.feature.brain.BrainLaboratoryScreen
import com.hadaf.feature.home.HomeNexusHubScreen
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
@Serializable object VisionRoute
@Serializable object TypeRoute
@Serializable object ReadRoute
@Serializable object BrainRoute
@Serializable object AnalyticsRoute
@Serializable object AssessmentRoute
@Serializable object LibraryRoute
@Serializable object SettingsRoute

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
        val navController = rememberNavController()
        val profile = shellState.profile

        if (shellState.isReady && profile != null && !profile.onboardingCompleted) {
            SleekWelcomeScreen(
                currentLanguage = lang,
                onSelectLanguage = viewModel::setLanguage,
                onCompleteOnboarding = { name, focusLab ->
                    viewModel.finishOnboarding(name, lang, darkTheme, focusLab)
                }
            )
        } else {
            val backStackEntry by navController.currentBackStackEntryAsState()
            val currentDest = backStackEntry?.destination

            val isImmersiveStudio = currentDest?.hasRoute<VisionRoute>() == true ||
                currentDest?.hasRoute<TypeRoute>() == true ||
                currentDest?.hasRoute<ReadRoute>() == true ||
                currentDest?.hasRoute<BrainRoute>() == true ||
                currentDest?.hasRoute<AssessmentRoute>() == true

            val selectedKey = when {
                currentDest?.hasRoute<AnalyticsRoute>() == true -> "analytics"
                currentDest?.hasRoute<LibraryRoute>() == true -> "library"
                currentDest?.hasRoute<SettingsRoute>() == true -> "settings"
                else -> "home"
            }

            val dockItems = remember {
                listOf(
                    NavDestinationItem("home", BilingualText("خانه", "Home"), NexusGlyph.NEXUS_HUB),
                    NavDestinationItem("analytics", BilingualText("پیشرفت", "Progress"), NexusGlyph.ANALYTICS),
                    NavDestinationItem("library", BilingualText("برنامه", "Plan"), NexusGlyph.LIBRARY),
                    NavDestinationItem("settings", BilingualText("تنظیمات", "Settings"), NexusGlyph.SETTINGS)
                )
            }

            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .background(NexusTheme.colors.canvasPrimary)
                    .statusBarsPadding(),
                containerColor = NexusTheme.colors.canvasPrimary,
                bottomBar = {
                    if (!isImmersiveStudio) {
                        NexusFloatingNavigationBar(
                            items = dockItems,
                            selectedRoute = selectedKey,
                            onSelectRoute = { key ->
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
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute
                    ) {
                        composable<HomeRoute> {
                            HomeNexusHubScreen(
                                onOpenLaboratory = { lab ->
                                    when (lab) {
                                        LaboratoryId.VISION -> navController.navigate(VisionRoute)
                                        LaboratoryId.TYPE -> navController.navigate(TypeRoute)
                                        LaboratoryId.READ -> navController.navigate(ReadRoute)
                                        LaboratoryId.BRAIN -> navController.navigate(BrainRoute)
                                    }
                                },
                                onOpenAssessment = { navController.navigate(AssessmentRoute) },
                                onOpenLibrary = { navController.navigate(LibraryRoute) },
                                onOpenSettings = { navController.navigate(SettingsRoute) }
                            )
                        }
                        composable<VisionRoute> {
                            VisionLaboratoryScreen(onBack = { navController.popBackStack() })
                        }
                        composable<TypeRoute> {
                            TypeLaboratoryScreen(onBack = { navController.popBackStack() })
                        }
                        composable<ReadRoute> {
                            ReadLaboratoryScreen(onBack = { navController.popBackStack() })
                        }
                        composable<BrainRoute> {
                            BrainLaboratoryScreen(onBack = { navController.popBackStack() })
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
                        composable<LibraryRoute> { ScientificLibraryAndPlannerScreen() }
                        composable<SettingsRoute> { DataSovereigntySettingsScreen() }
                    }
                }
            }
        }
    }
}

@Composable
private fun SleekWelcomeScreen(
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onCompleteOnboarding: (displayName: String, focusLab: LaboratoryId) -> Unit
) {
    val colors = NexusTheme.colors
    var nameInput by remember { mutableStateOf("") }
    var selectedFocus by remember { mutableStateOf(LaboratoryId.BRAIN) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvasPrimary)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(155.dp),
            contentAlignment = Alignment.Center
        ) {
            NexusCore3DViewport(
                modifier = Modifier.fillMaxSize(),
                focusedLab = selectedFocus,
                isPrecision2DLocked = false
            )
        }

        Text(
            text = BilingualText("به «هدف» خوش آمدید", "Welcome to HADAF").resolve(currentLanguage),
            style = NexusTheme.typography.editorialDisplay,
            color = colors.inkPrimary,
            textAlign = TextAlign.Center
        )
        Text(
            text = BilingualText(
                "باشگاه ۱۰۰٪ آفلاین برای تقویت سرعت دید، تایپ دوزبانه، تندخوانی و تمرکز ذهن",
                "100% offline studio for visual speed, bilingual typing, guided reading, and focus"
            ).resolve(currentLanguage),
            style = NexusTheme.typography.bodyPrimary,
            color = colors.inkSecondary,
            textAlign = TextAlign.Center
        )

        // Language Choice
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NexusActionButton(
                text = "فارسی",
                outlined = currentLanguage != AppLanguage.FA,
                accentColor = colors.luminousHighlight,
                modifier = Modifier.weight(1f),
                onClick = { onSelectLanguage(AppLanguage.FA) }
            )
            NexusActionButton(
                text = "English",
                outlined = currentLanguage != AppLanguage.EN,
                accentColor = colors.luminousHighlight,
                modifier = Modifier.weight(1f),
                onClick = { onSelectLanguage(AppLanguage.EN) }
            )
        }

        // Optional Name & Primary Goal
        NexusSpecularCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = BilingualText("نام شما (اختیاری)", "Your Name (Optional)").resolve(currentLanguage),
                style = NexusTheme.typography.captionLabel,
                color = colors.inkSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceRecessed)
                    .border(1.dp, colors.inkMuted.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                if (nameInput.isEmpty()) {
                    Text(
                        text = BilingualText("مثلاً: علی، سارا...", "e.g. Alex...").resolve(currentLanguage),
                        style = NexusTheme.typography.bodyPrimary,
                        color = colors.inkMuted
                    )
                }
                BasicTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    textStyle = NexusTheme.typography.bodyPrimary.copy(color = colors.inkPrimary),
                    cursorBrush = SolidColor(colors.luminousHighlight),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = BilingualText("اولویت اصلی تمرین شما:", "Your Primary Focus:").resolve(currentLanguage),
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
                        NexusActionButton(
                            text = lab.title.resolve(currentLanguage),
                            outlined = selectedFocus != lab,
                            accentColor = colors.accentForLab(lab),
                            modifier = Modifier.weight(1f),
                            onClick = { selectedFocus = lab }
                        )
                    }
                }
            }
        }

        NexusActionButton(
            text = BilingualText("ورود به هدف و شروع تمرین ◀", "Enter HADAF ▶").resolve(currentLanguage),
            accentColor = colors.luminousHighlight,
            modifier = Modifier.fillMaxWidth(),
            onClick = { onCompleteOnboarding(nameInput, selectedFocus) }
        )
    }
}
