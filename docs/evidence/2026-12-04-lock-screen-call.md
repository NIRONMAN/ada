# Lock-screen Ada calls · 2026-12-04

## Explain

An incoming Ada call was reported as a regular notification while the display was off. The call channel already used high importance and the default ringtone, but the Android notification used the generic layout and did not request a repeating ringtone. An isolated baseline call woke the connected Realme 8, so the notification-only symptom was not reproduced with the test fixture.

## Diagram

```mermaid
flowchart LR
    A[Incoming Ada call] --> B[Android call notification and ringtone]
    B --> C[Full-screen call when Android permits]
    B --> D[Notification Answer and Decline controls]
    C --> E[Answer or decline]
    D --> E
    E --> F[Stop ringing]
```

## Fix and review

- Use Android's incoming-call notification style, request full-screen presentation, and loop the channel ringtone until the notification clears or expires after one minute.
- Keep spoken content behind the existing keyguard check. Revalidate the call after unlocking to prevent playback of expired or declined calls.
- Show the Android settings link when the call channel is muted or below high importance. Android 14 and later controls full-screen access separately. [Android full-screen alert behavior](https://source.android.com/docs/core/permissions/fsi-limits)

## Test and build

- All 18 Android unit tests passed. Debug lint and APK assembly passed.
- A synthetic call woke the Realme 8 on Android 13. Android reported Ada's full-screen activity in front, the repeating ringtone flag set, and the call as the active sound notification.
- On an Android 13 emulator, a screen-off call opened full screen and tapping Decline cleared the notification and sound. With the screen on, tapping Answer on the Android notification opened Ada and cleared the ringing notification. [Screen-off call shown on the emulator](2026-12-04-lock-screen-call.png)
- The isolated fixture exercised Ada's incoming alert handler without live Hermes or Firebase delivery. The production installation was not updated. No pull request was opened.
- Codex used GPT-6 for repository navigation, edits, Gradle, and ADB. The exact model variant and reasoning effort were unavailable.
