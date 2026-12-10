# Ada chat identity · 2026-12-10

## Understand and plan

Ada users reported that responses introduced the assistant as Wingman. The Android WebSocket adapter creates a Hermes session once, saves its stored ID, and uses that ID to resume the same conversation. Chat Completions sends the selected transcript on every request. Neither path previously supplied an Ada identity.

Hermes builds its baseline identity from its profile's `SOUL.md`. The reviewed TUI gateway does not accept a system prompt override on `session.create`, `session.resume`, or `prompt.submit`. Its personality controls also persist the selected personality in the profile, so using them from Ada could affect other clients. Hermes Chat Completions accepts a system message as a request-level prompt overlay. [Hermes personality docs](https://hermesagent.com/docs/user-guide/features/personality), [TUI RPC contracts](https://github.com/NousResearch/hermes-agent/tree/db9f3792a806c77e907e30e0c21784c1f1164894/tui_gateway/contracts), [TUI personality setter](https://github.com/NousResearch/hermes-agent/blob/db9f3792a806c77e907e30e0c21784c1f1164894/tui_gateway/methods_config_set.py#L532-L542), [Chat Completions handler](https://github.com/NousResearch/hermes-agent/blob/db9f3792a806c77e907e30e0c21784c1f1164894/gateway/platforms/api_server_openai_routes.py#L867-L952)

## Build and review

```mermaid
flowchart LR
    A[Ada chat turn] --> B[Create, reuse, or resume Hermes session]
    B --> C[Submit prompt with Ada identity text]
    A --> D[Send Chat Completions with Ada system message]
```

The identity instruction applies to each outgoing chat turn, including replies to transcripts that already contain a different name. Ada displays and saves the original chat text locally. The TUI gateway receives the instruction as part of the submitted message and can retain it in server-side history. The change uses the existing RPC methods and leaves health checks, plugin RPCs, session keys, and profile settings as configured. On Hermes API Server versions that fingerprint the system prompt, the new system message changes the implicit server session ID. Ada still sends its full selected transcript.

## Verify and ship

The TLS WebSocket fixture returned its default name, Wingman, before the fix. After the fix, it received the Ada instruction in the first turn, a reused session, and a previously saved session. The HTTPS fixture checked the system role and original transcript order, including an earlier Wingman reply. Both fixtures use synthetic chat data and locally trusted certificates. All 34 unit tests, Android debug lint, and debug APK assembly passed.

Live verification is pending. Release the updated Android app and ask the assistant to identify itself in a fresh chat and in a saved chat. The app change requires no Hermes config update. Actual replies still depend on how the model follows the supplied instruction, especially on TUI gateways with a conflicting base identity.

Codex used gpt-6.2-sol with medium reasoning effort for code navigation, upstream source review, Kotlin edits, and local Gradle verification.
