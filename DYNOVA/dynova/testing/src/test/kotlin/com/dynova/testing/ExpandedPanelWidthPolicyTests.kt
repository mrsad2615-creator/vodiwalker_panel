package com.dynova.testing

import com.dynova.domain.engine.resolveExpandedPanelWidthDp
import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.CallStatus
import com.dynova.domain.model.ConnectivityEventKind
import com.dynova.domain.model.DynovaSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class ExpandedPanelWidthPolicyTests {
    private val screenWidthDp = 393f
    private val availableWidthDp = 369f // 393dp display less IslandPlacementEngine's 12dp side margins.

    @Test fun standardActivityTargetsFollowTheMeasuredWebPanelWidthContract() {
        val settings = DynovaSettings(expandedWidthFraction = 0.94f)
        val cases = listOf(
            Case(ActivityVisualCategory.MUSIC, expectedDp = 369f),
            Case(ActivityVisualCategory.CALL, expectedDp = 344f, callStatus = CallStatus.INCOMING),
            Case(ActivityVisualCategory.CALL, expectedDp = 336f, callStatus = CallStatus.ACTIVE),
            Case(ActivityVisualCategory.NOTIFICATION, expectedDp = 360f),
            Case(ActivityVisualCategory.NOTIFICATION, expectedDp = 308f, hasQuickOtp = true),
            Case(ActivityVisualCategory.BATTERY, expectedDp = 336f),
            Case(ActivityVisualCategory.TIMER, expectedDp = 312f),
            Case(ActivityVisualCategory.VOLUME, expectedDp = 308f),
            Case(ActivityVisualCategory.CONNECTIVITY, expectedDp = 337f, connectivity = ConnectivityEventKind.HEADPHONES_CONNECTED),
            Case(ActivityVisualCategory.CONNECTIVITY, expectedDp = 284f, connectivity = ConnectivityEventKind.BLUETOOTH_DISCONNECTED),
            Case(ActivityVisualCategory.DND, expectedDp = 296f),
            Case(ActivityVisualCategory.RINGER, expectedDp = 312f),
            Case(ActivityVisualCategory.FLASHLIGHT, expectedDp = 296f),
            Case(null, expectedDp = 352f)
        )

        cases.forEach { case ->
            assertEquals(
                "category=${case.category} connectivity=${case.connectivity} call=${case.callStatus} otp=${case.hasQuickOtp}",
                case.expectedDp,
                resolveExpandedPanelWidthDp(
                    category = case.category,
                    settings = settings,
                    maxAvailableWidthDp = availableWidthDp,
                    screenWidthDp = screenWidthDp,
                    callStatus = case.callStatus,
                    notificationHasQuickOtp = case.hasQuickOtp,
                    connectivityKind = case.connectivity
                ),
                0.05f
            )
        }
    }

    @Test fun titaniumPanelWidthPreferenceIsAnUpperBoundNotAUniversalPanelWidth() {
        val settings = DynovaSettings(expandedWidthFraction = 0.90f)
        assertEquals(
            353.7f,
            resolveExpandedPanelWidthDp(
                category = ActivityVisualCategory.MUSIC,
                settings = settings,
                maxAvailableWidthDp = availableWidthDp,
                screenWidthDp = screenWidthDp
            ),
            0.05f
        )
        assertEquals(
            312f,
            resolveExpandedPanelWidthDp(
                category = ActivityVisualCategory.TIMER,
                settings = settings,
                maxAvailableWidthDp = availableWidthDp,
                screenWidthDp = screenWidthDp
            ),
            0.05f
        )
        assertEquals(
            296f,
            resolveExpandedPanelWidthDp(
                category = ActivityVisualCategory.FLASHLIGHT,
                settings = settings,
                maxAvailableWidthDp = availableWidthDp,
                screenWidthDp = screenWidthDp
            ),
            0.05f
        )
    }

    @Test fun panelWidthNeverExceedsDisplayOrConfiguredBounds() {
        val configuredWidth = resolveExpandedPanelWidthDp(
            category = ActivityVisualCategory.MUSIC,
            settings = DynovaSettings(expandedWidthFraction = 0.80f),
            maxAvailableWidthDp = 250f,
            screenWidthDp = 260f
        )
        assertEquals(208f, configuredWidth, 0.05f)

        val narrowDisplayWidth = resolveExpandedPanelWidthDp(
            category = ActivityVisualCategory.MUSIC,
            settings = DynovaSettings(expandedWidthFraction = 0.98f),
            maxAvailableWidthDp = 360f,
            screenWidthDp = 280f
        )
        assertEquals(256f, narrowDisplayWidth, 0.05f)
    }

    private data class Case(
        val category: ActivityVisualCategory?,
        val expectedDp: Float,
        val callStatus: CallStatus? = null,
        val hasQuickOtp: Boolean = false,
        val connectivity: ConnectivityEventKind? = null
    )
}
