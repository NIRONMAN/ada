# Ada UI refresh · 12 December 2026

Codex used gpt-6.3-astra with medium reasoning for code navigation, Compose and vector edits, Gradle checks, emulator interaction and diff review.

## Explain

Setup buried connection details below unrelated settings. Goals mixed daily check-ins with editing. Keep Android permission requirements, local call demos and explicit sharing choices intact while making the next action visible.

## Diagram

[Permission progress](setup.png) → welcome in [light](welcome-light.png) or [dark](welcome-dark.png) → [connection](connection.png) → [editable starters](connected.png) → [conversation](conversation.png).

Menu → Goals → save targets → [daily progress](goals-today.png) → log or undo a check-in.

## Test and debug

The baseline unit task was up to date. Added tests for permission counts before and after Android 14. Checked an isolated package on a Pixel 5 API 33 emulator without Firebase or production data. Checked the initial permission screen, then bypassed onboarding only in the temporary fixture to inspect later screens without granting device access. Verified theme switching, empty credential validation, menu navigation, demo call dismissal, goal saving, logging and undo. Connected state and messages were synthetic. Tapping a starter filled the draft.

Final `./gradlew assembleDebug testDebugUnitTest lintDebug` succeeded. All 60 tests passed. Lint reported 0 errors and 17 warnings. `git diff --check` passed. Removed the fixture package after testing.

## Fix and review

Unified the mark, type, color roles and day/night artwork. Moved connection setup to the top while retaining update entry points. Added a confirmation before removing credentials. Separated goal editing from daily progress and added validation and access recovery. Matched the usage starter to the existing consent flow and added a monochrome launcher layer after lint review.

## Pull request and release

Local debug APK only. No PR or release published. Live Hermes, real phone calls, Android 14 system dialogs and physical device layouts remain unverified.

## Palette follow-up

Replaced green with blue and periwinkle across the theme, launcher, artwork and calls. The earlier screenshots above document the first iteration. Verified the revised [light](blue-light.png) and [dark](blue-dark.png) welcome screens on the same isolated emulator. Explicit theme text and background pairs measured at least 5.6 to 1 contrast when rounded to one decimal. Debug assembly and unit tests passed again.
