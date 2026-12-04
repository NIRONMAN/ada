# Ada chat sessions · 2026-12-04

## Explain

Ada kept one visible chat in memory. A WebSocket reconnect could resume its Hermes session, but reopening Ada lost the transcript and the session ID. The acceptance checks were to start two independent chats, find and reopen either one, continue its Hermes context after process death, rename it, and confirm local deletion.

## Diagram

```mermaid
flowchart LR
    A[Chats] --> B[Selected chat]
    B <-->|Transcript, title, selection| D[(Private Android database)]
    B -->|New chat| C[Create a Hermes session on first send]
    B -->|Saved Hermes ID| E[Resume the existing Hermes session]
    C --> F[Submit the new prompt]
    E --> F
    F -->|Completed reply| D
```

## Set up and test

- The existing debug unit suite passed before editing. The test setup used in-memory stores, a TLS WebSocket unit fixture, and an API 33 Android emulator app with a separate package and a loopback Hermes fixture.
- All 24 debug unit tests passed. The suite covers independent transcripts, relaunch selection, rename, deletion, credential isolation, interrupted draft recovery, and WebSocket routing across sessions. If resume is rejected or the new session ID cannot be saved, the prompt stays unsent.
- Debug and release lint and APK assembly passed.
- An emulator walkthrough created two chats, renamed and filtered them by title, and reopened the garden chat after force-stopping Ada. The fixture recorded exactly two creates, followed by a resume of the first session and its second turn. The walkthrough also canceled and then confirmed deletion of the kitchen chat. Relaunch restored the garden transcript and kept the deleted chat out of history. [Chat history](2026-12-04-ada-chat-history.png), [resumed conversation](2026-12-04-ada-resumed-chat.png), [delete confirmation](2026-12-04-ada-delete-chat.png).

## Fix and review

- Store each visible transcript, its title, and the last selected chat in Ada’s private database, scoped to the saved connection. Record the Hermes session ID before sending the first prompt. Preserve an interrupted send as a draft for explicit review.
- The emulator exposed a database initialization error when Android treated a result-bearing SQLite PRAGMA as a write statement. Running it as a query allowed the app to open the database and save the chat.
- Review checked that a credential change cannot expose another connection’s chats, session navigation is disabled while a turn is in flight, and deletion requires confirmation. The UI states that Hermes may retain a copy.
- The HTTPS chat-completions path sends the selected chat’s transcript. Local titles and deletes apply on this phone. Chats created in other Hermes clients are managed in Hermes.

## Pull request

The implementation is in commit `764496f`. Local Gradle output includes a runnable debug APK and an unsigned release APK.

Codex used GPT-6 for source review, Kotlin and Compose edits, Gradle checks, and ADB verification. The exact model variant and reasoning effort were unavailable.
