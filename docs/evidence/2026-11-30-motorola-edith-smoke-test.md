# Motorola and Edith smoke test · 2026-11-30

## Understand and plan

Retry the physical-phone check from `46c8694` and verify the deployed Hermes connection using a synthetic prompt. This was a verification pass on the existing APK. Codex used `gpt-6.2-sol` at medium reasoning effort for device interaction, terminal diagnostics, and evidence capture.

## Set up and test

- ADB and T3 detected the Motorola Edge 50 Pro running Android 16. The debug APK installed successfully over USB and opened in the T3 Device panel.
- Sent `Hello Ada` in Local demo. The UI displayed the fixed demo reply and cleared the composer. [Physical phone screenshot](chat-demo-motorola.png)
- Edith returned HTTP 404 for the HTTPS chat completions route and accepted a WebSocket upgrade on its supplied endpoint. A local JSON-RPC probe authenticated, created a session, and submitted a synthetic prompt. A diagnostic run identified provider `nous` and received `message.complete` with `status: error`, `outcome: failed`, and `failure_reason: unknown`. The expected marker was absent and the exact backend model was unverified.

## Review and ship status

Ada's existing Hermes adapter speaks HTTPS chat completions. Testing with this deployment requires its HTTPS chat endpoint or a WebSocket adapter. Live Hermes chat in Ada and the flashlight round trip remain unverified. No production code or gateway configuration changed. The screenshot and evidence contain no test credential.
