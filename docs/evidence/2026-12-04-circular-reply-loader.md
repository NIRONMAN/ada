# Circular reply loader · 2026-12-04

## Explain and plan

The approved loader keeps one circular pattern across the whole turn. Switching from connecting to waiting changes the motion without rearranging the dots. The reply replaces the loader in the same transcript position.

```mermaid
flowchart LR
    A[Connecting: pulse in place] --> B[Waiting: rotate the same dots]
    B --> C[Reply arrives: crossfade to the message]
```

## Build and review

- Drew both rings in one Compose canvas and kept the loader width consistent across status updates. The connection phase animates opacity and the waiting phase rotates the drawing around its center.
- Kept the active turn in the same lazy-list item across success so the fade runs where the loader was shown. Adjacent turns use distinct item keys. The existing ViewModel still supplies connection, admission, and failure states.

## Test and ship

- All 12 unit tests passed. Debug and release lint reported zero errors. Gradle built the release APK, which was signed and installed in place on the realme 8.
- Sent a synthetic prompt from a cold launch while the connection was still pending. On the same device, consecutive screenshots showed the dots changing opacity in place, rotating after the gateway accepted the message, and fading before clearing. The reply displayed `ADA_DOTS_OK`.
- Android's screen recorder stopped with an encoder error during the first attempt and the device rebooted. Direct screenshots captured the successful retry. [Realme 8 screenshots](2026-12-04-realme-circular-reply.png)
- Codex used GPT-6 for Compose implementation, Gradle checks, review, and ADB verification. The exact model variant and reasoning effort were unavailable.
