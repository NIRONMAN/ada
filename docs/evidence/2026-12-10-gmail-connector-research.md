# Gmail connector research

## Explain

Connecting Gmail once should let a user switch assistants without reconnecting Google. Ada should own the Google grant, account selection, action validation, user confirmation, execution, and result. Android's `AuthorizationClient` supports an on-device access token for direct Google API calls. An assistant gets the capabilities its adapter supports and a minimal action result. Google credentials stay in Ada's Google authorization flow. [Android authorization](https://developer.android.com/identity/authorization)

`Assistant.reply` currently returns text. The Hermes WebSocket handles a specific notification request event, and the HTTPS adapter reads `message.content`. Neither Ada implementation provides a generic structured action request and result path. Verify a correlated request and result over the Hermes gateway before settling the shared adapter contract. Bind a proposal to its active turn, require approval for the exact sending account and message, and reject replayed requests. Add an explicit compose entry point in Ada so the connector is useful independently of chat support. [Assistant adapter](../../app/src/main/java/dev/ada/mobile/Assistant.kt) · [Hermes gateway](../../app/src/main/java/dev/ada/mobile/HermesGatewayAssistant.kt)

## Diagram

```mermaid
flowchart LR
    A[Assistant adapter] -->|Typed proposal| B[Ada action handling]
    E[Ada compose screen] --> B
    B -->|User reviews and approves| C[Ada Gmail connector]
    C -->|Google access token and message| D[Gmail API]
    D -->|API outcome| C
    C --> B
    B -->|Minimal result| A
```

## First implementation to verify

- Enable the Gmail API in a development Google Cloud project. Register an Android OAuth client for Ada's application ID and signing certificate. Connect and disconnect through Ada Settings, request only `gmail.send` for Gmail access, and keep the draft and address review in Ada. Use `users.messages.send` after explicit approval. Record Gmail's returned message ID locally and show API acceptance. If the response is lost after submission, report an unknown outcome and avoid resending automatically. [Android authorization](https://developer.android.com/identity/authorization) · [Gmail scopes](https://developers.google.com/workspace/gmail/api/auth/scopes) · [Gmail error handling](https://developers.google.com/workspace/gmail/api/guides/handle-errors)
- Check account selection, consent denial, revocation, duplicate requests, and ambiguous timeouts. On a physical phone, send a synthetic message between test accounts and verify receipt independently. Prove the structured Hermes request and result with fixture data, then repeat with a second assistant using the same Ada connector and Google grant. A text-only integration can still use Ada's compose screen directly. [Google OAuth test audience](https://support.google.com/cloud/answer/15549945)
- Treat inbox access as a separate release decision. `gmail.send` is sensitive, while `gmail.readonly`, `gmail.metadata`, and Gmail-hosted drafts via `gmail.compose` are restricted. Public distribution needs the applicable OAuth verification. Google says transmitting or storing restricted-scope data on servers requires a security assessment. Keep mailbox results on the phone by default. For assisted summaries, review the proposed transfer, disclose the destination, and obtain consent for the data shared under Google's Limited Use policy. [Gmail scopes](https://developers.google.com/workspace/gmail/api/auth/scopes) · [Workspace user data policy](https://developers.google.com/workspace/workspace-api-user-data-developer-policy)
- For scheduled actions that must run while the phone is unavailable, use an Ada-owned backend for Google offline authorization. Gmail mailbox push uses Cloud Pub/Sub. Google's Gmail MCP service also uses OAuth. Configuring it in an assistant harness ties that connection to the harness, while calling Gmail REST directly from Ada lets Ada own the account and confirmation flow. [Google offline authorization](https://developers.google.com/android/reference/com/google/android/gms/auth/api/identity/AuthorizationRequest.Builder) · [Gmail push](https://developers.google.com/workspace/gmail/api/guides/push) · [Gmail MCP](https://developers.google.com/workspace/gmail/api/guides/configure-mcp-server)

## Review and release status

Compared the current Ada adapters with official Android, Gmail, and Google Workspace documentation. This session produced a research proposal. OAuth consent, device behavior, Gmail delivery, and an assistant action round trip remain to be verified. Codex used repository navigation and web research with `gpt-6.2-sol` at medium reasoning effort.
