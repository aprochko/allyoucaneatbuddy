package eu.psapps.nyam

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import eu.psapps.nyam.api.Api
import eu.psapps.nyam.ui.AddScreen
import eu.psapps.nyam.ui.AppState
import eu.psapps.nyam.ui.FamilyScreen
import eu.psapps.nyam.ui.MoreScreen
import eu.psapps.nyam.ui.NyamTheme
import eu.psapps.nyam.ui.ProgressScreen
import eu.psapps.nyam.ui.TodayScreen
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the screens against a running nyam server and saves PNGs for a look: set NYAM_TEST_SERVER (and
 * NYAM_TEST_LOGIN / NYAM_TEST_PASSWORD) to run; without it the test is skipped.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensTest {
    @get:Rule val compose = createComposeRule()

    private fun state(): AppState {
        val server = System.getenv("NYAM_TEST_SERVER")
        assumeTrue("NYAM_TEST_SERVER is not set", server != null)
        val state = AppState(Api(ApplicationProvider.getApplicationContext(), server!!))
        runBlocking {
            state.api.login(System.getenv("NYAM_TEST_LOGIN") ?: "admin", System.getenv("NYAM_TEST_PASSWORD") ?: "",
                "robolectric")
            state.load()
        }
        return state
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(1500)
        compose.mainClock.advanceTimeBy(2000)
        compose.waitForIdle()
        val dir = File(System.getenv("NYAM_TEST_SHOTS") ?: "build/shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun today() {
        val s = state()
        compose.setContent { NyamTheme { TodayScreen(s, onAdd = { _, _ -> }) } }
        shot("today")
    }

    @Test fun add() {
        val s = state()
        compose.setContent { NyamTheme { AddScreen(s, null, null, onDone = {}) } }
        shot("add")
    }

    @Test fun newFood() {
        val s = state()
        compose.setContent {
            NyamTheme {
                eu.psapps.nyam.ui.NewFoodPane(s, eu.psapps.nyam.ui.NewFoodDraft("4600000000003", "Пряники", "Яшкино"),
                    aiOn = true, onCancel = {}, onCreated = {})
            }
        }
        shot("new-food")
    }

    @Test fun progress() {
        val s = state()
        compose.setContent { NyamTheme { ProgressScreen(s) } }
        shot("progress")
    }

    @Test fun family() {
        val s = state()
        compose.setContent { NyamTheme { FamilyScreen(s, onOpen = {}) } }
        shot("family")
    }

    @Test fun more() {
        val s = state()
        compose.setContent { NyamTheme { MoreScreen(s) } }
        shot("more")
    }
}
