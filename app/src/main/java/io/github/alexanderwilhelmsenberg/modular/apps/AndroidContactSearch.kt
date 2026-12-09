package io.github.alexanderwilhelmsenberg.modular.apps

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.SQLException
import android.net.Uri
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.provider.ContactsContract.Contacts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class ContactSearchMatch(val lookupUri: Uri, val name: String)

/** Contact names and lookup URIs live only in the current set of search results. */
internal class AndroidContactSearch(private val context: Context) {
    fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    suspend fun find(query: String): List<ContactSearchMatch> = suspendCancellableCoroutine { continuation ->
        val cancellation = CancellationSignal()
        continuation.invokeOnCancellation { cancellation.cancel() }
        Dispatchers.IO.dispatch(continuation.context) {
            if (cancellation.isCanceled) return@dispatch
            try {
                continuation.resume(find(query, cancellation))
            } catch (failure: Exception) {
                continuation.resumeWithException(failure)
            }
        }
    }

    private fun find(query: String, cancellation: CancellationSignal): List<ContactSearchMatch> {
        if (!hasPermission() || query.length !in 1..160 || query.startsWith('=') ||
            query.isBlank() || query.any(Char::isISOControl)) return emptyList()
        val uri = Contacts.CONTENT_FILTER_URI.buildUpon().appendPath(query).build()
        val projection = arrayOf(Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY)
        return try {
            context.contentResolver.query(uri, projection, null, null, Contacts.SORT_KEY_PRIMARY, cancellation)
                ?.use { cursor ->
                    buildList {
                        val seen = HashSet<Uri>()
                        while (size < 16 && !cancellation.isCanceled && cursor.moveToNext()) {
                            val key = cursor.getString(1) ?: continue
                            val name = cursor.getString(2)?.trim()?.takeIf(String::isNotEmpty) ?: continue
                            val lookup = Contacts.getLookupUri(cursor.getLong(0), key) ?: continue
                            if (seen.add(lookup)) add(ContactSearchMatch(lookup, name))
                        }
                    }
                }.orEmpty()
        } catch (_: OperationCanceledException) {
            emptyList()
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: SQLException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
    }

    fun open(match: ContactSearchMatch): Boolean {
        if (!hasPermission()) return false
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, match.lookupUri))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
