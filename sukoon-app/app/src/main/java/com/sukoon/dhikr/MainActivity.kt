package com.sukoon.dhikr

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukoon.dhikr.core.Haptics
import com.sukoon.dhikr.core.LocalSukoonStrings
import com.sukoon.dhikr.core.SoundEngine
import com.sukoon.dhikr.core.SukoonPalette
import com.sukoon.dhikr.core.SukoonTheme
import com.sukoon.dhikr.core.stringsFor
import com.sukoon.dhikr.domain.model.Dhikr
import com.sukoon.dhikr.ui.AppViewModel
import com.sukoon.dhikr.ui.SukoonRoot
import com.sukoon.dhikr.ui.SukoonTab
import com.sukoon.dhikr.ui.TasbihViewModel

class MainActivity : ComponentActivity() {

    private var volumeKeysEnabled = true

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as SukoonApp
        val container = app.container
        val haptics = Haptics(applicationContext)
        val sound = SoundEngine()

        setContent {
            SukoonTheme {
                val appViewModel: AppViewModel =
                    viewModel(factory = AppViewModel.factory(container))
                val tasbihViewModel: TasbihViewModel =
                    viewModel(
                        factory = TasbihViewModel.factory(container, haptics, sound),
                    )

                val settings by appViewModel.settings.collectAsState()
                val strings = stringsFor(settings.language)
                volumeKeysEnabled = settings.countWithVolume

                var currentTab by remember { mutableStateOf(SukoonTab.HOME) }

                CompositionLocalProvider(
                    LocalSukoonStrings provides strings,
                    LocalLayoutDirection provides strings.layoutDirection,
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(SukoonPalette.Obsidian),
                    ) {
                        SukoonRoot(
                            appViewModel = appViewModel,
                            tasbihViewModel = tasbihViewModel,
                            currentTab = currentTab,
                            onTabSelected = { currentTab = it },
                            onChooseDhikr = { currentTab = SukoonTab.LIBRARY },
                            onCustomize = { currentTab = SukoonTab.SETTINGS },
                            onOpenTasbih = { dhikr: Dhikr ->
                                tasbihViewModel.selectDhikr(dhikr)
                                currentTab = SukoonTab.TASBIH
                            },
                            onManageGoals = { currentTab = SukoonTab.HISTORY },
                        )
                    }
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (volumeKeysEnabled && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            hardwareCountHandler?.let { handler ->
                if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) handler.onCount() else handler.onUndo()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    companion object {
        /** Set by the tasbih screen while it is active, so hardware keys can count. */
        var hardwareCountHandler: HardwareCountHandler? = null
    }
}

interface HardwareCountHandler {
    fun onCount()
    fun onUndo()
}
