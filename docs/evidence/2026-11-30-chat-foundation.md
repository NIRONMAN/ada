# Ada chat foundation · 2026-11-30

## Explain and plan

Ada needs a text conversation people can try before connecting an assistant. The repository began with the project guide and README. Acceptance for this slice is a native chat, a local demo, configurable Hermes text transport, and visible feedback when a reply cannot be retrieved. The physical flashlight round trip remains the first hardware milestone.

## Diagram

```mermaid
flowchart LR
    UI[Compose chat] --> VM[Chat ViewModel]
    VM --> Adapter[Text assistant interface]
    Adapter --> Demo[Local demo]
    Adapter --> Hermes[Hermes HTTPS chat endpoint]
    VM --> UI
```

The backend receives conversation text over HTTPS. The adapter boundary can support other text backends. A device-action contract follows verification of a structured request and result with Hermes.

## Set up, build, and debug

- Reused SDK 35, Build Tools 34, and the cached Gradle 8.10.2 distribution. The offline run identified missing Kotlin and AndroidX application dependencies before the online build resolved them.
- Built one Android module with Kotlin 2.1, Compose Material 3, ViewModel, and coroutines. Chat and API credentials live in memory.
- Used the [Hermes API Server documentation](https://hermes-agent.nousresearch.com/docs/user-guide/features/api-server) to implement the text request and response.
- Codex capabilities used include repository navigation, code editing, documentation lookup, and terminal verification. Model family reported by the session is GPT-6. Exact variant and reasoning effort were not available.

## Review and ship

- Reviewed scope, HTTPS transport, chat isolation between backends, and user-visible failure handling. The app includes no phone-action execution.
- `./gradlew :app:assembleDebug :app:lintDebug` succeeded. Lint reported 0 errors and 7 warnings covering available dependency updates, backup configuration, and the launcher icon.
- The local debug APK is available at `app/build/outputs/apk/debug/app-debug.apk`. Live Hermes and the physical flashlight round trip are still pending.
