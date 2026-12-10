package io.github.alexanderwilhelmsenberg.modular.ui

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import io.github.alexanderwilhelmsenberg.modular.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DrawerReachabilityIntegrationTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun switchingRailSideMovesTheWholeHitLane() {
        val store = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("drawer_reachability", Context.MODE_PRIVATE)
        val original = DrawerPreferences.load(store)
        try {
            rule.onNodeWithTag("home-settings").performClick()
            rule.onNodeWithTag("settings-open-appearance").performClick()
            rule.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("alphabet-side-setting"))
            rule.onNodeWithTag("alphabet-side-setting").performClick()
            rule.onNodeWithTag("alphabet-side:LEFT").performClick()
            repeat(2) { rule.onNodeWithTag("settings-back").performClick() }
            waitFor("alphabet-hit-lane")
            val lane = rule.onNodeWithTag("alphabet-hit-lane").fetchSemanticsNode().boundsInRoot
            assertTrue(lane.center.x < rule.onRoot().fetchSemanticsNode().boundsInRoot.center.x)
        } finally {
            original.save(store)
        }
    }

    @Test fun hardwareLettersUseTheRailAndControlFFocusesSearch() {
        waitFor("alphabet-rail")
        val section = ('A'..'Z').first { rule.onAllNodesWithTag("rail:$it").fetchSemanticsNodes().isNotEmpty() }
        press(KeyEvent.KEYCODE_A + (section - 'A'), KeyEvent.META_ALT_ON)
        waitFor("section:$section")
        rule.onNodeWithTag("section:$section").assertIsDisplayed()
        press(KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON)
        rule.onNodeWithTag("home-search-field").assertIsFocused()
    }

    private fun waitFor(tag: String) {
        rule.waitUntil(15_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun press(key: Int, modifiers: Int) {
        val now = android.os.SystemClock.uptimeMillis()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.sendKeySync(KeyEvent(now, now, KeyEvent.ACTION_DOWN, key, 0, modifiers))
        instrumentation.sendKeySync(KeyEvent(now, now, KeyEvent.ACTION_UP, key, 0, modifiers))
    }
}
