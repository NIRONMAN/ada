# OpenClaw over WebSocket

## Understand and plan

Ada’s OpenClaw connection used the Gateway’s HTTP Chat Completions endpoint. The port exposed chat replies but lacked Ada-side streaming, model selection, and server transcript access. The acceptance check was a native operator connection that could stream a turn, report the Gateway’s tool events, resume a session, change its model, and read its transcript.

Codex used GPT-6.2 Sol at medium reasoning effort for repository navigation, read-only inspection of the installed Gateway, Kotlin and Compose edits, terminal and Gradle tests, diff review, and T3’s Android Device panel. The installed OpenClaw 2026.12.15 documentation and handlers confirmed protocol 4, the signed v3 challenge, operator read/write scopes, the request and event envelopes, chat delta and terminal semantics, and the exact model and session methods. [Gateway handshake](https://docs.openclaw.ai/gateway/protocol/handshake) · [Session RPCs](https://docs.openclaw.ai/gateway/protocol/rpc-session-control)

## Set up and build

The pre-change unit suite passed. Tests used a local MockWebServer fixture and a new, loopback-only OpenClaw 2026.12.15 instance on the development host with disposable state and synthetic inference. An Android API 33 emulator ran a separate install, with its own app storage.

```mermaid
sequenceDiagram
    participant A as Ada
    participant G as OpenClaw Gateway
    G->>A: connect.challenge
    A->>G: connect with token, signed nonce, and operator scopes
    G-->>A: hello-ok or pairing required
    A->>G: sessions.create for a new local chat
    A->>G: chat.send with session key and idempotency key
    G-->>A: Chat events and tool lifecycle events for the run
    G-->>A: Terminal chat event
    A->>G: chat.history or sessions.patch on explicit UI requests
```

Ada uses Bouncy Castle’s Ed25519 implementation to keep signed pairing available on the app’s supported Android versions. It stores the pairing key in app-private storage excluded from backups. Gateway credentials stay in the existing OpenClaw Keystore-backed store.

Ada persists the canonical Gateway session key before sending and scopes server listings to the current persona and connection. Older OpenClaw conversations remain on the phone when the equivalent Gateway URL is resaved with the same token. The server gets a new session on the next send from an older conversation.

## Test, debug, and review

- The isolated WebSocket fixture exercised independent Ed25519 verification, pairing and token failures, early events, streaming replacements, tool statuses, model selection, paged history, persona filtering, and reconnect without replay. The ViewModel regression covered the HTTP settings upgrade and preserved local history.
- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` passed. The unit suite reported 76 tests, zero failures, zero errors, and zero skips. Debug lint and debug assembly passed.
- A separate JVM smoke check against the packaged Gateway exercised the real handshake, streaming, session reuse after socket close, a per-chat model patch followed by inference on that model, and server-side session listing and transcript reads.
- The packaged Gateway sometimes committed a reply and then sent a terminal event with no text. Ada now recovers the visible committed reply only when the stored message names that exact run. A fixture regression covers an unrelated later reply in the same session.
- The API 33 emulator connected with its own pairing identity, read a Gateway transcript, changed the model for the open chat, and displayed a subsequent reply from the selected model. An actual Gateway `tool_search` run produced start and result events. Ada displayed the result status without exposing arguments or output. [Server transcript](2026-12-26-openclaw-server-history.png) · [Model switch](2026-12-26-openclaw-model-selection.png) · [Tool result in chat](2026-12-26-openclaw-tool-reply.png)
- The diff review covered bounded event buffering, credential and redirect handling, local history isolation, and the distinction between a Gateway tool result and independent confirmation of an action.

## Ship

The debug APK is runnable from `app/build/outputs/apk/debug/app-debug.apk`. The README documents WebSocket setup, pairing, per-chat model selection, and server transcript access. EDITH’s live tunnel, remote device pairing, and physical-phone behavior remain unverified in this checkpoint.
