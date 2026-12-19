# EDITH physical regression · 2026-12-19

Baseline commit: `37b8488ee0dea65b4a99a58641dfdd5532a4498b`.
Codex `gpt-6.2-sol`, low reasoning effort. Used T3 environment and device discovery, repository navigation, Gradle, and Python unittest. Product code was untouched.

The regression checks Android behavior and truthful outcomes across repeated attempts using isolated data. T3 identified the current host as Jarvis, with a local USB phone and no EDITH link or EDITH device host. Requested the EDITH link through T3. No installed app, device data, deployment, or real gateway registration was changed.

| Feature | Local evidence | Initial physical status before USB access |
| --- | --- | --- |
| Clean install, launch, permission onboarding and recovery | Onboarding unit coverage | Blocked |
| System, light and dark appearance and restart persistence | Source inventory | Blocked |
| Hermes setup, health check, credentials and connection changes | HTTP and gateway unit coverage | Blocked |
| Hermes text chat, streaming, failures and interrupted drafts | Assistant and ViewModel unit coverage | Blocked |
| Saved chat restoration, search, paging, rename and delete | History and ViewModel unit coverage | Blocked |
| Action suggestions and editable composer | Draft input unit coverage | Blocked |
| Voice dictation, permission denial and missing speech service | Source inventory | Blocked |
| Flashlight on/off and unavailable hardware | No Android flashlight execution path in this revision. The suggestion inserts text. | Blocked, 0 trials |
| Timer and Clock handoff | No Android Clock handoff in this revision. The suggestion inserts text. | Blocked, 0 trials |
| App usage consent, denial and reporting | Usage and ViewModel unit coverage | Blocked |
| Goals setup, app limits, application check-ins and weekly recap | Usage unit coverage | Blocked |
| Goals coaching, pause, deletion, quiet hours, snooze and clip | Server fixture coverage for sharing, deduplication, deletion and recaps | Blocked |
| Notification enrollment, unenrollment and FCM delivery | Server fixture coverage for registration-dependent behavior | Blocked |
| Local call demo, locked and unlocked alerts, answer/decline, TTS and routing | Source inventory | Blocked |
| Immediate, delayed, recurring and escalated calls | Server fixture coverage for immediate delivery acceptance and native scheduling | Blocked |
| Update check, notification and signed installation | Release unit coverage | Blocked |
| Second assistant | No second adapter verified in this revision | Blocked |

At initial discovery, zero physical trials had completed. Later sessions are recorded below. Before running live cases, use an isolated app installation or device profile, an isolated Hermes instance, and a dedicated push registration. The server suite uses a temporary home directory. This note contains no device serial, credentials, deployment URLs, or private device content.

## Local results

- PASS `./gradlew :app:clean :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`. The fresh run passed 62 Android JVM tests across nine suites and built the debug APK. Lint passed with 17 warnings.
- PASS `PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s server/ada-notifications -v`. All 11 isolated server tests passed.
- No device screenshots or recordings were captured because the target phone was unavailable.

## EDITH connectivity follow-up

The corrected SSH alias `edith` connected successfully. The remote shell reported `adb: command not found`, and the standard SDK and binary locations plus a bounded search of the remote home and `/opt` returned no ADB binary. EDITH exposed zero entries in its USB sysfs inventory. T3 still listed only the Jarvis device host. EDITH physical results remain blocked with zero trials.

## Jarvis USB device follow-up

The user confirmed that EDITH's Android phone is the USB device visible on Jarvis. T3 opened the physical Android 13 device. A temporary checkout of the baseline built with the distinct application ID `dev.ada.mobile.regression` and without Firebase configuration. Installation passed on the physical phone. The original Ada package and its data were left untouched.

T3 accepted the launch, but its screenshot was black and the accessibility snapshot showed a covering System UI surface. System Back and an upward swipe both reported dispatch and left the same surface in place. The first-run UI, all in-app cases, and repeatability remain blocked with zero completed trials. The isolated APK remains installed for the next session.

## Physical results after the phone became visible

| Case | Result | Observed |
| --- | --- | --- |
| First-run permissions | Pass | Denied notifications, confirmed retry and Android Settings controls, accepted the second prompt, granted Usage Access to the isolated package, and continued to the welcome screen. Continue stayed disabled before Usage Access was granted. |
| Demo call presentation | Pass, 2/2 | Both trials displayed Answer and Decline. The first answered, showed the bundled demo message and ended. The second declined and returned to chat. |
| Offline speech playback | Blocked | Ada reported that no offline Android voice was available for the device language. Audio playback and routing were unverified. |
| Dictation unavailable path | Pass | Starting dictation showed an actionable message to enable a recognition app or type. Editable transcription remains blocked by the missing recognition activity. |

The two demo calls establish repeatability only for presentation. Remaining matrix cases are untested on the phone, including the flashlight and timer paths. The isolated build stayed disconnected from the production gateway.

## USB disconnect during regression continuation

The next bound device command failed with “device not found.” A fresh T3 inventory and `adb devices -l` both showed no attached physical phone. The USB bus inventory did not show the phone either. No additional physical cases completed during this pass.

Rechecked the baseline Android and server sources for flashlight and timer execution. The Android app defines both prompts in `ActionSuggestions.kt`; there was no matching torch or Clock invocation. For those two milestones, the expected behavior is missing in the tested revision. Phone trials for suggestion insertion and the actual hardware outcomes remain at zero.

At 08:12 UTC the OpenClaw integration thread reported that SSH to EDITH became unresponsive during a local model load. This was reported around the USB loss documented above. The cause of the USB loss is unverified. This regression did not touch model or gateway processes.

ADB later rediscovered the same USB phone. The bound T3 session responded, but System UI still covered the isolated app after Back and a swipe. No additional in-app trial completed.

The launcher became accessible and the isolated app reopened successfully. Manually entered the flashlight and timer prompts. Both appeared as editable drafts and the send control required a connection. For the timer, tapping that control opened Connection settings. No command was sent. Dark was selectable in Settings and verification after relaunch was blocked when the snapshot helper returned insufficient foreground app content. The action suggestion chips and both hardware outcomes remain untested on the phone.

## Hermes connection attempt

The ignored local environment file contains both required Hermes settings. A fresh T3 session opened the isolated package, but System UI covered it before credentials could be entered. Back and an upward swipe did not clear the overlay. No credentials were entered or recorded, and no live Hermes request was sent.

## Live Hermes on the USB phone

ADB woke the phone and dismissed the lock screen. The isolated APK reopened and Settings still displayed Dark, confirming that selection survived relaunch. Configured Hermes using local settings and observed the chat header show Hermes connected. No credentials or endpoint were recorded here.

| Case | Result | Observed |
| --- | --- | --- |
| Flashlight suggestion | Pass | Inserted the editable flashlight prompt. |
| Flashlight chat round trip | Pass, 1/1 | Hermes replied that hardware control was unavailable. |
| Flashlight execution | Fail against milestone | The reply reported no action and the Android implementation has no torch execution path. Hardware trials remain at zero. |
| Timer suggestion | Pass | Inserted the editable five-minute timer prompt. |
| Timer chat round trip | Incomplete | Sent the request and saw Waiting for a reply. A final reply was not observed. |
| Clock handoff | Fail against milestone | This Android revision has no Clock handoff implementation. |
| Goals setup | Partial | Opened Goals and exercised save with no app selected. Before the app selection could be verified the foreground changed to a separate OpenClaw test package. |

Stopped physical UI input when the separate package took the foreground. Remaining cases and repeatability are unverified. No product code or gateway process changed.
