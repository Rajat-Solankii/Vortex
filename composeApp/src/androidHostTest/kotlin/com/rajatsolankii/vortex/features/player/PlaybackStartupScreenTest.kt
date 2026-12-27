package com.rajatsolankii.vortex.features.player

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.rajatsolankii.vortex.core.ui.NuvioTheme
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-w360dp-h640dp-port")
class PlaybackStartupScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun eachStageShowsTheTitleAndAllowsCancellation() {
        val stage = mutableStateOf(PlaybackStartupStage.Loading)
        var cancellations = 0
        compose.setContent {
            NuvioTheme {
                PlaybackStartupScreen("Test movie", stage.value) { cancellations++ }
            }
        }
        val labels = listOf("Loading data", "Selecting server", "Finding the best node", "Preparing playback")
        PlaybackStartupStage.entries.forEachIndexed { index, step ->
            compose.runOnIdle { stage.value = step }
            compose.onNodeWithText("Test movie").assertIsDisplayed()
            compose.onNodeWithText(labels[index], substring = true).assertIsDisplayed()
            compose.onNodeWithText("Cancel").assertIsDisplayed().performClick()
        }
        compose.runOnIdle { assertEquals(labels.size, cancellations) }
    }
}
