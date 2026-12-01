package ir.hadaf.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ir.hadaf.R
import ir.hadaf.di.AppContainer
import ir.hadaf.science.ExerciseCatalog
import ir.hadaf.ui.components.NexusCoreMark
import ir.hadaf.ui.nav.Routes
import ir.hadaf.ui.screens.AnalyticsScreen
import ir.hadaf.ui.screens.BackupScreen
import ir.hadaf.ui.screens.ExerciseIntroScreen
import ir.hadaf.ui.screens.ExerciseScreen
import ir.hadaf.ui.screens.HomeScreen
import ir.hadaf.ui.screens.LabScreen
import ir.hadaf.ui.screens.LibraryScreen
import ir.hadaf.ui.screens.OnboardingScreen
import ir.hadaf.ui.screens.ProfileScreen
import ir.hadaf.ui.screens.ReadingScreen
import ir.hadaf.ui.screens.ResultsScreen
import ir.hadaf.ui.screens.ScienceDetailScreen
import ir.hadaf.ui.screens.SettingsScreen
import ir.hadaf.ui.screens.TrainingScreen
import ir.hadaf.ui.screens.TypingScreen
import ir.hadaf.ui.theme.HadafTheme
import ir.hadaf.ui.vm.AppViewModel

/**
 * The application root.
 *
 * Responsibilities, in order:
 *
 *  1. Hold the splash until the first settings value arrives, so the theme never flashes.
 *  2. Apply the theme, the reduced-motion token, and the layout direction for the chosen language.
 *  3. Decide between onboarding and the main graph.
 *  4. Route every exercise identifier to the engine that owns it.
 */
