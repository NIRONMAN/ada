<img src="docs/brand/ada-logo.png" alt="Ada logo" width="88">

# Ada

**Chat with your AI assistant and give it a way to act on your Android phone.** Connect your own Hermes or OpenClaw gateway. Type “Turn on the flashlight,” dictate a message, or pick an action from the composer. Ada runs supported actions on the phone and shows what happened in the conversation.

[Download for Android](https://github.com/NIRONMAN/ada/releases/latest) · [Connect Hermes](#connect-hermes) · [Connect OpenClaw](#connect-openclaw)

## What you can do

| Feature | What it looks like in Ada |
| --- | --- |
| **Control your flashlight** | Ask Hermes or OpenClaw to turn it on, turn it off, or toggle it. Ada reports the state Android confirms. |
| **Set a timer or alarm** | Ask for a five-minute timer or a one-time alarm for the next 7 AM. Ada opens a compatible Clock app with the request. Check Clock to confirm it. |
| **Set a reminder** | Ask Ada to remind you about something at a future local date and time. Ada schedules a one-time notification on the phone. |
| **Open Camera** | Ask Ada to open Android Camera. Use Camera to take or share a photo. |
| **Type, dictate, or start from a shortcut** | Use Android speech recognition or the **Actions** picker to fill a draft you can edit before sending. |
| **Switch assistants and personas** | Use Hermes and OpenClaw from the same app. Create personas with their own names, icons, prompts, and local chats. Choose a model where the gateway supports it. |
| **Pick up a conversation** | Resume, search, rename, or delete local chats. Browse server transcripts where available. Ada restores your last open chat and can recover an interrupted send as a draft. |
| **Review screen time and track goals** | Check selected-app usage, set a daily screen-time limit, and log job applications in **Goals**. To discuss today's per-app screen time in chat, approve **Share and send**. |
| **Get notifications, calls, and coaching** | With the optional Hermes notification integration, receive messages and immediate or scheduled call alerts. Answer to hear the message read aloud. Opt in to Goals coaching for reminders and recaps. |

<p>
  <img src="docs/evidence/ada-flashlight/hermes-redmi.png" alt="Hermes chat showing confirmed flashlight on and off results" width="220">
  <img src="docs/evidence/ada-persona-selector.png" alt="Ada welcome screen with the Hermes, OpenClaw, and custom persona picker open" width="220">
  <img src="docs/evidence/2026-12-12-ui/goals-today.png" alt="Ada Goals in light mode with screen-time and job application targets" width="220">
</p>

Choose **System**, **Light**, or **Dark** in **Settings → Appearance**. You can try a demo call from the welcome screen before connecting an assistant. [Use personas and saved chats](docs/setup.md#personas-and-saved-chats)

## Install Ada

1. Download the signed `Ada.apk` from the [latest GitHub release](https://github.com/NIRONMAN/ada/releases/latest). Ada supports **Android 8.0 and newer**.
2. Open the APK and follow Android's installation prompt. If you're replacing a debug build, uninstalling it removes its saved settings and chats.
3. Open Ada, choose **Connect assistant**, and follow the instructions for your gateway below. You can also open **Menu → Settings** to add or check a connection.

Once installed, use **Settings → App updates** to check for new releases. [Build from source and manage updates](docs/setup.md)

## Connect your self-hosted assistant

Ada connects to a gateway you run. For a regular phone connection, use a `wss://` gateway URL reachable from the phone, a TLS certificate Android trusts, and the gateway's authentication token. Install the matching **Ada Phone** relay on the gateway host to enable flashlight, timer, and alarm requests.

### Connect Hermes

1. In Ada Settings, choose **Hermes**. Enter the **Hermes TUI gateway WebSocket URL** and bearer token, then select **Save connection** and **Check connection**. [Hermes programmatic integration guide](https://hermes-agent.nousresearch.com/docs/developer-guide/programmatic-integration)
2. On the gateway host, run these commands from an Ada checkout as the Hermes user. For a named Hermes profile, use that profile's home and CLI.

   ```sh
   plugin_dir="${HERMES_HOME:-$HOME/.hermes}/plugins/ada-phone"
   install -d -m 700 "$plugin_dir"
   install -m 600 server/ada-phone/__init__.py server/ada-phone/plugin.yaml "$plugin_dir/"
   hermes plugins enable ada-phone
   ```

3. Restart the Hermes gateway so it loads the [Ada Phone relay](server/ada-phone).

For text chat through the Hermes API Server, enter the full HTTPS URL ending in `/v1/chat/completions`. Phone actions and notification enrollment use the WebSocket gateway.

### Connect OpenClaw

1. In Ada Settings, choose **OpenClaw**. Enter the **Gateway's WebSocket URL** and Gateway token, then select **Save connection**. Use a URL that accepts WebSocket upgrades. For local testing, Ada accepts `ws://127.0.0.1:<port>` when the Gateway is reachable on the phone's loopback interface.
2. If the Gateway asks for device approval, run `openclaw devices list` on the host, then `openclaw devices approve <request-id>` for Ada's pending request. Ada requests operator read and write scopes. Select **Check connection** in Ada. [OpenClaw Gateway pairing](https://docs.openclaw.ai/gateway/pairing)
3. Add the absolute path to [`server/ada-openclaw-phone`](server/ada-openclaw-phone) on the Gateway host to `plugins.load.paths`, set `plugins.entries.ada-phone.enabled` to `true`, and restart the Gateway. If you use a restrictive agent tool allowlist, allow `ada_phone_call`. Older Ada builds may also need `set_flashlight`, `set_timer`, and `set_alarm`.

OpenClaw streams replies and tool updates, and each chat uses a separate Gateway session. Start a chat before choosing **Settings → Models → Use in this chat**. If migrating from the previous HTTP integration, save the WebSocket URL in Settings. Using the same Gateway address and token retains the local transcript, and the next send opens a new Gateway session.

### Try your first action

Open a new chat, choose **Actions → Toggle flashlight**, and send the draft. You can also type “Turn on the flashlight” or “Set a timer for five minutes.” Ada shows the result in chat. If the phone lacks a flashlight or a compatible Clock app, Ada reports that the action is unavailable.

### Enable Hermes notifications and calls

This optional integration uses Firebase Cloud Messaging (FCM) and a separate Hermes plugin. Once the sender is configured, enable notifications from Ada Settings or ask Hermes to “turn on Ada notifications” and approve enrollment in chat. Turn on **Allow incoming calls** if you want call alerts, and allow full-screen alerts in Android Settings to see eligible calls over the lock screen. [Set up Firebase, the Hermes sender, and Goals coaching](docs/setup.md#install-the-hermes-notification-plugin)

## How Ada works

**You send a message → your assistant requests a tool → Ada checks and runs it on Android → the result goes back to the same conversation.**

Ada validates tool arguments, checks permissions and device capabilities, and uses call IDs to guard against repeat execution. Confirmed flashlight state and Clock handoffs have distinct results. [Feature flows and tool architecture](docs/feature-flows.md)

Connection credentials are encrypted on the phone using Android Keystore. Local chat history stays in private app storage and is excluded from Android backups. Your messages go to the selected gateway, which can keep its own transcripts. Ada receives editable text from Android's speech service, which may process audio online. [Permission, data sharing, and coaching details](docs/setup.md)

## Project and verification

Ada is a native Android app built with Kotlin, Jetpack Compose, ViewModel, and coroutines. Both assistant integrations have been exercised on a physical Android phone. See the [Hermes flashlight check](docs/evidence/2026-12-27-hermes-flashlight.md), [OpenClaw flashlight check](docs/evidence/2026-12-27-openclaw-flashlight.md), [timer checks](docs/evidence/2026-12-27-android-timer.md), and [alarm checks](docs/evidence/2026-12-27-android-alarm.md).

[Build and release setup](docs/setup.md) · [Codex development evidence](docs/evidence) · [Project workflow](AGENTS.md)
