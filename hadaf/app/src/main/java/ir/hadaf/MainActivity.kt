package ir.hadaf

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import ir.hadaf.ui.HadafRoot
import ir.hadaf.ui.vm.AppViewModel

/**
 * The only Activity in HADAF.
 *
 * Screen state is owned by ViewModels and Compose, not by a second Activity: a training session must
 * survive a rotation, and a session in a second Activity would restart the trial.
 *
 * Edge-to-edge is enabled here, and every screen applies its own insets. That is the only reliable
 * way to keep the stimulus area predictable on devices with a cutout, because the stimulus geometry
 * is measured from the content area, not from the window.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val application = application as HadafApplication
        val factory = AppViewModel.Factory(application.container)

        setContent {
            val viewModel: AppViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = factory)
            HadafRoot(viewModel = viewModel, container = application.container)
        }
    }
}
