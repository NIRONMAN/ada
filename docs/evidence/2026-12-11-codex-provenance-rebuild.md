# Codex provenance rebuild · 2026-12-11

The earlier v5 release contains code delivered through sessions that used Gemini. This candidate reconstructs those parts of the Android app for the GPT-only hackathon workflow. The published release, its Git history, and the original T3 records remain the record of what happened.

## Source audit

| Area | Evidence | Treatment |
| --- | --- | --- |
| Local chat drawer | T3's Codex run committed `5b897d8` before the provider changed. Its stable patch ID matches `a8b363d`. | Retained the Codex patch. |
| Hermes profile history | The Codex run ended with checkpoint `a664fdf`. Gemini continued the work and committed `ec8317b`. | Restored the five-file Codex checkpoint delta. Implemented the remaining drawer and read-only transcript views, source and alias handling, and fixtures in this Codex session. |
| Connection behavior and integration | A Gemini run authored the timeout and rate-limit change in `2d18d9d` and resolved the updates merge in `a3f0978`. | Reconstructed the setup and RPC budgets and failure reporting. Reapplied the original Codex updates change from `ba1d788` with a fresh navigation resolution. |
| Native redesign | The Gemini checkpoint `9625b3a` contains nine changed source files. The later Codex session continued from those files and committed `0097e0d`. | Built a new theme, welcome treatment, and screen grouping from the pre-redesign Compose sources. |
| Hermes model management | The Gemini checkpoint `f890779` has no source delta. The Codex run implemented and committed `388bdd5`. | Reapplied the Codex patch to the rebuilt transport and screens. |
| Edith verification and Gmail research | The Edith gateway runs outside this repo. The original Gmail draft matches the first Codex checkpoint `aac945a` byte for byte. | The rebuilt Android checks used synthetic fixtures. The independently verified research note was integrated separately. |

The branch starts at `a8b363d`, before the identified mixed commits. The audit used available T3 run records, Git checkpoints, and patch comparisons. Those records establish the origin of the identified changes and do not certify unrecorded activity or interpret the hackathon rules.

## Verification

- The pre-rebuild Android baseline and rebuilt profile-history checkpoint both passed Gradle checks. The complete candidate passed `./gradlew --offline --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`. There were 56 successful unit tests, zero lint errors, and 11 lint warnings.
- Local TLS fixtures covered authenticated profile list pagination, read-only transcript filtering, source tags, and model testing and fallback. Decoder tests covered stored-ID aliases and malformed cursors. These checks used synthetic data.
- On an isolated Pixel 5 API 33 install, verified notification and Usage Access onboarding, a timer suggestion in the editable draft, navigation to Settings, the app's Dark selection, and a synthetic Goals check-in and undo after opening Goals from the drawer. See the [light chat](2026-12-11-codex-rebuild-chat.png) and [dark Settings](2026-12-11-codex-rebuild-settings.png) captures. The package had empty Hermes credentials and no Firebase configuration. Live Hermes and physical-phone checks were outside this candidate verification.

Codex used GPT-6.2-sol with medium reasoning effort for the provenance audit, Kotlin rebuild, TLS checks, and emulator verification. Ada's T3 project now defaults to Codex. `AGENTS.md` requires checking the provider before resuming and checking patch provenance before integration.

## Release status

The Android rebuild was replayed onto published main by fast-forward. Its tracked application source matches the tested local candidate `50a7573`. Earlier commits and the v5 APK remain the historical record. The Android release workflow builds and signs the updated APK from main.