@Composable
fun HadafRoot(viewModel: AppViewModel, container: AppContainer) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings = state.settings
    val colors = HadafTheme.colors
    var splashVisible by remember { mutableStateOf(true) }

    LaunchedEffect(state.ready) {
        if (state.ready) {
            // One short frame set is enough to hide the swap from the launch window to the app.
            kotlinx.coroutines.delay(320)
            splashVisible = false
        }
    }

    HadafTheme(
        mode = settings.themeMode,
        reducedMotion = settings.reduceMotion,
    ) {
        val typedColors = HadafTheme.colors
        if (splashVisible) {
            SplashScreen()
            return@HadafTheme
        }

        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route
        val showBottomBar = currentRoute in Routes.tabs

        Scaffold(
            containerColor = typedColors.background,
            bottomBar = {
                AnimatedVisibility(visible = showBottomBar, enter = fadeIn(), exit = fadeOut()) {
                    NavigationBar(containerColor = typedColors.surface) {
                        Routes.tabs.forEach { route ->
                            val label = tabLabel(route)
                            NavigationBarItem(
                                selected = currentRoute == route,
                                onClick = {
                                    if (currentRoute != route) {
                                        navController.navigate(route) {
                                            popUpTo(Routes.HOME) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = { Text(text = label.first().toString(), color = typedColors.textSecondary) },
                                label = { Text(text = label, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                NavHost(
                    navController = navController,
                    startDestination = if (settings.onboarded) Routes.HOME else Routes.ONBOARDING,
                ) {
                    composable(Routes.ONBOARDING) {
                        OnboardingScreen(
                            onFinish = {
                                viewModel.completeOnboarding()
                                navController.navigate(Routes.HOME) {
                                    popUpTo(Routes.ONBOARDING) { inclusive = true }
                                }
                            },
                            onStartBaseline = {
                                viewModel.completeOnboarding()
                                navController.navigate(Routes.exerciseIntro(ExerciseCatalog.VISION_SEARCH))
                            },
                            onSetLanguage = viewModel::setLanguage,
                            onSetTheme = viewModel::setTheme,
                            onSkipBaseline = viewModel::skipBaseline,
                            languageTag = settings.languageTag,
                            themeMode = settings.themeMode,
                        )
                    }

                    composable(Routes.HOME) {
                        HomeScreen(
                            container = container,
                            onOpenLab = { navController.navigate(Routes.lab(it)) },
                            onOpenExercise = { navController.navigate(Routes.exerciseIntro(it)) },
                            onOpenTraining = { navController.navigate(Routes.TRAINING) },
                        )
                    }

                    composable(Routes.TRAINING) {
                        TrainingScreen(onOpenLab = { navController.navigate(Routes.lab(it)) })
                    }

                    composable(Routes.ANALYTICS) {
                        AnalyticsScreen(
                            container = container,
                            onOpenExercise = { navController.navigate(Routes.exerciseIntro(it)) },
                        )
                    }

                    composable(Routes.LIBRARY) {
                        LibraryScreen(
                            container = container,
                            onOpenExercise = { navController.navigate(Routes.scienceDetail(it)) },
                        )
                    }

                    composable(Routes.PROFILE) {
                        ProfileScreen(
                            container = container,
                            appViewModel = viewModel,
                            onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        )
                    }

                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            appViewModel = viewModel,
                            onOpenBackup = { navController.navigate(Routes.BACKUP) },
                            onResetData = {
                                // A full reset is intentionally not a one-line call: it must clear
                                // every table in one transaction and then reload the process state.
                                kotlinx.coroutines.MainScope().launch {
                                    resetAllData(container)
                                }
                                navController.navigate(Routes.HOME) {
                                    popUpTo(Routes.HOME) { inclusive = true }
                                }
                            },
                        )
                    }

                    composable(Routes.BACKUP) {
                        BackupScreen(container = container, onBack = { navController.popBackStack() })
                    }

                    composable(
                        route = Routes.LAB,
                        arguments = listOf(navArgument("labId") { type = NavType.StringType }),
                    ) { entry ->
                        LabScreen(
                            laboratoryId = entry.stringArg("labId"),
                            onOpenExercise = { navController.navigate(Routes.exerciseIntro(it)) },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(
                        route = Routes.EXERCISE_INTRO,
                        arguments = listOf(navArgument("exerciseId") { type = NavType.StringType }),
                    ) { entry ->
                        val exerciseId = entry.stringArg("exerciseId")
                        ExerciseIntroScreen(
                            exerciseId = exerciseId,
                            onStart = { navController.navigate(routeForExercise(exerciseId)) },
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable(
                        route = Routes.VISION_RUN,
                        arguments = listOf(navArgument("exerciseId") { type = NavType.StringType }),
                    ) { entry ->
                        val exerciseId = entry.stringArg("exerciseId")
                        ExerciseScreen(
                            container = container,
                            exerciseId = exerciseId,
                            difficulty = 2,
                            onFinished = { uid ->
                                navController.navigate(Routes.results(uid)) {
                                    popUpTo(Routes.HOME)
                                }
                            },
                            onExit = { navController.popBackStack() },
                        )
                    }

                    composable(
                        route = Routes.BRAIN_RUN,
                        arguments = listOf(navArgument("exerciseId") { type = NavType.StringType }),
                    ) { entry ->
                        val exerciseId = entry.stringArg("exerciseId")
                        ExerciseScreen(
                            container = container,
                            exerciseId = exerciseId,
                            difficulty = 2,
                            onFinished = { uid ->
                                navController.navigate(Routes.results(uid)) {
                                    popUpTo(Routes.HOME)
                                }
                            },
                            onExit = { navController.popBackStack() },
                        )
                    }

                    composable(
                        route = Routes.TYPE_RUN,
                        arguments = listOf(navArgument("exerciseId") { type = NavType.StringType }),
                    ) { entry ->
                        TypingScreen(
                            container = container,
                            exerciseId = entry.stringArg("exerciseId"),
                            languageTag = settings.languageTag,
                            onFinished = { uid -> navController.navigate(Routes.results(uid)) },
                            onExit = { navController.popBackStack() },
                        )
                    }

                    composable(
                        route = Routes.READ_RUN,
                        arguments = listOf(navArgument("contentId") { type = NavType.StringType }),
                    ) { entry ->
                        ReadingScreen(
                            container = container,
                            contentId = entry.stringArg("contentId"),
                            languageTag = settings.languageTag,
                            onFinished = { uid -> navController.navigate(Routes.results(uid)) },
                            onExit = { navController.popBackStack() },
                        )
                    }

                    composable(
                        route = Routes.RESULTS,
                        arguments = listOf(navArgument("sessionUid") { type = NavType.StringType }),
                    ) { entry ->
                        ResultsScreen(
                            container = container,
                            sessionUid = entry.stringArg("sessionUid"),
                            onOpenLibrary = { navController.navigate(Routes.scienceDetail(it)) },
                            onDone = {
                                navController.navigate(Routes.HOME) {
                                    popUpTo(Routes.HOME) { inclusive = true }
                                }
                            },
                        )
                    }

                    composable(
                        route = Routes.SCIENCE_DETAIL,
                        arguments = listOf(navArgument("exerciseId") { type = NavType.StringType }),
                    ) { entry ->
                        ScienceDetailScreen(exerciseId = entry.stringArg("exerciseId"))
                    }
                }
            }
        }
    }
}

/**
 * The splash.
 *
 * The mark is drawn, not inflated, so the first frame is cheap. The ring progress animates only when
 * the reduced-motion setting is off; with reduced motion the full mark appears at once.
 */
@Composable
fun SplashScreen() {
    val colors = HadafTheme.colors
    val motion = HadafTheme.motion
    var progress by remember { mutableStateOf(if (motion.reduced) 1f else 0f) }

    LaunchedEffect(motion.reduced) {
        if (!motion.reduced) {
            repeat(12) { step ->
                kotlinx.coroutines.delay(40)
                progress = (step + 1) / 12f
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            NexusCoreMark(size = 128.dp, progress = progress)
            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun tabLabel(route: String): String = when (route) {
    Routes.HOME -> stringResource(R.string.nav_home)
    Routes.TRAINING -> stringResource(R.string.nav_training)
    Routes.ANALYTICS -> stringResource(R.string.nav_analytics)
    else -> stringResource(R.string.nav_library)
}

private fun NavBackStackEntry.stringArg(name: String): String =
    arguments?.getString(name).orEmpty()

private fun routeForExercise(exerciseId: String): String = when {
    exerciseId.startsWith("vision.") -> Routes.visionRun(exerciseId)
    exerciseId.startsWith("brain.") -> Routes.brainRun(exerciseId)
    exerciseId.startsWith("type.") -> Routes.typeRun(exerciseId)
    else -> Routes.readRun(exerciseId)
}

/** Deletes all user data in one pass. Preferences survive, because they are settings, not history. */
private suspend fun resetAllData(container: AppContainer) {
    val database = container.database
    database.sessionDao().deleteAllSessions()
    database.profileDao().deleteAllDecisions()
    database.profileDao().deleteAllAssessments()
    database.profileDao().deleteAllBaselines()
    database.profileDao().deleteAllAchievements()
    database.profileDao().deleteAllPlans()
}
