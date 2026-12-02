package dev.hgallery.app

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.hgallery.app.data.MediaActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShareIntentTest {
    private val actions = MediaActions(InstrumentationRegistry.getInstrumentation().targetContext)
    private val first = Uri.parse("content://test/1")
    private val second = Uri.parse("content://test/2")

    @Suppress("DEPRECATION")
    private fun target(uris: List<Uri>): Intent {
        val chooser = actions.buildShareIntent(uris, List(uris.size) { "image/jpeg" })!!
        return chooser.getParcelableExtra(Intent.EXTRA_INTENT)!!
    }

    @Test
    fun oneItemUsesSingleStreamAndReadGrant() {
        val intent = target(listOf(first))
        assertEquals(Intent.ACTION_SEND, intent.action)
        @Suppress("DEPRECATION")
        val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        assertEquals(first, stream)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test
    fun multipleItemsUseMultipleStreamsAndClipData() {
        val intent = target(listOf(first, second))
        assertEquals(Intent.ACTION_SEND_MULTIPLE, intent.action)
        @Suppress("DEPRECATION")
        val streams = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
        assertEquals(listOf(first, second), streams)
        assertNotNull(intent.clipData)
        assertEquals(2, intent.clipData!!.itemCount)
    }
}
