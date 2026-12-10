# Ada chat drawer and local history · 2026-12-10

## Explain

Chat navigation was split across the header, the reply loader used a custom animation, and new messages forced the transcript to scroll. Ada’s saved-chat list queried private storage for the exact saved URL and token, across all rows in that scope. The app stores a Hermes session ID when using the TUI gateway so it can resume the context of a locally saved chat. A different connection, or a conversation started outside Ada, can explain why the list shows only one chat. The affected phone’s history was outside this fixture run.

## Diagram

```mermaid
flowchart LR
    A[Ada menu] --> B[Saved chats and title search]
    B --> C[Private Android database]
    C --> D[Next 20 chats for the saved connection]
    D --> E[Open transcript at the newest message]
    E --> F[Resume saved Hermes session on send]
```

## Fix and review

- The menu groups Chat, Goals, and Settings above New chat, title search, and saved conversations. Search applies across the saved connection’s titles, and the drawer opens at its navigation even after scrolling through older sessions.
- The database returns 20 summaries per page, plus one row to detect another page. Recency ties use the chat ID. The selected chat’s title and transcript are tracked independently of the current page and search.
- Chat anchors short transcripts above the composer. The three-dot indicator shares the eventual reply’s position. Stable transcript keys preserve the reading position when a reply arrives while the user is above the newest message.
- The drawer stays within the existing local scope. A separate Hermes import would need an Ada ownership boundary enforced before returning titles or previews, a compatible deployed history API, and deduplication by stored session identity. The generic Hermes list can include sessions from other clients. [Hermes integration documentation](https://hermesagent.com/docs/developer-guide/programmatic-integration)

## Test

- All 34 debug unit tests passed. Debug lint and APK assembly passed. The new unit fixtures cover three pages, search outside the first page, credential isolation, and saving a selected chat whose title is outside the current results.
- The Android API 33 emulator used a separate app ID, 43 synthetic chats for the active connection, and an additional synthetic chat for a different token. Two presses of **Load older chats** reached the oldest chat and opened its transcript. Search returned that chat and excluded the other connection’s match. The drawer reopened at navigation after paging, and Chat, Goals, and Settings each opened from it. [Drawer](2026-12-10-ada-chat-drawer.png) · [Third page](2026-12-10-ada-chat-pagination.png) · [Short chat at the bottom](2026-12-10-ada-chat-bottom.png)
- A delayed local Assistant fixture showed the typing indicator. After scrolling up during the wait, the same 11 visible history messages had identical screen bounds before and after the reply. Scrolling back down revealed the completed reply. [Typing indicator](2026-12-10-ada-chat-typing.png)

## Ship

Worktree commit prepared for integration. Codex used GPT-6.2 Sol at medium reasoning effort for code navigation, Compose and Kotlin edits, Gradle verification, and T3 Device emulator interaction.
