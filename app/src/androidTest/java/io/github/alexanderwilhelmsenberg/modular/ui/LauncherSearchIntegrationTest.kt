package io.github.alexanderwilhelmsenberg.modular.ui

import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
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
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("Visibility fixture").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Visibility fixture").performTouchInput { longClick() }
        waitFor("app-action:shortcuts")
        rule.onNodeWithTag("app-action:shortcuts").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Fixture shortcut").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Pin to pop-up").performClick()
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
        rule.onNodeWithText("Independent surface test module").performClick()
        rule.onNodeWithTag("settings-back").performClick()
        rule.onNodeWithTag("settings-back").performClick()

        waitFor("home-search-field")
        rule.onNodeWithTag("home-search-field").performClick().performTextInput("Search sample")
        rule.waitUntil(15_000) {
            rule.onAllNodesWithText("Search sample dashboard").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Search sample dashboard").performClick()
        rule.onNodeWithTag("home-search-field").performTextInput("sample")
        rule.onNodeWithText("Sample record").assertDoesNotExist()
        rule.onNodeWithText("Search", substring = false).performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Sample record").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Sample record").assertIsDisplayed()
    }

    private fun waitFor(tag: String) {
        rule.waitUntil(15_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }
}
