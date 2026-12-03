# Hermes feedback and call audio · 2026-12-03

## Explain

Saved Hermes credentials were the only connection indicator. A waiting turn
showed a text banner, the existing token appeared as an empty field, and Ada's
typefaces could vary by device. Answering opened a text playback screen with
no call audio control.

## Diagram

```mermaid
flowchart TD
    A[Save settings or foreground Ada] --> B[Authenticated Hermes check]
    B --> C[Connection status pill]
    D[Send a chat message] --> E[Show animated reply progress]
    E --> F[Show reply or restore draft with error]
    G[Answer Ada call] --> H[Select Android earpiece]
    H --> I[Play offline speech]
    I --> J[Speaker toggle or end call]
```

## Fix and review

- Probe the WebSocket gateway with `runtime.describe` and the HTTPS API with
  `GET /v1/models`. Confirm WebSocket admission before telling the user that
  Hermes accepted a turn.
- Reveal the saved token on demand in a secure dialog. Require explicit copy
  and mark that clipboard entry as sensitive. Keep secrets out of screenshots,
  fixtures in the repository, and logs.
- Bundle Liberation Serif and Sans and their license. Use the same typography
  in chat, settings, and calls.
- Select the earpiece before beginning call speech and allow an explicit
  speaker toggle. Release audio focus and route selection when closing the call.
  [Android communication routing](https://developer.android.com/reference/android/media/AudioManager#setCommunicationDevice(android.media.AudioDeviceInfo))

## Test

- Twelve Android unit tests passed, including WebSocket check, token rejection,
  and prompt admission regressions. Debug and release lint reported zero errors.
- In an isolated preview on the Realme 8, a TLS fixture delayed its response by
  22 seconds. The animated loader appeared after sending, changed its message
  during the wait, and cleared when the reply arrived. Gateway logs helped catch
  and correct the initial HTTPS check URL. The strict fixture returned success
  and unauthorized responses on the canonical path, and the pill showed
  Connected and Token rejected respectively. Android confirmed the secure
  window flag while the saved token dialog was open.
- On the Realme 8, Android reported playback on the earpiece before the speaker
  toggle and on the speaker afterward. The same speech track stayed active
  during the switch. Android reported releasing the route and audio focus on
  hangup. The visual check used the local call demo.
- Checked all three font files in the local debug and release APKs against
  the bundled source files. No production Hermes credentials were used.

[Delayed reply loader](hermes-reply-loader-realme.png) ·
[Incoming call](ada-incoming-call-refresh-realme.png) ·
[Speaker active](ada-call-speaker-realme.png)

## Ship

Built the local debug APK and unsigned release APK. GitHub publication is
pending. Codex used GPT-6 for repository inspection, editing, Gradle checks, and
ADB verification. The exact model variant and reasoning effort were unavailable.

Signed the local release with the existing Ada release key and installed it
in place on the Realme 8 after matching the installed signing certificate.
Saved the project’s Hermes settings on the phone. Ada showed **Check failed**.
A read-only check from the workspace reached the WebSocket upgrade, then
timed out waiting for the gateway’s runtime response.
