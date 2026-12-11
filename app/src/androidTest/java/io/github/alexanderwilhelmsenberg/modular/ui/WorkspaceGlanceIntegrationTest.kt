package io.github.alexanderwilhelmsenberg.modular.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import android.content.Context
import io.github.alexanderwilhelmsenberg.modular.MainActivity
import io.github.alexanderwilhelmsenberg.modular.addon.notifications.NotificationPreferences
import java.time.DayOfWeek
import io.github.alexanderwilhelmsenberg.modular.modules.BuiltInHomeFeature
import io.github.alexanderwilhelmsenberg.modular.organization.OrganizationBatch
import io.github.alexanderwilhelmsenberg.modular.organization.OrganizationEdit
import io.github.alexanderwilhelmsenberg.modular.organization.OrganizationStore
import java.util.regex.Pattern
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WorkspaceGlanceIntegrationTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun builtInWidgetsAreSearchableAndAgendaOpensCoreSetup() {
        val core = InstrumentationRegistry.getInstrumentation().targetContext.packageName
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
        search.performTextInput("Now Playing")
        rule.onNodeWithTag("glance-add:${BuiltInHomeFeature.NOTIFICATIONS.providerId}").assertIsDisplayed()
        search.performTextClearance()
        search.performTextInput("Forecast")
        rule.onNodeWithTag("glance-add:${BuiltInHomeFeature.WEATHER.providerId}").assertIsDisplayed()
        search.performTextClearance()
        search.performTextInput("CALENDAR")
        rule.onNodeWithTag("glance-add:io.github.alexanderwilhelmsenberg.modular.weather").assertDoesNotExist()
        rule.onNodeWithTag(addTag).performClick()
        rule.onNodeWithText("Done").performClick()
        rule.waitUntil(18_000) { rule.onAllNodesWithText("Set up").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(blockTag).assertIsDisplayed()

        rule.onNodeWithText("Set up").performClick()
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val permissionAction = By.text(Pattern.compile("Allow calendar access", Pattern.CASE_INSENSITIVE)).pkg(core)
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

    @Test fun notificationSettingsUseTheSettingsMenuAndSaveOneDay() {
        val context = rule.activity
        val preferences = NotificationPreferences(context)
        val original = preferences.digest
        val storage = context.getSharedPreferences("notification_choices", Context.MODE_PRIVATE)
        val day = DayOfWeek.SATURDAY
        val originalDay = original.quietHours(day)
        try {
            val activeDay = if (originalDay.startMinute == originalDay.endMinute) originalDay.copy(endMinute = (originalDay.endMinute + 1) % 1440)
                else originalDay
            preferences.setQuietHours(day, activeDay.copy(enabled = true))
            openProductivitySettings()
            rule.onNodeWithTag("settings-built-in:NOTIFICATIONS").performScrollTo().performClick()
            rule.onNodeWithTag("notification-access").assertIsDisplayed()
            rule.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("notification-quiet-hours"))
            rule.onNodeWithTag("notification-quiet-hours").performScrollTo().performClick()

            val rowTag = "notification-quiet-day:${day.name}"
            rule.onNodeWithTag("settings-list").performScrollToNode(hasTestTag(rowTag))
            rule.onNodeWithTag(rowTag).performScrollTo().performClick()
            rule.onNodeWithTag("quiet-day-enabled").assertIsOn().performClick()
            rule.onNodeWithTag("quiet-day-save").performClick()
            assertFalse(preferences.digest.quietHours(day).enabled)
            assertEquals(original.quietHours(DayOfWeek.FRIDAY), preferences.digest.quietHours(DayOfWeek.FRIDAY))
            assertEquals(original.quietHours(DayOfWeek.SUNDAY), preferences.digest.quietHours(DayOfWeek.SUNDAY))

            rule.onNodeWithTag("settings-back").performClick()
            rule.onNodeWithTag("notification-access").assertIsDisplayed()
            rule.onNodeWithTag("settings-back").performClick()
            rule.onNodeWithTag("settings-built-in:NOTIFICATIONS").assertIsDisplayed()
        } finally {
            if (day in original.dayOverrides) {
                preferences.setQuietHours(day, originalDay)
            } else {
                val key = "quiet_day_${day.value}"
                storage.edit().remove("${key}_start").remove("${key}_end").remove("${key}_enabled").apply()
            }
        }
    }

    @Test fun inboxCanBeAddedAndSwipedTo() {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val core = rule.activity.packageName
        val store = OrganizationStore(rule.activity)
        val component = BuiltInHomeFeature.NOTIFICATIONS.componentKey(core)
        openProductivitySettings()
        rule.onNodeWithTag("settings-open-home").performClick()

        try {
            rule.onNodeWithTag("workspace-add-module:$component").performScrollTo().performClick()
            rule.onNodeWithText("Right of Home").performClick()
            rule.waitUntil(15_000) {
                runBlocking { store.currentSnapshot().modulePages.any { it.component == component } }
            }
            repeat(3) { rule.onNodeWithTag("settings-back").performClick() }
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("workspace-home").fetchSemanticsNodes().isNotEmpty() }
            val pages = rule.onNodeWithTag("launcher-pages")
            pages.performTouchInput { swipeLeft() }
            rule.onNodeWithTag("launcher-page:module:$component").assertIsDisplayed()
            assertTrue("Swiping from Home did not show the built-in Inbox",
                device.wait(Until.hasObject(By.text("Inbox").pkg(core)), 10_000))
            pages.performTouchInput { swipeRight() }
            rule.onNodeWithTag("workspace-home").assertIsDisplayed()
        } finally {
            runBlocking {
                if (store.currentSnapshot().modulePages.any { it.placementId == component }) {
                    store.update(OrganizationBatch(listOf(OrganizationEdit.RemoveModulePage(component)))).getOrThrow()
                }
            }
        }
    }

    private fun openProductivitySettings() {
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("home-settings").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("home-settings").performClick()
        rule.onNodeWithTag("settings-open-productivity").performClick()
    }

    private fun openPicker() {
        rule.onNodeWithTag("workspace-home").performScrollToIndex(0)
        rule.onNodeWithTag("workspace-empty-edit-space").performTouchInput { longClick() }
        rule.onNodeWithTag("workspace-menu-add-widget").performClick()
    }
}
