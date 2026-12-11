package io.github.alexanderwilhelmsenberg.modular.capabilities

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract
import io.github.alexanderwilhelmsenberg.modular.moduleapi.GlanceContract.Snapshot
import io.github.alexanderwilhelmsenberg.modular.moduleapi.StandardCapabilities
import io.github.alexanderwilhelmsenberg.modular.moduleapi.capabilities.IWorkspaceGlanceCapability
import io.github.alexanderwilhelmsenberg.modular.modules.BuiltInHomeFeature
import io.github.alexanderwilhelmsenberg.modular.modules.ModuleRecord
import io.github.alexanderwilhelmsenberg.modular.security.AndroidModuleIdentityResolver
import io.github.alexanderwilhelmsenberg.modular.ui.SurfaceBinderCalls
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

internal data class GlanceProvider(
    val component: ComponentName,
    val providerId: String,
    val signerKey: String,
    val label: String,
)

internal data class GlancePlacement(val page: String, val provider: GlanceProvider) {
    val instanceId get() = "glance:$page"
}

internal class WorkspaceGlances(
    context: Context,
    private val router: CapabilityRouter,
) {
    private val preferences = context.getSharedPreferences("workspace-glances", Context.MODE_PRIVATE)
    private val corePackage = context.packageName
    private val identity = AndroidModuleIdentityResolver(context)
    private val coreIdentity = identity.resolve(corePackage).getOrNull()
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val mutablePlacements = MutableStateFlow(readPlacements())

    init {
        coreIdentity?.let { core ->
            val migrated = mutablePlacements.value.map { placement ->
                val source = placement.provider
                val feature = BuiltInHomeFeature.entries.firstOrNull {
                    it.matchesLegacy(source.component.flattenToString(), source.providerId, source.signerKey, core)
                } ?: return@map placement
                placement.copy(provider = source.copy(
                    component = feature.component(corePackage), signerKey = core.key, label = feature.widgetName,
                ))
            }.distinctBy { it.page to it.provider.component }
            if (migrated != mutablePlacements.value) save(migrated)
        }
    }

    val placements = mutablePlacements.asStateFlow()

    fun providers(records: List<ModuleRecord>): List<GlanceProvider> = records.mapNotNull(::provider)
        .distinctBy(GlanceProvider::component).sortedBy(GlanceProvider::label)

    fun demandedComponents(page: String?, records: List<ModuleRecord>): Set<ComponentName> {
        if (page == null || locked()) return emptySet()
        val selected = placements.value.filter { it.page == page }.map { it.provider }
        return records.mapNotNull { record ->
            val placement = selected.firstOrNull { it.component == record.component } ?: return@mapNotNull null
            record.component.takeIf { provider(record)?.matches(placement) == true }
        }.toSet()
    }

    fun add(page: String, provider: GlanceProvider) {
        val current = placements.value
        if (current.count { it.page == page } < MAX_PER_PAGE &&
            current.none { it.page == page && it.provider.component == provider.component }) {
            save(current + GlancePlacement(page, provider))
        }
    }

    fun reorder(placement: GlancePlacement, delta: Int) {
        val current = placements.value
        val indices = current.indices.filter { current[it].page == placement.page }
        val from = indices.indexOf(current.indexOf(placement))
        val to = indices.getOrNull(from + delta) ?: return
        val origin = indices.getOrNull(from) ?: return
        save(current.toMutableList().apply { this[origin] = current[to]; this[to] = placement })
    }

    fun remove(placement: GlancePlacement) = save(placements.value - placement)

    fun retainPages(valid: Set<String>) {
        val current = placements.value
        val retained = current.filter { it.page in valid }
        if (retained != current) save(retained)
    }

    suspend fun snapshot(placement: GlancePlacement, route: CapabilityRoute): Snapshot? =
        run(placement, route) { GlanceContract.decode(it.snapshot) }

    suspend fun perform(placement: GlancePlacement, route: CapabilityRoute, token: String): Boolean {
        if (!isAllowed(placement, route)) return false
        val action = run(placement, route) {
            GlanceContract.requireActionId(token)
            Result.success(it.performAction(token))
        } ?: return false
        val intent = action.getOrNull() ?: return isAllowed(placement, route)
        if (!isAllowed(placement, route) || intent.creatorPackage != placement.provider.component.packageName ||
            intent.creatorUserHandle != Process.myUserHandle() ||
            Build.VERSION.SDK_INT >= 31 && (!intent.isActivity || !intent.isImmutable)) {
            Log.d(TAG, "Glance detail does not match its authorized provider")
            return false
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    .toBundle()
                intent.send(null, 0, null, null, null, null, options)
            } else {
                intent.send()
            }
        }.onFailure { Log.d(TAG, "Glance detail launch failed: ${it.javaClass.simpleName}") }.isSuccess
    }

    private suspend fun <T> run(
        placement: GlancePlacement,
        route: CapabilityRoute,
        call: (IWorkspaceGlanceCapability) -> T,
    ): T? {
        if (!isAllowed(placement, route)) return null
        return try {
            SurfaceBinderCalls.run(2_500) {
                check(isAllowed(placement, route))
                val binder = runBlocking { router.acquireModuleBinder(route, placement.instanceId).getOrThrow() }
                check(isAllowed(placement, route))
                call(IWorkspaceGlanceCapability.Stub.asInterface(binder))
            }.takeIf { isAllowed(placement, route) }
        } catch (_: TimeoutCancellationException) {
            Log.d(TAG, "Glance request timed out")
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.d(TAG, "Glance request failed: ${failure.javaClass.simpleName}")
            null
        }
    }

    private fun locked() = keyguard?.isDeviceLocked == true

    private fun isAllowed(placement: GlancePlacement, route: CapabilityRoute): Boolean {
        val source = placement.provider
        return !locked() && placement in placements.value && route in router.routes.value &&
            route.capability == StandardCapabilities.WorkspaceGlance && route.providerKind == CapabilityProviderKind.MODULE &&
            route.component == source.component && route.providerId == source.providerId &&
            identity.resolve(source.component.packageName).getOrNull()?.key == source.signerKey
    }

    private fun provider(record: ModuleRecord): GlanceProvider? {
        val descriptor = record.descriptor ?: return null
        if (!record.enabled || StandardCapabilities.WorkspaceGlance.wireValue !in descriptor.providedCapabilities) return null
        val signer = identity.resolve(record.component.packageName).getOrNull()?.key ?: return null
        val builtIn = BuiltInHomeFeature.forComponent(record.component, corePackage)
        return GlanceProvider(record.component, descriptor.moduleId, signer, builtIn?.widgetName ?: descriptor.displayName)
    }

    private fun GlanceProvider.matches(other: GlanceProvider) =
        component == other.component && providerId == other.providerId && signerKey == other.signerKey

    private fun readPlacements(): List<GlancePlacement> = runCatching {
        val raw = JSONArray(preferences.getString("placements", "[]"))
        List(minOf(raw.length(), 132)) { index ->
            val item = raw.getJSONObject(index)
            val component = requireNotNull(ComponentName.unflattenFromString(item.getString("component")))
            GlancePlacement(item.getString("page"), GlanceProvider(component, item.getString("id"),
                item.getString("signer"), item.getString("label")))
        }
    }.getOrDefault(emptyList())

    private fun save(next: List<GlancePlacement>) {
        val json = JSONArray(next.map { (page, provider) ->
            JSONObject().put("page", page).put("component", provider.component.flattenToString())
                .put("id", provider.providerId).put("signer", provider.signerKey).put("label", provider.label)
        })
        preferences.edit().putString("placements", json.toString()).apply()
        mutablePlacements.value = next
    }

    private companion object {
        const val TAG = "WorkspaceGlance"
        const val MAX_PER_PAGE = 4
    }
}
