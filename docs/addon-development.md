# Build an Android add-on

Modular add-ons are separately installed Android APKs. They expose a service over Binder; Core discovers the service and decides whether to connect it. The [standalone sort example](../examples/standalone-sort-addon/README.md) builds outside the Core Gradle project and uses only the published `module-api` and `module-sdk` artifacts.

## Obtain the API

The Android libraries use module-api 0.4.2 and module-sdk 0.4.3.

```kotlin
implementation("io.github.alexanderwilhelmsenberg.modular:module-api:0.4.2")
implementation("io.github.alexanderwilhelmsenberg.modular:module-sdk:0.4.3")
```

Android CI publishes the release API/SDK libraries as the Maven-layout `modular-addon-sdk` artifact. Download it from a successful Android CI run and extract it into a directory such as `sdk-repository`. Point a Maven repository in your add-on's Gradle settings at the extracted directory. The standalone example takes it through `-PmodularSdkRepository=/absolute/path/to/sdk-repository`. This is a local artifact source; no Core source checkout or `project(":module-api")` dependency is needed. Android Gradle Plugin 9.4.1, Gradle 9.6, Java 17, compile SDK 37, and min SDK 29 match this release.

`module-api` contains the AIDL wire interfaces, models, identifiers, and `ModuleDescriptorCodec`. `module-sdk` provides `BaseModuleService`, `ModuleInstanceContext`, and `TrustedCorePolicy`. The wire contract remains authoritative if you implement it without the SDK. Do not load add-on classes into Core.

## Declare the service and descriptor

Export a service with action `io.github.alexanderwilhelmsenberg.modular.action.MODULE`. Place a UTF-8 JSON descriptor in your APK's `res/raw` directory, and reference that resource from the **service** metadata:

```xml
<service android:name=".SortService" android:exported="true">
    <intent-filter>
        <action android:name="io.github.alexanderwilhelmsenberg.modular.action.MODULE" />
    </intent-filter>
    <meta-data
        android:name="io.github.alexanderwilhelmsenberg.modular.MODULE_DESCRIPTOR"
        android:resource="@raw/module_descriptor" />
</service>
```

The metadata key is `ModuleContract.MODULE_DESCRIPTOR_METADATA_KEY`. Use `android:resource`, since Core opens the raw resource; a string metadata value is invalid. The runtime `getDescriptorJson()` response must parse to the same descriptor as the packaged resource. A v4 service whose descriptor is missing, malformed, or disagrees with its handshake is incompatible.

The v1 descriptor shape is:

```json
{
  "schemaVersion": 1,
  "moduleId": "dev.example.sort",
  "moduleVersion": "1.0.0",
  "displayName": "Example Sort",
  "description": "An optional sort helper",
  "coreProtocol": {"min": 4, "max": 4},
  "providedCapabilities": ["modular.apps.sort/v1"],
  "requestedCoreCapabilities": [],
  "instanceConfiguration": {
    "schemaVersion": 1,
    "fields": [
      {"key": "reverse", "title": "Reverse order", "type": "boolean", "default": false}
    ]
  }
}
```

`managementActivity` is optional. If supplied, it must name an Activity in the same APK. The flat configuration schema accepts `boolean`, `string`, and `integer` fields with defaults. String fields can specify `minLength` and `maxLength`; integer fields can specify `min` and `max`; fields can specify an `enum` of values of their type. `ModuleDescriptorCodec.parse()` validates the declaration and `normalizeConfiguration()` validates a JSON object, rejects unknown keys, and fills defaults. The descriptor is limited to 32 KiB, configuration to 8 KiB, and the schema to 32 fields. These settings are ordinary instance data; keep secrets in your APK's private storage and store only safe references in Core configuration.

## Implement the service

Subclass `BaseModuleService`. Supply `descriptorJson` by reading the same packaged raw resource and override `createCapability(context, capabilityId)`. Return the matching AIDL Stub as an `IBinder`, or `null` for an unsupported capability. The SDK handles the protocol-v4 root handshake, sessions, instance creation, configuration normalization, and revocation. A subclass must call `context.enforceCallingCore()` at the start of **every** capability Binder method, including read methods. Use `context.normalizedConfigurationJson` as the frozen settings for that instance, and `context.instanceId` for instance-owned state. Acquiring an endpoint for updated configuration revokes the old instance context and creates an endpoint with the new snapshot. The [example service](../examples/standalone-sort-addon/app/src/main/java/dev/modular/examples/standalonesort/StandaloneSortService.kt) demonstrates this flow.

