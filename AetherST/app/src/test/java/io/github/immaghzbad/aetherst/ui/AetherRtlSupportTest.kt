package io.github.immaghzbad.aetherst.ui

import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AetherRtlSupportTest {
    @Test
    fun androidFrameworkRtlSupportIsEnabledForPersianChromeAndSystemSurfaces() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        assertTrue(
            "The app supports framework RTL as well as its explicit Compose layout direction",
            (context.applicationInfo.flags and ApplicationInfo.FLAG_SUPPORTS_RTL) != 0,
        )
    }
}
