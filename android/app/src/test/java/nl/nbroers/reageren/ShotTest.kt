package nl.nbroers.reageren

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ShotTest : Shots() {
    @Test fun hello() {
        shot("hello") { Text("Dashboard") }
        rule.onNodeWithText("Dashboard").assertIsDisplayed()
        assertTrue(File("build/shots/hello.png").length() > 0)
    }
}
