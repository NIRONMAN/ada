# Chat notification enrollment · 2026-12-03

## Understand and plan

Move registration into the Ada chat. Hermes Agent requests a button through
its session event API. The user confirms in Ada, and Android controls the
permission. Use the existing authenticated gateway for registration and keep
one current phone in Edith's SQLite store. Keep the registration out of
messages and tool arguments.

## Build and review

- Added an Edith plugin with a model-facing permission-button tool and a
  separate gateway RPC for saving, refreshing, and removing the registration.
- Ada filters requests to the active conversation, deduplicates requests,
  obtains permission, and syncs through queued Android work. Edith uses the
  automated registration for delivery and suppresses the old manual fallback
  after automated enrollment.
- This Edith deployment uses a single trusted gateway operator. A new
  enrollment replaces the current phone. Updates or opt-out from the old
  installation cannot alter the new phone's registration.

## Checks and deployment

- Installed the plugin on Edith and confirmed the gateway advertised plugin
  RPC support and invoked the handler. The proxy's HTTP status endpoint
  rejected unauthenticated access.
- Passed `testDebugUnitTest assembleDebug`. Gateway tests checked event
  scoping and private registration RPC. An isolated SQLite fixture checked
  registration, refresh, phone replacement, opt-out, and file permissions.
- Installed the Firebase debug APK on a USB-connected Realme 8 running Android
  13. A live Hermes Agent conversation displayed the enable button. Ada
  confirmed enrollment and Edith's SQLite store held one active registration.
  A separate chat request produced a notification that the phone displayed.
  Disabling in Ada removed the active registration on Edith.
- Codex used gpt-6.2-sol for source inspection, implementation, builds, SSH
  deployment, and T3 device verification. Reasoning effort was unavailable.

After disabling, reset Android permission and exercised both choices. Declining
left the phone unregistered. Allowing from the chat button restored the SQLite
registration and Ada displayed its enabled state.
[Realme 8 screenshot](ada-chat-notifications-enabled.png)
