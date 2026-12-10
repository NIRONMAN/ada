# Hermes profile chat history and source tags · 2026-12-10

## Understand and plan

Users asked Ada to show all chats on the connected Hermes profile and tag them by client source, rather than only showing conversations created inside Ada. At the same time, Ada's integrated navigation drawer, bottom-anchored transcript, and non-blocking send/recovery behavior needed to stay intact.

Upstream Hermes exposes a read-only stored listing and transcript API over the authenticated TUI gateway (`runtime.describe` capability `session-list-cursor-v1`, `session.list` with `scope="stored"`, and `session.transcript` with `order="latest"`). Live gateway inspection confirmed `session.list(scope="stored", limit=1)` returns `sessions`, `next_cursor`, and `scope`, with row keys including `id`, `session_id`, `resolved_id`, `source`, `title`, `started_at`, `message_count`, `model`, and `running`, and showed occasional startup stalls requiring a 20s first-RPC budget separate from WebSocket upgrade. [Hermes programmatic integration docs](https://hermesagent.com/docs/developer-guide/programmatic-integration)

## Diagram

```mermaid
flowchart LR
    A[Open Ada drawer] --> B[Lazy profile history load]
    B --> C[Independent control WebSocket]
    C --> D["runtime.describe (session-list-cursor-v1)"]
    D --> E["session.list (scope=stored, cursor)"]
    E --> F[Dedupe vs all local gateway_ids in scope]
    F --> G[Tagged Hermes profile chats section]
    G --> H["Tap remote chat -> session.transcript (order=latest)"]
    H --> I[Read-only user/assistant view in memory]
    J[Send Ada message] --> K[Separate conversation WebSocket & mutex]
```

## Build and review

- **Protocol parsing & source tags** ([HermesHistory.kt](../../app/src/main/java/dev/ada/mobile/HermesHistory.kt)): Parses `session.list` and `session.transcript` payloads, normalizes client sources (`Ada`, `CLI`, `TUI`, `Desktop`, `Web`, `ACP`, `API`, `A2A`, `Local`, `Cron`, and messaging platforms), maps missing/blank/unknown sources to `Unknown source`, collects `session_id`, `id`, `resolved_id`, `lineage_root_id`, and `stored_session_id` for deduplication, and filters transcripts strictly to `row_kind == "message"` with `user` or `assistant` roles.
- **Non-blocking control socket** ([HermesGatewayAssistant.kt](../../app/src/main/java/dev/ada/mobile/HermesGatewayAssistant.kt)): Adds `listStoredChats` and `readStoredTranscript` on a dedicated `withControl` WebSocket with a 15s upgrade budget and 20s per-RPC budget, isolated from `conversation` locking and active chat sockets.
- **Connection-scoped deduplication & in-memory isolation** ([ChatSessionStore.kt](../../app/src/main/java/dev/ada/mobile/ChatSessionStore.kt), [ChatViewModel.kt](../../app/src/main/java/dev/ada/mobile/ChatViewModel.kt)): Queries `gateway_id` across all local chats in the active credential scope (not only the first local page), keeps remote lists and transcripts strictly in memory, clears them on credential switch/forget, blocks `send()` while a read-only transcript is open, and distinguishes HTTPS Chat Completions from older gateways lacking `session-list-cursor-v1` or returning `-32601`.
- **Drawer & read-only transcript UI** ([ChatDrawer.kt](../../app/src/main/java/dev/ada/mobile/ChatDrawer.kt), [MainActivity.kt](../../app/src/main/java/dev/ada/mobile/MainActivity.kt)): Tags local saved entries `Ada`, lazily loads `Hermes profile chats` when the drawer opens with `Refresh` and `Load older chats` pagination, and opens remote chats in a read-only bottom-anchored view with `Load older messages` pagination and a `Back to Ada` control instead of a composer.

## Test and limitations

- `./gradlew testDebugUnitTest lintDebug assembleDebug` passed: all 51 debug unit tests passed (0 skipped, 0 failures, 0 errors — `ChatViewModelTest`: 14, `GoalUsageTest`: 3, `HermesAssistantTest`: 1, `HermesGatewayAssistantTest`: 26, `HermesHistoryTest`: 3, `OnboardingPermissionsTest`: 4), `lintDebug` passed, and `assembleDebug` succeeded.
- **New test coverage**:
  - `HermesHistoryTest`: client source normalization, missing/unknown source fallback to `Unknown source`, title/preview fallback, gateway/lineage ID collection, `user`/`assistant`-only transcript filtering (dropping `compaction`, `system`, `tool`), and invalid/empty cursor rejection.
  - `ChatViewModelTest`: HTTPS Chat Completions endpoint (`https://.../v1/chat/completions`) truthfully marked unsupported for profile history.
  - `HermesGatewayAssistantTest`: lazy loading on drawer open, two-page `session.list` cursor pagination, deduplication across >20 local chats in the active scope while keeping another credential scope's chats isolated, non-blocking chat `send()` while `session.list` stalls on the control socket, read-only `session.transcript` (`order="latest"`) loading and older-message pagination with `send()` blocked while open, zero disk persistence of remote chats, and truthful handling of gateways missing `session-list-cursor-v1`.
- **Known limitations**: Verified on local JVM unit tests and TLS `MockWebServer` fixtures with in-memory `ChatSessionStore` (`MemorySessions`); no live private Hermes gateway, SQLite instrumented test, USB device, or emulator run was executed in this session.
- **Session model trail**: Initial inspection and draft transport/store/ViewModel edits were started in a Codex session that hit its usage limit before completion; the user resumed the thread with Gemini 4 Hydrogen (High) to complete protocol edge-case fixes, Compose drawer and read-only transcript UI, TLS/unit fixtures, verification, and local commit.
