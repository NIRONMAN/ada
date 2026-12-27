# Ada setup and operation

See the [Ada README](../README.md) for APK installation and the Hermes and OpenClaw chat and phone action setup.

## Build from source

Use JDK 17 or newer, Android SDK 35 with Build Tools 34.0.0, and an Android 8.0 or newer device or emulator. Open the repository in Android Studio or run:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Personas and saved chats

Select Hermes or OpenClaw from the sidebar. Tap the chat avatar to see your personas, or swipe it horizontally to cycle through them. In **Add persona**, choose a name, icon, backend, and optional system prompt. You can also use **Import profile JSON** with a profile created by the [Ada persona skill](../.agents/skills/ada-persona/SKILL.md).

Each persona uses the saved connection for its backend and keeps separate local chats and drafts. Ada sends persona instructions to the assistant when you chat. When you add a custom Hermes persona, Ada hides the server-wide Hermes chat list because that list has no persona boundaries. Existing local chats stay available under their original personas. Manage server copies from the assistant itself.

## Manage your connection

Use **Check connection** to refresh the status. In Settings, **Show token** reveals the saved token, **Replace token** lets you enter a new one, and **Forget connection** removes the saved connection. If you enrolled in Hermes notifications, use **Disable notifications** before changing or forgetting that connection.

## App updates

Switching from a debug APK to the signed release requires uninstalling the debug build, which removes its saved settings and chats. APKs signed with the same release key update in place.

Install the first release with in-app updates manually over your existing signed Ada installation. After that, use **Settings → App updates → Check for updates** or tap **Update** on an Ada update notification. Ada also checks GitHub in the background roughly twice a day, subject to Android’s scheduling. Each installation starts with an **Update** tap.

On the first update, Android may ask you to enable **Allow from this source** for Ada. Return to Ada to let the download continue. If Android also asks you to confirm the installation, tap **Continue** in the notification or **Continue installation** in Ada’s settings. After installation, tap **Open Ada** in the completion notification or use the app icon.

## Push notifications

Before opening chat, Ada asks for Android notification access, Usage Access for
Goals, and full-screen call alert access on Android 14 or later. Allow the
applicable access and tap **Continue**. People who completed setup before Usage
Access was added see the updated setup once. Later changes to these grants are
managed in Android Settings.

