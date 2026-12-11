package io.github.alexanderwilhelmsenberg.modular

import android.Manifest
import android.os.Bundle
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.pm.ServiceInfo
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import android.widget.Toast
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.core.content.FileProvider
import androidx.compose.foundation.lazy.rememberLazyListState
import io.github.alexanderwilhelmsenberg.modular.ui.BuiltInInboxPage
import io.github.alexanderwilhelmsenberg.modular.ui.HomeScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.window.DialogProperties
import io.github.alexanderwilhelmsenberg.modular.backup.BackupComponent
import io.github.alexanderwilhelmsenberg.modular.backup.BackupController
import io.github.alexanderwilhelmsenberg.modular.backup.BackupProviderIdentity
import io.github.alexanderwilhelmsenberg.modular.ui.BackupSettings
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import io.github.alexanderwilhelmsenberg.modular.addon.notifications.ACTION_NOTIFICATION_SETTINGS
import io.github.alexanderwilhelmsenberg.modular.appearance.AppearanceHomeControls
import io.github.alexanderwilhelmsenberg.modular.appearance.HomeBackground
import io.github.alexanderwilhelmsenberg.modular.appearance.applyHomeWindowAppearance
import io.github.alexanderwilhelmsenberg.modular.capabilities.FeaturedAppsClient
import io.github.alexanderwilhelmsenberg.modular.capabilities.LauncherSearchClient
import io.github.alexanderwilhelmsenberg.modular.capabilities.LauncherNotificationsClient
import io.github.alexanderwilhelmsenberg.modular.capabilities.LauncherSearchSource
import io.github.alexanderwilhelmsenberg.modular.capabilities.ProviderSearchAction
import io.github.alexanderwilhelmsenberg.modular.home.HomeFeaturedController
import io.github.alexanderwilhelmsenberg.modular.home.HomeFeaturedState
import io.github.alexanderwilhelmsenberg.modular.moduleapi.StandardCapabilities
import io.github.alexanderwilhelmsenberg.modular.moduleapi.model.FeaturedAppsResultParcel
import io.github.alexanderwilhelmsenberg.modular.ui.FeaturedAppSettingsUi
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.ViewModelProvider
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.lifecycle.Lifecycle
import io.github.alexanderwilhelmsenberg.modular.organization.OrganizationViewModel
import io.github.alexanderwilhelmsenberg.modular.ui.OrganizationHomeScreen
import io.github.alexanderwilhelmsenberg.modular.ui.DrawerPreferences
import io.github.alexanderwilhelmsenberg.modular.ui.DrawerReachabilitySettings
import io.github.alexanderwilhelmsenberg.modular.ui.DrawerHinge
import io.github.alexanderwilhelmsenberg.modular.ui.OrganizationSettingsHost
import io.github.alexanderwilhelmsenberg.modular.appearance.AppearanceSettingsStore
import io.github.alexanderwilhelmsenberg.modular.appearance.ThemeStudio
import io.github.alexanderwilhelmsenberg.modular.appearance.ThemeStudioHost
import io.github.alexanderwilhelmsenberg.modular.capabilities.AppSortClient
import io.github.alexanderwilhelmsenberg.modular.home.HomeSortController
import io.github.alexanderwilhelmsenberg.modular.apps.AndroidAppRepository
import io.github.alexanderwilhelmsenberg.modular.apps.AndroidContactSearch
import io.github.alexanderwilhelmsenberg.modular.apps.AndroidLauncherShortcuts
import io.github.alexanderwilhelmsenberg.modular.organization.OrganizationSnapshot
import io.github.alexanderwilhelmsenberg.modular.organization.OrganizationEdit
import io.github.alexanderwilhelmsenberg.modular.organization.OrganizationBatch
import io.github.alexanderwilhelmsenberg.modular.ui.QuickActionSettings
import io.github.alexanderwilhelmsenberg.modular.ui.SearchSourceSettings
import io.github.alexanderwilhelmsenberg.modular.apps.AppRepository
import io.github.alexanderwilhelmsenberg.modular.apps.AndroidAppActions
import io.github.alexanderwilhelmsenberg.modular.apps.LaunchableApp
import io.github.alexanderwilhelmsenberg.modular.apps.AppCustomizationStore
import io.github.alexanderwilhelmsenberg.modular.ui.HiddenAppsControls
import io.github.alexanderwilhelmsenberg.modular.ui.RenameAppDialog
import io.github.alexanderwilhelmsenberg.modular.ui.CoreMostUsedSettingsUi
import io.github.alexanderwilhelmsenberg.modular.mostused.MostUsedSettingsStore
import io.github.alexanderwilhelmsenberg.modular.mostused.LocalMostUsedHistoryStore
import io.github.alexanderwilhelmsenberg.modular.mostused.MostUsedSource
import io.github.alexanderwilhelmsenberg.modular.mostused.BuiltInMostUsedController
import io.github.alexanderwilhelmsenberg.modular.mostused.AndroidMostUsedUsageSource
import io.github.alexanderwilhelmsenberg.modular.mostused.LegacyMostUsedMigration
import io.github.alexanderwilhelmsenberg.modular.capabilities.CapabilityRouter
import io.github.alexanderwilhelmsenberg.modular.capabilities.CoreHostFactory
import io.github.alexanderwilhelmsenberg.modular.composition.ContextManager
import io.github.alexanderwilhelmsenberg.modular.composition.DataStoreCompositionStateStore
import io.github.alexanderwilhelmsenberg.modular.composition.ModuleSettingsController
import io.github.alexanderwilhelmsenberg.modular.composition.InstanceStore
import io.github.alexanderwilhelmsenberg.modular.events.CoreEventBus
import io.github.alexanderwilhelmsenberg.modular.events.CoreEventSources
import io.github.alexanderwilhelmsenberg.modular.home.HomeRoleController
import io.github.alexanderwilhelmsenberg.modular.moduleapi.CapabilityId
import io.github.alexanderwilhelmsenberg.modular.modules.BuiltInHomeFeature
import io.github.alexanderwilhelmsenberg.modular.modules.ModuleRegistry
import io.github.alexanderwilhelmsenberg.modular.modules.ModuleRecord
import io.github.alexanderwilhelmsenberg.modular.security.ModuleAuthorizationContext
import io.github.alexanderwilhelmsenberg.modular.ui.CompositionManagement
import io.github.alexanderwilhelmsenberg.modular.security.AndroidModuleIdentityResolver
import io.github.alexanderwilhelmsenberg.modular.security.DataStoreModuleGrantStateStore
import io.github.alexanderwilhelmsenberg.modular.security.ModuleSecurityManager
import io.github.alexanderwilhelmsenberg.modular.security.OfficialModuleBootstrapPolicy
import io.github.alexanderwilhelmsenberg.modular.moduleapi.ModuleContract
import io.github.alexanderwilhelmsenberg.modular.modules.ModuleDescriptorDiscovery
import io.github.alexanderwilhelmsenberg.modular.modules.ModuleConnectionStatus
import io.github.alexanderwilhelmsenberg.modular.ui.ModuleSettingsDialog
import io.github.alexanderwilhelmsenberg.modular.ui.ModularApp
import io.github.alexanderwilhelmsenberg.modular.ui.SettingsPage
import io.github.alexanderwilhelmsenberg.modular.ui.WorkspaceSettingsUi
import io.github.alexanderwilhelmsenberg.modular.ui.HomeGridSettingsUi
import io.github.alexanderwilhelmsenberg.modular.ui.ListeningAppsSettings
import io.github.alexanderwilhelmsenberg.modular.workspace.WorkspacePageId
import io.github.alexanderwilhelmsenberg.modular.capabilities.WorkspaceGlances
import io.github.alexanderwilhelmsenberg.modular.ui.WorkspaceGlanceBlocks
import io.github.alexanderwilhelmsenberg.modular.ui.WidgetPickerGlances
import io.github.alexanderwilhelmsenberg.modular.workspace.ListeningAppsProjector
import io.github.alexanderwilhelmsenberg.modular.widgets.WidgetProviderPicker
import io.github.alexanderwilhelmsenberg.modular.widgets.rememberWorkspaceWidgetController
import io.github.alexanderwilhelmsenberg.modular.widgets.WorkspaceWidgetTile
import io.github.alexanderwilhelmsenberg.modular.updates.UpdateController
import io.github.alexanderwilhelmsenberg.modular.updates.UpdateProduct
import io.github.alexanderwilhelmsenberg.modular.updates.UpdateRepository
import java.io.File
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

private const val LEGACY_CONTACTS_PACKAGE = "io.github.alexanderwilhelmsenberg.modular.contacts"
private const val SEARCH_CONTACTS_PREFERENCE = "contacts"

