# Ada feature flows

## Assistant-driven phone actions

1. The user sends a message from Ada. An Actions shortcut or voice dictation can fill the editable draft before the user sends it.
2. Ada sends the message to the selected assistant, Hermes first, and advertises the available Ada tool definitions as structured data. An adapter can attach definitions to a turn or register them for its session, depending on the transport. Ada declares only the tools it implements and provides typed argument schemas.
3. The assistant decides whether to answer directly or return a structured tool call. For a flashlight request, it can select `set_flashlight` with `enabled: true` or `enabled: false`, or omit `enabled` to toggle. For a timer request, it can select `set_timer` with a required integer `duration_seconds` from 1 to 86,400. For a one-time alarm at the next occurrence of a local time, it can select `set_alarm` with whole-number `hour` (0 to 23) and `minute` (0 to 59). For a reminder, it can select `set_reminder` with `text` and a phone-local `local_datetime` in `YYYY-MM-DDTHH:mm` format. For an explicit Camera request, it can select `open_camera` with an empty argument object. Ada owns the definitions and executors in its shared phone tool catalog.
4. Ada validates the call against the tool list associated with the active turn, checks the arguments and call ID, checks Android permissions and capabilities, and requests user confirmation where appropriate. Ada executes the action on the phone. The relays allow one device execution per armed turn. Hermes can resend a cached result for the same call ID, and OpenClaw stops polling after delivering a result. Repeated invocations in the same turn cannot execute another device action.
5. Ada sends the structured device result back to the same assistant turn, correlated with the tool call ID. It distinguishes confirmed success, handoff, unavailable, denied, and unconfirmed outcomes as applicable. The assistant can then respond using the actual result, which Ada also makes visible to the user.

```mermaid
sequenceDiagram
    actor User
    participant Ada
    participant Assistant as Hermes or selected assistant
    participant Android

    User->>Ada: Send message
    Ada->>Assistant: Message and Ada tool definitions
    Assistant-->>Ada: Structured tool call with arguments and ID
    Ada->>Android: Execute validated action after required checks
    Android-->>Ada: State confirmation, handoff, or failure
    Ada->>Assistant: Structured result for the same call ID
    Assistant-->>Ada: Reply based on the result
    Ada-->>User: Show reply and device outcome
```

Ada implements the flashlight, timer, alarm, reminder, and Camera round trips on the Hermes WebSocket gateway through the [Ada Phone relay plugin](../server/ada-phone). Ada advertises its catalog to the plugin before submitting the message. Hermes's registered tool uses a per-turn correlation value to relay a structured call. Ada validates the session and turn, executes the shared tool, shows the Android result in chat, and sends it back to the waiting Hermes tool handler. The OpenClaw WebSocket adapter uses the [Ada Phone plugin for OpenClaw](../server/ada-openclaw-phone) to offer the same tools. The gateway relays calls through an authenticated socket scoped to the same session and turn. Both transports invoke the shared Android executor. The **Toggle flashlight** shortcut requests a toggle, which reverses the Android-confirmed starting state. Hermes HTTPS Chat Completions remains a chat-only transport.

Updated Hermes and OpenClaw WebSocket clients negotiate the same generic `ada_phone_call` dispatcher. Ada tries to arm each turn with a catalog ID. On a cache miss, it sends the client-owned catalog and retries arming. Each gateway retains at most 128 in-memory catalogs with a 15-minute idle expiry. Hermes scopes each cache entry to its session. OpenClaw scopes entries to the session and authenticated connection. A restart, expiry, reconnect on OpenClaw, or a new client catalog ID can trigger a refill.

The model receives a short list of tool names and requests the schema of its selected tool by passing an empty `arguments_json` string. Schema lookup leaves the turn available for one execution. The dispatcher accepts only names advertised for that turn and forwards an argument object to Ada. Ada validates arguments, checks Android capabilities and permissions, and executes the tool. Adding a tool to Ada’s catalog needs no relay deployment. Legacy clients can use the original individual registrations, and updated clients can fall back on older gateways. User-authored tools would require a client-side definition, executor, and authorization flow.

The **Timer** suggestion fills the editable five-minute draft. Sending an explicit duration authorizes Ada to hand off the request. Ada sends Android's `ACTION_SET_TIMER` intent with the validated duration and requests visible Clock UI. Android grants the manifest's `SET_ALARM` permission at install time. Ada reports `handed_off` after requesting the launch and directs the user to Clock to confirm the timer. If no compatible activity is available, Ada asks the user to enable or install a compatible Clock app. If Android blocks the launch, Ada asks the user to set the timer in Clock. [Redmi verification](evidence/2026-12-27-android-timer.md)

The **Alarm** suggestion fills an editable 7 AM draft. Sending an explicit one-time request authorizes a handoff through Android’s `ACTION_SET_ALARM` with visible Clock UI and the existing `SET_ALARM` manifest permission. Ada reports `handed_off` and asks the user to check Clock. A missing handler returns `unavailable`, and a blocked launch returns `denied`. Use Clock directly for calendar dates, repeating schedules, custom labels, and edits. [Redmi verification](evidence/2026-12-27-android-alarm.md)

