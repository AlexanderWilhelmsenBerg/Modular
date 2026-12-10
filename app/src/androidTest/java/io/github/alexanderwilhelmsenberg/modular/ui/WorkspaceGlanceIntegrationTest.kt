package io.github.alexanderwilhelmsenberg.modular.ui

import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.alexanderwilhelmsenberg.modular.MainActivity
import java.util.regex.Pattern
import org.junit.Assume.assumeTrue
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WorkspaceGlanceIntegrationTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Suppress("DEPRECATION")
    @Test fun agendaRequiresPlacementAndOpensStandalonePermissionSetup() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val suffix = ".debug".takeIf { context.packageName.endsWith(".debug") }.orEmpty()
        val calendarPackage = "io.github.alexanderwilhelmsenberg.modular.addon.calendar$suffix"
        assumeTrue(runCatching {
            context.packageManager.getPackageInfo(calendarPackage, PackageManager.GET_ACTIVITIES)
        }.isSuccess)
        val providerId = "io.github.alexanderwilhelmsenberg.modular.calendar"
        val blockTag = "glance:$providerId"
        rule.waitUntil(15_000) {
            rule.onAllNodesWithTag("workspace-home").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag(blockTag).assertDoesNotExist()

        openPicker()
        val addTag = "glance-add:$providerId"
        rule.waitUntil(15_000) { rule.onAllNodesWithTag(addTag).fetchSemanticsNodes().isNotEmpty() }

        val search = rule.onNodeWithTag("widget-picker-search")
        search.performTextInput("no such widget")
        rule.onNodeWithText("No matching widgets.").assertIsDisplayed()
        search.performTextClearance()
        search.performTextInput("CALENDAR")
        rule.onNodeWithTag("glance-add:io.github.alexanderwilhelmsenberg.modular.weather").assertDoesNotExist()
        rule.onNodeWithTag(addTag).performClick()
        rule.onNodeWithText("Done").performClick()
        rule.waitUntil(18_000) { rule.onAllNodesWithText("Set up").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(blockTag).assertIsDisplayed()

        rule.onNodeWithText("Set up").performClick()
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val providerVisible = device.wait(Until.hasObject(By.pkg(calendarPackage)), 10_000)
        assertTrue("Calendar setup Activity did not open. Foreground: ${device.currentPackageName}", providerVisible)
        val permissionAction = By.text(Pattern.compile("Allow calendar access", Pattern.CASE_INSENSITIVE))
        assertTrue("Calendar setup did not expose the permission action",
            device.wait(Until.hasObject(permissionAction), 10_000))
        device.pressBack()
        rule.waitUntil(15_000) {
            rule.onAllNodesWithTag("workspace-home").fetchSemanticsNodes().isNotEmpty()
        }

        openPicker()
        rule.onNodeWithText("Remove").performClick()
        rule.onNodeWithText("Done").performClick()
        rule.onNodeWithTag(blockTag).assertDoesNotExist()
    }

    private fun openPicker() {
        rule.onNodeWithTag("workspace-home").performScrollToIndex(0)
        rule.onNodeWithTag("workspace-empty-edit-space").performTouchInput { longClick() }
        rule.onNodeWithTag("workspace-menu-add-widget").performClick()
    }
}
