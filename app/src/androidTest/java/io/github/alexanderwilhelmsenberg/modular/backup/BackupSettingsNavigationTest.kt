package io.github.alexanderwilhelmsenberg.modular.backup

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import io.github.alexanderwilhelmsenberg.modular.MainActivity
import org.junit.Rule
import org.junit.Test

class BackupSettingsNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun backupAndRestoreIsReachableFromAdvancedSettings() {
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("home-settings").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("home-settings").performClick()
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-open-advanced"))
        compose.onNodeWithTag("settings-open-advanced").performClick()
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-open-backup"))
        compose.onNodeWithTag("settings-open-backup").performClick()
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("backup-create"))
        compose.onNodeWithTag("backup-create").assertIsDisplayed()
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("backup-choose-location"))
        compose.onNodeWithTag("backup-choose-location").assertIsDisplayed()
        compose.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("backup-open"))
        compose.onNodeWithTag("backup-open").assertIsDisplayed()
        compose.onNodeWithTag("settings-back").performClick()
        compose.onNodeWithText("Advanced").assertIsDisplayed()
    }
}
