# Ada

Ada is an Android client that lets personal AI assistants act on your phone. Ask your assistant to turn on the flashlight or start a timer, and Ada shows what Android did. Hermes is the first assistant integration.

## How it works

The target flow sends the user’s message and Ada’s available tool definitions to the selected assistant. The assistant chooses a tool and returns a structured call. Ada validates the call, executes it on the phone, and sends the device result back to the assistant.

See [Ada feature flows](docs/feature-flows.md) for the architecture and the current path for each feature.

## Development status

Ada has native text chat with editable Android voice dictation. Hermes text chat is configurable in the app. The first hardware milestone is a verified flashlight round trip on a physical Android phone.

In chat, choose **Actions → Toggle flashlight**, then send the draft. You can also ask to turn the flashlight explicitly on or off. With the Ada Phone relay enabled on the selected assistant’s WebSocket gateway, the assistant selects Ada’s shared flashlight tool. Ada executes it on Android and sends the confirmed result back to the assistant.

In **Settings → Appearance**, choose **System**, **Light**, or **Dark**. Ada follows Android by default and remembers your choice on this device.

## Download the APK

Download `Ada.apk` from [the latest GitHub release](https://github.com/NIRONMAN/ada/releases/latest). The signed release supports Android 8.0 or newer and includes Firebase configuration. Switching from an earlier debug APK requires a fresh install and removes Ada’s saved settings. Updates signed with the same release key install in place.

Install the first release with in-app updates manually over your existing signed Ada installation. After that, use **Settings → App updates → Check for updates** or tap **Update** on an Ada update notification. Ada also checks GitHub in the background roughly twice a day, subject to Android’s scheduling. Each installation starts with an **Update** tap.

On the first update, Android may ask you to enable **Allow from this source** for Ada. Return to Ada to let the download continue. If Android also asks you to confirm the installation, tap **Continue** in the notification or **Continue installation** in Ada’s settings. After installation, tap **Open Ada** in the completion notification or use the app icon.

GitHub Actions checks pull requests and publishes the signed APK when the current `main` commit passes. Publishing uses the Actions secrets `ADA_FIREBASE_CONFIG` (the Android `google-services.json`), `ADA_RELEASE_KEYSTORE` (base64 PKCS#12 with alias `ada`), and `ADA_RELEASE_PASSWORD`. Keep a private backup of the signing key and password for future updates.

Published tags end in `-v<versionCode>`, where the number comes from the signed APK. CI assigns the next build number from the latest release. Rerunning only publication skips an already published or superseded APK. Rerunning the build assigns the next number if the commit is still current on `main`.

## Run the chat foundation

Use JDK 17 or newer, Android SDK 35 with Build Tools 34.0.0, and an Android 8.0 or newer device or emulator. Open the project in Android Studio or run:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Tap **Connect assistant** on the welcome screen or open **Menu → Settings**, then choose **Hermes**. Enter the secure Hermes TUI gateway WebSocket URL and bearer token, then select **Save connection**. The gateway must be reachable from the phone with a trusted TLS certificate. Ada also accepts a full HTTPS URL ending in `/v1/chat/completions` for deployments using the Hermes API Server. See the [Hermes programmatic integration docs](https://hermes-agent.nousresearch.com/docs/developer-guide/programmatic-integration).

For OpenClaw 2026.12.15, choose **OpenClaw** in Settings and enter the Gateway’s `wss://` URL and its Gateway token. The URL must accept WebSocket upgrades and use a certificate trusted by Android. For local testing, Ada accepts `ws://127.0.0.1:<port>` when the Gateway is reachable on the phone’s loopback interface. Ada’s OpenClaw connection no longer requires `gateway.http.endpoints.chatCompletions.enabled`. If you used the HTTP integration, replace its URL in Settings. Using the same Gateway address and token keeps the local transcript. Its next send starts a new Gateway session.

On first connection, OpenClaw may ask you to approve Ada’s device pairing. On the Gateway host, run `openclaw devices list`, approve Ada’s specific pending request with `openclaw devices approve <request-id>`, then select **Check connection** in Ada. Ada requests operator read and write scopes. See [Gateway pairing](https://docs.openclaw.ai/gateway/pairing) and [Gateway protocol](https://docs.openclaw.ai/gateway/protocol).

For phone tool calls, install the [Ada Phone plugin for OpenClaw](server/ada-openclaw-phone) and restart the Gateway. Add the plugin directory to `plugins.load.paths`, enable `plugins.entries.ada-phone.enabled`, and allow `ada_phone_call` if the agent uses a restrictive tool allowlist. Older Ada builds also use the individual `set_flashlight`, `set_timer`, and `set_alarm` tool names. Both WebSocket relays cache the catalog advertised by Ada and retrieve one schema at a time during a turn.

With the corresponding Ada Phone relay installed, both WebSocket backends support the **Alarm** shortcut. Edit the draft to specify a local time and send it to hand off a one-time alarm for the next occurrence of that time. Check Android Clock to confirm the alarm.

OpenClaw streams replies and shows tool lifecycle updates as the Gateway reports them. Each chat uses a separate Gateway session. After starting a chat, choose **Settings → Models → Use in this chat** to select a model permitted by the Gateway. Under **Saved chats → Server**, you can read transcripts for the current Ada persona where the Gateway offers history access. Deleting a local chat removes its copy from the phone.

Ada encrypts the gateway URL and token on the device using Android Keystore and restores the saved settings on launch. The connection status reflects the latest gateway check or chat request. You can start drafting while Ada checks the connection. Use **Check connection** to refresh it from Settings. **Show token** reveals the saved token and lets you copy it. Use **Replace token** to enter a new one or **Forget connection** to remove the saved settings.

Open the menu to start a **New chat** or reopen a conversation under **Saved chats**. Choose **Load older chats** to see the next page, or search titles across all saved chats for the current connection. Each chat’s options let you rename it or delete it from the phone. Ada restores your last open chat when you relaunch the app. A send interrupted before Ada saved a reply can be restored as a draft for you to review.

While connected, tap **Actions** to add a suggestion to the draft. Review or edit the text before sending. A suggestion alone does not run a phone action.

Tap the microphone to dictate with your Android speech service. Ada requests offline recognition, but the service may process audio online. Ada receives text and does not record or store audio. You can edit the draft before sending. If your phone has no speech service, you can still type.

Ada keeps the visible transcripts in private app storage, excluded from Android backups. Each history belongs to the persona, URL, and token used to create it. The TUI gateway keeps the assistant’s context under the saved Hermes session ID. With Hermes Chat Completions, Ada sends the selected conversation with each request.

### Personas

Choose the default Hermes or OpenClaw profile in the sidebar. In chat, tap the top-right avatar to list personas or swipe it horizontally to cycle through them.

Use **Add persona** to set a name, icon, backend, and system prompt. You can also paste a profile generated by the [Ada persona skill](.agents/skills/ada-persona/SKILL.md) into **Import profile JSON**. Personas reuse the backend connection in Settings and have separate local chats and drafts. Ada sends the prompt to the selected service when you chat. Hermes TUI and OpenClaw submit the instructions with the turn as part of its text.

Hermes's server-wide chat browser is hidden once you add a custom Hermes persona because the server listing has no Ada persona boundaries. Saved chats remain available under the persona that created them.

Manage server copies and chats started in other Hermes clients from Hermes itself.

## Milestones

| Milestone | What it demonstrates |
| --- | --- |
| Hermes text → flashlight | A real phone confirms the flashlight state and Ada reports it in the conversation. |
| Push-to-talk and timer | An editable transcript and clear feedback for Clock handoffs and device failures. |
| Second assistant | The same phone action flow works with another backend. |
| Competition release | An installable APK, setup instructions, a demo, and the Codex Evidence Pack. |

The app uses Kotlin 2.1, Jetpack Compose, ViewModel, and coroutines in a single Gradle app module. Ada owns the phone tool catalog and Android execution. The Hermes WebSocket adapter carries flashlight calls and results using the Ada Phone relay.

See [AGENTS.md](AGENTS.md) for the project’s engineering and competition workflow.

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
authenticated gateway connection. After Edith confirms enrollment, Ada closes
the chat card and shows enrollment status in Settings. Use **Disable notifications**
there to remove the registration before changing or forgetting the connected
Hermes server.
[FCM registration guidance](https://firebase.google.com/docs/cloud-messaging/manage-tokens)

### App usage in chat

Ask “my mobile usage” or “show me my screen time today” for today’s
per-app foreground durations. Ada reads Android Usage Access after you choose
**Share and send**. It sends the app names and durations to the connected agent,
whose reply appears in chat. Android may report a package name when Ada cannot
resolve the app’s display name.

### Ada Goals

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

For an existing Hermes deployment, rerun the installer below and restart the
gateway so it loads the updated plugin. The first successful share registers
the recurring **Ada goal recaps** job. Validate it with `hermes cron list`.

### Ada calls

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

### Hermes Agent on Edith

Install and enable the flashlight relay as the Hermes user. For a named profile, use that profile’s Hermes home and CLI when installing the plugin.

```sh
ssh edith 'install -d -m 700 ~/.hermes/plugins/ada-phone'
scp server/ada-phone/{__init__.py,plugin.yaml} edith:.hermes/plugins/ada-phone/
ssh edith '~/.local/bin/hermes plugins enable ada-phone'
```


The sender, Hermes plugin and skill are under [server/ada-notifications](server/ada-notifications).
The installer runs on Edith as the Hermes user and uses Python 3 with pip.
Use an authenticated gateway that advertises `plugin-rpc-v1`. The deployment
targets a single trusted operator and one current phone. Enabling on another
phone replaces the recipient.

```sh
ssh edith 'mkdir -p -m 700 ~/.config/ada-push/source'
scp -r server/ada-notifications/. edith:.config/ada-push/source/
ssh edith 'bash ~/.config/ada-push/source/install-edith.sh && ~/.local/bin/hermes plugins enable ada-notifications'
```

Enable the FCM HTTP v1 API in the Firebase project. Provision a dedicated service
account in that project with `firebasecloudmessaging.messages.create`. Store its
JSON credential in Edith’s private `~/.config/ada-push/` directory as
`service-account.json` with mode `600`. After opt-in, the plugin stores the
registration in `registrations.db`. The legacy token file remains readable by
the sender only until the first automated enrollment.
[FCM sender authentication](https://firebase.google.com/docs/cloud-messaging/send/v1-api)

Run `ssh edith '~/.local/bin/ada-notify --validate-only'` to check the
configuration without delivering a message. Then ask Hermes Agent to send a
notification to your Ada phone, to follow an update with a call if it stays
unopened, or to call you immediately. The sender supports `--priority
notification`, `--priority escalate`, and `--priority call`. The optional
`--message-stdin` flag reads the specific message the user wants delivered.
The sender reports Firebase acceptance. Check the alert on the phone.
