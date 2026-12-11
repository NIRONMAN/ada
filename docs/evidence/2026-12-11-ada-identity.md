# Ada identity and chat layout

- **Understand and plan.** The chat and drawer screenshots showed prominent controls, repeated labels, and a provider name in history. Keep Ada as the assistant identity and distinguish chat storage by location. Preserve the existing connection and chat behavior.
- **Diagram.** Chat → Ada reply; drawer → on this phone or on server; Settings → connection and models.
- **Set up.** Built a separate emulator package seeded with synthetic chats and an example-domain connection. Used Codex on GPT-6.2 Sol with low reasoning effort for code navigation, Kotlin edits, terminal checks, and Device panel verification.
- **Build and debug.** Compacted navigation, simplified saved-chat rows and the composer, and used the same Ada reply style for live and read-only chats. Updated the gateway prompt fixture to match the revised identity instruction after the first test run exposed its exact suffix check.
- **Test and review.** All 59 unit tests passed, and debug assembly, lint, and diff checks passed. On the API 33 emulator, checked the dark chat and drawer, opened a saved conversation, filtered saved chats, and inserted a flashlight suggestion into the editable composer. [Chat screenshot](ada-identity/chat-dark.png) · [Drawer screenshot](ada-identity/drawer-dark.png)
- **Ship.** Debug APK built locally. Physical-device and live server verification were outside this check.
