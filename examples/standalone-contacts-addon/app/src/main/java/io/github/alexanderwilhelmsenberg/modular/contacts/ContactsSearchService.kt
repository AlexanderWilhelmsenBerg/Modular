package io.github.alexanderwilhelmsenberg.modular.contacts

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.provider.ContactsContract.Contacts
import io.github.alexanderwilhelmsenberg.modular.moduleapi.LauncherSearchContract
import io.github.alexanderwilhelmsenberg.modular.moduleapi.LauncherSearchContract.Row
import io.github.alexanderwilhelmsenberg.modular.moduleapi.StandardCapabilities
import io.github.alexanderwilhelmsenberg.modular.modulesdk.BaseModuleService
import io.github.alexanderwilhelmsenberg.modular.modulesdk.LauncherSearchEndpoint
import io.github.alexanderwilhelmsenberg.modular.modulesdk.ModuleInstanceContext
import io.github.alexanderwilhelmsenberg.modular.modulesdk.TrustedCorePolicy
import java.util.UUID

internal fun Context.canReadContacts() =
    checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

class ContactsSearchService : BaseModuleService() {
    override val descriptorJson by lazy {
        resources.openRawResource(R.raw.module_descriptor).bufferedReader().use { it.readText() }
    }

    override val trustedCorePolicy = TrustedCorePolicy.pinned(mapOf(
        TrustedCorePolicy.CORE_DEBUG_PACKAGE to setOf("fa9ab6f9a0771e5b29feec3ced42136387995e5f31ef5d75c9a0384259096f88"),
        TrustedCorePolicy.CORE_RELEASE_PACKAGE to setOf("631f4dcb3498006ae23755926ce3d4ac859fd9d1eb5806c5ca28d2de041f4280"),
    ))

    override fun createCapability(context: ModuleInstanceContext, capabilityId: String): IBinder? {
        if (capabilityId != StandardCapabilities.LauncherSearch.wireValue) return null
        return object : LauncherSearchEndpoint(context) {
            private val matches = ContactTargets()

            init { context.onRevoke(matches::clear) }

            override fun actions() = if (canReadContacts())
                listOf(Row("contacts", "Search Contacts", "people address book names", scope = true))
            else listOf(Row("setup", "Set up Contacts search", "permission people address book"))

            override fun query(scopeId: String, query: String, cancelled: () -> Boolean): List<Row> {
                if (!canReadContacts() || cancelled()) return emptyList()
                val uri = Uri.withAppendedPath(Contacts.CONTENT_FILTER_URI, Uri.encode(query))
                val projection = arrayOf(Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY)
                val args = Bundle().apply {
                    putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, LauncherSearchContract.MAX_RESULTS)
                }
                return contentResolver.query(uri, projection, args, null)?.use { cursor ->
                    buildList {
                        while (size < LauncherSearchContract.MAX_RESULTS && !cancelled() &&
                            canReadContacts() && cursor.moveToNext()) {
                            val lookup = cursor.getString(1)?.let { Contacts.getLookupUri(cursor.getLong(0), it) }
                            val name = cursor.getString(2)?.filterNot(Char::isISOControl)?.take(140)?.trim()
                            if (lookup != null && !name.isNullOrEmpty()) add(Row(matches.put(lookup), name))
                        }
                    }
                }.orEmpty()
            }

            override fun open(actionId: String): PendingIntent? {
                val service = this@ContactsSearchService
                val intent = if (actionId == "setup") Intent(service, ContactsSettingsActivity::class.java) else {
                    if (!canReadContacts()) return null
                    val uri = matches.take(actionId) ?: return null
                    val token = contactHandoffs.put(uri)
                    Intent(service, ViewContactActivity::class.java).setIdentifier(token).putExtra("handoff", token)
                }
                return PendingIntent.getActivity(service, 0, intent,
                    PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE)
            }
        }
    }
}

internal val contactHandoffs = ContactTargets()

internal class ContactTargets {
    private data class Target(val uri: Uri, val expiresAt: Long)
    private val targets = linkedMapOf<String, Target>()

    @Synchronized fun put(uri: Uri): String {
        val now = SystemClock.elapsedRealtime()
        targets.entries.removeAll { it.value.expiresAt <= now }
        if (targets.size >= 48) targets.remove(targets.keys.first())
        val id = UUID.randomUUID().toString()
        targets[id] = Target(uri, now + 120_000L)
        return id
    }

    @Synchronized fun take(id: String): Uri? = targets.remove(id)
        ?.takeIf { it.expiresAt > SystemClock.elapsedRealtime() }?.uri

    @Synchronized fun clear() { targets.clear() }
}
