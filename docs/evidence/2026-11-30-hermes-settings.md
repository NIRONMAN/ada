# Hermes settings · 2026-11-30

## Understand and plan

Hermes setup previously lived in a dialog. Move setup to a dedicated Settings tab with a masked token field and retain Chat as the default tab. Keep the existing HTTPS adapter and in-memory credential lifetime. Keep local test values in an ignored, owner-only file outside the app build.

Codex used `gpt-6.2-sol` at medium reasoning effort for repository inspection, editing, terminal diagnostics, and Device panel verification.

## Set up and build

The baseline unit-test task passed. The Settings tab reuses the current assistant selection and connection validation. The setup fields use transient Compose state. Only the selected tab participates in saved-instance state. The app does not read the local `.env`.

## Test and debug

- The unit-test, debug build, and lint tasks passed with three tests, zero lint errors, and seven warnings.
- Installed the APK on the Motorola Edge 50 Pro running Android 16. With fixture values, verified empty-input feedback, token masking, return to Chat when Hermes is selected, and switching back to Local demo. [Device screenshot with fixtures](hermes-settings-motorola.png)
- The supplied HTTPS host returned 404 for the root and chat-completions route on the initial checks. The authenticated chat request returned 403. No successful HTTPS reply was observed.

## Review and ship

Verified that `.env` is ignored with mode `0600` and that the tracked files and debug APK contain neither local test value. The debug APK is installable. Live Hermes chat and flashlight execution remain unverified.
