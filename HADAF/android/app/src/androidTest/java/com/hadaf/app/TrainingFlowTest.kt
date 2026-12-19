package com.hadaf.app

import android.content.Context
import android.content.pm.PackageManager
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hadaf.app.data.HistoryStore
import com.hadaf.app.domain.ReadingMaterials
import com.hadaf.app.ui.MainActivity
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrainingFlowTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    @Before fun setup() {
        context.deleteDatabase("hadaf.db")
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("fa", false).putBoolean("light", false).commit()
    }
    @After fun cleanup() { context.deleteDatabase("hadaf.db") }
    private fun walk(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { walk(view.getChildAt(it)) } else emptyList()
    private fun MainActivity.allViews() = walk(window.decorView)
    private fun MainActivity.click(text: String) {
        val b = allViews().filterIsInstance<Button>().single { it.text.toString() == text }
        assertTrue("Could not click $text", b.performClick())
    }
    private fun MainActivity.texts() = allViews().filterIsInstance<TextView>().map { it.text.toString() }
    @Test fun fourTasksCompleteAndPersist() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { a ->
                a.click("VISION  ·  Visual search"); a.click("Start")
                repeat(5) {
                    val diamond = a.allViews().filterIsInstance<Button>().single { it.contentDescription?.toString() == "Diamond" }
                    assertTrue(diamond.performClick())
                }
                assertTrue(a.texts().contains("Session complete")); a.click("Back to home")
                a.click("TYPE  ·  Copy text"); a.click("Start")
                val prompt = a.texts().first { it in listOf("Small steps create lasting habits.", "A quiet morning can help us focus.", "Practice is a journey, not a race.") }
                a.allViews().filterIsInstance<EditText>().single().setText(prompt)
                a.click("Finish"); assertTrue(a.texts().contains("Session complete")); a.click("Back to home")
                a.click("READ  ·  Read and answer"); a.click("Start")
                val item = ReadingMaterials.items.single { it.passageEn in a.texts() }
                a.click(item.choicesEn[item.correctIndex]); assertTrue(a.texts().contains("Session complete")); a.click("Back to home")
                a.click("BRAIN  ·  Mental arithmetic"); a.click("Start")
                repeat(5) {
                    val question = a.texts().single { Regex("\\d+ \\+ \\d+ = \\?").matches(it) }
                    val numbers = Regex("\\d+").findAll(question).map { it.value.toInt() }.toList()
                    a.allViews().filterIsInstance<EditText>().single().setText((numbers[0] + numbers[1]).toString())
                    a.click("Submit answer")
                }
                assertTrue(a.texts().contains("Session complete")); a.click("Back to home")
                a.click("Local history")
                assertTrue(a.texts().any { it.startsWith("VISION") })
                assertTrue(a.texts().any { it.startsWith("TYPE") })
                assertTrue(a.texts().any { it.startsWith("READ") })
                assertTrue(a.texts().any { it.startsWith("BRAIN") })
            }
        }
        HistoryStore(context).use { store ->
            val entries = store.all()
            assertEquals(4, entries.size)
            assertEquals(5, entries.single { it.lab == "VISION" }.correct)
            assertEquals(5, entries.single { it.lab == "BRAIN" }.correct)
            assertEquals(1, entries.single { it.lab == "READ" }.correct)
        }
    }
    @Test fun appDoesNotRequestInternet() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertFalse((info.requestedPermissions ?: emptyArray()).contains("android.permission.INTERNET"))
    }
}
