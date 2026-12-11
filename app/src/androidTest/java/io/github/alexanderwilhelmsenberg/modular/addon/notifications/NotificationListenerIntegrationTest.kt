@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package io.github.alexanderwilhelmsenberg.modular.addon.notifications

import android.content.ComponentName
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationListenerIntegrationTest {
    @Test
    fun liveNotificationRequiresSelectedAppAndRejectsStaleActions() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = NotificationPreferences(context)
        val shellPackage = "com.android.shell"
        val listener = ComponentName(context, ModularNotificationListener::class.java).flattenToString()
        fun shell(command: String): String =
            ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
                .bufferedReader().use { it.readText() }
        // UiAutomation's shell invocation splits arguments on spaces without shell quote handling.
        fun post(message: String) {
            val output = shell("cmd notification post -v -t ModularFixture phase4-fixture $message")
            assertTrue("Shell failed to post the test notification: $output", output.contains("posted:"))
        }
        fun find() = NotificationAccess.active(context, setOf(shellPackage)).firstOrNull {
            it.value.tag == "phase4-fixture"
        }

        shell("cmd notification allow_listener $listener")
        try {
            checkNotNull(waitFor { Unit.takeIf { NotificationAccess.available(context) } })
            post("first-reminder")
            assertNull(find())
            prefs.setAllowed(shellPackage, true)
            val first = checkNotNull(waitFor { find() }) { "Selected shell notification was not loaded" }
            assertTrue("Fixture contains first post", first.detailText() == "first-reminder")
            post("replacement")
            val changed = checkNotNull(waitFor { find()?.takeIf { it.detailText() == "replacement" } })
            assertFalse("Old action was revoked", NotificationAccess.dismiss(context, first.ref))
            assertTrue("Live item can be dismissed", NotificationAccess.dismiss(context, changed.ref))
            checkNotNull(waitFor { Unit.takeIf { find() == null } })
            post("permission-revocation")
            checkNotNull(waitFor { find() })
            shell("cmd notification disallow_listener $listener")
            checkNotNull(waitFor { Unit.takeIf { !NotificationAccess.available(context) } })
            assertNull(find())
        } finally {
            prefs.setAllowed(shellPackage, false)
            shell("cmd notification disallow_listener $listener")
        }
    }

    private fun <T : Any> waitFor(condition: () -> T?): T? {
        val until = SystemClock.elapsedRealtime() + 10_000
        do {
            condition()?.let { return it }
            SystemClock.sleep(80L)
        } while (SystemClock.elapsedRealtime() < until)
        return null
    }
}
