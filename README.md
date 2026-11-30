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
