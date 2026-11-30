# Ada

Ada is an Android client that lets personal AI assistants act on your phone. Ask your assistant to turn on the flashlight or start a timer, and Ada shows what Android did. Hermes is the first assistant integration.

## How it works

1. Choose a connected assistant and send a text or voice request.
2. The assistant proposes a supported phone action. Ada validates it, checks Android permissions, and asks for confirmation when needed.
3. Ada shows the outcome in the conversation. If Android hands a timer request off to the Clock app, Ada reports the handoff. If an action fails, Ada explains why when the device provides a reason.

## Development status

Ada has a native text chat and a local demo. Hermes text chat is configurable in the app. The first hardware milestone is a verified flashlight round trip on a physical Android phone.

## Run the chat foundation

Use JDK 17 or newer, Android SDK 35 with Build Tools 34.0.0, and an Android 8.0 or newer device or emulator. Open the project in Android Studio or run:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Launch Ada and send a message in **Local demo** to try the interface without a backend. To use Hermes, choose **Assistant**, enter your gateway’s full HTTPS chat completions URL (for example, `https://hermes.example.com/v1/chat/completions`) and API key, then select **Use Hermes**. The gateway must be reachable from the phone with a trusted certificate. See the [Hermes API Server setup](https://hermes-agent.nousresearch.com/docs/user-guide/features/api-server).

Ada keeps chat history and connection settings in memory. It sends the current conversation to the configured Hermes server when you send a message. Switching assistants starts a new conversation.

## Milestones

| Milestone | What it demonstrates |
| --- | --- |
| Hermes text → flashlight | A real phone confirms the flashlight state and Ada reports it in the conversation. |
| Push-to-talk and timer | An editable transcript and clear feedback for Clock handoffs and device failures. |
| Second assistant | The same phone action flow works with another backend. |
| Competition release | An installable APK, setup instructions, a demo, and the Codex Evidence Pack. |

The app uses Kotlin 2.1, Jetpack Compose, ViewModel, and coroutines in a single Gradle app module. The assistant adapter covers text chat. The phone-action contract will follow a verified structured Hermes request and result round trip.

See [AGENTS.md](AGENTS.md) for the project’s engineering and competition workflow.
