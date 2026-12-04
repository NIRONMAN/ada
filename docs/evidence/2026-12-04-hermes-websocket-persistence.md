# Hermes WebSocket persistence · 2026-12-04

## Explain

Ada kept a socket for chat turns, but startup and the 30-second health checks each opened and closed a separate socket. A completed model-provider error also closed the chat socket. The TLS regression fixture counted four upgrades for three checks and two successful turns before the fix.

## Diagram

```mermaid
flowchart LR
    A[Startup and periodic checks] --> C[Conversation WebSocket]
    B[Chat turns] --> C
    C --> D[Reuse the active Hermes session]
    C -->|Connection drops| E[Next check or send opens a socket]
    E --> F[Resume the stored session on the next turn]
```

## Fix and review

- Serialize readiness checks and chat turns on the shared socket so each consumer receives its own RPC response. A send started during the startup check waits for the check to finish.
- Send WebSocket pings every 15 seconds. Keep the connection after a completed model-provider failure. After a transport failure, resume the stored session when possible and leave any interrupted prompt for the user to retry.
- Reviewed socket and session ownership, connection status during an overlapping send, token rejection, and notification registration's independent worker RPC.

## Test

- Three regression tests failed against the old code because they observed extra handshakes. All 15 unit tests passed after the fix, including startup overlap, a nine-second upgrade, rejected credentials, model billing failure, session reuse, and forced disconnect recovery. Debug and release lint and assembly passed.
- An isolated Android emulator build sent two synthetic prompts to a local TLS gateway. The server counted one upgrade and one `session.create` across both replies, two WebSocket pings, and a periodic readiness check between the replies. [Two completed turns in the emulator](2026-12-04-emulator-websocket-two-replies.png)
- The fixture closed the socket after accepting a third prompt. Ada showed the failure and restored the draft. The next explicit send made one new upgrade, resumed the stored session, and submitted only the new prompt.

## Ship

Built debug and unsigned release APKs locally. Codex used GPT-6 for repository inspection, Kotlin edits, Gradle checks, and ADB verification. The exact model variant and reasoning effort were unavailable.
