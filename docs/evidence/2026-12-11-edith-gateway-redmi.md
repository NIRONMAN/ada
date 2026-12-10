# Edith gateway and Redmi verification · 2026-12-11

Ada's connected badge and first chat turn depend on Hermes answering through the gateway. The earlier run traced the delay to launching the attach CLI for every WebSocket connection, applied a control-socket fast path, and removed the Wingman prompt suffix. This session verified that deployment and exercised the Android flow on a physical Redmi 4X running Android 13.

## Gateway

The deployed code asks the local Hermes socket to identify the runtime and mint a ticket, then connects upstream. An isolated fixture exercised the CLI fallback with a missing socket and with a runtime reporting `starting`. The running runtime reported `ready` in the earlier socket probe. Syntax checks, the original backup, the process owner, and an HTTP 200 health response were confirmed.

The earlier run exposed a temporary session ticket through an attach log statement. This session backed up the updated script, removed ticket protocols and upstream addresses from that message, removed request URLs from unauthorized-connection messages, reduced startup authentication logging to a token count, and removed raw CLI output from parse errors. The gateway restarted as `niro` and continued appending to its existing logs. Historical log entries were preserved.

| Probe | WebSocket upgrade | Hermes ready | Runtime reply |
| --- | ---: | ---: | ---: |
| Prior run, CLI attach | 57 ms | 8,114 ms | 8,131 ms |
| Prior run, socket attach | 84 ms | 201 ms | 205 ms |
| This session, three socket attach probes | 20–71 ms | 95–179 ms | 119–195 ms |

Times are elapsed from the start of each authenticated host-side WebSocket connection. The readiness event includes the upstream attach and is distinct from the initial WebSocket upgrade.

## Redmi

- Built and installed the debug APK from `a3f0978`. Used T3 device tools for launch, taps, text entry, and screenshots. The device already had the expected connection saved.
- Opened the drawer and verified Chat, Goals, and Settings. A new Ada conversation appeared in Saved chats with an Ada tag. Local title search matched the synthetic chat and showed the empty result for an absent query.
- Observed CLI, TUI, and Local tags in Hermes profile history. Tapped the history pagination control and saw additional rows. Opened a synthetic external conversation and verified its read-only header, user message, reply, and absence of a composer. Back to Ada restored the previous chat.
- Observed the pending turn and three animated dots immediately above the composer, with the short chat anchored to the bottom. The assistant introduced itself as Ada. A second turn completed after resuming from 49 seconds on the launcher. The connected badge was present after a separate 53-second foreground idle interval.
- A cold relaunch reached the connected badge in 8.36 seconds, including the device tool’s app launch and screen observation. Observing the badge after the launch command returned took 2.09 seconds. The configured route was `openai-codex` with `gpt-5.6-luna`. Both Ada turns completed without a rate-limit error.

Screenshots show the [bottom-anchored chat and typing indicator](edith-redmi-synthetic-typing.png) and [read-only synthetic transcript](edith-redmi-synthetic-transcript.png).

## Scope and checks

Codex used GPT-6.2 Sol with medium reasoning effort for code review, terminal probes, and physical-device verification. Gradle built the debug APK and reran all 56 debug unit tests successfully. Live checks used new synthetic conversations and allowlisted history metadata. The repository change contains evidence only.

The Desktop tag remains unverified. Hermes stored the synthetic Desktop fixture with a Local source, and the stored-list probe returned CLI, TUI, and Local sources. The synthetic transcript fit on a single page, and the saved Ada chats did not expose a local pagination control during this check. The live pagination result applies to the Hermes profile list. The test conversations were left in place for the coordinator.
