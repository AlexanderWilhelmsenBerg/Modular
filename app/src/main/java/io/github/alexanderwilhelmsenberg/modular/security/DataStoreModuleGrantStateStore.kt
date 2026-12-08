package io.github.alexanderwilhelmsenberg.modular.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.alexanderwilhelmsenberg.modular.persistence.ProcessPreferenceDataStores
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class DataStoreModuleGrantStateStore(
    context: Context,
    fileName: String = DEFAULT_FILE_NAME,
) : ModuleGrantStateStore {
    private val owner = ownerFor(ProcessPreferenceDataStores.get(context, fileName))

    override val state = owner.state
    override val loadError = owner.loadError

    override suspend fun update(
        transform: (ModuleGrantState) -> ModuleGrantState,
    ): ModuleGrantState = owner.update(transform)

    // The backing store and its live authorization state belong to the process.
    override fun close() = Unit

    private class Owner(private val dataStore: DataStore<Preferences>) {
        private val stateKey = stringPreferencesKey("module_grant_state_json")
        private val writes = Mutex()
        private val mutableState = MutableStateFlow(ModuleGrantState())
        private val mutableLoadError = MutableStateFlow<String?>(null)
        private var writeError: String? = null
        val state = mutableState.asStateFlow()
        val loadError = mutableLoadError.asStateFlow()

        init {
            scope.launch {
                try {
                    dataStore.data.collect {
                        writes.withLock {
                            // Read the current value after acquiring the lock so an older
                            // emission cannot overwrite a grant or revocation just committed.
                            val preferences = dataStore.data.first()
                            runCatching { ModuleGrantStateCodec.decode(preferences[stateKey]) }
                                .fold(::publish, ::publishDecodeFailure)
                        }
                    }
                } catch (failure: IOException) {
                    markUnhealthy(failure, "Module-grant store I/O failure")
                }
            }
        }

        suspend fun update(transform: (ModuleGrantState) -> ModuleGrantState): ModuleGrantState =
            writes.withLock {
                try {
                    var updated: ModuleGrantState? = null
                    dataStore.edit { preferences ->
                        val current = ModuleGrantStateCodec.decode(preferences[stateKey])
                        val next = normalize(transform(current))
                        preferences[stateKey] = ModuleGrantStateCodec.encode(next)
                        updated = next
                    }
                    writeError = null
                    requireNotNull(updated).also(::publish)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    writeError = failure.message ?: "Module-grant store write failure"
                    mutableLoadError.value = writeError
                    throw failure
                }
            }

        private fun publish(state: ModuleGrantState) {
            mutableState.value = state
            mutableLoadError.value = writeError
        }

        private fun publishDecodeFailure(failure: Throwable) {
            markUnhealthy(failure, "Module-grant store decode failure")
            mutableState.value = ModuleGrantState()
        }

        private fun markUnhealthy(failure: Throwable, fallback: String) {
            mutableLoadError.value = failure.message ?: fallback
        }

        private fun normalize(state: ModuleGrantState): ModuleGrantState =
            state.copy(
                records = state.records
                    .map { it.copy(grantedCapabilities = it.grantedCapabilities.toSet()) }
                    .sortedBy { it.identity.key },
            )
    }

    companion object {
        const val DEFAULT_FILE_NAME = "modular-module-grants"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val owners = mutableMapOf<DataStore<Preferences>, Owner>()

        private fun ownerFor(dataStore: DataStore<Preferences>): Owner = synchronized(owners) {
            owners.getOrPut(dataStore) { Owner(dataStore) }
        }
    }
}
