# Ada branding · 2026-12-01

## Explain and plan

Use the original pointed-tail Ada mark for the launcher and empty conversation. Bring its plum, ivory, and apricot colors into the existing Android chat and settings screens.

## Diagram

`Original logo artwork → shared Android mark → adaptive launcher icon and empty chat`

## Build, test, and review

- Adapted the original artwork for the Android icon and Compose welcome screen. Gave the launcher mark extra clearance within the adaptive icon mask.
- Built the debug APK and passed five unit tests with `./gradlew testDebugUnitTest assembleDebug`. The diff passed `git diff --check`.
- On a Pixel 5 API 33 emulator, verified the original mark and greeting on an unconfigured chat, the disabled message composer, and navigation to the Hermes Settings form. [Emulator screenshot](ada-branded-new-chat.png)
- Codex used repository navigation, code editing, Gradle, and T3 Code device controls. The harness reported gpt-6.2-sol. Reasoning effort was unavailable.

## Ship

The debug APK was built locally and installed on the emulator.
