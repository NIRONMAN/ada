# Flashlight controls · 2026-12-27

- **Explain.** The Actions sheet inserted a flashlight prompt, but Ada sent it as ordinary chat text. A standalone on/off command should reach Android and display the confirmed state or an actionable failure.
- **Diagram.** Actions sheet or typed command → editable draft → Send → validated on/off command → Android CameraManager → torch callback → chat result.
- **Test.** All 78 debug unit tests passed, including standalone command validation, duplicate-send suppression, and offline result display. Debug lint and release assembly passed. On a Pixel 5 API 33 emulator, a separate fixture package inserted and sent the Flashlight on draft while disconnected, then displayed the [unavailable result](ada-flashlight/unavailable.png).
- On the Redmi 4X (Android 13), both Actions shortcuts executed in an isolated fixture package. Ada displayed the on and off confirmations, and the LED driver independently reported brightness 0 → 100 → 0. The test ended with the torch off. [Redmi chat results](ada-flashlight/redmi-on-off.png)
- **Fix.** Ada handles explicit on/off commands locally before assistant dispatch. It discovers flash-capable cameras and waits for Android’s torch callback before reporting success. Compound and quoted requests do not execute the torch command.
- **Release.** Built a local v18 APK and verified that it uses the same signing certificate as the v17 release. After reconnecting USB, installed v18 over v17 and confirmed that the production app launched. The physical test used isolated fixture data, and the fixture package was removed afterward. No PR or public release was created.

Codex GPT-6.2 Sol, low reasoning effort. Used source navigation, local editing and builds, and the T3 Device panel for the emulator check.
