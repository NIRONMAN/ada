# Ada

Ada is an Android client that lets personal AI assistants act on your phone. Ask your assistant to turn on the flashlight or start a timer, and Ada shows what Android did. Hermes is the first assistant integration.

## How it works

1. Choose a connected assistant and send a text or voice request.
2. The assistant proposes a supported phone action. Ada validates it, checks Android permissions, and asks for confirmation when needed.
3. Ada shows the outcome in the conversation. If Android hands a timer request off to the Clock app, Ada reports the handoff. If an action fails, Ada explains why when the device provides a reason.

## Development status

Ada has a native text chat. Hermes text chat is configurable in the app. The first hardware milestone is a verified flashlight round trip on a physical Android phone.

## Download the APK

Download `Ada.apk` from [the latest GitHub release](https://github.com/NIRONMAN/ada/releases/latest). The APK is a debug build for Android 8.0 or newer. The signing key can change between builds, so Android may require uninstalling the previous build before installing an update. Uninstalling removes Ada’s saved settings.

GitHub Actions builds and checks pull requests targeting `main` and pushes to `main`. Only a successful build of the current `main` commit can publish. Each new run for `main` or for the same pull request cancels its superseded run. The release job removes all older GitHub release entries and their assets, including manually created releases. Git tags are retained.

## Run the chat foundation

Use JDK 17 or newer, Android SDK 35 with Build Tools 34.0.0, and an Android 8.0 or newer device or emulator. Open the project in Android Studio or run:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Open the **Settings** gear in the top-right corner. Enter the secure Hermes TUI gateway WebSocket URL and bearer token, then select **Save connection**. The gateway must be reachable from the phone with a trusted TLS certificate. Ada also accepts a full HTTPS URL ending in `/v1/chat/completions` for deployments using the Hermes API Server. See the [Hermes programmatic integration docs](https://hermes-agent.nousresearch.com/docs/developer-guide/programmatic-integration).

Ada encrypts the gateway URL and token on the device using Android Keystore and restores the connection on launch. Use **Forget connection** in Settings to remove them. Displayed chat history stays in memory. With the TUI gateway, Ada sends each new message to the same Hermes session, where Hermes can store the conversation. With chat completions, Ada sends the current conversation with each request. Changing connection credentials starts a new conversation.

## Milestones

| Milestone | What it demonstrates |
| --- | --- |
| Hermes text → flashlight | A real phone confirms the flashlight state and Ada reports it in the conversation. |
| Push-to-talk and timer | An editable transcript and clear feedback for Clock handoffs and device failures. |
| Second assistant | The same phone action flow works with another backend. |
| Competition release | An installable APK, setup instructions, a demo, and the Codex Evidence Pack. |

The app uses Kotlin 2.1, Jetpack Compose, ViewModel, and coroutines in a single Gradle app module. The assistant adapter covers text chat. The phone-action contract will follow a verified structured Hermes request and result round trip.

See [AGENTS.md](AGENTS.md) for the project’s engineering and competition workflow.

## Push notifications

Ada can receive Firebase Cloud Messaging (FCM) notification messages. Configure a
Firebase Android app with package `dev.ada.mobile`, place its
`google-services.json` in `app/`, and rebuild. Builds without this file still
support chat and show Firebase as unavailable. The config file is Git-ignored.
[Firebase Android setup](https://firebase.google.com/docs/android/setup)

On a phone with Google Play services, connect Ada to the Hermes Agent WebSocket
gateway. Ask Hermes Agent to **turn on Ada notifications**, then tap **Enable
notifications** in the conversation and allow Android permission. The same
control is available in Settings. Ada sends its Firebase registration over the
authenticated gateway connection and shows success after Edith saves it. Ada
syncs changes automatically. Use **Disable notifications** to remove the
registration before changing or forgetting the connected Hermes server.
[FCM registration guidance](https://firebase.google.com/docs/cloud-messaging/manage-tokens)

### Hermes Agent on Edith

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
notification to your Ada phone. The skill sends a generic update and reports
Firebase acceptance. Check the alert with Ada open and in the background.
