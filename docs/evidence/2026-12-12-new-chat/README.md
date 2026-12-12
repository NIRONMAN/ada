# New chat shortcut · 2026-12-12

Ada’s home screen now has a top-right compose icon labeled “New chat” for accessibility. The icon and the drawer share the ViewModel’s existing new-chat flow. The shortcut becomes available after Hermes settings are saved and is disabled while a message or model request is in progress.

```mermaid
flowchart LR
    Header[Header compose icon] --> New[Start new chat]
    Drawer[Drawer New chat] --> New
    New --> Blank[Open empty composer]
```

- Baseline: the existing chat-history unit test passed before the edit. After the edit, `./gradlew :app:testDebugUnitTest :app:assembleDebug` passed all 62 tests and built the debug APK.
- Device: on a Pixel 5 API 33 emulator with an isolated app install and synthetic settings, the shortcut was disabled before setup. After saving the settings, tapping it opened a blank composer from a local fixture conversation. The previous conversation reopened from Saved chats. Settings showed its return-to-chat action.
- Review: checked the Compose button label, session guards, and scope of the diff. [Emulator screenshot](new-chat.png).
- Codex session: GPT-6.2 Sol, low reasoning effort, using code navigation, patching, terminal tests, and T3 Code device controls.