class MainActivity : ComponentActivity() {
    private lateinit var homeRoleController: HomeRoleController
    private lateinit var moduleRegistry: ModuleRegistry
    private lateinit var capabilityRouter: CapabilityRouter
    private lateinit var appRepository: AppRepository
    private lateinit var appActions: AndroidAppActions
    private lateinit var appCustomizationStore: AppCustomizationStore
    private lateinit var mostUsedStore: MostUsedSettingsStore
    private lateinit var backups: BackupController
    private lateinit var organization: OrganizationViewModel
    private lateinit var builtInMostUsed: BuiltInMostUsedController
    private lateinit var mostUsedMigration: LegacyMostUsedMigration
    private lateinit var compositionStore:
        DataStoreCompositionStateStore
    private lateinit var instanceStore: InstanceStore
    private lateinit var contextManager: ContextManager
    private lateinit var moduleSettingsController: ModuleSettingsController
    private lateinit var eventBus: CoreEventBus
    private lateinit var eventSources: CoreEventSources
    private lateinit var grantStore:
        DataStoreModuleGrantStateStore
    private lateinit var securityManager:
        ModuleSecurityManager

    private lateinit var appearanceStore: AppearanceSettingsStore
    private lateinit var appSortClient: AppSortClient
    private lateinit var homeSortController: HomeSortController
    private lateinit var featuredAppsClient: FeaturedAppsClient
    private lateinit var homeFeaturedController: HomeFeaturedController
    private var homeSearchQuery by mutableStateOf("")
    private var requestedSettingsPage by mutableStateOf<SettingsPage?>(null)
    private var settingsPageRequest by mutableStateOf(0)
    private val searchPreferences by lazy { getSharedPreferences("launcher_search", MODE_PRIVATE) }
    private val contactsSearch by lazy { AndroidContactSearch(this) }
    private var contactsSearchEnabled by mutableStateOf(false)
    private var homeIntentGeneration by mutableStateOf(0)

    private var settingsVisible by mutableStateOf(false)
    private var launcherKeyboardHandler: ((KeyEvent) -> Boolean)? = null
    private var selectedModuleComponent by mutableStateOf<String?>(null)
    private var moduleIdentityRevision by mutableStateOf(0)
    private var pendingUninstallPackage: String? = null
    private var pendingUpdate: UpdateProduct? = null
    private val updates by lazy { UpdateController(UpdateRepository(applicationContext), lifecycleScope) }