Ada can receive Firebase Cloud Messaging (FCM) notification messages. Configure a
Firebase Android app with package `dev.ada.mobile`, place its
`google-services.json` in `app/`, and rebuild. Builds without this file still
support chat and show Firebase as unavailable. The config file is Git-ignored.
[Firebase Android setup](https://firebase.google.com/docs/android/setup)

On a phone with Google Play services, connect Ada to the Hermes Agent WebSocket
gateway. Ask Hermes Agent to **turn on Ada notifications**, then tap **Enable
notifications** in the conversation. The same control is available in Settings.
Ada sends its Firebase registration over the
authenticated gateway connection. After the Hermes gateway confirms enrollment, Ada closes
the chat card and shows enrollment status in Settings. Use **Disable notifications**
there to remove the registration before changing or forgetting the connected
Hermes server.
[FCM registration guidance](https://firebase.google.com/docs/cloud-messaging/manage-tokens)

## App usage in chat

Ask “my mobile usage” or “show me my screen time today” for today’s
per-app foreground durations. Ada reads Android Usage Access after you choose
**Share and send**. It sends the app names and durations to the connected agent,
whose reply appears in chat. Android may report a package name when Ada cannot
resolve the app’s display name.

## Ada Goals

Open **Goals** to set a daily limit across selected apps and a daily job
application target. Ada requests **Usage Access** during the initial Android
permission setup so it can read foreground events for Goals. **Log application**
records a manual check-in. After **Save goals**, the daily view opens with progress and check-ins. Tap **Edit goals** to change the targets or selected apps.
**Show last 7 days** displays the phone’s recap using Android’s available usage
history and local check-ins.

With Ada notifications enrolled on the authenticated Hermes gateway, choose
**Share with server** to enable coaching. Ada sends today’s total minutes across
the selected apps, check-in count, targets and local time zone. Usage events,
app names and the selected video stay on the phone during Goals coaching. Hermes stores one summary
per day and removes summaries older than 14 days during coaching checks. **Pause sharing** stops new uploads and local
delivery. **Delete Hermes goal data** requests deletion from the original
gateway. Do this before switching connections if you want confirmation from that
gateway. The deletion covers the plugin’s stored summaries. If you discuss a
recap in chat, manage the chat transcript separately.

Threshold checks run when Ada syncs, including during periodic Android work.
Hermes cron checks for an application reminder around 5 pm and a recap around
8 pm in the phone’s local time. Sunday’s recap covers the last seven days.
Ask Hermes for a daily or weekly Goals recap any time. Android and Hermes can
delay checks and delivery. Ada suppresses coaching during 10 pm–8 am quiet
hours and while **Snooze for one hour** is active. Use **Choose motivational
clip** to pick a local video. **Play motivational clip** on a coaching
notification opens the full-screen player when tapped.

For an existing Hermes deployment, rerun the [Hermes notifications installer](#install-the-hermes-notification-plugin) and restart the
gateway so it loads the updated plugin. The first successful share registers
the recurring **Ada goal recaps** job. Validate it with `hermes cron list`.

## Ada calls

In Ada Settings, enable notifications and choose **Allow incoming calls**.
Hermes can send an ordinary notification, ask Ada to call if an update is
still in the notification tray after ten minutes, or send an immediate or scheduled call.
Ask for a relative delay, a specific time, or a recurring call. Hermes stores
the job in its scheduler and can confirm it before the call is due. Use
`hermes cron list` to see pending jobs. Dispatch follows the gateway's cron
cadence and its catch-up settings when the gateway resumes after downtime.
Opening or dismissing the update prevents escalation. Android may delay
scheduled work under battery restrictions.
If Ada cannot post an incoming call, it can show a call-unavailable update
when ordinary notifications are allowed.

Choose **Try an Ada call** in Settings for a local demo. With no gateway configured,
you can also type **call me** or **call me: your message**. Answer
to hear the message through the earpiece using Android’s offline text-to-speech
engine. Tap **Speaker** to switch output, **Show message** to read the text, or
**End call** to close the call.
Incoming calls can open over the lock screen when Android allows full-screen
alerts. When the phone is in use, open the incoming call notification to answer.
The **Ada calls** section links to Android’s full-screen alert setting when
required.
[Android full-screen notifications](https://developer.android.com/develop/ui/compose/notifications/create-notification#urgent-message)

## Install the Hermes notification plugin

The integration serves one trusted operator and one current phone. Enrolling another phone replaces the recipient. The authenticated Hermes WebSocket gateway must advertise `plugin-rpc-v1`.

1. Use the same Firebase project for the Android build and the notification sender. For your own Firebase project, rebuild Ada with that project's Android configuration as described above.
2. Enable the FCM HTTP v1 API in that project. Create a dedicated service account with `firebasecloudmessaging.messages.create`. Save its JSON credential as `~/.config/ada-push/service-account.json` on the gateway host, with mode `600` in an owner-only directory. [FCM sender authentication](https://firebase.google.com/docs/cloud-messaging/send/v1-api)
3. On the gateway host, run the installer from a checkout of Ada as the Hermes user. For a named profile, use its Hermes home and CLI. The installer requires Python 3, venv and pip.

   ```sh
   bash server/ada-notifications/install-edith.sh
   hermes plugins enable ada-notifications
   ```

4. Restart the Hermes gateway. Enable notifications in Ada and follow the in-app enrollment prompt. The plugin stores the registration in `registrations.db`. The sender reads a legacy token file only until the first automated enrollment.
5. Run `~/.local/bin/ada-notify --validate-only` on the gateway host. Then ask Hermes to send a notification and check that it appears on the phone.

The [sender, plugin, and skill](../server/ada-notifications) support `--priority notification`, `--priority escalate`, and `--priority call`. Pass `--message-stdin` to read the message from standard input. Firebase acceptance confirms receipt by Firebase. Check presentation separately on the phone.

## Release automation

GitHub Actions checks pull requests and publishes the signed APK when the current `main` commit passes. Publishing uses the Actions secrets `ADA_FIREBASE_CONFIG` (the Android `google-services.json`), `ADA_RELEASE_KEYSTORE` (base64 PKCS#12 with alias `ada`), and `ADA_RELEASE_PASSWORD`. Keep a private backup of the signing key and password for future updates.

Published tags end in `-v<versionCode>`, where the number comes from the signed APK. CI assigns the next build number from the latest release. Rerunning only publication skips an already published or superseded APK. Rerunning the build assigns the next number if the commit is still current on `main`.
