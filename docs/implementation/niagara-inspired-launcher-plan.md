# Niagara-inspired features implementation plan

**Status** · Phase 1 passed and merged. [Phase 2](https://github.com/AlexanderWilhelmsenBerg/Modular/pull/49) is implemented and merged. [Phases 3–6](https://github.com/AlexanderWilhelmsenBerg/Modular/pull/54) are stacked for device testing in [Modular 0.1.8 preview](https://github.com/AlexanderWilhelmsenBerg/Modular/releases/tag/modular-phases-3-6-preview-0.1.8). Debug builds are available through Settings → Updates.  
**Product contract** · [Feature specifications](../product/niagara-inspired-launcher.md)  
**Source baseline** · Modular Core 0.1.3, revision [`f442206`](https://github.com/AlexanderWilhelmsenBerg/Modular/tree/f4422064e22ec177bc5673633f12417684b4bfc0)

The first public milestones are **Backup & restore**, **Expanded search and shortcuts**, and **Widget stacks and glance blocks**. Notifications, appearance, and device adaptations can ship independently once their prerequisites pass. Each slice ends with observable behavior or a testable contract. Changes to existing add-ons belong in their own releases once the host capability they need is available.

The released baseline includes the native workspace surfaces and signed updater. Before starting an implementation slice that uses those integration points, check out a branch that includes the published baseline or the equivalent merged changes. The related work is tracked in [PR #42](https://github.com/AlexanderWilhelmsenBerg/Modular/pull/42) and [PR #43](https://github.com/AlexanderWilhelmsenBerg/Modular/pull/43).

## Integration points

| Area | Start from | Planned change |
| --- | --- | --- |
| Launcher navigation | `OrganizationHomeScreen`, `LauncherPages`, `AlphabetRail`, `WorkspaceVerticalState` | Preserve the two page sequences and nested-scroll boundary. Attach one search and sheet coordinator to the existing origin and Back flow. Compute reachability from the current window. |
| Search and app actions | `HomeSearch`, `HomeScreen`, `AppActionsSheet`, `FolderPopup`, `AppKey`, app catalog and launcher-local use history | Replace the app-only result projection with typed local results, retain exact app launches, and extend existing sheets. Read Android shortcuts per app/profile via the launcher role. |
| Setup and backups | `OrganizationStore`, `AppearanceSettingsStore`, composition and instance stores, app customizations and Core Most Used stores | Export allow-listed views of current state. Stage a coordinated restore through existing domain validation. Retain one recoverable pre-restore snapshot. |
| Widget host | `WorkspaceWidgetController`, `WorkspaceWidgetGrid`, `WorkspaceWidgetTile`, widget stage journal | Add stable slots backed by the existing host. Reuse bind, configuration, sizing limits, staged updates and host cleanup for single widgets, stacks, and pop-ups. |
| Module runtime | `StandardCapabilities`, v4 descriptors, `CapabilityRouter`, instance sessions and identity grants | Negotiate additive provider capabilities. Keep legacy module bindings intact. Continue rendering complete add-on pages through `modular.workspace.surface/v1`. |
| Appearance and distribution | `ModularTheme`, `HomeAppearanceControls`, `AppearanceSettingsStore`, signed APKs workflow and Settings updater | Send resolved theme data via supported generic surfaces. Use per-component APKs and update records for both debug and release. |

## Phase 0 · Reference, regression baseline, and release boundaries

[Phase 0 baseline and evidence](niagara-phase-0-baseline.md)

| Slice | Work and exit check |
| --- | --- |
| **0.1 · Interaction reference** | Specify the original Modular visual variants of Home glance rows, search results, app/folder sheets, and settings. Capture before states for default Home, All apps, and an installed dashboard on phone and large window, with Light/Dark/AMOLED. Define touch, keyboard, TalkBack, motion, and inset checks alongside each variant. |
| **0.2 · Navigation baseline** | Record vertical Home/drawer transitions, horizontal page transitions, entry at Most Used, alphabet taps/drag, keyboard Back, widget scrolling, and swipe routing on Files, Home Assistant, and Proxmox. Add targeted tests where those behaviors otherwise lack coverage. Preserve screenshots and device/Android version for comparison. |
| **0.3 · Provider and release baseline** | Confirm published SDK consumption, version and signer checks, and independent module installation. Capture Core and provider fingerprints for both update channels. Agree on component boundaries, test fixture locations, and how unavailable capabilities appear in Settings. Later capability designs specify their own data and grants. |

**Exit criteria** · Baseline evidence is reproducible, and feature defaults preserve the current fresh-install and upgrade flow.

## Phase 1 · Portable backup and restore · NG-01

**Passed** · The user confirmed backup and restore on Modular 0.1.5. The Android verification covered Downloads export, restore, undo and a legacy add-on page. The backup and independent channel changes were merged into the active release branch. [Backup PR](https://github.com/AlexanderWilhelmsenBerg/Modular/pull/46) · [Export fix](https://github.com/AlexanderWilhelmsenBerg/Modular/pull/48) · [Android verification](https://github.com/AlexanderWilhelmsenBerg/Modular/actions/runs/48111045794)

| Slice | Work and exit check |
| --- | --- |
| **1.1 · Format and preview** | Define bounded, versioned DTOs, safe field allow-list, explicit profile references, and a validation report. Round-trip representative layout fixtures including older data and missing providers. Reject invalid, oversized, unsupported, and corrupt files without changing persisted state. Confirm secrets and private signals are absent with export tests. |
| **1.2 · Export** | Add the Settings screen and document-picker flow. Build from consistent current state and surface the contents before sharing. Cover permission loss on the document URI, cancelled picking, export failure, and offline export. |
| **1.3 · Restore transaction** | Build a dry-run import plan against live app/profile/provider identities. Stage validated data and a pre-restore snapshot durably, then commit using a restart-recoverable journal across stores. Block conflicting settings writes during commit and publish the restored view as a coherent snapshot. Exercise interruption before and after each stage, rollback, and undo. Undo can also require widget rebind prompts. |
| **1.4 · Reconnect and device transfer** | Surface unresolved rules, apps, add-ons, and widgets with individual actions. Rebind through the existing Android widget picker/configure flow, record IDs only at successful bind, and clean up abandoned allocations. Trial restore to a second installation with missing apps, a different profile, and providers installed later. |

**Exit criteria** · A setup with side pages, categories, smart folders, and widgets survives export, restore, and undo. Fresh installs retain a working Home even when referenced components are unavailable. Publish a Core update.

## Phase 2 · Search, app shortcuts, and pop-up actions · NG-02 and NG-03

| Slice | Work and exit check |
| --- | --- |
| **2.1 · Local search and result UI** | Index apps, eligible folders, and Settings destinations locally with stable ranking and bounded calculator input. Reuse current visibility and app launching policy. Implement the compact keyboard-aware list and restore the exact origin on dismissal from Home, drawer, and an add-on page. Validate numeric app names, accents, hidden apps, and profile changes. |
| **2.2 · Android shortcut actions** | Query declared/pinned launcher shortcuts with the current profile and role checks. Use existing app sheet and folder sheet routes. Persist typed references independent of display labels. Support shortcut launch, pinning, disappearance, and role loss. Extend the backup allow-list for these references. |
| **2.3 · Rich pop-ups and Quick action** | Add pop-up editing for app and folder items, trailing access control, ordinary tap behavior, and the optional Home button. Cover small windows, layout/edit conflicts, icon-only accessibility, Back ordering, and restored targets. Add the widget slot in 3.2. |
| **2.4 · Search contribution SDK** | Publish a versioned capability for local labels/keywords and opaque open-action IDs. Establish input/response bounds and lifecycle in API docs and fixtures. Resolve per instance/profile, use current grants on execution, and hide stale results on revocation or Binder death. Test an independently built sample provider on both older and upgraded Core. |
| **2.5 · External sources** | Add the explicit browser action and a scoped provider query route. Test with one existing add-on exposing a useful destination and scoped search. Add opt-in on-device contact matching in Core so contact results appear in regular search. Set cancellation and expiry checks before searching data held by a provider. |

**Exit criteria** · Local search stays responsive and usable without providers. Long-press opens relevant shortcuts without changing normal app launch. A demo or official provider can add or change search results in its APK without changing the installed Core APK.

## Phase 3 · Widget stacks and glance blocks · NG-04 and NG-05

| Slice | Work and exit check |
| --- | --- |
| **3.1 · Slot and stack model** | Migrate each existing placement to a stable single-widget slot. Add stack size constraints, edit state, reorder, selected-member retention, undo of cancelled edits, and cleanup tests. Cover previously saved 1×1 and 4×4 widgets and side-by-side placements. Extend backup and restore for stacks with missing members. |
| **3.2 · Stack UI and pop-up slot** | Render through the shared widget host in Home and pop-ups with one attached active member per slot. Implement accessible navigation and resize/edit controls. Test using scrollable and configurable providers plus two-finger/TalkBack navigation. Verify same-size layout while paging, a swipe over the widget or in the indicator, and a page swipe outside it. |
| **3.3 · Glance contract** | Add a small Core-rendered slot with bounded text, semantic icon IDs, availability state, and scoped action IDs. Deep detail opens in the provider's supported UI. Test empty, revoked, stale and failed provider states with a fixture, including Android versions where a standalone provider screen is required. |
| **3.4 · Calendar and weather providers** | Calendar ships with explicit calendar selection and read permission. Weather ships independently after selecting a provider with suitable terms, attribution, refresh limits, and a manual location search. Test time zone changes, all-day events, stale offline forecasts, no events, and permission revocation. |

**Exit criteria** · Stacks are a usable Core release on their own. Calendar and Weather update separately. Existing widgets, Home navigation, and the signed updates menu pass regression. Now Playing ships through Phase 4.

## Phase 4 · Notifications, Now Playing, and quiet inbox · NG-05 and NG-06

| Slice | Work and exit check |
| --- | --- |
| **4.1 · Access and read-only previews** | Add Notifications & Media APK with accessible permission setup, explicit app allow-list, and a versioned provider contract for scoped row summaries. Attach only to eligible Most Used rows and pop-ups. Verify live replacement, listener reconnect, private/locked work profiles, and immediate clearing on access loss. |
| **4.2 · Notification actions and inline reply** | Add active-item open and dismiss where supported. Open a provider-owned reply UI for live reply actions. Test keyboard focus and return in an embedded surface and standalone fallback. Check stale and repeated Send, drag dismiss, notification replacement, and Android text reply support. |
| **4.3 · Now Playing** | Implement the generic glance provider with media-session updates, active session controls, and current playback labels. Test switching between two players, delayed sessions, receiver permission loss, and independent headset app suggestions. |
| **4.4 · Quiet inbox and digest** | Build a standalone optional inbox page and a clearly enabled digest with app selection and quiet hours. Test process recreation, permission revocation and Android's delivery settings. Keep muting original notifications as a separate feasibility slice requiring reliable behavior on supported devices before release. |

**Exit criteria** · Core works with or without the notification provider. Notification and media access is granted in that APK. No notification content appears in logs, export files or stale Core rows, and ordinary notification delivery passes regression.

## Phase 5 · Theme Studio and reachability · NG-07 and NG-08

| Slice | Work and exit check |
| --- | --- |
| **5.1 · Theme preview and accents** | Add draft preview, wallpaper-derived and fixed accents, clock/text choices, and built-in fallbacks. Use existing theme surfaces and validate contrast on sample wallpapers, transparent overlays, and true black. Preserve current theme on cancellation or validation failure. |
| **5.2 · Icon packs and per-app overrides** | Specify supported pack discovery and resource limits. Cache resolved icons by app/profile/pack and invalidate the cache on updates. Verify restore after pack reinstall and fall back when an icon or pack is missing. Keep current native and text-only behavior available. |
| **5.3 · Presets and portable sharing** | Add save/duplicate/share/import preview, using validated bounded data. Pin existing presets to a stable fallback and integrate with backup. Test malicious or malformed input as invalid data, and check visual parity across debug and release for identical files. |
| **5.4 · Left-hand rail** | Add alphabet side setting, reserved gutter for each side, and matching wave, bubble, focus order, tap and drag targets. Validate edge safety with gesture navigation, RTL labels, and large fonts. Keep both visible single-rail choices. |
| **5.5 · Wide-window and hardware input** | Measure live windows and hinge geometry. Add a wide drawer option plus keyboard search and letter target commands. Test rotation/fold with selected page, active search and scroll anchor, and widget edit/rebind. Verify read order through a two-column result and single-column fallback. |

**Exit criteria** · The default appearance remains familiar after updating. Preview and preset files are safe to try, and reachability changes are checkable on a phone and a wide or folding window. Slices 5.4 and 5.5 can progress independently of preset work.

## Phase 6 · Optional wellbeing and lock actions · NG-09

| Slice | Work and exit check |
| --- | --- |
| **6.1 · Foreground-use feasibility** | Measure the permission and process-lifecycle tradeoffs for continuous-use reminders using SDK-supported Android mechanisms. Compare passive checks and any bounded background delivery. Establish app-switch and screen-off accuracy with power measurements and document Google Play applicability. |
| **6.2 · Usage reminders** | If 6.1 passes, ship the optional APK using per-app threshold and cooldown, clear opt-out and local notification actions. Test expiry across app switches, reboot, unrelated screen wakes and denied notification permission. If timing is unreliable, limit the release to launcher-local launch insights. |
| **6.3 · Double-tap sleep** | Verify a supported Android implementation and its enrollment, uninstall, revocation and unlock behavior for the supported distribution paths. If viable, ship the opt-in Home gesture using the same bounded action route and a menu alternative. Otherwise keep the existing Home gesture map. |

**Exit criteria** · Optional access belongs to the feature owner. Reflection, privileged system hooks, and silently enabled accessibility services are outside the delivery path.

## Shared delivery checks

- **Dependencies.** Phase 1 feeds the migration and import conventions used by stacks and presets. Phase 2's app pop-up feeds notification detail and pop-up widgets. Slice 3.3 enables calendar, weather and media independently. Provider permissions are tested before publishing each provider APK. Theme preview, reachability, and the Phase 6 feasibility checks can proceed without the Notifications feature.
- **Compatibility.** For each new API, test old Core + new provider and new Core + old provider. Unsupported optional integration stays unavailable, while the provider's compatible pages and standalone settings stay usable. Before using a provider action, validate the active route, profile, exact installed signer identity, and grants through current runtime checks. The SDK limits work and payloads, and Core ignores expired responses.
- **UI acceptance.** Capture targeted phone and wide/foldable screenshots in the relevant themes and larger font sizes. Exercise the alphabet rail, conflicting edge gestures, widget taps, keyboard Back, pop-up dismissal, accessibility labels/focus, and no-chrome add-on pages. Physical Android checks cover cross-process surfaces, widget configuration, Android permission prompts, and real notification or media interactions.
- **Performance and data.** Compare time to first Home frame, typing responsiveness, scrolling and page settling with the Phase 0 baseline. Keep provider connections and expensive indexes off the Home render path. Exercise an offline source and provider death during each visible operation. Record reproduction steps, component versions, and what was executed on a device versus an emulator.
- **Updates.** Use existing signed GitHub Releases and Settings updates for both debug and release. Each public slice earns its own version bump when shipped. Run signed artifact checks for the component being released. After capability changes, test one provider-only update and compare the installed Core APK fingerprint before and after. Keep rollback files and credentials local to their owning stores. [Modular update distribution](https://github.com/AlexanderWilhelmsenBerg/Modular/blob/f4422064e22ec177bc5673633f12417684b4bfc0/README.md#installing-updates) · [Android signing](../android-signing.md)
