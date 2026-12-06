# Ada permission onboarding · 2026-12-06

Codex in T3 Code · GPT-6.2-sol · medium reasoning effort. Used repo and merged-manifest inspection, Kotlin and Compose editing, Gradle tests and lint, and the T3 Android Device panel.

## Explain and diagram

Ada previously asked for Android notification access as part of enrolling with Hermes. Full-screen call access was surfaced under call settings. Setup now explains the Android controls before chat opens, and **Continue** requires all applicable access.

| Access | Gate |
| --- | --- |
| Notifications | API 33+ uses the `POST_NOTIFICATIONS` prompt. On API 26–32 there is no runtime prompt, and Ada uses the app notification setting if notifications are off. Both paths read `NotificationManager.areNotificationsEnabled()`. |
| Full-screen call alerts | API 34+ requires `canUseFullScreenIntent()` and opens the app’s Special App Access screen if needed. Older releases need no user grant for the manifest declaration. |
| Hermes/FCM enrollment and incoming-call toggle | Feature configuration in Ada after onboarding. Granting Android access does not register an FCM token with Hermes or turn on incoming calls. |
| Call channel | Sound, importance, and pop-up settings remain under Ada calls. Channel settings are per-channel preferences. |
| Other manifest entries | `INTERNET`, `MODIFY_AUDIO_SETTINGS`, and the merged FCM, WorkManager, and AndroidX infrastructure permissions require no prompts. Ada declares no Usage Access permission. |

```mermaid
flowchart LR
  Launch --> Complete{Setup saved?}
  Complete -- Yes --> Ada
  Complete -- No --> Setup[Read Android access]
  Setup -->|Missing grant| Android[Permission prompt or Android Settings]
  Android -->|Return| Setup
  Setup -->|All allowed and Continue tapped| Ada
```

## Test, fix, and review

- Built a clean `HEAD` snapshot separately and ran its 24 existing unit tests.
- Added three policy tests for the API 32 Settings-only path, API 33 request and denial recovery, and API 34's two-grant requirement. The 27-test suite passed. Debug lint finished with zero errors and 17 warnings outside the new code.
- Setup re-reads Android state on permission result, on resume, and before accepting **Continue**. A retryable notification denial offers the prompt and a Settings shortcut. When Android no longer offers the prompt after an attempt, setup points to Settings.
- Reviewed the first-run state and the existing chat card and Settings enrollment entry points. Ada saves completion only after the user taps **Continue** with all access allowed. A later revocation is handled through Settings, and existing installs see setup once when first running this version.

## Android device checks

Used an isolated app ID without Firebase credentials on the Pixel 5 Android 13 emulator. No production app data was used.

- Fresh install showed a disabled **Continue**. A first denial offered retry and Settings. A second denial left only the Settings route, including after a relaunch. [Denied state](2026-12-06-permission-onboarding-denied.png)
- The device tool reported that the tap “left dev.ada.mobile.permissioncheck and foregrounded com.android.settings.” The screenshot and fresh accessibility snapshot confirmed that Ada opened its own notification Settings page. Toggling **All Ada notifications** on and going back enabled **Continue** immediately. Relaunching before tapping **Continue** retained the grant and kept setup visible. [Allowed state](2026-12-06-permission-onboarding-allowed.png)
- **Continue** opened chat. A relaunch then opened chat directly. Ada Settings showed Android access and Firebase availability separately.
- Reinstalled the fixture and accepted Android's runtime dialog directly. **Continue** enabled and opened chat. Revoking access after completion kept chat available after relaunch, and Ada Settings showed that Android notifications were off and linked to recovery.
- API 26–32 and API 34+ rules were checked in unit tests. The available emulator ran API 33, so the Android 14 Special App Access screen and older notification Settings screens were outside the device run.

## Build and release

Local debug build. No release published.
