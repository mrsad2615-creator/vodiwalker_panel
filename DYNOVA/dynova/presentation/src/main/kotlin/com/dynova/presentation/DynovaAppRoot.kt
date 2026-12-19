package com.dynova.presentation

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dynova.core.DeviceCapabilityInspector
import com.dynova.designsystem.DynovaAmbientBackground
import com.dynova.designsystem.DynovaBottomBar
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaDivider
import com.dynova.designsystem.DynovaMotion
import com.dynova.designsystem.DynovaNavItem
import com.dynova.designsystem.DynovaNavigationRail
import com.dynova.designsystem.DynovaSpacing
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.GlassIconBubble
import com.dynova.designsystem.dynovaPressable
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.repository.InstalledAppsRepository
import com.dynova.domain.repository.PermissionRepository
import com.dynova.overlay.DynovaOverlayService
import com.dynova.overlay.DynovaOverlayRuntime
import com.dynova.overlay.IslandCoordinator
import com.dynova.permissions.AndroidPermissionRepository
import kotlinx.coroutines.launch

enum class DynovaScreen(val isPrimaryTab: Boolean) {
    DASHBOARD(true),
    LUNA_STUDIO(false),
    ACTIVITY_HUB(false),
    APPEARANCE(true),
    MUSIC(true),
    NOTIFICATIONS(true),
    ACTIVITIES(true),
    SETTINGS(true),
    CUSTOMIZATION(false),
    TITANIUM(false),
    LEGACY_ADDITIONS(false),
    PROFILES(false),
    PERMISSIONS(false),
    DIAGNOSTICS(false)
}

class DynovaAppDependencies(
    val coordinator: IslandCoordinator,
    val permissionRepository: PermissionRepository,
    val installedAppsRepository: InstalledAppsRepository,
    val listenerComponent: ComponentName,
    val accessibilityComponent: ComponentName = ComponentName(
        listenerComponent.packageName,
        "com.dynova.overlay.DynovaAccessibilityOverlayService"
    ),
    val syncOverlayService: (Context, Boolean) -> Unit
)