Core calls `getInstanceCapabilityBinder(sessionId, instanceId, configurationJson, capabilityId)` for protocol v4. The earlier root transactions 1–8 remain unchanged; v4 adds `getDescriptorJson()` at transaction 9 and the per-instance method at transaction 10. Protocol v1 is discovery-only, v2 adds sessions, and v3 adds requested Core capabilities. An older module may still serve its existing capability with empty `{}` configuration, but Core rejects nonempty instance configuration for it rather than silently ignoring it. Capability IDs carry a major version, such as `modular.apps.sort/v1`; a breaking sort API requires a new capability ID.

`modular.apps.sort/v1` receives at most 2,000 app keys and labels plus a locale tag. Return a status and an exact permutation of input keys. Core validates the response and retains the current Core app objects. The sort contract supplies no app catalog or launch authority by itself. If your add-on requests a Core host capability, declare it in `requestedCoreCapabilities`; the request only makes it eligible for an explicit package-and-signer-bound grant. `ModuleInstanceContext.appCatalog()`, `appLaunch()`, and `hostCapability()` are convenience accessors, and Core checks the live grant on every host Binder call.

`modular.apps.featured/v1` is a separate optional capability for a small starred
Home section. It receives at most 2,000 current app keys and labels and returns
up to 50 saved pins plus 20 suggestions, with a typed ready, permission-required,
or no-history state. Core renders the section and generic pin picker/reorder
controls; the provider stores pins and implements authenticated `setPinned` and
`replacePinOrder` mutations with a persistent feature revision. The SDK's
`FeaturedAppsEndpoint` enforces caller authentication and structural validation;
the provider must still enforce revision conflicts and commit before acknowledging
success. A pin may remain saved after its app leaves the catalog, while a new pin
must use a key from the latest read. The full contract and compatibility behavior
are in [featured-apps-v1](architecture/featured-apps-v1.md). The existing sort
parcel layout and protocol v4 methods are unchanged.

## Authenticate Core callers

The SDK's default `TrustedCorePolicy.officialSameSigner()` is for official add-ons signed with Core's signer. An independently signed add-on must override `trustedCorePolicy` with `TrustedCorePolicy.pinned(mapOf(corePackageName to setOf(certificateSha256)))`. Pin the exact Core package ID and SHA-256 of its installed **APK signing certificate**. The [published fingerprints](signing-certificates.json) are for the owner's persistent debug and release APKs; disposable CI debug APKs have different certificates. Replace the pins when targeting another Core build. The policy checks both the calling UID's package ownership and the current certificate; the SDK rechecks it on each privileged Binder call. A certificate digest is public identity data, not a private signing key.

Core independently verifies the add-on's current package and certificate for grants. Discovery metadata, an advertised capability, an installed APK, and a Core host Binder reference do not grant authority. Avoid accepting arbitrary package names or trusting an intent action alone as proof of Core identity.

## Install and verify

Build the example with `gradle -p examples/standalone-sort-addon -PmodularSdkRepository=/absolute/path/to/sdk-repository :app:assembleDebug`. Install the add-on APK as a separate package. In Core Settings, inspect and enable its service, create two instances of its provider with `{"reverse":false}` and `{"reverse":true}`, and bind each to `modular.apps.sort/v1` in separate contexts. Switching contexts should change order while Core Home remains usable if the add-on is disabled or fails. Only one context is active at a time.

The APK install is handled by Android; Core does not silently sideload packages. The baseline Home and Settings work with no add-ons. Add-on Home screens use the independent native surface capability below. External themes, automation, scripting, MCP transport, and terminal capabilities remain separate future contracts.

## Independent native workspace screens (SDK 0.4.1)

SDK 0.4.1 fixes surface teardown when Android has already released the embedded ViewRoot. Use it when rebuilding providers for Android 17; the public surface protocol and module-api 0.4.0 remain compatible with existing Core installations.

Declare `modular.workspace.surface/v1` in `providedCapabilities` and return a
`WorkspaceSurfaceEndpoint` from your `BaseModuleService.createCapability`.
Override `onCreateView(scope)` to return a View built with `scope.context`.
A ComposeView can set its own content; Core does not compile or load that UI.
The SDK installs lifecycle, saved-state, ViewModel, and Back owners on the view
hierarchy. The same contract can host new controls without a Core update.

Use `scope.hostState` for the host's bounded viewport, visibility, palette, font
scale and locale. Respect those changes or apply an explicit add-on appearance
setting. The viewport already excludes Core's controls: do not add system-bar
padding again. Keep feature/network/storage state in your add-on. Closing a
surface is a UI lifecycle event, not permission to discard saved browsing state
or replay a destructive action.

