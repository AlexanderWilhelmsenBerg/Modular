# Phase 6 wellbeing and screen lock

## Launch insights

Open **Modular Settings → Productivity → Launch insights** to see one, seven or thirty days of launches recorded by Modular. Most Used enables the existing launch history and can clear it through **Reset learned usage**. Launch insights groups available activities by app and shows counts for visible apps in the current Android profile. The existing history is bounded to daily UTC totals for up to 30 days. Android Auto Backup, device transfer and Modular’s portable backup exclude this history.

## Foreground-use reminders

Android Usage Access allows a provider to reconstruct recent foreground transitions from `UsageStatsManager.queryEvents`, including activity resume and pause and screen/keyguard transitions. On Android 11 and later, the stream is unavailable before the user first unlocks the device after a reboot. Ordinary screen locks are separate from that Direct Boot state. A launcher can analyze the history when it returns to the foreground, but retroactive analysis cannot deliver an alert during the selected app’s session. Periodic WorkManager jobs run at least 15 minutes apart and can be deferred, so they cannot reliably trigger a configured threshold. [Android usage events](https://developer.android.com/reference/android/app/usage/UsageStatsManager#queryEvents(long,%20long)) · [Periodic work](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work#periodic-work)

An independent add-on could evaluate a user-started, visibly running foreground service with an appropriate declared service type. It would request Usage Access and, on Android 13 and later, notification permission. Its usefulness depends on timely session reconstruction on the supported Android versions and OEMs. Google Play requires a declaration for foreground service types, including a documented reason when using `specialUse`. [Foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types) · [Notification permission](https://developer.android.com/develop/ui/views/notifications/notification-permission) · [Play foreground-service requirements](https://support.google.com/googleplay/android-developer/answer/13392821)

Physical-device measurement remains open. An end-to-end trial must exercise consecutive app switches, multi-window, screen lock and unlock, process recreation, reboot, permission revocation and notification denial. Compare threshold timing against a recording of real transitions, and compare battery drain with the feature off and running on the same device. The combined preview includes launch insights while this validation is pending.

## Double-tap lock

The Android device-administrator path is `DevicePolicyManager.lockNow()` with an explicitly enrolled administrator that declares the force-lock policy. Verify enrollment and deactivation before uninstall, behavior when there is no screen credential, and credential or biometric requirements on wake. Android also exposes `GLOBAL_ACTION_LOCK_SCREEN` to a user-enabled accessibility service. A service used for this feature requires its own disclosure, permission flow and Play policy review. [DevicePolicyManager.lockNow](https://developer.android.com/reference/android/app/admin/DevicePolicyManager#lockNow()) · [Accessibility lock action](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#GLOBAL_ACTION_LOCK_SCREEN) · [Google Play Accessibility Service policy](https://support.google.com/googleplay/android-developer/answer/10964491)

Test those flows on the supported device and distribution paths before enabling the Home gesture. The existing Home gestures are available in the combined preview.
