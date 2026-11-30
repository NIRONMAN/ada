# Chat verification and flashlight discovery · 2026-11-30

## Understand and plan

Ada had a text chat foundation and a previous build/lint record. This session set out to pin the chat behavior with automated tests and establish what Hermes exposes before designing the phone-action contract.

Codex used `gpt-6.2-sol` at medium reasoning effort for repository review, source documentation lookup, editing, terminal checks, and device verification.

## Set up, build, and test

- Reproduced the baseline debug build and lint result before editing. The JVM tests use a controlled coroutine scheduler, a local demo reply, and reserved `.test` endpoints with fixture credentials. They make no network requests.
- Added checks for one demo reply per send, invalid Hermes settings preserving the draft, and assistant switching clearing the conversation state. Production chat code was unchanged.
- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` passed with 3 tests, 0 test failures, and 0 lint errors. The 7 lint warnings are the same as in the foundation record.
- Installed the debug APK on a Pixel 5 API 33 emulator through the Device panel workflow. Sent the synthetic message `Hello Ada` and independently verified the demo reply and cleared composer in the UI. [Emulator screenshot](chat-demo-api-33.png)

## Debug and review

- The physical Android 9 phone disconnected during APK installation. A non-streaming retry returned `device not found`.
- The current Hermes API docs describe its Responses tool records as completed server-side calls. Treating those records as phone commands could execute a second action or misreport an outcome. A separate request/result path needs a live test before Ada adopts it. [Hermes API Server documentation](https://hermes-agent.nousresearch.com/docs/user-guide/features/api-server)
- Verify the next slice on a GPT-backed Hermes gateway. Exercise one structured flashlight request on a physical phone, send the Android-confirmed outcome back to Hermes, then cover an unavailable torch and a retried request ID. Keep that contract provisional until the round trip works.

## Ship status

The debug APK builds at `app/build/outputs/apk/debug/app-debug.apk`. The explain and diagram checkpoints are in the [foundation evidence](2026-11-30-chat-foundation.md). This pass adds test evidence and records the transport finding for the future fix checkpoint. Live Hermes, the physical flashlight round trip, the unavailable-torch path, a pull request, and public release are pending.
