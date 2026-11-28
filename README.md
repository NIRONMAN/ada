# Ada

Ada is an Android client that lets personal AI assistants act on your phone. Ask your assistant to turn on the flashlight or start a timer, and Ada shows what Android did. Hermes is the first planned integration.

## How it works

1. Choose a connected assistant and send a text or voice request.
2. The assistant proposes a supported phone action. Ada validates it, checks Android permissions, and asks for confirmation when needed.
3. Ada shows the outcome in the conversation. If Android hands a timer request off to the Clock app, Ada reports the handoff. If an action fails, Ada explains why when the device provides a reason.

## Development status

Ada is in early development. The Android app and installable release are still pending.

| Milestone | What it demonstrates |
| --- | --- |
| Hermes text → flashlight | A real phone confirms the flashlight state and Ada reports it in the conversation. |
| Push-to-talk and timer | An editable transcript and clear feedback for Clock handoffs and device failures. |
| Second assistant | The same phone action flow works with another backend. |
| Competition release | An installable APK, setup instructions, a demo, and the Codex Evidence Pack. |

The planned stack is Kotlin, Jetpack Compose, ViewModel, and coroutines in a single Gradle app module. Assistant adapters handle backend communication. Ada executes supported actions with native Android APIs.

See [AGENTS.md](AGENTS.md) for the project’s engineering and competition workflow.