The **Reminder** suggestion starts an editable “Remind me to” draft. An explicit one-time request with reminder text and an unambiguous future local date and time authorizes scheduling. The assistant asks for missing details. Ada validates the input again, resolves the time using the phone’s time zone, and rejects past times, times more than 365 days ahead, and ambiguous or nonexistent times during clock changes. The relay allows one execution per armed turn. Ada asks the assistant to use the phone tool and report a missing device result without substituting a server schedule.

With Ada and its **Reminders** channel enabled, Ada persists a one-time Android WorkManager job and returns `confirmed` for scheduling after Android accepts it. The job stores the reminder text on the phone and posts it on the Reminders channel with private lock-screen visibility. Android may delay delivery under background restrictions. Disabled notifications return `denied` with settings guidance. The app checks notification availability again at delivery. Repeating reminders, edits, and cancellation are outside this flow. [Redmi verification](evidence/2026-12-27-android-reminder.md)

The **Camera** suggestion fills an editable “Open the camera.” draft. Sending an explicit request to open Camera authorizes a single handoff. The assistant looks up `open_camera` through the shared dispatcher. Ada rejects missing arguments or any fields in the argument object and handles replay through the turn-scoped relay. Ada opens the Android still-camera interface and returns `handed_off` when it submits the launch. Android Camera gives the user control of capture and sharing. Ada requests no camera permission and receives no photo, video, or URI. If Android reports a missing handler or a blocked launch, Ada returns `unavailable` or `denied` respectively. [Redmi verification](evidence/2026-12-27-android-camera.md)

## Current feature flows

| Feature | Current path | Assistant-driven tool status |
| --- | --- | --- |
| Text chat | Ada sends the message through the selected Hermes or OpenClaw adapter and renders the reply. | The Hermes and OpenClaw WebSocket adapters advertise Ada’s catalog and return client tool results. |
| Dictation and Actions sheet | Android speech recognition supplies editable text. Action suggestions also fill the draft. Send selects the applicable chat or local path. | These are input controls. Sending starts the normal assistant turn. |
| Flashlight on/off | Send a typed request or an Actions draft. The selected assistant can call the shared tool. Ada invokes Android and reports the confirmed state or failure. | Available with the corresponding relay plugin on Hermes and OpenClaw WebSocket gateways. |
| Timer | Send a typed request or edit and send the Timer suggestion. The selected assistant can call `set_timer`, and Ada hands the duration to Android Clock. | Available through both WebSocket relays. Check Clock to confirm the timer. |
| Alarm | Send a local time or edit and send the Alarm suggestion. Ada hands the next occurrence of that time to Clock. | Both WebSocket relays support `set_alarm`. Check Clock to confirm the alarm. |
| Reminder | Send an explicit one-time reminder with text and a future local date and time. | Both WebSocket relays support `set_reminder`. Ada reports scheduling and Android posts the notification when the work runs. |
| Camera | Send “Open the camera.” Use the shutter and sharing controls in Camera. | Both WebSocket relays advertise `open_camera`. Ada reports the Android handoff. |
| App usage in chat | Ada detects the request, checks Android Usage Access, and reads and shares this data only after the user chooses **Share and send**. The assistant replies with that context. | This is a pre-send data-sharing flow. Any future assistant tool for it must retain the user’s explicit consent. |
| Notification enrollment and delivery | The **Ada alert** Actions shortcut drafts “Turn on Ada notifications.” Sending that request by itself opens local setup in a Hermes Gateway chat when enrollment is needed. OpenClaw and Hermes Chat Completions chats show local guidance to use Hermes Gateway. The user must explicitly enable notifications in setup or Settings before Ada shares the Firebase registration token with the configured Hermes Gateway. Android notification access is a separate prerequisite. | Enrollment is a user-controlled operation. Delivery is an asynchronous Hermes feature using the notification integration. FCM acceptance alone does not confirm presentation on the phone. |
| Incoming calls, scheduling, and escalation | Hermes dispatches an immediate or scheduled push. Ada checks device readiness and notification state, presents eligible calls, and uses local text-to-speech after the user answers. The Settings demo runs locally. | A server-scheduled push is separate from an in-turn Ada tool call. Scheduling, delivery, and answering have distinct outcomes. |
| Goals, coaching, and motivational clips | Ada tracks selected-app usage and manual job application check-ins locally. When sharing is enabled, it syncs summaries to Hermes. Coaching updates use FCM, and a notification tap can open the local clip. | Goals controls are user-driven, and coaching runs asynchronously. Any future in-turn Goals tool must honor the existing data-sharing controls. |
| Connections, personas, and model selection | The user chooses and configures an assistant or persona. Ada uses the selected adapter and calls backend configuration APIs when applicable. | These controls configure chat. They do not grant an assistant additional phone capabilities. |
| Saved chats and server transcripts | Ada reads and manages its local histories. It requests server transcripts when the selected gateway supports them. | History navigation and management are app controls. |
| Onboarding, appearance, and app updates | Android permission settings, Ada appearance preferences, and the Android installer are reached through explicit app controls. | These controls run through user interaction. |

## Documentation for new or changed features

Update the feature row whenever its flow changes. For each assistant-driven action, record which adapter and transport advertise the tool, the action name and argument schema, when Ada asks for permission or confirmation, how retries are handled, what Android can verify, and what result returns to the assistant. Link verification for the success and failure paths. For UI controls and asynchronous features, record the actual trigger, where execution happens, and how the user learns the outcome.
