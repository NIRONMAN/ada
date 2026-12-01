# Composer action suggestions

Ada's chat composer now has an accessible action suggestions button beside the message field. It opens a vertical menu with six disabled placeholders labeled Coming soon. Example drafts can be enabled as actions become available.

- Scope. Composer UI only, with no new permissions or dependencies.
- Checks. Gradle debug unit tests and APK assembly passed. The APK installed on the Pixel 5 API 33 emulator. After the user authorized releasing the previous T3 Device session, Ada launched on the emulator. The menu opened above the composer and the accessibility tree showed all six entries as disabled. Tapping Flashlight left the menu open, and Android Back returned to the composer. The test used the disconnected screen. See [emulator screenshot](ada-action-suggestions-api-33.png).
- Review. The menu rows are disabled and cannot send chat or execute an action. The manifest still declares only Internet access. `git diff --check` passed.
- Release. Local debug APK only. No PR or release published.
- Codex. GPT-6.2-sol through T3 Code. Reasoning effort was not exposed. Used code navigation, editing, Gradle, T3 Device, and official Android and Hermes documentation.
