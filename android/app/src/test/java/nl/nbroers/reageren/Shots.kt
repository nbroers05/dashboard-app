package nl.nbroers.reageren

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Draws a screen without a phone and saves it as build/shots/<name>.png. */
@OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class Shots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    fun shot(name: String, content: @Composable () -> Unit) {
        rule.setContent(content)
        snap(name)
    }

    /** Again, after a tap or a scroll. */
    fun snap(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/$name.png", roborazziOptions = RoborazziOptions(
            recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }
}
