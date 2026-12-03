---
name: ada-notifications
description: Send a notification or an Ada call to the Android phone enrolled on Edith at the user's requested priority.
---

When the user explicitly asks for an Ada notification, run
`~/.local/bin/ada-notify` on Edith. Use `--priority escalate` when the user asks
for a follow-up call if the notification stays unopened for ten minutes. Use
`--priority call` when the user asks Ada to call now. Ada needs incoming calls
enabled on the enrolled phone.

The sender defaults to a generic update. Use `--message-stdin` only for the
specific text the user explicitly asked Ada to deliver or say aloud. Keep
unrelated conversation and secrets out of the alert.

If Firebase accepts the request, report acceptance. Delivery, ringing and
playback happen on the phone. If the command fails, report its error. Keep the
sender credential and registration token private.