`scope.updateState(canGoBack, exclusiveGestures)` reports generic input state.
The SDK forwards horizontal navigation when exclusive gestures are false;
selection and local editing should keep their own gestures. Use
`scope.requestNavigation("apps")`, `"home"`, `"previous"`, `"next"`, or `"settings"`
for host navigation. Back first visits child windows belonging to the session,
then enabled view-tree Back callbacks and `scope.onBackRequested`; return false
when the host should leave the page.

On Android 13+, collect `scope.windowToken` when composing dialogs. Use
`DialogProperties(windowType = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
windowToken = token)` for Compose dialogs. For an Android `Dialog`, call
`scope.configureDialog(dialog)` on Main before `dialog.show()`. These bind the
child window to this surface; an embedded context is not an Activity token.

An embedded View is not an Activity. Put Android permission, picker, and other
Activity-based operations in your add-on's own declared `managementActivity`.
`scope.requestActivity(nonce)` asks the active host to open that Activity with a
one-use opaque nonce; validate and consume the nonce in the add-on. The provider
cannot choose another component through this API. Own network/storage
permissions stay in the add-on APK.

Basic embedded Views require Android 11/API 30. Declare `workspaceSurfaceMinSdk`
to set your screen's minimum (default 30). Screens using nested popup or dialog
windows must declare at least 33: Android 13 first routes these child windows
through the embedded surface. Files and the native-window example declare 33.
Optional `workspaceActivity` names an Activity in the same APK for an explicit
standalone fallback below that minimum. Core retains its Android 10 minimum and
validates declarations at discovery and launch. Swiping to a page never launches
an Activity automatically.

The [standalone page example](../examples/standalone-page-addon/README.md) builds
from published API/SDK artifacts without Core source. It includes compatible v1
and v2 APKs with different UI. The device acceptance test updates only that APK
and compares Core's installed SHA-256, version, path and update time.
The example's installed-Core enrollment is a local test convenience; published
third-party modules should pin the verified Core certificate using
`TrustedCorePolicy.pinned(...)` and the official public signing information.

See [ADR-0009](decisions/ADR-0009-independent-native-module-surfaces.md) and the
[implementation/validation plan](implementation/independent-native-surfaces-plan.md).

### Legacy data-only workspace pages

`modular.workspace.page/v1`, `IWorkspacePageCapability` and `WorkspacePageEndpoint`
remain in the SDK for older Core clients. That Files-specific data protocol is
not the extension path for new screen add-ons. New Core has no Files renderer;
users update the provider or choose its declared standalone fallback.

## Independent delivery

After the native framework migration, Files feature/UI releases use the Signed
APKs workflow's `files-only` build target. It builds and verifies only Files and
checks that no Core APK was produced. Use `core-only` for a Core change and
`core-and-files` for a change that intentionally migrates the host contract.
Changing add-on layout or adding provider-owned native controls is not a reason
to rebuild or reinstall Core. Independent publishers use their own signing key
and retain that identity across add-on updates.

### Multiple Home placements

A native surface provider can declare boolean service metadata named
`io.github.alexanderwilhelmsenberg.modular.MULTIPLE_WORKSPACE_PAGES`. Core 0.1.1
lets the user name, position, disable and remove each placement independently.
Use the SDK's `ModuleInstanceContext.instanceId` as the key for placement settings.
The ID is stable across swipes, reorderings and process restarts. Each new
placement gets a fresh ID. Existing single-screen providers keep their original
binding and storage keys. Core supports up to 16 add-on placements in total.

## Launcher search contributions

Advertise `modular.launcher.search/v1` under `providedCapabilities` in the v4 descriptor. Return a `LauncherSearchEndpoint` for that capability in `BaseModuleService.createCapability`. Use `actions()` to advertise titles, keywords, and opaque action IDs. Core searches these labels locally. A source appears after the user enables it in **Settings → Search**. Consent is tied to the service, signing identity, and active instance.

Use a row with `scope = true` to offer an explicit search scope. Core forwards text after the user opens that scope and submits a query. Follow the endpoint cancellation callback during provider I/O. The v1 contract allows 24 rows, a 160-character query, a 24,000-byte response, and IDs of up to 96 ASCII letters, digits, periods, hyphens, or underscores. Scoped results contain open actions. Check platform permissions in the provider before querying. Revalidate a result when it is opened.

Return an immutable activity `PendingIntent` from `open(actionId)`. Give short-lived result IDs an expiry and clear them when the instance is revoked. Route any sensitive operation through the provider's UI for confirmation. Core checks the current route, consent, and pending intent creator before sending an action.

The standalone page example adds search in revision 2. Its native page remains available on Core versions that support `modular.workspace.surface/v1`. Core versions with launcher search can discover the new capability after installing the updated example APK. Files implements an explicit Downloads scope for connected storage.
