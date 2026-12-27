# Android alarm · 2026-12-27

- **Explain.** Ada's editable **Alarm** shortcut and typed requests support one-time alarms at the next occurrence of a local time. Android Clock handles dates, recurring alarms, labels, and edits.
- **Diagram.** Editable draft → Hermes or OpenClaw selects `set_alarm` → relay checks the armed session and turn → Ada validates the local hour and minute → Android Clock opens → Ada sends the handoff or failure back to the same turn. [Feature flow](../feature-flows.md)
- **Test.** All 79 Android unit tests, debug and release lint, debug and release assembly, and all six relay tests passed. The alarm tests cover out-of-range and malformed times, observable Clock results, and single execution per armed turn. The phone checks used an isolated Ada installation and synthetic chats.
- **Hermes on Redmi 4X.** The relay returned `handed_off` for the edited 21:43 request. Android Clock independently displayed 9:43 PM. The transcript also recorded `unavailable` after Clock was disabled. [Unavailable](ada-alarm/hermes-unavailable.png) · [Ada chat](ada-alarm/hermes-success.png) · [Clock](ada-alarm/hermes-clock.png)
- **OpenClaw on Redmi 4X.** An isolated 2026.12.15 gateway transcript recorded `unavailable` with Clock disabled and `handed_off` for the edited 21:47 request. Android Clock independently displayed 9:47 PM. [Unavailable](ada-alarm/openclaw-unavailable.png) · [Ada chat](ada-alarm/openclaw-success.png) · [Clock](ada-alarm/openclaw-clock.png)
- **Fix and review.** The account rejected GPT-5.4 mini on Hermes. Both successful alarm flows used GPT-5.6 Luna with low reasoning. The two Clock screenshots crop the test alarm cards. Ada itself can report only that it handed the request off.
- **Release.** The debug APK was built locally. The Hermes relay was reloaded on Edith. OpenClaw was verified with a disposable gateway and its own pairing. Removed the test alarms and fixture APK, and restored Clock to its original disabled state. No public release or pull request was created.

Codex GPT-6.2 Sol with low reasoning effort was used for navigation, Kotlin and relay changes, Gradle, terminal checks, and USB verification.
