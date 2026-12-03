# Android UI redesign · 2026-12-03

- **Understand and plan.** Ada’s chat and settings relied on default Compose layout and typography. Give the welcome screen a clear setup action, group chat controls in one composer, and make Hermes setup and notifications easy to locate. Keep the work in the Android presentation layer.
- **Build.** Use Android’s serif family for headings and sans serif for conversation and controls. Reuse Ada’s mark and plum palette. Place chat status above the composer and distinguish a saved Hermes configuration from a verified server connection.
- **Interaction flow.** Welcome → Hermes settings → save → chat composer → send → reply or visible failure.
- **Verify.** The debug APK built, all seven unit tests passed, and Android lint reported zero errors and 14 warnings. On an isolated emulator install, inspected the welcome and settings layouts, confirmed blank-submit validation, checked masked token input and the return to chat after saving placeholder credentials, and confirmed the send failure appeared above the composer with the draft preserved. The preview build had Firebase disabled. Live Hermes and physical-device layout were outside this verification.
- **Review and ship.** Reviewed the UI diff and ran `git diff --check`. The standard debug APK is available at `app/build/outputs/apk/debug/app-debug.apk`. [Welcome screenshot](ada-redesign-chat.png) · [Settings screenshot](ada-redesign-settings.png).
- **Codex evidence.** Used repository navigation, code editing, Gradle, ADB, and screenshot inspection. The session identified the model family as GPT-6. Exact model variant and reasoning effort were unavailable.

## Realme 8 USB smoke test

Installed the isolated preview on a physical Realme 8 running Android 13 via ADB. Verified the welcome and settings layouts, blank-submit validation, and saving placeholder connection details. The chat composer stayed visible above the software keyboard, accepted a draft, displayed a send failure against a reserved invalid hostname, and retained the draft. The action suggestions menu opened and listed unavailable actions. This run covered the UI with test data. A live Hermes reply and Firebase enrollment were outside this smoke test.

[Welcome](ada-redesign-realme-welcome.png) · [Settings](ada-redesign-realme-settings.png) · [Composer with keyboard](ada-redesign-realme-composer.png)
