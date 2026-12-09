package io.github.alexanderwilhelmsenberg.modular.ui

import android.Manifest
import android.content.ContentProviderOperation
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.alexanderwilhelmsenberg.modular.MainActivity
import java.util.regex.Pattern
import org.junit.Rule
import org.junit.Test

class ContactSearchIntegrationTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun typedSearchIncludesContactNamesOnlyWhileEnabled() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val name = "ModularContactFixture"
        val resolver = rule.activity.contentResolver
        fun editTestContacts(operation: () -> Uri?): Uri? {
            val automation = instrumentation.uiAutomation
            automation.adoptShellPermissionIdentity(Manifest.permission.WRITE_CONTACTS)
            return try {
                operation()
            } finally {
                automation.dropShellPermissionIdentity()
            }
        }
        val rawContact = checkNotNull(editTestContacts {
            val createContact = ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_TYPE, null).withValue(RawContacts.ACCOUNT_NAME, null).build()
            val setName = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE)
                .withValue(StructuredName.GIVEN_NAME, name).build()
            resolver.applyBatch(ContactsContract.AUTHORITY, arrayListOf(createContact, setName)).first().uri
        })
        try {
            val search = rule.onNodeWithTag("home-search-field")
            search.performClick().performTextInput("ModularContactF")
            rule.onNodeWithText(name).assertDoesNotExist()

            openSearchSettings()
            rule.onNodeWithTag("search-contacts").performSemanticsAction(SemanticsActions.OnClick)
            if (rule.activity.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                val allowButton = By.res(Pattern.compile(".+:id/permission_allow_button"))
                val device = UiDevice.getInstance(instrumentation)
                checkNotNull(device.wait(Until.findObject(allowButton), 10_000)) {
                    "Android Contacts permission prompt did not open"
                }.click()
            }
            closeSearchSettings()
            rule.waitUntil(15_000) { rule.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(name).assertIsDisplayed()
            rule.onNodeWithText("Contact").assertIsDisplayed()

            openSearchSettings()
            rule.onNodeWithTag("search-contacts").performSemanticsAction(SemanticsActions.OnClick)
            closeSearchSettings()
            rule.onNodeWithText(name).assertDoesNotExist()
        } finally {
            editTestContacts {
                resolver.delete(rawContact, null, null)
                null
            }
        }
    }

    private fun openSearchSettings() {
        rule.onNodeWithTag("home-settings").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("settings-list").performScrollToNode(hasTestTag("settings-open-search"))
        rule.onNodeWithTag("settings-open-search").performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun closeSearchSettings() {
        repeat(2) { rule.onNodeWithTag("settings-back").performSemanticsAction(SemanticsActions.OnClick) }
    }
}
