# App usage permission recovery

The request “tell me my mobile apps usage” fell through to ordinary chat.
Ada now recognizes that wording. If Usage Access is off, chat keeps the
draft and opens Android’s Usage Access settings from the permission prompt.
On return it checks the permission again and asks before sharing usage
with the connected agent.

Codex used GPT-6.2-Sol with low reasoning effort for code navigation, edits,
test execution, and emulator verification through the T3 Code Device panel.

- Ran `./gradlew :app:testDebugUnitTest :app:assembleDebug`. All 59 tests
  passed. The gateway fixture covers the reported wording, returning without
  permission, canceling, granting access, and sending only after consent.
- On a Pixel 5 emulator running API 33, an isolated debug app prompted for
  Usage Access, opened Android Settings, and showed sharing consent after the
  Android toggle was enabled. Canceling kept the draft. After confirmation, a
  local HTTPS test agent validated real foreground durations from the emulator
  and returned a summary with 54 seconds for the test app.
- [Permission prompt](2026-12-11-usage-access-prompt.png) ·
  [Chat result](2026-12-11-usage-access-result.png)
- Reviewed the diff and ran `git diff --check`. A debug APK was built locally.