@Composable
fun DynovaAppRoot(deps: DynovaAppDependencies) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val settings by deps.coordinator.settingsRepository.settings.collectAsState()
    val sysSaver by deps.coordinator.batteryMonitor.isSystemBatterySaver.collectAsState()
    val permissions by deps.permissionRepository.permissions.collectAsState()

    var currentScreenName by rememberSaveable { mutableStateOf(DynovaScreen.DASHBOARD.name) }
    val currentScreen = remember(currentScreenName) {
        runCatching { DynovaScreen.valueOf(currentScreenName) }.getOrDefault(DynovaScreen.DASHBOARD)
    }

    var titaniumFromHub by rememberSaveable { mutableStateOf(false) }
    val navigateTo: (DynovaScreen) -> Unit = { target ->
        if (target == DynovaScreen.TITANIUM && currentScreen != DynovaScreen.TITANIUM) {
            titaniumFromHub = currentScreen == DynovaScreen.ACTIVITY_HUB
        }
        currentScreenName = target.name
    }
    val navigateBack: () -> Unit = {
        val target = when (currentScreen) {
            DynovaScreen.TITANIUM -> if (titaniumFromHub) DynovaScreen.ACTIVITY_HUB else DynovaScreen.SETTINGS
            DynovaScreen.APPEARANCE, DynovaScreen.MUSIC, DynovaScreen.NOTIFICATIONS,
            DynovaScreen.CUSTOMIZATION, DynovaScreen.LEGACY_ADDITIONS, DynovaScreen.PROFILES,
            DynovaScreen.PERMISSIONS, DynovaScreen.DIAGNOSTICS -> DynovaScreen.SETTINGS
            else -> DynovaScreen.DASHBOARD
        }
        navigateTo(target)
    }
    BackHandler(enabled = currentScreen != DynovaScreen.DASHBOARD, onBack = navigateBack)

    // Refresh permissions & media sessions whenever user returns from Android system settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                deps.permissionRepository.refresh()
                deps.coordinator.notificationEngine.refreshSystemCallAccess()
                deps.coordinator.mediaEngine.refreshSessions()
                deps.coordinator.quickActionController.refresh()
                val latestPerm = deps.permissionRepository.permissions.value
                if (deps.coordinator.settingsRepository.settings.value.islandEnabled && latestPerm.anyOverlayReady) {
                    deps.syncOverlayService(context, true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val runtimePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        deps.permissionRepository.refresh()
    }

    val callPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        deps.permissionRepository.refresh()
        deps.coordinator.notificationEngine.refreshSystemCallAccess()
    }

    val caps = remember { DeviceCapabilityInspector.inspect(context) }
    val quality = caps.glassQualityFactor(
        autoScale = settings.adaptiveGlassAutoScale,
        manualBatterySaver = settings.batterySaverMode ||
            (settings.autoRespectSystemBatterySaver && sysSaver)
    )

    DynovaTheme(
        settings = settings,
        glassQualityFactor = quality,
        systemBatterySaverOn = sysSaver,
        animateThemeTransition = true,
        onHapticTick = { deps.coordinator.hapticEngine.tick(view) }
    ) {
        val isFa = DynovaTheme.isPersian
        val motion = DynovaTheme.motion
        val configuration = LocalConfiguration.current
        val useNavRail = configuration.screenWidthDp >= 640

        val navItems = remember(isFa) {
            listOf(
                DynovaNavItem(id = DynovaScreen.DASHBOARD.name, label = if (isFa) "خانه" else "Home", icon = DynovaIcons.Island),
                DynovaNavItem(id = DynovaScreen.ACTIVITIES.name, label = if (isFa) "فعالیت‌ها" else "Activities", icon = DynovaIcons.Layers),
                DynovaNavItem(id = DynovaScreen.SETTINGS.name, label = if (isFa) "تنظیمات" else "Settings", icon = DynovaIcons.Sliders)
            )
        }
        val activeTabId = when (currentScreen) {
            DynovaScreen.DASHBOARD, DynovaScreen.LUNA_STUDIO, DynovaScreen.ACTIVITY_HUB -> DynovaScreen.DASHBOARD.name
            DynovaScreen.ACTIVITIES -> DynovaScreen.ACTIVITIES.name
            else -> DynovaScreen.SETTINGS.name
        }

        val openAccessibilitySettings: () -> Unit = {
            AndroidPermissionRepository.openAccessibilitySettings(context, deps.accessibilityComponent)
        }
        val openAppDetailsSettings: () -> Unit = {
            AndroidPermissionRepository.openAppDetailsSettings(context)
        }
        val openOverlaySettings: () -> Unit = {
            AndroidPermissionRepository.openOverlaySettings(context)
        }
        val openNotificationListenerSettings: () -> Unit = {
            AndroidPermissionRepository.openNotificationListenerSettings(context, deps.listenerComponent)
        }
        val requestPostNotifications: () -> Unit = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runtimePermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        val requestCallPermissions: () -> Unit = {
            callPermissionLauncher.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS))
        }
        val requestBluetoothConnect: () -> Unit = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runtimePermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }
        val openBatterySettings: () -> Unit = {
            AndroidPermissionRepository.openBatteryOptimizationSettings(context)
        }
        val toggleMasterOverlay: (Boolean) -> Unit = { enable ->
            scope.launch {
                if (enable && !permissions.anyOverlayReady) {
                    openOverlaySettings()
                } else {
                    deps.coordinator.settingsRepository.update {
                        it.copy(islandEnabled = enable, temporarilyHidden = false)
                    }
                    deps.syncOverlayService(context, enable)
                }
            }
        }

        DynovaAmbientBackground {
            if (useNavRail) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(DynovaSpacing.Space16),
                    horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space16)
                ) {
                    DynovaNavigationRail(
                        items = navItems,
                        selectedId = activeTabId,
                        onSelect = { currentScreenName = it }
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        ScreenRouter(
                            screen = currentScreen,
                            deps = deps,
                            bottomInset = DynovaSpacing.Space24,
                            onNavigate = navigateTo,
                            onBack = navigateBack,
                            onToggleMaster = toggleMasterOverlay,
                            onOpenAccessibilitySettings = openAccessibilitySettings,
                            onOpenAppDetailsSettings = openAppDetailsSettings,
                            onOpenOverlaySettings = openOverlaySettings,
                            onOpenListenerSettings = openNotificationListenerSettings,
                            onRequestPostNotif = requestPostNotifications,
                            onRequestBluetooth = requestBluetoothConnect,
                            onRequestCallPermissions = requestCallPermissions,
                            onOpenBatterySettings = openBatterySettings,
                            onRestartOverlay = {
                                DynovaOverlayService.stopSafely(context)
                                DynovaOverlayRuntime.retrySuperWindow(context)
                                deps.syncOverlayService(context, deps.coordinator.settingsRepository.settings.value.islandEnabled)
                            },
                            motionDurationMs = motion.standardMs
                        )
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    ScreenRouter(
                        screen = currentScreen,
                        deps = deps,
                        bottomInset = 108.dp, // 27 * 4dp clearance for floating bottom bar
                        onNavigate = navigateTo,
                        onBack = navigateBack,
                        onToggleMaster = toggleMasterOverlay,
                        onOpenAccessibilitySettings = openAccessibilitySettings,
                        onOpenAppDetailsSettings = openAppDetailsSettings,
                        onOpenOverlaySettings = openOverlaySettings,
                        onOpenListenerSettings = openNotificationListenerSettings,
                        onRequestPostNotif = requestPostNotifications,
                        onRequestBluetooth = requestBluetoothConnect,
                        onRequestCallPermissions = requestCallPermissions,
                        onOpenBatterySettings = openBatterySettings,
                        onRestartOverlay = {
                            DynovaOverlayService.stopSafely(context)
                            deps.syncOverlayService(context, settings.islandEnabled)
                        },
                        motionDurationMs = motion.standardMs
                    )

                    // Soft edge scrim beneath floating bottom dock so scrolled cards dissolve cleanly
                    val bgBase = DynovaTheme.colors.background
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(104.dp)
                            .background(
                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                    0.0f to bgBase.copy(alpha = 0f),
                                    0.58f to bgBase.copy(alpha = 0.84f),
                                    1.0f to bgBase
                                )
                            )
                    )

                    DynovaBottomBar(
                        items = navItems,
                        selectedId = activeTabId,
                        onSelect = { currentScreenName = it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(
                                horizontal = DynovaSpacing.ScreenHorizontal,
                                vertical = DynovaSpacing.Space12
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun ScreenRouter(
    screen: DynovaScreen,
    deps: DynovaAppDependencies,
    bottomInset: androidx.compose.ui.unit.Dp,
    onNavigate: (DynovaScreen) -> Unit,
    onBack: () -> Unit,
    onToggleMaster: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenListenerSettings: () -> Unit,
    onRequestPostNotif: () -> Unit,
    onRequestBluetooth: () -> Unit,
    onRequestCallPermissions: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRestartOverlay: () -> Unit,
    motionDurationMs: Int
) {
    AnimatedContent(
        targetState = screen,
        transitionSpec = {
            if (motionDurationMs == 0) {
                fadeIn(tween(80)) togetherWith fadeOut(tween(60))
            } else {
                (
                    fadeIn(tween(motionDurationMs, easing = DynovaMotion.EmphasizedDecelerate)) +
                        androidx.compose.animation.scaleIn(
                            initialScale = 0.972f,
                            animationSpec = tween(motionDurationMs + 30, easing = DynovaMotion.EmphasizedDecelerate)
                        )
                    ) togetherWith fadeOut(
                    tween((motionDurationMs * 0.45f).toInt().coerceAtLeast(70))
                )
            }
        },
        label = "screenTransition"
    ) { target ->
        Box(Modifier.testTag("screen_${target.name}"), propagateMinConstraints = true) {
            when (target) {
                DynovaScreen.ACTIVITY_HUB -> ActivityHubScreen(deps, bottomInset, onBack, onOpenTitanium = { onNavigate(DynovaScreen.TITANIUM) })
                DynovaScreen.LUNA_STUDIO -> LunaStudioScreen(deps, bottomInset, onBack = { onNavigate(DynovaScreen.DASHBOARD) })
                DynovaScreen.DASHBOARD -> SimpleHomeScreen(deps = deps, bottomInset = bottomInset,
                    onNavigate = onNavigate, onToggleMaster = onToggleMaster)
                DynovaScreen.SETTINGS -> SimpleSettingsScreen(deps = deps, bottomInset = bottomInset, onNavigate = onNavigate)
                DynovaScreen.APPEARANCE -> AppearanceScreen(
                    deps = deps,
                    bottomInset = bottomInset
                )
                DynovaScreen.MUSIC -> MusicSettingsScreen(
                    deps = deps,
                    bottomInset = bottomInset,
                    onOpenListenerSettings = onOpenListenerSettings
                )
                DynovaScreen.NOTIFICATIONS -> NotificationsSettingsScreen(
                    deps = deps,
                    bottomInset = bottomInset,
                    onOpenListenerSettings = onOpenListenerSettings
                )
                DynovaScreen.ACTIVITIES -> ActivitiesScreen(
                    deps = deps,
                    bottomInset = bottomInset
                )
                DynovaScreen.PROFILES -> SavedProfilesScreen(deps, bottomInset, onBack = { onNavigate(DynovaScreen.SETTINGS) })
                DynovaScreen.TITANIUM -> TitaniumSettingsScreen(deps = deps, bottomInset = bottomInset, onBack = onBack)
                DynovaScreen.LEGACY_ADDITIONS -> LegacyAdditionsScreen(deps, bottomInset, onBack = { onNavigate(DynovaScreen.SETTINGS) })
                DynovaScreen.CUSTOMIZATION -> CustomizationScreen(
                    deps = deps,
                    bottomInset = bottomInset,
                    onBack = onBack,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenOverlaySettings = onOpenOverlaySettings
                )
                DynovaScreen.PERMISSIONS -> PermissionsScreen(
                    deps = deps,
                    bottomInset = bottomInset,
                    onBack = onBack,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenAppDetailsSettings = onOpenAppDetailsSettings,
                    onOpenOverlaySettings = onOpenOverlaySettings,
                    onOpenListenerSettings = onOpenListenerSettings,
                    onRequestPostNotif = onRequestPostNotif,
                    onRequestBluetooth = onRequestBluetooth,
                    onRequestCallPermissions = onRequestCallPermissions,
                    onOpenBatterySettings = onOpenBatterySettings
                )
                DynovaScreen.DIAGNOSTICS -> DiagnosticsScreen(
                    deps = deps,
                    bottomInset = bottomInset,
                    onBack = onBack,
                    onRestartOverlay = onRestartOverlay
                )
            }
        }
    }
}

@Composable
internal fun DynovaPageColumn(
    title: String,
    subtitle: String,
    bottomInset: androidx.compose.ui.unit.Dp,
    onBack: (() -> Unit)? = null,
    trailingHeader: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit
) {
    val colors = DynovaTheme.colors
    val isFa = DynovaTheme.isPersian
    LazyColumn(
        // Keep the scroll viewport above the floating navigation dock. Padding only the
        // content left the last visible rows behind the dock, so scroll-to and taps could
        // silently activate a navigation item instead of the intended control.
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(bottom = bottomInset),
        contentPadding = PaddingValues(
            start = DynovaSpacing.ScreenHorizontal,
            end = DynovaSpacing.ScreenHorizontal,
            top = DynovaSpacing.Space24,
            bottom = DynovaSpacing.Space16
        ),
        verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space16)
    ) {
        item(key = "page_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
            ) {
                if (onBack != null) {
                    GlassIconBubble(
                        icon = if (isFa) DynovaIcons.ChevronRight else DynovaIcons.ChevronLeft,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics { contentDescription = if (isFa) "بازگشت" else "Back" }
                            .dynovaPressable(onClick = onBack)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)
                ) {
                    DynovaText(
                        text = title,
                        style = DynovaTheme.typography.titleLarge,
                        color = colors.textHeadline
                    )
                    DynovaText(
                        text = subtitle,
                        style = DynovaTheme.typography.label,
                        color = colors.textSecondary
                    )
                }
                trailingHeader?.invoke()
            }
            if (colors.mode == DynovaThemeMode.NOIR_GLASS) {
                Spacer(Modifier.height(DynovaSpacing.Space12))
                DynovaDivider()
            } else {
                Spacer(Modifier.height(DynovaSpacing.Space4))
            }
        }
        content()
    }
}

