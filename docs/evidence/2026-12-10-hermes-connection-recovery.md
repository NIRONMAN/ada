# Hermes connection recovery · 2026-12-10

Codex used GPT-6.2-sol with medium reasoning effort for repository inspection, Kotlin edits, TLS fixture debugging, and Gradle verification. The work was scoped to the Android transport and connection lifecycle.

## Explain

The WebSocket queued every frame even when Ada had no pending operation. Enough unsolicited events could fill the idle queue and cancel the socket. A chat send also waited behind the health check on the same socket. A dropped prompt returned the same error whether Hermes had acknowledged it or Ada had never seen a receipt.

## Diagram

```mermaid
flowchart LR
    A[Chat enters foreground] --> B[Verify the gateway]
    B --> C[Use or resume the saved chat]
    D[User sends while health check is pending] --> C
    C -->|Failure before prompt is queued| E[Try a fresh socket once if the old one was established]
    E --> C
    C --> F[Queue the prompt once]
    F -->|Connection drops| G[Restore draft and explain what Hermes confirmed]
    F -->|Completed reply| H[Save reply locally]
    I[Chat goes to background] --> J[Release socket when idle]
```

## Test and fix

- Three loopback TLS tests failed against the original transport. They exercised an idle event burst, a socket closing during a health check, and disconnection with or without an admission receipt.
- The socket now filters inbound replies and terminal turn events for the pending exchange. It answers unsupported server requests immediately, including while idle. During a warm-connection failure it reconnects once before a prompt is queued. After queuing, Ada preserves uncertainty and restores the draft without resubmitting.
- The ViewModel cancels a pending health check when a send begins. It rechecks after a foreground idle disconnect, allows an in-flight reply to complete in the background, and releases the idle socket on backgrounding. Returning to the foreground verifies the connection before the next send resumes the saved session.
- Local TLS tests use generated certificates, synthetic prompts, and memory-backed session and credential stores. The lifecycle test explicitly drives foreground and background callbacks on a single-thread dispatcher.
- One loopback sample took 148 ms to upgrade, 46 ms from upgrade to a verified health check, 29 ms from send to `session.create`, 3 ms from create to `prompt.submit`, 8 ms from submit to admission, and 128 ms from admission to completion including a deliberate 120 ms delay. A separate fixture admitted a send in 52 ms while the health RPC was unanswered, and verified the connection 95 ms after foreground return. These are fixture timings with in-memory persistence.
- Separate host probes saw a successful connection take 3.4 s to upgrade, 8.0 s from upgrade to `gateway.ready`, and 4.5 s for `runtime.describe` after readiness. Another upgraded in about 10.4 s and returned neither readiness nor an RPC result within 12 s. Ada allows 15 s for the upgrade and 20 s for the first RPC, then 8 s for health or attachment RPCs on an established socket. Connection verification requires an RPC result. The slow-start fixture exercises an 11 s upgrade followed by an 11 s first RPC.

## Review and ship

Reviewed chat and control RPC isolation, handling of cancellation and socket closures, session persistence before prompt submission, and admission correlation. Chat history interfaces and local storage formats were preserved. The debug and unsigned release APKs were assembled locally. Physical-device checks remain for the deployed reverse proxy, network handovers, Android screen-off and background recovery, and live model/tool latency.
