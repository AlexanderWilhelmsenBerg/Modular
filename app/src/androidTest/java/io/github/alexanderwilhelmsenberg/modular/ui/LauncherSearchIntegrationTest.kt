package io.github.alexanderwilhelmsenberg.modular.ui

import android.os.Process
import android.os.UserManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToLog
import org.junit.Assert.assertTrue
import io.github.alexanderwilhelmsenberg.modular.MainActivity
import org.junit.Rule
import org.junit.Test

class LauncherSearchIntegrationTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun searchAnExplicitCalculationAndReturnToHome() {
        waitFor("home-search-field")
        rule.onNodeWithTag("home-search-field").performClick().performTextInput("= 12 * 5")
        waitFor("search-result:calculator")
        rule.onNodeWithText("60").assertIsDisplayed()
        rule.onNodeWithTag("home-search-clear").performClick()
        rule.onNodeWithTag("launcher-search-results").assertDoesNotExist()
        rule.onNodeWithTag("workspace-apps-action").assertIsDisplayed()
    }

    @Test fun longPressOffersAndPinsTheAndroidDeclaredShortcut() {
        waitFor("home-search-field")
        rule.onNodeWithTag("home-search-field").performClick().performTextInput("Visibility fixture")
        val profile = rule.activity.getSystemService(UserManager::class.java).getSerialNumberForUser(Process.myUserHandle())
        val tag = "app-row:$profile:io.github.alexanderwilhelmsenberg.modular.testlauncher/android.app.Activity"
        waitFor(tag)
        rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnLongClick)
        waitFor("app-action:shortcuts")
        rule.onNodeWithTag("app-action:shortcuts").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Fixture shortcut").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Pin to pop-up").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Edit pop-up").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Fixture shortcut").assertIsDisplayed()
    }

    @Test fun externalProviderContributesActionsOnlyWithGrantAndScopedSubmit() {
        waitFor("home-search-field")
        val search = rule.onNodeWithTag("home-search-field")
        search.performClick().performTextInput("Search sample")
        rule.onNodeWithText("Search sample dashboard").assertDoesNotExist()
        rule.onNodeWithTag("home-settings").performClick()
        waitFor("settings-list")
        rule.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-open-search"))
        rule.onNodeWithTag("settings-open-search").performClick()
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("Independent surface test module").fetchSemanticsNodes().isNotEmpty()
        }
        val source = rule.onNodeWithTag("search-source:io.github.alexanderwilhelmsenberg.modular.testsurface/" +
            "io.github.alexanderwilhelmsenberg.modular.testsurface.SurfaceModuleService:")
        source.performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle {
            assertTrue(rule.activity.getSharedPreferences("launcher_search", 0).getStringSet("providers", emptySet())
                .orEmpty().isNotEmpty())
        }
        rule.onNodeWithTag("settings-back").performClick()
        rule.onNodeWithTag("settings-back").performClick()

        waitFor("home-search-field")
        rule.onNodeWithTag("home-search-field").assertTextContains("Search sample")
        try {
            rule.waitUntil(15_000) {
                rule.onAllNodesWithText("Search sample dashboard").fetchSemanticsNodes().isNotEmpty()
            }
        } catch (failure: Exception) {
            rule.onRoot().printToLog("LauncherSearchTest")
            throw failure
        }
        rule.onNodeWithText("Search sample dashboard").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("home-search-field").performTextInput("sample")
        rule.onNodeWithText("Sample record").assertDoesNotExist()
        rule.onNodeWithText("Search", substring = false).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Sample record").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Sample record").assertIsDisplayed()
    }

    private fun waitFor(tag: String) {
        rule.waitUntil(15_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }
}
