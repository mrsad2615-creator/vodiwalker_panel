package dev.hgallery.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import dev.hgallery.app.data.AppContainer
import dev.hgallery.app.data.HgSettings
import dev.hgallery.app.data.MediaPermissions
import dev.hgallery.app.ui.HGalleryApp
import dev.hgallery.app.ui.onboarding.PermissionScreen
import dev.hgallery.app.ui.theme.HgTheme
import dev.hgallery.app.ui.theme.resolveDark

/**
 * The single activity.
 *
 * It extends [FragmentActivity] rather than only [ComponentActivity] because the private
 * album gate uses `BiometricPrompt`, which is a fragment. Everything else here — edge to
 * edge, Compose content, activity result contracts — works the same way.
 */
class MainActivity : androidx.fragment.app.FragmentActivity() {

    /**
     * The system's page for this app, where media access can be granted after a denial.
     *
     * `ACTION_APPLICATION_DETAILS_SETTINGS` with the package URI is the only reliable
     * route; a permission-specific intent does not exist for runtime media permissions.
     */
    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        runCatching { startActivity(intent) }
    }

    private lateinit var container: AppContainer

    /** Media access, as the screen needs to see it. */
    private var permissionState by mutableStateOf(MediaPermissions.State.DENIED)

    /**
     * True when the user denied access with "don't ask again", or denied twice.
     *
     * The platform stops showing the dialog in that state and returns instantly, so the
     * only route forward is the app's settings page. Without this flag the button
     * appeared to do nothing on the second press, which is worse than not offering it.
     */
    private var permissionBlocked by mutableStateOf(false)

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            permissionState = MediaPermissions.state(this)
            permissionBlocked = permissionState == MediaPermissions.State.DENIED &&
                !shouldShowRequestPermissionRationale(MediaPermissions.required.first())
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Installed before `super`, which is the documented order: the splash screen
        // must know its exit animation before the window is created, or it is replaced
        // abruptly and the hand-off to the first Compose frame flashes.
        //
        // It is held for zero frames on purpose. `installSplashScreen` can only extend
        // the system splash by keeping the window up, and keeping the window up is a
        // delay before the first Compose frame: the library scan would not start until
        // the animation finished. The three-phase sequence is drawn by
        // `HgIgnition` inside the content instead, over a shell that is already
        // building, so the launch shows the mark and the work starts at the same
        // moment. The system splash hands straight over to it; both are the same
        // aperture on the same background, so the seam is a colour match.
        val splash = installSplashScreen()
        splash.setKeepOnScreenCondition { false }

        // `super` first: enableEdgeToEdge() reaches for the window and the
        // decor view, which do not exist until the activity has been created.
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // One container for the process. A second one would open a second DataStore on
        // the same file, which throws, so the application owns it and the activity
        // borrows it.
        container = (application as HGalleryApplication).container

        // No FLAG_KEEP_SCREEN_ON here.
        //
        // The comment that used to sit on this line claimed the flag was "scoped to this
        // activity rather than set on the window globally, so it cannot keep the display
        // awake while the user is in a static grid". Both halves were wrong: an activity's
        // window *is* the window, and the flag was set unconditionally in `onCreate`, so
        // the display stayed awake for as long as the app was open -- in the grid, in
        // Settings, on the permission screen, forever.
        //
        // The cost is a phone that never sleeps while the gallery is in the foreground,
        // which is a battery complaint a user cannot diagnose. The flag now lives in the
        // video player, added while a clip is playing and removed when the screen is left:
        // see `KeepScreenOn` in `ui/video`.

        // Read the current state, but do not ask yet. Asking in onCreate put the system
        // dialog over a blank window with no explanation; PermissionScreen now explains
        // the request first and starts it from the user's press.
        permissionState = MediaPermissions.state(this)

        setContent {
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()

            // The stored mode is read once, asynchronously, and the default while it
            // loads is SYSTEM. That is the only default that cannot flash: it matches
            // what the platform window is already drawing.
            val settings by container.settings.settings.collectAsState(initial = HgSettings())
            val dark = resolveDark(settings.themeMode, systemDark)

            HgTheme(dark = dark) {
                // Edge-to-edge means the app paints behind the bars. The icon colour
                // must follow the theme: hard-coding "light icons" inverted them in
                // dark mode, which is where this app is most often used.
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
                when (permissionState) {
                    MediaPermissions.State.DENIED -> PermissionScreen(
                        permanentlyDenied = permissionBlocked,
                        onRequest = {
                            runCatching { permissionLauncher.launch(MediaPermissions.required) }
                        },
                        onOpenSettings = ::openAppSettings,
                    )
                    else -> HGalleryApp(container = container)
                }
            }
        }
    }

    /**
     * Re-read the permission state on return.
     *
     * This is what makes the Settings route work: the user grants access in the system
     * UI, presses back, and the app must notice without being restarted.
     */
    override fun onResume() {
        super.onResume()
        permissionState = MediaPermissions.state(this)
        if (permissionState != MediaPermissions.State.DENIED) permissionBlocked = false
    }
}
