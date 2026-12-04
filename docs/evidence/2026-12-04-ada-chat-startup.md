# Ada chat startup and reply feedback · 2026-12-04

## Explain

The installed build on the realme 8 showed **Check failed** on cold launch even though a chat turn could later connect. The startup probe had an eight-second deadline. Two read-only measurements on the configured gateway saw the `runtime.describe` response 7.8–8.0 seconds after WebSocket upgrade, before accounting for the time to open the socket. The probe sends no chat message. The composer, reply label, and progress text also presented Hermes as the identity of the app.

## Diagram

```mermaid
flowchart LR
    A[Launch Ada] --> B[Check saved connection]
    B --> C[Show confirmed connection status]
    D[Draft] --> E[Send]
    E --> F[Animate Ada mark while waiting]
    F --> G[Show reply or restore draft with an error]
```

## Fix and review

- Allow 25 seconds for the WebSocket readiness probe. Keep drafting available and show **Connecting** when a send is establishing an unconfirmed connection.
- Animate two arcs around the existing Ada mark and announce changes to the wait message. Use generic connection and chat copy, remove the sender heading from assistant replies, and retain the integration name in Settings.
- Reviewed token rejection, draft restoration on failed sends, and the distinction between a gateway confirmation and a completed reply.

## Test

- The 12 unit tests passed. A TLS fixture delayed the WebSocket upgrade for nine seconds and confirmed the probe issued only `runtime.describe`. Debug and release lint passed, and Gradle built the release APK.
- Installed the signed release as an in-place update on the realme 8. On cold launch, Ada reached **Connected** while the synthetic prompt remained an unsent draft. Sending the prompt showed the rotating Ada mark and the longer-wait message. The expected `ADA_REALME_OK` reply arrived without a sender heading and cleared the loader. A second cold launch reached **Connected** without any input.

[Connected with an unsent draft](2026-12-04-realme-chat-draft-ready.png) · [Ada reply loader](2026-12-04-realme-chat-ada-loader.png) · [Completed reply](2026-12-04-realme-chat-reply.png)

## Ship

The same signed build used for verification is installed on the realme 8. Codex used GPT-6 for repository inspection, editing, Gradle checks, and ADB verification. The exact model variant and reasoning effort were unavailable.
