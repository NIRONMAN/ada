# Hermes TUI gateway check · 2026-11-30

## Understand and plan

Check whether the deployment configured in the ignored local environment file accepts TUI gateway JSON-RPC and returns a completed assistant reply. Use a fresh session and a synthetic text prompt requesting a fixed marker with no tool use. Codex used gpt-6.2-sol with medium reasoning effort for documentation lookup, code inspection, and terminal diagnostics.

## Test and debug

- The workspace host opened a TLS WebSocket at the configured endpoint with the token in the Authorization header. Hermes emitted `gateway.ready` and successfully answered `runtime.describe` and `session.create`.
- A control connection without the token upgraded to WebSocket, then closed without answering `runtime.describe`.
- Hermes accepted `prompt.submit` for the new session. The terminal `message.complete` event reported `status: error`, `outcome: failed`, and `failure_reason: unknown`. The expected marker was absent. The gateway response did not identify the underlying cause.
- USB debugging detected the Motorola Edge 50 Pro and confirmed Ada was installed. The RPC probe ran on the workspace host. Ada's current adapter uses HTTPS chat completions, so this run did not exercise Hermes chat on the phone.

## Review and release status

The live JSON-RPC connection was verified through prompt submission. A completed assistant reply and the Android action round trip remain unverified. No app or gateway configuration changed.

## Edith diagnosis and Ada adapter

- SSH diagnostics traced the failed turn to Nous returning HTTP 404 for the retired `tencent/hy4-flash:free` model. The suggested paid replacement reported a billing failure in a fresh session. Two free alternatives returned the expected marker through the existing Cloudflare tunnel.
- Set Edith's default to `upstage/solar-mini4:free` after it passed a synthetic prompt with a per-session override. Saved an owner-readable rollback copy on Edith. A new session through the same tunnel with no override reported `outcome: completed` and returned the expected marker.
- Added the secure TUI gateway adapter to Ada. It uses bearer authentication, keeps one Hermes session per conversation, matches completions to admissions when provided, and reports terminal provider failures in the chat. The HTTPS chat completions route remains available for existing API Server deployments.
- Five unit tests passed, including two tests against an isolated TLS WebSocket fixture covering session reuse, unrelated completions, and billing failure. The debug APK assembled, Android lint passed, and installation over USB succeeded.
- The user subsequently set Edith's default to `gpt-5.6-luna` through OpenAI Codex. A fresh JSON-RPC session with no override returned the expected marker using the updated default.
- T3 returned `DEVICE_IN_USE` when launching Ada on the Motorola and still reported the phone busy after waiting 45 seconds. The live reply in the Android UI remains pending.

## Physical Motorola verification

With the user's permission, released the holding T3 Device session and opened the installed debug build on the Motorola Edge 50 Pro. Entered the gateway settings at runtime using the ignored local environment file. Sent a synthetic prompt in Ada and confirmed that an assistant message labeled Hermes displayed exactly `ADA_ON_MOTOROLA`. [Chat screenshot](hermes-live-motorola.png)

This verifies the live text round trip through the deployed TUI JSON-RPC WebSocket from physical Android hardware. The prompt requested no tool use, so this check did not exercise a phone action.

## Saved credentials and Settings

Codex used gpt-6.2-sol with medium reasoning effort to review the chat UI, implement device-local credential storage, run Gradle checks, and verify the physical device. Ada now encrypts both connection fields using an Android Keystore AES-GCM key. Settings is available from the top-right gear, with an option to forget the connection. Removed the local demo and its UI.

Five unit tests, debug assembly, and Android lint passed. Installed the build on the Motorola, opened Settings from the gear, saved the connection once, and relaunched Ada. Without entering the credentials again, a fresh chat displayed the expected live Hermes reply. [Physical device screenshot](hermes-restored-motorola.png)
