# Modular launcher Phase 0 baseline

**Status** · In progress, 8 December 2026  
**Implementation plan** · [Phases and slices](niagara-inspired-launcher-plan.md#phase-0--reference-regression-baseline-and-release-boundaries)  
**Build** · Core 0.1.3, release tag `modular-updates-47639363736-1`, source `f4422064e22ec177bc5673633f12417684b4bfc0`. Run acceptance against this release or record the later commit that replaces it. [GitHub Release](https://github.com/AlexanderWilhelmsenBerg/Modular/releases/tag/modular-updates-47639363736-1) · [Released source](https://github.com/AlexanderWilhelmsenBerg/Modular/tree/f4422064e22ec177bc5673633f12417684b4bfc0)

## 0.1 · Reference screens

Capture the permanent Home, All apps, one app action sheet, Settings, and an installed dashboard. Keep the release captures for before-and-after comparisons. Use the existing Material theme, sheet and row components as the reference for future Niagara-inspired UI.

| Surface | Current state to capture | Design target for later phases |
| --- | --- | --- |
| **Home** | Clock and date, ordinary widgets and the right-side alphabet rail. Record empty Home and a fixture widget. | Agenda, weather and media use compact rows in the user's chosen grid slots. A block opens detail on tap and uses existing Home edit and widget placement. |
| **All apps and search** | Most Used with pins enabled, one Folders section, alphabetical app rows, and the bottom search/Settings row. Capture an open keyboard and a populated letter selection. | New search results keep the icon/title/supporting-text rhythm, use a dedicated trailing target for any secondary action, and return focus to their origin. |
| **App and folder actions** | Long-press an app and open a folder. Capture the sheet at rest and with a long title or higher font scale. | The pop-up fits the header and one short list in a bottom sheet. Longer content scrolls. Shortcuts and notification previews use their own labeled action. |
| **Settings** | Capture Home settings with the current draggable tiles and save flow, plus one ordinary settings subpage. | New settings use the same header and settings rows. Display switches or the saved value on the trailing side. |
| **Installed dashboard** | Capture Home Assistant's fixture dashboard and switch away and back. Record viewport and what is visible around the provider surface. | Use the provider's content and existing search entry. Reserve launcher navigation for workspace swipes and the established Back flow. |

**Capture matrix.** Use a representative phone width of 375 or 414 dp, a narrow 320 dp window, and a wide 768 dp window. Review Light, Dark and AMOLED, plus enlarged text at 1.5× and an RTL case where the existing matrix supplies them. The existing `capture-workspace.py`, `capture-home-v2.py`, and `capture-settings.py` scripts produce Core fixtures in the Android CI screenshot artifact. The embedded dashboard emulator workflow exercises the Home Assistant fixture and Files. Success screenshots for real dashboards, and equivalent phone and wide combinations outside the automated matrix, need a capture pass. [Home workspace validation](home-workspace-validation.md) · [Widget grid validation](home-widget-grid-v2-validation.md)

**Review method.** Check app names and wrapped subtitles, focus order, accessible icon labels, practical touch size, status and keyboard insets, contrast over wallpaper, and motion with animations reduced. Follow a sheet or search back to its origin and watch for mistakes in focus restoration. Treat device-specific TalkBack, fold posture, window resize, and gesture navigation as manual cases.

## 0.2 · Navigation and lifecycle

| Baseline case | Check | Evidence |
| --- | --- | --- |
| **Home to All apps** | Upward drag consumes Home's widget scroll before opening All apps at Most Used. Reverse from the drawer's top to return to Home. Reopen from a previously scrolled letter. | `WorkspaceNavigationTest` and `WorkspaceVerticalStateTest` on the tagged Android CI run. |
| **Horizontal page sequences** | Home can reach widget and embedded add-on pages. Drawer navigation reaches categories. Moving between the two surfaces preserves the expected origin and starting drawer position. | `WorkspaceNavigationTest` plus release dashboard fixture results. |
| **Alphabet navigation** | Tap and drag to a populated section. Verify the wave and bubble settle, the letter header lands at the usual height, and the preceding row is available when scrolling back. | `WorkspaceNavigationTest`, `CoreHomeTest` and Home v2 screenshot fixtures. |
| **Search, Back and keyboard** | Filter from Home, the drawer and an add-on page. Dismiss search and restore the page. Exercise the keyboard and app/folder sheets before leaving the surface. | `check-search-transitions.py` and navigation tests. Keyboard focus and TalkBack need manual confirmation. |
| **Widget ownership** | Scroll a bound widget and the Home stack, then cross the Home scroll boundary. Confirm move, resize and placement survive recreation. | `WorkspaceScreenshotTest`, `WidgetGridIntegrationTest`, and the device drag checklist. |
| **Files** | Open the independently rendered Files page, check global search and rail visibility, and repeat swipes away and back. | `FilesCrossApkHomeTest` passed on API 35 at the release revision. |
| **Home Assistant and Proxmox** | Switch two Home Assistant placements through Home, retaining the configured selection and handling re-login. Confirm Proxmox has a working Home swipe and credential flow as separate checks. | `DashboardPlacementTest` and two `ProxmoxCredentialsTest` cases passed on API 35. The credential tests leave the Proxmox Home swipe for device acceptance. |

The release fixture artifact contains five passing instrumentation cases across Files, Home Assistant and Proxmox, including the Files background scan. The exact-tag Android CI run covers the broader launcher, screenshot and SDK fixtures. [Release dashboard fixture run](https://github.com/AlexanderWilhelmsenBerg/Modular/actions/runs/47639357027) · [Tagged Android CI run](https://github.com/AlexanderWilhelmsenBerg/Modular/actions/runs/48037076411)

## 0.3 · Independent add-ons and updates

| Component | Release version | Debug version | Android versionCode |
| --- | --- | --- | --- |
| Core | 0.1.3 | 0.1.3-debug | 4 |
| Files | 0.1.10 | 0.1.10-debug | 11 |
| Most Used | 0.2.1 | 0.2.1-debug | 3 |
| Home Assistant | 0.1.2 | 0.1.2-debug | 3 |
| Proxmox | 0.1.2 | 0.1.2-debug | 3 |

- **Verified.** The signed release workflow passed updater unit tests, APK signing and variant-identity checks, Core/provider dependency checks, and publication. Local signing-verifier and update-manifest suites passed 15 tests. All 10 public APK downloads matched the published sizes and SHA-256 digests. [Signed APK workflow](https://github.com/AlexanderWilhelmsenBerg/Modular/actions/runs/47639363736) · [Published manifest](https://github.com/AlexanderWilhelmsenBerg/Modular/releases/download/modular-updates-47639363736-1/updates-v1.json)
- **SDK proof.** The tagged CI independently builds the SDK consumer, then tests native provider versions 1 and 2 on API 30 and 35. The installed-Core comparison records the versionCode, last update time, APK size, and SHA-256. The API 30 fixture exercises the standalone fallback. [Tagged Android CI run](https://github.com/AlexanderWilhelmsenBerg/Modular/actions/runs/48037076411)
- **Production channel procedure.** On a clean Android test install for each channel, install the pinned Core and a compatible, older signed add-on. Record both installed package identities and the Core APK digest. Update the add-on from Modular Settings and confirm Android's installer. Verify the add-on version increased, Core's package/version/digest match the earlier values, and the Settings update indicator clears. Use the version and published hash of the add-on actually offered to that installation. Record debug and release results separately from the SDK fixture's debug run.
- **Boundaries for the new capabilities.** Keep shared fixtures in the existing standalone provider examples and Core instrumentation suite. Reuse the provider's management screen for setup. If a provider requires a newer capability, its settings and any compatible pages stay reachable, with a clear update requirement where the unavailable option would be used. Keep new permission and integration code in the provider's package. [Add-on protocol](../architecture/addon-protocol-v4.md)

### Remaining evidence

- [ ] Review Home, All apps, search, app/folder sheets and Settings screenshot artifacts from the exact-tag run. Add success captures where the automated matrix lacks them, including an installed dashboard at phone and wide widths.
- [ ] Record final unit, lint, navigation and independent-provider CI results for the tagged run.
- [ ] Record the two published-channel provider-only installs and compare Core fingerprints, plus the physical-device checks for TalkBack, gestures, fold transitions, and real widgets.

Phase 1 can use this release and its storage and setup conventions. Phase 0 stays open for the device and screenshot evidence above.
