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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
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

// Type-Safe Compose Navigation Routes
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
                displayName = displayName.ifBlank { "پژوهشگر هدف" },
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
            NonCoerciveScientificOnboardingScreen(
                currentLanguage = lang,
                onSelectLanguage = viewModel::setLanguage,
                onCompleteOnboarding = { name, focusLab, runBaselineNow ->
                    viewModel.finishOnboarding(name, lang, darkTheme, focusLab)
                    if (runBaselineNow) {
                        navController.navigate(AssessmentRoute)
                    }
                }
            )
        } else {
            val backStackEntry by navController.currentBackStackEntryAsState()
            val currentDest = backStackEntry?.destination
            val selectedKey = when {
                currentDest?.hasRoute<AnalyticsRoute>() == true -> "analytics"
                currentDest?.hasRoute<LibraryRoute>() == true -> "library"
                currentDest?.hasRoute<SettingsRoute>() == true -> "settings"
                else -> "home"
            }

            val dockItems = remember {
                listOf(
                    NavDestinationItem("home", BilingualText("هسته هدف", "NEXUS"), NexusGlyph.NEXUS_HUB),
                    NavDestinationItem("analytics", BilingualText("تحلیل", "TELEMETRY"), NexusGlyph.ANALYTICS),
                    NavDestinationItem("library", BilingualText("علم و برنامه", "SCIENCE"), NexusGlyph.LIBRARY),
                    NavDestinationItem("settings", BilingualText("حاکمیت داده", "VAULT"), NexusGlyph.SHIELD_AIRGAP)
                )
            }

            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .background(NexusTheme.colors.canvasPrimary)
                    .statusBarsPadding(),
                containerColor = NexusTheme.colors.canvasPrimary,
                bottomBar = {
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
                        composable<VisionRoute> { VisionLaboratoryScreen() }
                        composable<TypeRoute> { TypeLaboratoryScreen() }
                        composable<ReadRoute> { ReadLaboratoryScreen() }
                        composable<BrainRoute> { BrainLaboratoryScreen() }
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
private fun NonCoerciveScientificOnboardingScreen(
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onCompleteOnboarding: (displayName: String, focusLab: LaboratoryId, runBaselineNow: Boolean) -> Unit
) {
    val colors = NexusTheme.colors
    var nameInput by remember { mutableStateOf("") }
    var selectedFocus by remember { mutableStateOf(LaboratoryId.VISION) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvasPrimary)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        NexusSpecularCard(accentBorderOverride = colors.prestigeGold) {
            Box(modifier = Modifier.fillMaxWidth().height(160.dp)) {
                NexusCore3DViewport(
                    modifier = Modifier.fillMaxSize(),
                    focusedLab = null,
                    isPrecision2DLocked = false
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = BilingualText("به آزمایشگاه شناختی هدف (HADAF) خوش آمدید", "Welcome to HADAF Cognitive Instrument").resolve(currentLanguage),
                style = NexusTheme.typography.editorialDisplay,
                color = colors.prestigeGold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = BilingualText(
                    "ابزار روان‌سنجی ۱۰۰٪ آفلاین، دوزبانه و مبتنی بر شواهد داوری‌شده برای سنجش و پرورش دقت دیداری، تایپ دوخطی، مطالعه کنترل‌شده و کارکردهای اجرایی.",
                    "100% air-gapped, bilingual psychometric laboratory for visual chronometry, dual-script typing dynamics, comprehension-verified reading, and executive control."
                ).resolve(currentLanguage),
                style = NexusTheme.typography.bodyPrimary,
                color = colors.inkSecondary
            )
        }

        // Language Choice
        NexusSpecularCard {
            Text(
                text = BilingualText("۱. انتخاب زبان و جهت نوشتار", "1. Select Primary Script & Layout").resolve(currentLanguage),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NexusActionButton(
                    text = "فارسی (RTL)",
                    outlined = currentLanguage != AppLanguage.FA,
                    accentColor = colors.kineticAccent,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectLanguage(AppLanguage.FA) }
                )
                NexusActionButton(
                    text = "English (LTR)",
                    outlined = currentLanguage != AppLanguage.EN,
                    accentColor = colors.kineticAccent,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelectLanguage(AppLanguage.EN) }
                )
            }
        }

        // Scientific Honesty & Zero-Telemetry Pledge
        NexusSpecularCard(accentBorderOverride = colors.kineticAccent) {
            Text(
                text = BilingualText("۲. منشور صداقت علمی و حاکمیت داده", "2. Scientific Honesty & Air-Gap Pledge").resolve(currentLanguage),
                style = NexusTheme.typography.titleMedium,
                color = colors.kineticAccent
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = BilingualText(
                    "• بدون حساب کاربری، بدون اینترنت و بدون هیچ‌گونه ردیابی تبلیغاتی.\n• تمایز شفاف میان بهبود در تکلیف (Task-Specific) و انتقال نزدیک؛ بدون ادعای شبه‌علمی افزایش IQ یا سن مغز.",
                    "• Zero accounts, zero internet permission, zero cloud telemetry.\n• Transparent distinction between task-specific skill and near transfer; zero pseudoscientific 'IQ boost' or 'brain age' claims."
                ).resolve(currentLanguage),
                style = NexusTheme.typography.bodyPrimary,
                color = colors.inkPrimary
            )
        }

        // Optional Local Display Name & Focus Domain
        NexusSpecularCard {
            Text(
                text = BilingualText("۳. عنوان محلی پروفایل و کانون تمرکز", "3. Local Profile Alias & Domain Focus").resolve(currentLanguage),
                style = NexusTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            BasicTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                textStyle = NexusTheme.typography.bodyPrimary.copy(color = colors.inkPrimary),
                cursorBrush = SolidColor(colors.prestigeGold),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceRecessed)
                    .border(1.dp, colors.inkMuted.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .padding(12.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LaboratoryId.entries.forEach { lab ->
                    NexusActionButton(
                        text = lab.code,
                        outlined = selectedFocus != lab,
                        accentColor = colors.accentForLab(lab),
                        modifier = Modifier.weight(1f),
                        onClick = { selectedFocus = lab }
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NexusActionButton(
                text = BilingualText("ورود مستقیم به هسته", "Enter Hub Directly").resolve(currentLanguage),
                outlined = true,
                accentColor = colors.kineticAccent,
                modifier = Modifier.weight(1f),
                onClick = { onCompleteOnboarding(nameInput, selectedFocus, false) }
            )
            NexusActionButton(
                text = BilingualText("آغاز با کالیبراسیون پایه", "Calibrate Baseline Now").resolve(currentLanguage),
                accentColor = colors.prestigeGold,
                modifier = Modifier.weight(1f),
                onClick = { onCompleteOnboarding(nameInput, selectedFocus, true) }
            )
        }
    }
}
