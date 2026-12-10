# Workspace Glance v1

An add-on can advertise `modular.workspace.glance/v1` in its protocol v4 descriptor and return `GlanceEndpoint` from its capability factory. Launcher versions before Phase 3 retain the add-on's standalone settings through its management Activity. Glance data is available on Android 10 and newer. The protocol does not require an embedded Android surface.

Users add a provider in Home → Add widget. The launcher records the selected page, exact signer, component, and provider ID on this device. The launcher binds for glance data while that widget page is visible and removes the row data when the page closes, the process backgrounds, or the session changes. Providers own permission setup and sensitive data. Launcher backups exclude these provider selections and content.

Each instance supplies a `GlanceContract.Snapshot` with a kind, availability, bounded title and subtitle, semantic icon, and up to four actions. Refresh requests are limited to the visible page and the requested interval, with a supported range of 5 to 60 seconds. The SDK replaces provider action IDs with expiring tokens tied to the published snapshot and instance. For detail, return an immutable Activity PendingIntent from the provider package. For a media action that finishes in the provider, return null after dispatching it. Providers validate live state and permission again before performing an action.

## Agenda

The Calendar add-on requests Android calendar read access in its own app and requires explicit calendar selection. It can hide titles, shows upcoming and ongoing events, and formats all-day dates using the Calendar provider's UTC semantics. Timed events use the device's display zone. No calendar data leaves the Android Calendar provider and the Modular Calendar app through this feature except the opted-in Home block.

## Weather

The Weather add-on looks up place names by explicit submission to Android Geocoder. Coordinate input works when the device lacks a geocoding service. It keeps the selected label, coordinates, units and last forecast locally in the Weather APK. The Weather add-on requests forecasts from MET Norway Locationforecast 2.0 using latitude and longitude rounded to four decimals. It identifies Modular in the User-Agent, honors Expires, uses a conditional request when available, and limits attempts to one every 15 minutes per installation. Details show device-local hourly and daily data and attribute MET Norway under CC BY 4.0. There is no location permission or background scheduling. [MET Norway documentation](https://api.met.no/weatherapi/locationforecast/2.0/documentation) · [MET Norway terms](https://api.met.no/doc/TermsOfService) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
