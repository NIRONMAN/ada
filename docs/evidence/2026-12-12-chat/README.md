# Chat navigation and dictation · 12 December 2026

Codex used gpt-6.3-astra with medium reasoning for Compose code navigation, editing, Gradle, emulator testing and diff review.

## Explain

The [old drawer](before-drawer.png) repeated Settings in the header. [Floating suggestions](before-actions.png) obscured the reply. The saved connection form dominated Settings. Keep history accessible, give actions their own surface, and let users check dictated text before sending.

## Diagram

[Chat](new-chat.png) → [menu](new-drawer.png) → [Settings](new-settings.png) → [Appearance](light-settings.png). First setup opens [Connection](light-connect.png).

[Actions](light-actions.png) → Timer → [dictation disclosure](light-voice.png) → Android speech service → [editable draft](light-draft.png) → explicit Send.

## Test

Baseline unit task was up to date. Reproduced the overlap before editing in a separate Pixel 5 API 33 emulator package with synthetic messages, no Firebase credentials and onboarding bypassed. Checked drawer navigation, expanded saved settings, switched to Light, and verified unconfigured setup. Timer filled the draft. Google speech UI opened and cancelling preserved the text. A temporary result activity returned “After lunch” to verify insertion without sending. Removed the fixture. Live speech accuracy and hardware actions remain unverified.

## Fix and review

Aligned navigation rows and pinned Settings. Chat titles remain in history. The animated sheet groups six prompts. Expandable settings hide saved details and defer model lookup until opened. Dictation requests offline recognition and explains potential online processing. No microphone permission added. Reviewed the diff and checked draft preservation with DraftInputTest.

## Pull request and release

Local debug APK built. Gradle testDebugUnitTest, assembleDebug and lintDebug succeeded with 62 passing tests, zero lint errors and 17 warnings. No PR or published release.
