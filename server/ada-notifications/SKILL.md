---
name: ada-notifications
description: Send a generic notification to the Android phone enrolled in Ada on Edith when the user requests a push notification.
---

When the user explicitly asks you to send a notification to their Ada phone, run
`~/.local/bin/ada-notify` on Edith. The sender uses the operator's enrolled phone
and sends a generic update. Keep the user's conversation and secrets out of the
notification.

If Firebase accepts the request, report acceptance. Only the user can confirm
that the phone displayed it. If the command fails, report its error. Never read
or print the sender credential or registration token.