    private val contactsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        saveContactsSearchPreference(granted)
        if (!granted) {
            Toast.makeText(this, "Allow Contacts access in Android app settings to include them in search.",
                Toast.LENGTH_LONG).show()
        }
    }

    private fun saveContactsSearchPreference(enabled: Boolean) {
        searchPreferences.edit().putBoolean(SEARCH_CONTACTS_PREFERENCE, enabled).apply()
        contactsSearchEnabled = enabled
    }

    private val updateInstaller = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { updates.refresh() }

    private val updatePermission = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        val product = pendingUpdate
        pendingUpdate = null
        if (product != null) {
            if (packageManager.canRequestPackageInstalls()) updates.install(product, ::openUpdateInstaller)
            else updates.reportInstallError("Allow app installs from Modular to apply the update.")
        }
    }

    private val appUninstallLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { appRepository.refresh() }

    private val uninstallLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        moduleRegistry.refresh()
        appRepository.refresh()
        pendingUninstallPackage?.let { packageName ->
            val installed = try {
                packageManager.getApplicationInfo(packageName, 0)
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
            moduleRegistry.managementStore.record(
                packageName, "uninstall",
                if (installed) "Package remains installed; uninstall was cancelled or not completed."
                else "Package uninstalled. Saved instances and contexts were retained.",
            )
        }
        pendingUninstallPackage = null
    }

    private var homeRoleAvailable by mutableStateOf(false)
    private var homeRoleHeld by mutableStateOf(false)

    private val homeRoleLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) {
            refreshHomeRoleState()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        homeSearchQuery = savedInstanceState?.getString("homeSearchQuery").orEmpty()
        homeIntentGeneration = savedInstanceState?.getInt("homeIntentGeneration") ?: 0
        appearanceStore = AppearanceSettingsStore(this)
        appCustomizationStore = AppCustomizationStore(this)
        mostUsedStore = MostUsedSettingsStore(this)
        organization = ViewModelProvider(this)[OrganizationViewModel::class.java]
        settingsVisible = savedInstanceState?.getBoolean("settingsVisible") ?: false
        requestedSettingsPage = savedInstanceState?.getString("requestedSettingsPage")
            ?.let { name -> SettingsPage.entries.firstOrNull { it.name == name } }
        settingsPageRequest = savedInstanceState?.getInt("settingsPageRequest") ?: 0
        pendingUninstallPackage = savedInstanceState?.getString("pendingUninstallPackage")
        pendingUpdate = savedInstanceState?.getString("pendingUpdate")?.let { name ->
            UpdateProduct.entries.firstOrNull { it.name == name }
        }
        selectedModuleComponent = savedInstanceState?.getString("selectedModuleComponent")
        if (savedInstanceState == null) handleSettingsIntent(intent)

        homeRoleController = HomeRoleController(this)
        appRepository = AndroidAppRepository(this)
        appActions = AndroidAppActions(this)
        val localSearchHistory = LocalMostUsedHistoryStore(this)
        val shortcuts = AndroidLauncherShortcuts(applicationContext)
        builtInMostUsed = BuiltInMostUsedController(
            appRepository, mostUsedStore, AndroidMostUsedUsageSource(this),
            CoroutineScope(lifecycleScope.coroutineContext + Dispatchers.Default),
            displayCustomizations = appCustomizationStore.customizations,
            localHistory = localSearchHistory,
            organization = organization.store.snapshots,
        )
        grantStore =
            DataStoreModuleGrantStateStore(this)
        securityManager = ModuleSecurityManager(
            identityResolver =
                AndroidModuleIdentityResolver(this),
            grantStore = grantStore,
            officialBootstrapCapabilities =
                OfficialModuleBootstrapPolicy
                    .capabilities,
        )

        val hostFactory = CoreHostFactory(
            context = this,
            appRepository = appRepository,
            securityManager = securityManager,
        )

        moduleRegistry = ModuleRegistry(
            context = this,
            hostFactory = hostFactory,
        )
        moduleRegistry.setConnectionDemand(emptySet())
        capabilityRouter = CapabilityRouter(moduleRegistry)

        compositionStore =
            DataStoreCompositionStateStore(this)
        instanceStore = InstanceStore(compositionStore, capabilityRouter.routes)
        moduleSettingsController = ModuleSettingsController(compositionStore, capabilityRouter.routes)
        mostUsedMigration = LegacyMostUsedMigration(moduleSettingsController, mostUsedStore, packageName)
        contextManager = ContextManager(
            stateStore = compositionStore,
            routes = capabilityRouter.routes,
        )

        appSortClient = AppSortClient(capabilityRouter)
        homeSortController = HomeSortController(
            catalog = appRepository.catalog,
            activeContext = contextManager.active,
            routes = capabilityRouter.routes,
            sort = appSortClient::sort,
            localeTag = resources.configuration.locales[0].toLanguageTag(),
            onFailure = { route, message ->
                moduleRegistry.managementStore.record(
                    route.component?.flattenToString() ?: route.providerId,
                    "sort", message, true,
                )
            },
        )

        featuredAppsClient = FeaturedAppsClient(capabilityRouter)
        homeFeaturedController = HomeFeaturedController(
            catalog = appRepository.catalog,
            activeContext = contextManager.active,
            routes = capabilityRouter.routes,
            client = featuredAppsClient,
            localeTag = resources.configuration.locales[0].toLanguageTag(),
            onFailure = { route, message ->
                moduleRegistry.managementStore.record(
                    route.component?.flattenToString() ?: route.providerId,
                    "featured", message, true,
                )
            },
        )

        eventBus = CoreEventBus()
        eventSources = CoreEventSources(
            eventBus = eventBus,
            modules = moduleRegistry.modules,
            appCatalog = appRepository.catalog,
            composition = compositionStore.state,
            grants = grantStore.state,
            activeContext = contextManager.active,
        )

        refreshHomeRoleState()
        moduleRegistry.refresh()
        val backupIdentityResolver = AndroidModuleIdentityResolver(this)
        backups = BackupController(
            this, lifecycleScope, organization.store, appCustomizationStore, appearanceStore,
            catalog = { appRepository.catalog.value },
            providers = { moduleRegistry.modules.value.mapNotNull { record ->
                val provider = record.descriptor?.moduleId ?: record.moduleId
                    ?: moduleRegistry.managementStore.knownProviderId(record.component)
                val identity = backupIdentityResolver.resolve(record.component.packageName).getOrNull()
                if (provider == null || identity == null) null
                else BackupProviderIdentity(BackupComponent(record.component.packageName, record.component.className),
                    provider, identity.signerSha256.toSet())
            }.toSet() },
        )

        lifecycleScope.launch {
            backups.initialize()
            if (backups.state.value.needsRecovery) settingsVisible = true
            // Read local appearance before the first Compose frame, without blocking Main.
            val initialTheme = appearanceStore.currentTheme()
            val initialHomeAppearance = appearanceStore.currentSettings()
            val initialCustomizations = appCustomizationStore.currentCustomizations()
            val initialOrganization = organization.store.currentSnapshot()
            organization.runtime.initialize()
            val initialMostUsed = mostUsedStore.currentSettings()
            val initialWallpaper = applyHomeWindowAppearance(
                this@MainActivity, initialTheme,
                initialHomeAppearance.background == HomeBackground.SYSTEM_WALLPAPER,
                !settingsVisible,
            )
            setContent {
                val reachabilityStore = remember { getSharedPreferences("drawer_reachability", MODE_PRIVATE) }
                var drawerPreferences by remember { mutableStateOf(DrawerPreferences.load(reachabilityStore)) }
                val windowLayouts = remember {
                    WindowInfoTracker.getOrCreate(this@MainActivity).windowLayoutInfo(this@MainActivity)
                }
                val windowLayout by windowLayouts.collectAsState(initial = null)
                val drawerHinge = windowLayout?.displayFeatures?.filterIsInstance<FoldingFeature>()
                    ?.firstOrNull { it.isSeparating }?.let { feature ->
                        val bounds = feature.bounds
                        DrawerHinge(bounds.left, bounds.top, bounds.right, bounds.bottom,
                            vertical = feature.orientation == FoldingFeature.Orientation.VERTICAL)
                    }
                val appearanceTheme by appearanceStore.theme.collectAsState(initial = initialTheme)
                val appearanceError by appearanceStore.error.collectAsState()
                val homeAppearance by appearanceStore.settings.collectAsState(initial = initialHomeAppearance)
                val appCustomizations by appCustomizationStore.customizations.collectAsState(initial = initialCustomizations)
                val customizationError by appCustomizationStore.error.collectAsState()
                val mostUsedSettings by mostUsedStore.settings.collectAsState(initial = initialMostUsed)
                val organizationSnapshot by organization.store.snapshots.collectAsState(initial = initialOrganization)
                LaunchedEffect(organizationSnapshot.folders, organizationSnapshot.listeningPreferences.enabled) {
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                        organization.runtime.signals.start(organizationSnapshot.folders,
                            listeningEnabled = organizationSnapshot.listeningPreferences.enabled)
                }
                val headsetOutputs by organization.runtime.signals.headsetOutputs.collectAsState()
                val mostUsedState by builtInMostUsed.state.collectAsState()
                val mostUsedError by mostUsedStore.error.collectAsState()
                var mostUsedConfigureRequest by rememberSaveable { mutableStateOf(0) }
                var workspaceConfigureRequest by rememberSaveable { mutableStateOf(0) }
                var workspacePageToEdit by rememberSaveable { mutableStateOf(WorkspacePageId.HOME) }
                var workspaceAdvancedRequested by rememberSaveable { mutableStateOf(false) }
                var migrationError by remember { mutableStateOf<String?>(null) }
                var migrationRetry by remember { mutableStateOf(0) }
                var renameTarget by remember { mutableStateOf<LaunchableApp?>(null) }
                LaunchedEffect(homeIntentGeneration, settingsVisible) {
                    renameTarget = null
                    if (!settingsVisible) {
                        mostUsedConfigureRequest = 0
                        workspaceConfigureRequest = 0
                    }
                }
                val featured by homeFeaturedController.featured.collectAsState()
                val externalFeatured = featured?.takeUnless {
                    mostUsedSettings.enabled ||
                        (mostUsedSettings.userConfigured && LegacyMostUsedMigration.isLegacy(it, packageName))
                }
                LaunchedEffect(featured?.binding, featured?.featureRevision, migrationRetry) {
                    featured?.takeIf { LegacyMostUsedMigration.isLegacy(it, packageName) }?.let { legacy ->
                        mostUsedMigration.migrate(legacy).onSuccess { migrationError = null }
                            .onFailure { migrationError = "Could not move Most Used settings to Core: ${it.message ?: "try again"}" }
                    }
                }
                var wallpaperActive by remember { mutableStateOf(initialWallpaper) }
                val homeOrderedApps by homeSortController.orderedApps.collectAsState()
                val customHomeOrderActive by homeSortController.customOrderActive.collectAsState()
                LaunchedEffect(appearanceTheme, homeAppearance.background, settingsVisible) {
                    wallpaperActive = applyHomeWindowAppearance(
                        this@MainActivity, appearanceTheme,
                        homeAppearance.background == HomeBackground.SYSTEM_WALLPAPER,
                        !settingsVisible,
                    )
                }
                ThemeStudioHost(appearanceStore, appearanceTheme) {
                    val identityRevision = moduleIdentityRevision
                    val modulePageIdentityResolver = remember {
                        AndroidModuleIdentityResolver(this@MainActivity)
                    }
                    val modules by moduleRegistry.modules.collectAsState()
                    val appCatalog by appRepository.catalog.collectAsState()
                    val visibleCatalog = remember(appCatalog, appCustomizations) {
                        appCatalog.copy(apps = appCustomizations.visibleApps(appCatalog.apps))
                    }
                    val visibleOrderedApps = remember(homeOrderedApps, appCustomizations) {
                        homeOrderedApps?.let(appCustomizations::visibleApps)
                    }
                    val listening = remember(appCatalog, appCustomizations,
                        organizationSnapshot.listeningPreferences, headsetOutputs) {
                        ListeningAppsProjector.project(appCatalog, appCustomizations,
                            organizationSnapshot.listeningPreferences, headsetOutputs)
                    }
                    // Retain the controller across navigation; listen only for a visible widget surface.
                    var widgetSurfaceVisible by remember { mutableStateOf(true) }
                    val widgetController = rememberWorkspaceWidgetController(
                        organization.store, organizationSnapshot.widgets,
                        visible = !settingsVisible && widgetSurfaceVisible,
                        onMessage = { Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show() },
                    )
                    val backupState by backups.state.collectAsState()
                    LaunchedEffect(backupState.hasUndo, backupState.needsRecovery) {
                        if (!backupState.needsRecovery) {
                            organization.runtime.initialize()
                            widgetController.reconcile()
                        }
                    }
                    val instances by instanceStore.instances.collectAsState()
                    val compositionState by compositionStore.state.collectAsState()
                    val availableRoutes by capabilityRouter.routes.collectAsState()
                    val glances = remember { WorkspaceGlances(this@MainActivity, capabilityRouter) }
                    val glancePlacements by glances.placements.collectAsState()
                    val glanceLifecycle by lifecycle.currentStateFlow.collectAsState()
                    val glanceForeground = !settingsVisible && glanceLifecycle.isAtLeast(Lifecycle.State.RESUMED)
                    var glancePage by remember { mutableStateOf<String?>(null) }
                    val glanceProviders = remember(modules, identityRevision) { glances.providers(modules) }
                    val builtInNotifications = BuiltInHomeFeature.NOTIFICATIONS.component(packageName)
                    val externalModules = remember(modules) { modules.filter { it.component.packageName != packageName } }
                    LaunchedEffect(organizationSnapshot.modulePages) {
                        if (organizationSnapshot.modulePages.any {
                            it.providerId == BuiltInHomeFeature.NOTIFICATIONS.providerId && it.component != builtInNotifications.flattenToString()
                        }) {
                            modulePageIdentityResolver.resolve(packageName).getOrNull()?.let {
                                organization.store.migrateNotificationsPage(it)
                            }
                        }
                    }
                    val glanceComponents = remember(glanceForeground, glancePage, glancePlacements, modules, identityRevision) {
                        glances.demandedComponents(glancePage.takeIf { glanceForeground }, modules)
                    }
                    LaunchedEffect(organizationSnapshot.workspacePages) {
                        glances.retainPages(organizationSnapshot.workspacePages.mapTo(mutableSetOf(WorkspacePageId.HOME)) {
                            WorkspacePageId.widget(it.id)
                        })
                    }
                    val notificationClient = remember { LauncherNotificationsClient(this@MainActivity, capabilityRouter) }
                    val notificationRoute = availableRoutes.firstOrNull { route ->
                        route.capability == StandardCapabilities.NotificationPreview && route.component == builtInNotifications
                    }
                    val notificationProfile = remember {
                        getSystemService(android.os.UserManager::class.java)
                            .getSerialNumberForUser(android.os.Process.myUserHandle())
                    }
                    val contexts by contextManager.contexts.collectAsState()
                    val activeContext by contextManager.active.collectAsState()
                    var searchGrants by remember {
                        mutableStateOf(searchPreferences.getStringSet("providers", emptySet()).orEmpty().toSet())
                    }
                    val searchSources = remember(availableRoutes, activeContext, identityRevision) {
                        availableRoutes.asSequence()
                            .filter { it.capability == StandardCapabilities.LauncherSearch }
                            .mapNotNull { route ->
                                val component = route.component ?: return@mapNotNull null
                                if (component.packageName == LEGACY_CONTACTS_PACKAGE) return@mapNotNull null
                                val identity = modulePageIdentityResolver.resolve(component.packageName).getOrNull()
                                    ?: return@mapNotNull null
                                val instance = activeContext.resolvedBindings
                                    .firstOrNull { it.route == route }?.instance
                                LauncherSearchSource(route, instance, identity.key)
                            }.take(16).toList()
                    }
                    val providerSearch = remember {
                        LauncherSearchClient(capabilityRouter) { source ->
                            val activeRoute = capabilityRouter.routes.value.any {
                                it.component == source.route.component && it.capability == source.route.capability &&
                                    it.sessionId == source.route.sessionId
                            }
                            val consent = source.grantKey in searchPreferences.getStringSet("providers", emptySet()).orEmpty()
                            val activeInstance = contextManager.active.value.resolvedBindings.firstOrNull {
                                it.route.component == source.route.component && it.capability == source.route.capability
                            }?.instance
                            val identity = modulePageIdentityResolver.resolve(source.component.packageName).getOrNull()?.key
                            activeRoute && consent && activeInstance == source.instance && identity == source.identity
                        }
                    }
                    val enabledSearchSources = searchSources.filter { it.grantKey in searchGrants }
                    var scopedSearchOpen by remember { mutableStateOf(false) }
                    val searching = !settingsVisible && (homeSearchQuery.isNotBlank() || scopedSearchOpen)
                    val searchActions by produceState(emptyList<ProviderSearchAction>(), enabledSearchSources, searching) {
                        value = emptyList()
                        if (!searching) return@produceState
                        for (source in enabledSearchSources) {
                            value = value + providerSearch.list(source).orEmpty()
                        }
                    }
                    val activationError by
                        contextManager.activationError.collectAsState()
                    val compositionLoadError by
                        compositionStore.loadError.collectAsState()
                    val eventDiagnostics by
                        eventBus.diagnostics.collectAsState()
                    val grantState by
                        grantStore.state.collectAsState()
                    val grantLoadError by
                        grantStore.loadError.collectAsState()

                    val managementEvents by moduleRegistry.managementStore.events.collectAsState()
                    var lastWorkspacePlacement by remember { mutableStateOf<String?>(null) }
                    // Settings requests inspection sessions. Home needs only providers selected
                    // by its persisted context; the built-in launcher requires no module.
                    LaunchedEffect(settingsVisible, modules, activeContext.context, instances,
                        organizationSnapshot.modulePages, lastWorkspacePlacement,
                        identityRevision, searching, searchGrants, glanceComponents) {
                        val providerIds = activeContext.context?.bindings.orEmpty().mapNotNull { binding ->
                            instances.firstOrNull { it.id == binding.instanceId }?.providerId
                        }.toSet()
                        val configuredSearch = activeContext.context?.bindings
                            ?.firstOrNull { it.capability == StandardCapabilities.LauncherSearch }
                            ?.let { binding -> instances.firstOrNull { it.id == binding.instanceId } }
                        // Search settings discover sources. A search can then hold a session
                        // for each opted-in provider even when its Home page is off screen.
                        val searchComponents = if (searching && searchGrants.isNotEmpty()) modules.asSequence()
                            .filter { module -> module.enabled &&
                                module.component.packageName != LEGACY_CONTACTS_PACKAGE &&
                                StandardCapabilities.LauncherSearch.wireValue in module.descriptor?.providedCapabilities.orEmpty() }
                            .filter { module ->
                                val instanceId = configuredSearch?.takeIf { it.providerId == module.moduleId }?.id.orEmpty()
                                val componentKey = "|${module.component.flattenToString()}:$instanceId"
                                searchGrants.any { it.endsWith(componentKey) } &&
                                    modulePageIdentityResolver.resolve(module.component.packageName).getOrNull()
                                        ?.let { it.key + componentKey in searchGrants } == true
                            }.map { it.component }.toSet() else emptySet()
                        moduleRegistry.setConnectionDemand(
                            if (settingsVisible) null else modules.filter { module ->
                                (module.moduleId ?: moduleRegistry.managementStore.knownProviderId(module.component)) in providerIds
                                    || (organizationSnapshot.modulePages.any { page ->
                                            page.enabled && page.placementId == lastWorkspacePlacement &&
                                                page.matchesInstalledProvider(
                                                    module.component.flattenToString(),
                                                    module.moduleId ?: moduleRegistry.managementStore.knownProviderId(module.component),
                                                    modulePageIdentityResolver.resolve(module.component.packageName)
                                                        .getOrNull()?.key,
                                                )
                                        })
                            }.map { it.component }.toSet() + searchComponents + glanceComponents + builtInNotifications,
                        )
                    }

                    LaunchedEffect(availableRoutes, activeContext.context) {
                        moduleSettingsController.migrateActiveLegacySortToFeatured().onFailure {
                            moduleRegistry.managementStore.record(
                                "Core", "featured-migration",
                                "Could not upgrade the selected app order. Retry in module Settings.", true,
                            )
                        }
                    }
                    val homeStateHolder = rememberSaveableStateHolder()
                    var searchWebEnabled by remember {
                        mutableStateOf(searchPreferences.getBoolean("web", false))
                    }
                    var trailingPopupAccess by remember {
                        mutableStateOf(searchPreferences.getBoolean("trailing_popup", false))
                    }
                    var lastShortcutSync by remember { mutableStateOf(OrganizationSnapshot()) }
                    LaunchedEffect(organizationSnapshot.popups, organizationSnapshot.quickAction, homeRoleHeld, identityRevision) {
                        if (homeRoleHeld) {
                            shortcuts.sync(lastShortcutSync, organizationSnapshot)
                            lastShortcutSync = organizationSnapshot
                        }
                    }
                    val searchScores = if (!settingsVisible && homeSearchQuery.isNotBlank()) {
                        val history by localSearchHistory.history.collectAsState(initial = null)
                        remember(history) { history?.scores(7).orEmpty() }
                    } else emptyMap()
                    BackHandler { settingsVisible = false }

                    if (!settingsVisible) {
                        homeStateHolder.SaveableStateProvider("home") {
                        key(homeIntentGeneration) {
                            val homeListState = rememberLazyListState()
                            OrganizationHomeScreen(
                                notificationClient = notificationClient,
                                notificationRoute = notificationRoute,
                                notificationProfile = notificationProfile,
                                workspaceMode = true,
                                onVisibleGlancePage = { glancePage = it },
                                glanceContent = { page, active ->
                                    WorkspaceGlanceBlocks(glancePlacements.filter { it.page == page },
                                        availableRoutes, glances, active && glanceForeground,
                                        if (wallpaperActive) androidx.compose.ui.graphics.Color.White
                                        else androidx.compose.material3.MaterialTheme.colorScheme.onSurface)
                                },
                                drawerPreferences = drawerPreferences,
                                drawerHinge = drawerHinge,
                                onKeyboardHandler = { launcherKeyboardHandler = it },
                                onWidgetSurfaceVisible = { widgetSurfaceVisible = it },
                                modulePageContent = { placement, active, onInteractionActiveChange, onNavigate ->
                                    val page = organizationSnapshot.modulePages.firstOrNull { it.placementId == placement }
                                    val module = modules.firstOrNull { it.component.flattenToString() == page?.component }
                                    val installedSignerKey = remember(module, identityRevision) {
                                        module?.let {
                                            modulePageIdentityResolver.resolve(it.component.packageName).getOrNull()?.key
                                        }
                                    }
                                    val verifiedModule = module?.takeIf { record ->
                                        page?.matchesInstalledProvider(
                                            record.component.flattenToString(),
                                            record.moduleId ?: moduleRegistry.managementStore.knownProviderId(record.component),
                                            installedSignerKey,
                                        ) == true
                                    }
                                    if (verifiedModule?.component == builtInNotifications) {
                                        BuiltInInboxPage(window, active && glanceForeground) {
                                            openBuiltInSettings(BuiltInHomeFeature.NOTIFICATIONS)
                                        }
                                    } else {
                                        io.github.alexanderwilhelmsenberg.modular.ui.ModuleWorkspacePage(
                                            module = verifiedModule, router = capabilityRouter,
                                            expectedSignerKey = page?.signerKey,
                                            placementComponent = page?.component,
                                            placementInstance = page?.placementId?.takeUnless { it == page.component } ?: "workspace-surface",
                                            unavailableReason = if (module != null && verifiedModule == null)
                                                "Module signing identity changed. Remove this screen and add it again to trust the installed module."
                                            else null,
                                            active = active,
                                            onInteractionActiveChange = onInteractionActiveChange,
                                            onNavigate = onNavigate,
                                            onOpenModuleSettings = {
                                                if (module != null) {
                                                    selectedModuleComponent = module.component.flattenToString()
                                                    settingsVisible = true
                                                }
                                            },
                                            onRetry = { verifiedModule?.let { moduleRegistry.retry(it.component) } },
                                        )
                                    }
                                },
                                onActiveModuleChanged = { if (it != null) lastWorkspacePlacement = it },
                                listeningApps = listening.visibleApps,
                                widgetContent = { widget, onLongPress ->
                                    WorkspaceWidgetTile(widgetController, widget, editMode = false, onLongPress = onLongPress)
                                },
                                canFitHalfWidget = widgetController::canFitHalf,
                                widgetLayoutLimits = { widget -> widgetController.slotLayoutLimits(widget, organizationSnapshot) },
                                widgetLabel = { widget -> runCatching {
                                    widgetController.providerInfo(widget)?.loadLabel(packageManager).orEmpty()
                                }.getOrDefault("").ifBlank { widget.provider.substringBefore('/') } },
                                onAddStackMember = widgetController::addStackMember,
                                onAddPopupWidget = widgetController::addPopupWidget,
                                onSelectWidgetSlotMember = widgetController::selectSlotMember,
                                previewWidgetUnstack = { slot -> widgetController.previewUnstack(slot, organizationSnapshot) },
                                onSaveWidgetSlot = widgetController::saveSlotEdit,
                                onSaveWidgetGrid = widgetController::saveWidgetGrid,
                                onRemoveWidget = widgetController::removeWidgetAndAwait,
                                onAddWidget = widgetController::addWidget,
                                onEditWorkspace = { pageId ->
                                    workspacePageToEdit = pageId
                                    workspaceAdvancedRequested = false
                                    workspaceConfigureRequest += 1
                                    settingsVisible = true
                                },
                                onOpenWorkspaceAdvanced = { pageId ->
                                    workspacePageToEdit = pageId
                                    workspaceAdvancedRequested = true
                                    workspaceConfigureRequest += 1
                                    settingsVisible = true
                                },
                                catalog = visibleCatalog,
                                runtime = organization.runtime,
                                snapshot = organizationSnapshot,
                                mostUsedEnabled = mostUsedSettings.enabled,
                                hiddenKeys = appCatalog.apps.filter { appCustomizations.isHidden(it.key) }.mapTo(HashSet()) { it.key },
                                sorterController = organization.sorter,
                                onExitSorter = organization::exitSorter,
                                onStartSorter = { left, right ->
                                    homeSearchQuery = ""
                                    organization.startSorter(organizationSnapshot, visibleCatalog.apps, left, right)
                                },
                                homeResetToken = homeIntentGeneration,
                                orderedApps = visibleOrderedApps.takeIf { customHomeOrderActive && !mostUsedSettings.enabled },
                                showAppIcons = homeAppearance.showAppIcons,
                                wallpaperMode = wallpaperActive,
                                wallpaperDimmingPercent = homeAppearance.wallpaperDimming,
                                featuredApps = if (mostUsedSettings.enabled) mostUsedState.featuredApps else externalFeatured?.featuredApps,
                                pinnedAppKeys = if (mostUsedSettings.enabled) mostUsedSettings.pinnedKeys.toSet() else externalFeatured?.pinnedKeys?.toSet().orEmpty(),
                                featuredNeedsPermission = if (mostUsedSettings.enabled)
                                    mostUsedSettings.source == MostUsedSource.ANDROID && mostUsedSettings.suggestedCount > 0 && !mostUsedState.hasUsageAccess
                                    else externalFeatured?.featureState == FeaturedAppsResultParcel.STATE_PERMISSION_REQUIRED,
                                featuredMessage = if (mostUsedSettings.enabled) mostUsedState.message else externalFeatured?.message?.takeIf(String::isNotBlank) ?: when (externalFeatured?.featureState) {
                                    FeaturedAppsResultParcel.STATE_PERMISSION_REQUIRED ->
                                        "Usage Access is off. Pins still appear; open add-on settings to grant access."
                                    FeaturedAppsResultParcel.STATE_NO_HISTORY ->
                                        "No usage history yet. Pin apps from add-on settings."
                                    else -> null
                                },
                                alphabeticalSections = mostUsedSettings.enabled || !customHomeOrderActive,
                                onOpenFeaturedSettings = if (mostUsedSettings.enabled) ({
                                    mostUsedConfigureRequest += 1
                                    settingsVisible = true
                                }) else externalFeatured?.let { current -> {
                                    if (homeFeaturedController.featured.value?.binding == current.binding) {
                                        selectedModuleComponent = current.binding.route.component?.flattenToString()
                                        settingsVisible = true
                                    } else {
                                        Toast.makeText(this@MainActivity, "The selected add-on changed. Try again.", Toast.LENGTH_LONG).show()
                                    }
                                } },
                                onOpenFeaturedManagement = if (mostUsedSettings.enabled) ::openCoreUsageAccess else externalFeatured?.let { current -> {
                                    openFeaturedManagement(current, modules)
                                } },
                                onPinApp = if (mostUsedSettings.enabled) ({ app, pinned ->
                                    lifecycleScope.launch {
                                        builtInMostUsed.setPinned(app.key, pinned).onFailure {
                                            Toast.makeText(this@MainActivity, it.message ?: "Could not update pin", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }) else externalFeatured?.let { current -> { app, pinned ->
                                    lifecycleScope.launch {
                                        val result = if (homeFeaturedController.featured.value?.binding != current.binding) {
                                            Result.failure(IllegalStateException("The selected add-on changed. Try again."))
                                        } else homeFeaturedController.setPinned(app.key, pinned, current.binding)
                                        recordManagementResult(
                                            current.binding.route.component?.flattenToString() ?: "Core",
                                            "pins", result, "Updated pinned apps",
                                        )
                                    }
                                } },
                                searchScores = searchScores,
                                contactsSearch = contactsSearch.takeIf { contactsSearchEnabled },
                                searchProvider = providerSearch,
                                searchSources = enabledSearchSources,
                                searchActions = searchActions,
                                onScopedSearchChanged = { scopedSearchOpen = it },
                                shortcuts = shortcuts,
                                shortcutHost = homeRoleHeld,
                                trailingPopupAccess = trailingPopupAccess,
                                onOpenSettingsPage = ::openSettingsPage,
                                onWebSearch = if (searchWebEnabled) ::searchWeb else null,
                                searchQuery = homeSearchQuery,
                                onSearchQueryChange = { homeSearchQuery = it },
                                listState = homeListState,
                                showMakeDefault = homeRoleAvailable && !homeRoleHeld,
                                onLaunch = { app ->
                                    lifecycleScope.launch {
                                        builtInMostUsed.launchFromHome(app.key).onFailure {
                                            Toast.makeText(this@MainActivity, "Unable to open ${app.label}", Toast.LENGTH_LONG).show()
                                            appRepository.refresh()
                                        }
                                    }
                                },
                                onRefresh = appRepository::refresh,
                                onAppInfo = { app -> handleAppAction { appActions.showInfo(app.key) } },
                                onRenameApp = { app -> renameTarget = app },
                                onHideApp = { app -> lifecycleScope.launch {
                                    appCustomizationStore.setHidden(app.key, true).onFailure {
                                        Toast.makeText(this@MainActivity, "Could not hide ${app.label}", Toast.LENGTH_LONG).show()
                                    }.onSuccess {
                                        Toast.makeText(this@MainActivity, "App hidden. Restore it in Settings → Appearance → Hidden apps.", Toast.LENGTH_LONG).show()
                                    }
                                } },
                                onUninstallApp = { app -> handleAppAction {
                                    if (!appActions.uninstall(app.key, appUninstallLauncher::launch)) {
                                        Toast.makeText(this@MainActivity, "Use App info to uninstall from this profile.", Toast.LENGTH_LONG).show()
                                    }
                                } },
                                onMakeDefault = ::requestHomeRole,
                                onOpenSettings = { requestedSettingsPage = null; settingsVisible = true },
                            )
                        }
                        }
                    } else {
                        val securityStatuses = modules.groupBy { it.component.packageName }.map { (packageName, packageModules) ->
                            securityManager.status(
                                packageName = packageName,
                                requestedCapabilities = packageModules.flatMap { it.requestedCoreCapabilities }
                                    .mapNotNull(CapabilityId::parse).toSet(),
                            )
                        }

                        // Capture the entry destination once. Consuming a configure request or
                        // closing an add-on dialog must not reset the page being viewed.
                        val settingsEntryPage = rememberSaveable(settingsPageRequest) {
                            when {
                                requestedSettingsPage != null -> requestedSettingsPage ?: SettingsPage.ROOT
                                workspaceConfigureRequest > 0 -> if (workspaceAdvancedRequested) SettingsPage.HOME_GRID else SettingsPage.HOME
                                mostUsedConfigureRequest > 0 -> SettingsPage.PRODUCTIVITY
                                selectedModuleComponent != null -> SettingsPage.ADDONS
                                else -> SettingsPage.ROOT
                            }
                        }
                        val updateState by updates.state.collectAsState()
                        LaunchedEffect(Unit) { updates.refresh() }
                        val notificationApps = remember(appCatalog.apps, notificationProfile) {
                            appCatalog.apps.filter { app ->
                                app.enabled && app.key.profileSerial == notificationProfile && app.key.packageName != packageName
                            }.distinctBy { it.key.packageName }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
                        }
                        ModularApp(
                            notificationApps = notificationApps,
                            pageRequest = settingsPageRequest,
                            initialPage = if (backupState.needsRecovery) SettingsPage.BACKUP else settingsEntryPage,
                            searchContent = {
                                SearchSourceSettings(
                                    webEnabled = searchWebEnabled,
                                    setWebEnabled = { enabled ->
                                        searchPreferences.edit().putBoolean("web", enabled).apply()
                                        searchWebEnabled = enabled
                                    },
                                    contactsEnabled = contactsSearchEnabled,
                                    toggleContacts = {
                                        when {
                                            contactsSearchEnabled -> saveContactsSearchPreference(false)
                                            contactsSearch.hasPermission() -> saveContactsSearchPreference(true)
                                            else -> contactsPermission.launch(Manifest.permission.READ_CONTACTS)
                                        }
                                    },
                                    trailingPopupAccess = trailingPopupAccess,
                                    setTrailingPopupAccess = { enabled ->
                                        searchPreferences.edit().putBoolean("trailing_popup", enabled).apply()
                                        trailingPopupAccess = enabled
                                    },
                                )
                                searchSources.forEach { source ->
                                    val enabled = source.grantKey in searchGrants
                                    io.github.alexanderwilhelmsenberg.modular.ui.ProviderSearchSetting(source, enabled) {
                                        val updated = if (enabled) searchGrants - source.grantKey else searchGrants + source.grantKey
                                        searchPreferences.edit().putStringSet("providers", updated).apply()
                                        searchGrants = updated
                                    }
                                }
                            },
                            quickActionContent = {
                                val activeProfiles = appCatalog.profiles.filterNot { it.quietModeEnabled }
                                    .mapTo(HashSet()) { it.serialNumber }
                                QuickActionSettings(organizationSnapshot.quickAction,
                                    visibleCatalog.apps.filter { it.enabled && it.key.profileSerial in activeProfiles },
                                    organizationSnapshot.folders, organizationSnapshot.popups,
                                    organizationSnapshot.modulePages, shortcuts,
                                ) { action ->
                                    lifecycleScope.launch {
                                        organization.runtime.update(OrganizationBatch(listOf(OrganizationEdit.SetQuickAction(action))))
                                            .onFailure { Toast.makeText(this@MainActivity,
                                                "Could not save Quick action.", Toast.LENGTH_SHORT).show() }
                                    }
                                }
                            },
                            backupContent = { openFolders ->
                                BackupSettings(backups, organizationSnapshot.widgets, organizationSnapshot.folders,
                                    widgetController::reconnectWidget, openFolders)
                            },
                            onBackupBack = {
                                if (backupState.preview != null) {
                                    backups.closePreview()
                                    true
                                } else false
                            },
                            updateState = updateState,
                            onCheckUpdates = { updates.refresh(force = true) },
                            onInstallUpdate = ::requestUpdate,
                            homeSettingsContent = { openGridSettings ->
                                WorkspaceSettingsUi(
                                    inline = true,
                                    showEntry = false,
                                    onOpenGridSettings = openGridSettings,
                                    snapshot = organizationSnapshot,
                                    pageModules = modules,
                                    onOpenModuleSettings = { module ->
                                        if (module.component == builtInNotifications) {
                                            openBuiltInSettings(BuiltInHomeFeature.NOTIFICATIONS)
                                        } else {
                                            selectedModuleComponent = module.component.flattenToString()
                                        }
                                    },
                                    onUpdate = organization.runtime::update,
                                    onAddWidget = widgetController::addWidget,
                                    onReconfigureWidget = widgetController::reconfigureWidget,
                                    onResizeWidget = widgetController::resizeWidget,
                                    widgetLayoutLimits = { widget -> widgetController.slotLayoutLimits(widget, organizationSnapshot) },
                                    canFitHalfWidget = widgetController::canFitHalf,
                                    onSaveWidgetGridLayout = widgetController::saveWidgetGridLayout,
                                    onRemoveWidget = widgetController::removeWidget,
                                    onMoveWidget = widgetController::moveWidget,
                                    onMoveWidgetBy = widgetController::moveWidgetBy,
                                    widgetLabel = { widget -> runCatching {
                                        widgetController.providerInfo(widget)?.loadLabel(packageManager).orEmpty()
                                    }.getOrDefault("").ifBlank { "Unavailable widget" } },
                                    canConfigureWidget = { widgetController.providerInfo(it)?.configure != null },
                                    canResizeWidget = { widget -> widgetController.providerInfo(widget)?.let {
                                        it.resizeMode and android.appwidget.AppWidgetProviderInfo.RESIZE_VERTICAL != 0
                                    } == true },
                                    initialOpenRequest = workspaceConfigureRequest,
                                    initialPageId = workspacePageToEdit,
                                    onOpenRequestConsumed = { workspaceConfigureRequest = 0 },
                                )
                            },
                            homeGridSettingsContent = {
                                HomeGridSettingsUi(organizationSnapshot, organization.runtime::update)
                            },
                            onOpenBuiltInSettings = ::openBuiltInSettings,
                            coreFeaturesContent = { openHomeSettings ->
                                ListeningAppsSettings(
                                    snapshot = organizationSnapshot,
                                    catalog = appCatalog,
                                    customizations = appCustomizations,
                                    headsetOutputs = headsetOutputs,
                                    onUpdate = organization.runtime::update,
                                )
                                CoreMostUsedSettingsUi(
                                    enabled = mostUsedSettings.enabled,
                                    days = mostUsedSettings.days,
                                    suggestedCount = mostUsedSettings.suggestedCount,
                                    pinnedKeys = mostUsedSettings.pinnedKeys,
                                    unavailablePinnedKeys = mostUsedState.unavailablePinnedKeys,
                                    hasUsageAccess = mostUsedState.hasUsageAccess,
                                    catalog = visibleCatalog.apps,
                                    onSetEnabled = mostUsedStore::setEnabled,
                                    onSetDays = mostUsedStore::setDays,
                                    onSetSuggestedCount = mostUsedStore::setSuggestedCount,
                                    onSetPinned = builtInMostUsed::setPinned,
                                    onReorderPins = builtInMostUsed::reorderPins,
                                    onOpenUsageAccess = ::openCoreUsageAccess,
                                    onOpenAppInfo = { handleAppAction {
                                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                                    } },
                                    onRefresh = builtInMostUsed::refresh,
                                    loading = mostUsedState.loading,
                                    loadError = mostUsedError ?: mostUsedState.historyError,
                                    statusMessage = mostUsedState.message,
                                    configureRequest = mostUsedConfigureRequest,
                                    onConfigureRequestConsumed = { mostUsedConfigureRequest = 0 },
                                    hasImportedSettings = mostUsedSettings.importedLegacySources.isNotEmpty() && !mostUsedSettings.userConfigured,
                                    source = mostUsedSettings.source,
                                    onSetSource = mostUsedStore::setSource,
                                    onResetLearnedUsage = builtInMostUsed::resetLearnedUsage,
                                    usingLocalFallback = mostUsedState.usingLocalFallback,
                                )
                                OrganizationSettingsHost(
                                    onOpenHomeSettings = openHomeSettings,
                                    snapshot = organizationSnapshot,
                                    catalog = visibleCatalog.apps,
                                    runtime = organization.runtime,
                                    mostUsedEnabled = mostUsedSettings.enabled,
                                    onStartSorter = { left, right ->
                                        homeSearchQuery = ""
                                        organization.startSorter(organizationSnapshot, visibleCatalog.apps, left, right)
                                        settingsVisible = false
                                    },
                                )
                                migrationError?.let { message ->
                                    Text(message, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
                                    TextButton(onClick = { migrationRetry += 1; homeFeaturedController.refresh() }) { Text("Retry moving Most Used") }
                                }
                            },
                            appearanceTheme = appearanceTheme,
                            appearanceError = appearanceError,
                            onAppearanceThemeSelected = { selected ->
                                lifecycleScope.launch { appearanceStore.setTheme(selected) }
                            },
                            appearanceContent = {
                                DrawerReachabilitySettings(drawerPreferences) { updated ->
                                    updated.save(reachabilityStore)
                                    drawerPreferences = updated
                                }
                                AppearanceHomeControls(
                                    settings = homeAppearance,
                                    onBackgroundSelected = { value -> lifecycleScope.launch { appearanceStore.setBackground(value) } },
                                    onWallpaperDimmingSelected = { value -> lifecycleScope.launch { appearanceStore.setWallpaperDimming(value) } },
                                    onShowAppIconsChanged = { value -> lifecycleScope.launch { appearanceStore.setShowAppIcons(value) } },
                                )
                                HiddenAppsControls(
                                    apps = appCatalog.apps,
                                    customizations = appCustomizations,
                                    onUnhide = { appKey -> lifecycleScope.launch {
                                        appCustomizationStore.setHidden(appKey, false).onFailure {
                                            Toast.makeText(this@MainActivity, "Could not restore the app", Toast.LENGTH_LONG).show()
                                        }
                                    } },
                                )
                                customizationError?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error) }
                            },
                            themeStudioContent = { close -> ThemeStudio(appearanceStore, appearanceTheme, homeAppearance, close) },
                            onBack = { requestedSettingsPage = null; settingsVisible = false },
                            corePackageName = packageName,
                            managementEvents = managementEvents,
                            onSetModuleEnabled = { module, enabled -> moduleRegistry.setEnabled(module.component, enabled) },
                            onRetryModule = { module -> moduleRegistry.retry(module.component) },
                            onUninstallModule = ::uninstallModule,
                            onOpenModuleSettings = { selectedModuleComponent = it.component.flattenToString() },
                            onClearModuleEvents = moduleRegistry.managementStore::clearEvents,
                            onSetGrant = { module, capability, granted ->
                                val status = securityStatuses.firstOrNull { it.packageName == module.component.packageName }
                                lifecycleScope.launch {
                                    val result = if (granted) {
                                        val identity = status?.identity
                                        if (identity == null) Result.failure(IllegalStateException("Module identity unavailable"))
                                        else securityManager.grant(ModuleAuthorizationContext(identity, status.requestedCapabilities), capability)
                                    } else securityManager.revoke(module.component.packageName, capability)
                                    recordManagementResult(module.component.flattenToString(), "permission", result,
                                        "${if (granted) "Granted" else "Revoked"} ${capability.wireValue}")
                                }
                            },
                            compositionContent = {
                                var advanced by remember { mutableStateOf(false) }
                                Column {
                                    TextButton(onClick = { advanced = !advanced }) {
                                        Text(if (advanced) "Hide advanced configuration" else "Advanced configuration")
                                    }
                                    if (advanced) CompositionManagement(
                                    instances = instances,
                                    contexts = contexts,
                                    modules = modules,
                                    activeContext = activeContext,
                                    routes = availableRoutes,
                                    onSaveInstance = { instance ->
                                        instanceStore.upsert(instance).map { Unit }.also {
                                            recordManagementResult("Core", "instance", it, "Saved instance ${instance.name}")
                                        }
                                    },
                                    onDeleteInstance = { id ->
                                        instanceStore.remove(id).also {
                                            recordManagementResult("Core", "instance", it, "Removed instance $id")
                                        }
                                    },
                                    onSaveContext = { context ->
                                        contextManager.upsert(context).map { Unit }.also {
                                            recordManagementResult("Core", "context", it, "Saved context ${context.name}")
                                        }
                                    },
                                    onDeleteContext = { id ->
                                        contextManager.remove(id).also {
                                            recordManagementResult("Core", "context", it, "Removed context $id")
                                        }
                                    },
                                    onActivateContext = ::activateContext,
                                    onDeactivateContext = ::deactivateContext,
                                    )
                                }
                            },
                            homeRoleAvailable = homeRoleAvailable,
                            homeRoleHeld = homeRoleHeld,
                            modules = externalModules,
                            appCatalog = appCatalog,
                            instances = instances,
                            contexts = contexts,
                            activeContext = activeContext,
                            compositionLoadError = compositionLoadError,
                            contextActivationError = activationError,
                            eventBusDiagnostics = eventDiagnostics,
                            moduleSecurity = securityStatuses,
                            grantRecordCount =
                                grantState.records.size,
                            grantLoadError = grantLoadError,
                            onRequestHomeRole = ::requestHomeRole,
                            onRefreshModules = moduleRegistry::refresh,
                            onRefreshApps = appRepository::refresh,
                            onActivateContext = ::activateContext,
                            onDeactivateContext = ::deactivateContext,
                        )
                    }
                    WidgetProviderPicker(
                        controller = widgetController,
                        glances = widgetController.workspacePickerPageId?.let { page ->
                            WidgetPickerGlances(
                                providers = glanceProviders,
                                placements = glancePlacements.filter { it.page == page },
                                onAdd = { glances.add(page, it) },
                                onRemove = glances::remove,
                                onReorder = glances::reorder,
                            )
                        },
                    )
                    if (backupState.busy) {
                        AlertDialog(
                            onDismissRequest = {},
                            title = { Text("Working on launcher backup") },
                            text = { androidx.compose.material3.LinearProgressIndicator() },
                            confirmButton = {},
                            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
                        )
                    }
                    renameTarget?.let { target ->
                        val original = appCatalog.apps.firstOrNull { it.key == target.key }
                        if (original != null) RenameAppDialog(
                            app = original,
                            currentLabel = appCustomizations.labelFor(original),
                            originalLabel = original.label,
                            onDismiss = { renameTarget = null },
                            onSave = { label -> lifecycleScope.launch {
                                appCustomizationStore.setLabel(original.key, label)
                                    .onSuccess { renameTarget = null }
                                    .onFailure {
                                        Toast.makeText(this@MainActivity, "Could not save the app name", Toast.LENGTH_LONG).show()
                                    }
                            } },
                        )
                    }
                    if (settingsVisible && selectedModuleComponent != null) {
                        val selected = externalModules.firstOrNull {
                            it.component.flattenToString() == selectedModuleComponent
                        }
                        if (selected == null) {
                            AlertDialog(
                                onDismissRequest = { selectedModuleComponent = null },
                                title = { Text("Module settings") },
                                text = { Text("This add-on is not available yet. Refresh modules after installation, or check that it is still installed.") },
                                confirmButton = {
                                    TextButton(onClick = moduleRegistry::refresh) { Text("Refresh") }
                                },
                                dismissButton = {
                                    TextButton(onClick = { selectedModuleComponent = null }) { Text("Close") }
                                },
                            )
                        } else {
                            val providerId = selected.moduleId ?: selected.descriptor?.moduleId
                            val configuration = remember(providerId, compositionState) {
                                providerId?.let(moduleSettingsController::configurationFor) ?: "{}"
                            }
                            val usedForAppOrder = remember(providerId, compositionState) {
                                providerId?.let(moduleSettingsController::isUsedForAppOrder) ?: false
                            }
                            val selectedFeaturedBinding = activeContext.resolvedBindings.firstOrNull {
                                it.capability == StandardCapabilities.AppsFeatured &&
                                    it.route.component == selected.component &&
                                    it.instance.providerId == providerId
                            }
                            val selectedFeatured = featured?.takeIf { it.binding == selectedFeaturedBinding }
                            ModuleSettingsDialog(
                                module = selected,
                                configurationJson = configuration,
                                isUsedForAppOrder = usedForAppOrder,
                                available = selected.status == ModuleConnectionStatus.CONNECTED &&
                                    availableRoutes.any { it.component == selected.component },
                                onSave = { json, useForAppOrder ->
                                    val result = if (providerId == null) {
                                        Result.failure(IllegalStateException("Module identity is unavailable. Retry its connection."))
                                    } else moduleSettingsController.save(providerId, selected.label, json, useForAppOrder)
                                    recordManagementResult(selected.component.flattenToString(), "settings", result,
                                        "Saved settings for ${selected.label}")
                                    if (result.isSuccess) appRepository.refresh()
                                    result
                                },
                                onOpenAddonSettings = if (selected.descriptor?.managementActivity != null)
                                    ::openAddonSettings else null,
                                featuredSettingsContent = if (selected.descriptor?.providedCapabilities
                                        ?.contains(StandardCapabilities.AppsFeatured.wireValue) == true) {
                                    {
                                        FeaturedAppSettingsUi(
                                            catalog = appCatalog.apps,
                                            featured = selectedFeatured,
                                            onSetPinned = { key, pinned ->
                                                if (selectedFeaturedBinding == null ||
                                                    homeFeaturedController.featured.value?.binding != selectedFeaturedBinding ||
                                                    selectedModuleComponent != selected.component.flattenToString()) {
                                                    Result.failure(IllegalStateException("The selected add-on changed. Reopen its settings and try again."))
                                                } else homeFeaturedController.setPinned(key, pinned, selectedFeaturedBinding)
                                            },
                                            onReorderPins = { keys ->
                                                if (selectedFeaturedBinding == null ||
                                                    homeFeaturedController.featured.value?.binding != selectedFeaturedBinding ||
                                                    selectedModuleComponent != selected.component.flattenToString()) {
                                                    Result.failure(IllegalStateException("The selected add-on changed. Reopen its settings and try again."))
                                                } else homeFeaturedController.reorderPins(keys, selectedFeaturedBinding)
                                            },
                                            onRefresh = {
                                                if (selectedFeaturedBinding != null) homeFeaturedController.refresh()
                                            },
                                        )
                                    }
                                } else null,
                                onDismiss = { selectedModuleComponent = null },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun searchWeb(query: String) {
        val uri = Uri.Builder().scheme("https").authority("www.google.com").path("/search")
            .appendQueryParameter("q", query).build()
        openInBrowser(uri)
    }

    private fun openInBrowser(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No browser is available.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        handleLauncherKey(event) || super.onKeyDown(keyCode, event)

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean =
        handleLauncherKey(event) || super.onKeyShortcut(keyCode, event)

    private fun handleLauncherKey(event: KeyEvent): Boolean =
        !settingsVisible && launcherKeyboardHandler?.invoke(event) == true

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("homeSearchQuery", homeSearchQuery)
        outState.putInt("homeIntentGeneration", homeIntentGeneration)
        outState.putBoolean("settingsVisible", settingsVisible)
        outState.putString("requestedSettingsPage", requestedSettingsPage?.name)
        outState.putInt("settingsPageRequest", settingsPageRequest)
        outState.putString("selectedModuleComponent", selectedModuleComponent)
        outState.putString("pendingUninstallPackage", pendingUninstallPackage)
        outState.putString("pendingUpdate", pendingUpdate?.name)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (handleSettingsIntent(intent)) return
        if (intent.action == Intent.ACTION_MAIN &&
            (intent.hasCategory(Intent.CATEGORY_HOME) || intent.hasCategory(Intent.CATEGORY_LAUNCHER))) {
            settingsVisible = false
            requestedSettingsPage = null
            selectedModuleComponent = null
            homeSearchQuery = ""
            if (::organization.isInitialized) organization.exitSorter()
            homeIntentGeneration++
        }
    }

    override fun onResume() {
        super.onResume()
        contactsSearchEnabled = searchPreferences.getBoolean(SEARCH_CONTACTS_PREFERENCE, false) &&
            contactsSearch.hasPermission()
        if (settingsVisible) updates.refresh()
        moduleIdentityRevision++
        if (::homeRoleController.isInitialized) {
            refreshHomeRoleState()
        }
        if (::moduleRegistry.isInitialized) {
            moduleRegistry.refresh()
        }
        // The live repository receives package/profile callbacks. Its constructor
        // reconciles a cold-start cache; returning Home does not need a full scan.
        if (::homeFeaturedController.isInitialized) homeFeaturedController.refresh()
        if (::builtInMostUsed.isInitialized) builtInMostUsed.refresh()
        if (::organization.isInitialized) lifecycleScope.launch {
            val snapshot = organization.store.currentSnapshot()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                organization.runtime.signals.start(snapshot.folders,
                    listeningEnabled = snapshot.listeningPreferences.enabled)
        }
    }

    override fun onPause() {
        if (::organization.isInitialized) organization.runtime.signals.stop()
        super.onPause()
    }

    private fun requestUpdate(product: UpdateProduct) {
        if (packageManager.canRequestPackageInstalls()) {
            updates.install(product, ::openUpdateInstaller)
            return
        }
        pendingUpdate = product
        try {
            updatePermission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.fromParts("package", packageName, null)))
        } catch (_: android.content.ActivityNotFoundException) {
            pendingUpdate = null
            updates.reportInstallError("Android’s app install settings are unavailable.")
        }
    }

    private fun openUpdateInstaller(apk: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.updates", apk)
        updateInstaller.launch(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_RETURN_RESULT, true)
        })
    }

    private fun openCoreUsageAccess() {
        handleAppAction {
            try {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName")))
            } catch (_: android.content.ActivityNotFoundException) {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
        }
    }

    private fun handleAppAction(action: () -> Unit) {
        runCatching(action).onFailure {
            Toast.makeText(this, it.message ?: "Unable to open the app's settings.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        if (::homeFeaturedController.isInitialized) homeFeaturedController.close()
        if (::featuredAppsClient.isInitialized) featuredAppsClient.close()
        if (::homeSortController.isInitialized) homeSortController.close()
        if (::appSortClient.isInitialized) appSortClient.close()
        if (::eventSources.isInitialized) {
            eventSources.close()
        }
        if (::eventBus.isInitialized) {
            eventBus.close()
        }
        if (::contextManager.isInitialized) {
            contextManager.close()
        }
        if (::instanceStore.isInitialized) {
            instanceStore.close()
        }
        if (::compositionStore.isInitialized) {
            compositionStore.close()
        }
        if (::capabilityRouter.isInitialized) {
            capabilityRouter.close()
        }
        if (::moduleRegistry.isInitialized) {
            moduleRegistry.close()
        }
        if (::grantStore.isInitialized) {
            grantStore.close()
        }
        if (::appRepository.isInitialized) {
            appRepository.close()
        }
        super.onDestroy()
    }

    private fun activateContext(id: String) {
        lifecycleScope.launch {
            recordManagementResult("Core", "context", contextManager.activate(id).map { Unit }, "Activated context $id")
        }
    }

    private fun deactivateContext() {
        lifecycleScope.launch {
            recordManagementResult("Core", "context", contextManager.deactivate(), "Deactivated context")
        }
    }

    private fun recordManagementResult(component: String, stage: String, result: Result<Unit>, success: String) {
        val error = result.exceptionOrNull()
        val message = if (error == null) success else error.message ?: error.javaClass.simpleName
        moduleRegistry.managementStore.record(component, stage, message, error != null)
        if (error != null) Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun handleSettingsIntent(intent: Intent?): Boolean {
        if (intent?.action == ACTION_NOTIFICATION_SETTINGS) {
            openSettingsPage(SettingsPage.NOTIFICATIONS)
            return true
        }
        if (intent?.action != ModuleContract.ACTION_OPEN_MODULE_SETTINGS) return false
        val value = intent.getStringExtra(ModuleContract.EXTRA_MODULE_COMPONENT)
            ?.takeIf { it.length <= 512 } ?: return false
        val component = ComponentName.unflattenFromString(value) ?: return false
        // Navigation only: the UI resolves this against discovered installed modules.
        selectedModuleComponent = component.flattenToString()
        openSettingsPage(SettingsPage.ADDONS)
        return true
    }

    private fun openSettingsPage(page: SettingsPage) {
        requestedSettingsPage = page
        if (page != SettingsPage.ADDONS) selectedModuleComponent = null
        settingsPageRequest++
        settingsVisible = true
    }

    private fun openBuiltInSettings(feature: BuiltInHomeFeature) {
        if (feature == BuiltInHomeFeature.NOTIFICATIONS) {
            openSettingsPage(SettingsPage.NOTIFICATIONS)
        } else {
            startActivity(feature.settingsIntent(packageName))
        }
    }

    private fun openAddonSettings(module: ModuleRecord) {
        val declaration = module.descriptor?.managementActivity ?: return
        try {
            val service = ServiceInfo().apply { packageName = module.component.packageName }
            val component = ModuleDescriptorDiscovery.validateManagementActivity(packageManager, service, declaration)
            startActivity(Intent().setComponent(component))
        } catch (error: RuntimeException) {
            recordManagementResult(module.component.flattenToString(), "settings",
                Result.failure(IllegalStateException("Add-on settings could not be opened. Refresh modules or reinstall the add-on.", error)), "")
        }
    }

    private fun openFeaturedManagement(current: HomeFeaturedState, modules: List<ModuleRecord>) {
        if (homeFeaturedController.featured.value?.binding != current.binding) {
            Toast.makeText(this, "The selected add-on changed. Try again.", Toast.LENGTH_LONG).show()
            return
        }
        val component = current.binding.route.component ?: return
        val module = modules.firstOrNull { it.component == component }
        if (module?.descriptor?.managementActivity != null) {
            // The descriptor target is validated by the same path used in module Settings.
            openAddonSettings(module)
        } else {
            selectedModuleComponent = component.flattenToString()
            settingsVisible = true
        }
    }

    private fun uninstallModule(module: ModuleRecord) {
        val targetPackage = module.component.packageName
        if (targetPackage == packageName) return
        try {
            pendingUninstallPackage = targetPackage
            uninstallLauncher.launch(Intent(Intent.ACTION_DELETE, Uri.parse("package:$targetPackage")))
            moduleRegistry.managementStore.record(targetPackage, "uninstall", "Opened Android uninstall confirmation for the entire package.")
        } catch (error: RuntimeException) {
            pendingUninstallPackage = null
            recordManagementResult(targetPackage, "uninstall", Result.failure(error), "")
        }
    }

    private fun refreshHomeRoleState() {
        homeRoleAvailable =
            homeRoleController.isHomeRoleAvailable()
        homeRoleHeld =
            homeRoleController.isHomeRoleHeld()
    }

    private fun requestHomeRole() {
        homeRoleController
            .createHomeRoleRequestIntent()
            ?.let(homeRoleLauncher::launch)
    }
}
