# Niagara-inspired launcher features

**Status** · Proposed specification, 8 December 2026  
**Baseline** · Modular Core 0.1.3 and official add-ons  
**Delivery** · [Phases and implementation slices](../implementation/niagara-inspired-launcher-plan.md)

Make everyday actions reachable from Modular's existing search bar, app rows, and Home widgets. Use the Niagara references for density, hierarchy, and discoverability. Use Modular's own icons, type styles, accent colors, sheet shapes, and motion.

The scope covers portable backup, wider search, richer pop-ups and shortcuts, widget stacks, calendar/weather/media, notifications, appearance, reachability, and wellbeing. The settings names, defaults, and first-release limits in this document are product proposals. [Modular release](https://github.com/AlexanderWilhelmsenBerg/Modular/releases/tag/modular-updates-47639363736-1)

## Shared interaction and visual rules

- **Home and All apps.** Keep Home above All apps, with vertical transitions at the scroll boundaries. Home swipes navigate between widget and add-on pages. Drawer swipes navigate between All apps and categories. Keep Most Used and Folders at the top of All apps. Entering All apps by swipe starts at its top. [Home workspace](home-workspace-v1.md) · [Widget grid](home-widget-grid-v2.md)
- **Add-on pages.** Files, Home Assistant, and Proxmox use their existing content area, global search entry, and page gestures. Place the rail, Quick action, and glance blocks on eligible launcher surfaces. A search or sheet remembers the originating page and restores it on dismissal.
- **Rows and sheets.** Use left-aligned icon and text rows with a trailing action where useful, a strong title and subdued secondary text, and quiet separators. Keep a nominal 48 dp touch target, allow wrapping at larger font scales, and provide accessible labels for each icon control. Open app detail in a short, scrollable bottom sheet. Use a full-height sheet when the available space requires it. Back dismisses the top sheet before moving between surfaces.
- **Home blocks.** Use the existing wallpaper, clock hierarchy, and widget grid. A glance block can be one text line with a leading icon and an optional secondary line. Show a solid, readable surface for expanded detail, permission prompts, and Settings. Use separators and spacing to group detail in place of repeated card frames.
- **Motion and input.** Horizontal gestures starting outside an interactive child belong to the current pager. A child consumes a gesture only where it can act and after it establishes direction. Android system navigation takes priority. Every gesture addition has a visible or accessibility action. Respect reduced motion and preserve keyboard focus across sheet dismissal.
- **Defaults.** Existing users retain their layout, app presentation, and gestures on upgrade. New permission requests follow an explicit feature setup action. With no providers, network, or additional grants, Core still opens Home, All apps, and local search.

### Screen hierarchy

| Surface | Reading and action order |
| --- | --- |
| **Home with glance blocks** | Clock and date, two compact lines such as **Next · Design review at 14:00** and **Cloudy · 4°**, then the user's widgets. Keep the global search bar at the bottom. Add blocks through the Home edit menu. |
| **App result with a live alert** | Icon, app name, and an optional trailing pop-up control. A subdued alert line under the name opens notification detail. The primary app row still opens the app. |
| **App pop-up** | App icon and name, then **Shortcuts**, related apps, and the widget slot when populated. Show one edit entry. A folder pop-up substitutes the folder icon and name and uses the same rhythm. |
| **Settings subpage** | Compact title with Back, short grouped list of settings with icon, title, and optional state. Place switches and current values on the trailing side. The backup and theme import confirmation screens summarize impact before offering the primary action. |

## NG-01 · Backup and restore

**Entry and flow.** Settings → Advanced → Backup & restore presents two simple rows, **Create backup** and **Restore backup**. Export through Android's document picker. Open a backup in the same picker, validate it, and show a preview with the backup date, number of pages and folders, and items requiring setup. Confirm **Replace launcher setup** to apply it. A failed validation or cancelled picker leaves the current setup intact. After restore, **Finish setup** lists placeholders that still need attention. Keep a local pre-restore snapshot with an explicit **Undo restore** action until the next successful restore or until the user clears it.

**Portable data.** Version an allow-listed document that stores Home and drawer page order, categories and manual membership decisions, folder name/icon/member order, pins, app aliases and hidden choices, Home grid and widget placements, Listening selection, appearance settings, and future supported presets. Include stable add-on placements as references to provider identity and a reconnectable instance. Carry safe provider-exported settings only after a versioned opt-in contract exists. Exclude add-on credentials, session cookies, raw instance JSON, device grants, usage history, SSIDs and area coordinates, caches, update configuration, and Android widget host IDs. Show a per-folder **Reconnect rules** state for omitted private rule definitions. A folder waiting for rules follows its saved unknown-signal policy. The preview explains that state before confirmation.

**Restore behavior.** Resolve app and shortcut references against an installed component and a user-confirmed profile mapping when profiles differ. Keep unresolved entries as editable Settings placeholders. Resolve add-ons against the expected published identity. Request Android to bind a new widget ID through the existing controller. Keep its saved dimensions and order while it waits for a provider, bind grant, or configuration. A restore works offline. It preserves a usable Home if interrupted and supports retry. Neither opening a file nor restoring a layout triggers installation, grants, network requests, or add-on actions. [Niagara Backup & Restore](https://help.niagaralauncher.app/article/179-backup-restore) · [Modular widget layout](widget-layout.md)

## NG-02 · Search

**Entry and flow.** Reuse the bottom search bar from Home, the drawer, and add-on pages. Typing switches to a compact result list above the keyboard. Show results by type only when the type helps scan the list. Keep keyboard arrows, Enter, TalkBack focus, and the Back path predictable. Selecting a result opens it through the usual launcher path. Clearing or backing out restores the page, drawer position, and keyboard state as appropriate. Search history and typed queries stay local by default.

**Results and ranking.**

- Start with apps, visible folders, launcher Settings pages, and calculator. Normalize case and accents while retaining current package-name matches. Rank an exact app or folder label first for ordinary text. Use prefix matches next, then substring matches and existing launcher-local successful launches as a tie-breaker for app results. Use stable order for ties. Explicit calculator input such as `= 12 * 5` can put the result first and offers **Copy result**. A plain number still finds matching apps.
- Use the existing global visibility policy. Category-filtered apps remain searchable, and manually hidden apps and unavailable profiles stay out of global results. A smart folder hidden by its rules remains editable through Settings. Results use the originating user profile when launching.
- Offer **Search the web** as an explicit browser action when enabled. Submit the query to the browser only after the user selects the action.
- Offer **Contacts** in Modular’s Search settings. After the user grants Android read access, match contact names on-device in the same results as apps, folders, and settings. Open the selected contact in Android. Keep names and lookup references in memory for the current query.
- **Add-on actions.** A provider can contribute named destinations and actions, such as **Open dashboard** or **Search Downloads**. For the first SDK version, providers publish bounded, local command metadata. Core matches it on-device. An explicit provider-scoped search, such as **Search in Files**, can pass a typed query after the user enters that scope and consents to that source. A pending or offline provider never blocks local results. Shell commands, service restart, file deletion, and similar operations open the provider's appropriate review UI. Require confirmation within that provider flow.

**Settings.** Settings → Search offers source toggles and an explanation for any source needing setup. Until enabled, external sources are absent from normal results. Keep the global search UI and list ranking in Core. [Niagara advanced search](https://play.google.com/store/apps/details?id=bitpit.launcher) · [Niagara calculator](https://help.niagaralauncher.app/article/173-integrated-calculator)

## NG-03 · App shortcuts, pop-ups, and Quick action

**App sheet.** Tapping a row opens the app as today. Long-press uses the existing app sheet and adds a **Shortcuts** entry when Android exposes shortcuts for that app/profile. Show a small list of the app's published actions and support pinning eligible shortcuts to a pop-up. Launch through Android's launcher APIs. A shortcut that disappears remains manageable where it was saved and is marked unavailable.

**App and folder pop-ups.** Add **Open pop-up** to the app sheet when a pop-up has content. Offer an explicit trailing affordance on the row for users who enable quick access. A pop-up is organized around one app or folder, with a compact header, then any related apps, shortcuts, and one widget slot. Keep the existing folder editor and rule controls. Long-press a folder or use **Edit pop-up** to add, reorder, and remove items. Folder membership keeps its current All apps behavior. Use typed app and shortcut items, with the widget slot stored independently. Keep pop-ups one level deep. The action to remove a widget from a pop-up uses the widget host's existing cleanup path. [Niagara Pop-ups](https://help.niagaralauncher.app/article/115-pop-ups) · [Android LauncherApps](https://developer.android.com/reference/android/content/pm/LauncherApps)

**Quick action.** Settings → Home → Quick action enables a small icon button beside the existing bottom controls on the permanent Home page. Tap opens one selected app, shortcut, pop-up, widget popup, or add-on destination. Long-press opens its editor. Keep it off by default. Hide it during search and Home editing. Use a narrow-screen overflow or omit the inline button at large font scale while keeping the action accessible in the Home menu. Preserve page swipes and defer secondary button gestures. [Niagara Button](https://help.niagaralauncher.app/article/116-niagara-button)

## NG-04 · Widget stacks

**Create.** In Home edit mode, long-press an existing widget, choose **Create stack**, and select a second widget. The stack occupies that widget's existing grid footprint. A pop-up widget slot uses the same stack model. Support up to four members per stack in the first release. Existing single widgets stay single.

**Use and edit.** Show the selected widget and a small page indicator with accessible Previous and Next actions. Allow swiping in the stack's own indicator area. Let each widget continue to use gestures inside its content. The launcher page swipe remains available outside the stack. The stack keeps the same dimensions when changing selection, and remembers the last viewed member after switching screens. One edit sheet supports rearranging members, adding, removing, and unstacking. Removing the active member selects the next available member. A stack with one member becomes a single widget. Unstacking previews placement before committing when the page needs more room.

**Sizing and lifecycle.** Resize or drag the whole stack using the same bottom-right corner and edit behavior as other tiles. Use the compatible span range across its members. If there is no common size, give the user the option to resize or leave the widget separate. Keep provider bind/configure behavior and cancellation from the existing widget host. Only the active member needs to be attached for display. Saving, moving, or restoring retains a stable slot identity. [Niagara widget stacks](https://help.niagaralauncher.app/article/41-adding-multiple-widgets) · [Modular widget grid](home-widget-grid-v2.md)

## NG-05 · Calendar, weather, and Now Playing

Each is an optional Home block selectable from **Add widget** and available on ordinary widget pages. Match the format of the clock's supporting text. Expanded detail opens from the block. Users can add and reorder these independently. Regular add-on pages can continue to supply their own dashboards.

| Block | Resting state and tap | Data and access |
| --- | --- | --- |
| **Agenda** | Next event with start time or **All day**. Tap for a compact chronological agenda, grouped by day, and an **Open calendar** action. | Calendar add-on owns read access and calendar selection. Handle all-day events and time zones. Offer hiding event titles. With no upcoming events, use a quiet empty state or hide the block per user setting. |
| **Weather** | Condition and temperature. Tap opens hourly and daily forecast in the provider's view. | Begin with a manually selected place and unit preference. Send the place to the weather service only through this source's setup or refresh. Store cached forecast and observation time. Refresh while visible when stale. On offline return, mark the last report stale and show its age. Leave location-based weather for a separate permission decision. Select a licensed provider and document attribution before release. |
| **Now Playing** | Active track title, source, play/pause, and next/previous where the player supports them. Tap opens the player. Hide when there is no eligible active session. | The optional Notifications & Media add-on owns Android media-session integration and app selection. Actions target the current session. Leaving setup incomplete keeps the existing headset app suggestions available. |

Use one generic versioned Core slot contract for compact block data and actions. Larger detail surfaces stay renderer-owned by the relevant add-on. [Niagara Calendar and Weather](https://niagaralauncher.app/niagara-pro-features/) · [Niagara Media Player](https://help.niagaralauncher.app/article/11-media-widget)

## NG-06 · Notifications and quiet inbox

**Setup.** Install and enable the optional Notifications & Media add-on, select allowed apps, then grant Android notification access in add-on setup. Previews start off. The first launcher placement is **Most Used**, with a one-line preview under eligible app rows, plus an entry in each eligible app's pop-up. Offer a count-only display mode and per-app visibility. Honor lock state and notifications' privacy classification. Hide data from locked or quiet work profiles. If access is revoked, clear visible and cached previews and offer an explicit return to add-on setup.

**Interaction.** Tapping the app row launches it normally. Tapping a distinct preview opens its notification detail. The add-on can open or dismiss active items when Android allows it. Show **Reply** only when the underlying notification provides a live inline reply action. A reply editor lives in a provider-owned, keyboard-aware surface. Require Send, validate the live action again, and retain the draft in memory while that sheet is open if send fails. Never show a success state for a dismissed, stale, or already replaced action. Core stores no notification content or reply drafts on disk.

**Quiet inbox.** A later optional add-on Home page groups selected notifications by app and time. Start with an inbox and an optional digest that users explicitly enable. Android delivery remains normal by default. Any ability to silence originals needs a separate platform/policy test and clear app selection, explicit opt-in, and immediate undo. Android can emit sound or vibration before the listener receives the original alert. [Niagara Home Screen Notifications](https://github.com/NiagaraLauncher/Niagara-Issues/releases/tag/v1.16.36) · [Niagara Notification Summary](https://help.niagaralauncher.app/article/122-notification-summary) · [Android notification listener](https://developer.android.com/reference/android/service/notification/NotificationListenerService)

## NG-07 · Theme Studio

**Entry and preview.** Settings → Appearance → Theme Studio shows a live preview of Home, app rows, and an example sheet. Keep a draft until **Apply**. Provide **Save preset**, **Duplicate**, and **Share** for data-only presets. Open imported presets in the same preview and ask before applying. The preview uses sample content only inside the editor. An invalid preset or missing dependency stays editable with a built-in fallback.

**Controls.** Start with built-in Light, Dark and true-black AMOLED as bases. Offer a wallpaper-derived accent and fixed accent choices, Modular clock styles, bundled text styles, and icon treatment. System dynamic color can supply the accent on supported Android versions. Older builds and inaccessible wallpaper inputs use the chosen fixed accent. Preserve true black and test text and icon contrast against the preview wallpaper.

**Packs and overrides.** Let users choose supported installed icon packs and a per-app icon or default from the app sheet. Persist an override with the exact app/profile and pack/resource identity. Restore the override if a compatible pack returns, and use the app's native Android icon when it is missing. Keep text-only mode independent. The first share format carries semantic appearance tokens, launcher asset IDs, and compatible pack references. Wallpaper binaries, custom font files, and a hosted theme gallery require a later format and distribution decision. [Niagara Theme Studio](https://play.google.com/store/apps/details?id=bitpit.launcher) · [Modular theme contract](../architecture/theme-contract.md)

## NG-08 · One-handed and wide-screen controls

- **Alphabet placement.** Settings → Appearance → Alphabet side offers Right and Left. Right stays default. Move the full rail, hit lane, inward wave and letter bubble together, with a reserved gutter on that side. Keep row alignment and logical reading order. Direct letter jumps, star/folder targets, and the origin page behavior stay the same. Where it is safe to do so, evaluate an optional second drag lane in device testing. Retain a single visible rail. [Niagara left-hand navigation](https://help.niagaralauncher.app/article/39-left-hand-mode)
- **Tablet and foldable layout.** Use live window width and hinge posture. Add an optional wide layout with two drawer columns or a centered single list. Keep section order and logical alphabet navigation in visual reading order. Treat a separating hinge as a gutter. On fold, unfold, or rotate, keep the selected page ID, active search, current letter anchor, and valid widget edits. Home projects existing saved widgets onto the available grid. Spanning reflows should be ephemeral unless explicitly saved as edits. Add keyboard shortcuts for search and letter navigation with visible focus. [Niagara foldable support](https://help.niagaralauncher.app/article/100-foldable-device-support)

## NG-09 · Wellbeing and screen lock

- **Usage reminders.** An optional wellbeing add-on lets users select apps, choose a continuous-use threshold, and choose a cooldown. Use a gentle dispatch with **Take a break** and **Snooze** actions when the provider can measure foreground use reliably. With only launcher-local launch records, offer usage insights about launches and describe them as such. Reliable Android-wide duration needs explicit Usage Access and a supported delivery mode. Ship reminder delivery only after verifying screen-off behavior, session boundaries, reboot, battery cost, and notification settings. [Niagara Usage Breaker](https://niagaralauncher.app/niagara-pro-features/)
- **Double-tap sleep.** Offer an opt-in action on empty Home space, with a visible equivalent in the Home menu. Keep it off in search, edit mode, sheets and embedded add-on surfaces. Prototype the supported Android lock path and check permission setup, Play policy and unlock behavior before adding the setting to public builds. An unavailable or revoked lock provider removes the action. [Niagara double-tap sleep](https://help.niagaralauncher.app/article/19-double-tap-to-sleep)

## Integration ownership

| Owner | Responsibility |
| --- | --- |
| **Core** | Navigation and gestures, local search including optional contact access, row and sheet UI, app shortcuts, widget host, portable layout, theme rendering and validation, provider placement, and permission-free fallbacks. |
| **Module API and SDK** | Versioned search contributions, compact glance data/actions, and any later portable provider state. Reuse existing descriptor, authenticated session, instance and grant models. Keep the existing native workspace surface for independent pages and detail UI. |
| **Add-on APKs** | Android notification/media, calendar, weather, wellbeing, and any supported lock provider. Own data access, credentials, permission setup, detail rendering, and source-specific error/retry behavior. |

Resolve every contribution against the current provider session, granted scope, instance, and relevant profile. Use typed, bounded payloads and opaque action IDs with a lifetime. Shed work on dismissal, navigation, disablement, or provider death as appropriate. Remove transient data when access is lost. A failed provider leaves a reachable Settings entry and a usable launcher. The shared capability contracts are built once and then tested with an add-on released on its own. [Module protocol](../architecture/addon-protocol-v4.md) · [Native workspace surfaces](https://github.com/AlexanderWilhelmsenBerg/Modular/blob/f4422064e22ec177bc5673633f12417684b4bfc0/docs/implementation/independent-native-surfaces-plan.md) · [Security model](../architecture/security.md)
