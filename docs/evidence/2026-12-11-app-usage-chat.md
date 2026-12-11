# App usage in chat

The reported prompt “my mobile usage” reached Hermes without usage data. Ada’s
existing Goals screen measured only selected apps. The change recognizes direct
requests for today’s app usage and asks before sharing app labels and foreground
durations with the connected agent. The agent’s reply follows the existing chat
path. Ada keeps the draft and shows a Usage Access error when Android provides
no report.

Codex used GPT-6.2-Sol with low reasoning effort for code navigation, edits,
terminal builds, fixture tests, and physical-device setup.

- `./gradlew testDebugUnitTest assembleDebug` passed with 59 tests. Gateway
  fixtures checked cancellation, confirmed report delivery, the chat reply,
  and the unavailable path without network requests.
- A connected Redmi 4X reported Android 13 (API 33). The installed Ada had
  Usage Access enabled. A separate debug fixture installed successfully without
  using the installed app’s chat data or credentials.
- `git diff --check` passed.

The physical phone remained asleep during remote testing. On the API 33 Pixel 5
emulator, cancellation preserved the draft and denying Usage Access showed an
error. The original daily aggregate included an out-of-window total. The emulator
also held a future-dated usage bucket, which cleared on reboot. The fix calculates foreground intervals from Android events within the
local day and treats absent foreground events as unavailable. A local HTTPS
fixture agent received a seven-second foreground duration for the test app,
returned a summary, and Ada rendered it in chat. The test used an isolated app
installation and sent no data to the production agent.
