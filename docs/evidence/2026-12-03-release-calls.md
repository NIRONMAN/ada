# Firebase release and Ada calls · 2026-12-03

## Explain

GitHub Actions shipped a debug APK without the ignored Firebase file. Ada
therefore could not initialize Firebase or enroll the installed phone. The
demo also needed a full-screen call and speech playback after answering.

## Diagram

```mermaid
flowchart TD
    A[Hermes on Edith] --> B[Firebase delivery]
    B --> C{Priority}
    C -->|Notification| D[Android update]
    C -->|Escalate| E[Android update and ten-minute work]
    C -->|Call| F[Ada incoming call]
    E -->|Update still in the tray and calls allowed| F
    E -->|Opened or dismissed| G[Finish without a call]
    H[Call me in Ada chat] --> F
    F -->|Answer| I[Android offline text-to-speech]
```

## Fix and review

- Configure Firebase for GitHub builds that publish. Sign with a persistent
  release key. Keep earlier GitHub releases available during the transition.
- Make incoming calls opt-in. The lock screen shows a generic call prompt.
  Unlocking and answering reveals the body and starts speech. Background
  notification clicks use immutable, per-alert pending intents.
- Use WorkManager for the ten-minute delay. The worker checks the original
  Android notification before it rings and skips stale alerts. Work stores
  only the alert ID. Android battery restrictions can delay the work.
- Keep default Firebase notification delivery compatible with older APKs.

## Test

- Local unit tests, debug and release lint, and release assembly passed.
- Installed a locally signed release APK on the connected Realme 8, Android 13.
  The user approved replacing the previous debug build. No Mi 8 was listed by ADB.
- The local chat command opened the call screen with no Hermes connection.
  Android's speech engine reported completion after answering with a fixture
  message. A separate Firebase call woke the Realme to the incoming call
  screen with Ada in the background.
- A live Ada chat request invoked the deployed Hermes skill. The Realme woke
  from lock, displayed the incoming call, and reported completing playback of
  the requested text after answering.
- Codex used GPT-6 for repository review, edits, Gradle builds, SSH sender
  tests, and USB verification. Exact model variant and reasoning effort were
  unavailable.

[Firebase incoming call on the Realme 8](ada-firebase-call-realme.png)
[Android speech completion on the Realme 8](ada-call-playback-realme.png)
