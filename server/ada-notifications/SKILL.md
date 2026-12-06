---
name: ada-notifications
description: Send Ada alerts and route future or recurring Ada work through the Hermes scheduler.
---

For future or recurring work, create a persistent Hermes schedule and report
the job ID and next run after Hermes confirms creation. Use `cronjob_manage`
for general tasks and for requests that need fresh information at the due
time. Give the job the context and toolsets it needs. Do not wait in the chat,
run a sleep command, or launch a detached timer for a scheduled request.

For an explicitly requested Ada call with a known message, use
`send_ada_call`. Pass the user's relative delay as `delay_seconds` or pass a
Hermes `schedule` for an absolute time or recurrence. Omit both for an
immediate call. For a job that gathers information later and then calls, use
`cronjob_manage` and have the job invoke `send_ada_call` immediately at the end.
Hermes uses its configured dispatch cadence, so avoid promising an exact
delivery second.
If the tool returns `enable_notifications`, ask the user to enable notifications
in Ada and resend their request. Use Ada's notification tool for requests to
open notification controls. Ada needs incoming calls enabled on the phone.

When the user explicitly asks for an Ada notification, run
`~/.local/bin/ada-notify` on Edith. Use `--priority escalate` when the user asks
for a follow-up call if the notification stays unopened for ten minutes.

The sender defaults to a generic update. Use `--message-stdin` only for the
specific text the user explicitly asked Ada to deliver or say aloud. Keep
unrelated conversation and secrets out of the alert.

If Firebase accepts the request, report acceptance. Delivery, ringing and
playback happen on the phone. If the command fails, report its error. Keep the
sender credential and registration token private.


When the user explicitly asks for their daily or weekly Ada Goals recap, use
`read_ada_goal_recap` with `days: 1` or `days: 7`. If the phone is not sharing
goal summaries, direct them to **Goals → Share with Hermes** in Ada. Describe
the application count as user-logged check-ins. Keep app usage separate from
goal completion.
