# Hermes scheduled calls and notification enrollment · 2026-12-04

## Explain

The chat embedded the full notification settings card for the lifetime of the request, including after registration. The deployed skill described immediate push calls. A relative call request reached the model without a dedicated scheduling tool and could spend the requested interval waiting in the turn.

## Diagram

```mermaid
flowchart LR
    A[Request a timed Ada call] --> B{Phone ready?}
    B -->|Needs permission| C[Show enrollment and keep the draft]
    C --> D[Close the card after registration]
    B -->|Ready| E[Hermes calls send_ada_call]
    E --> F[Return the scheduled job ID]
    E --> G[One-shot sender on Edith]
    G --> H[Firebase call notification at the deadline]
```

## Fix and review

- Show the Android enrollment control for direct requests and for call requests that need permission. Keep call drafts available for explicit retry. Respect the separate incoming-call opt-in, and keep ongoing notification controls in Settings.
- Register a Hermes tool for immediate and timed Ada call notifications. The one-shot sender waits in a separate process because Edith has no systemd user scheduler. The job stores no spoken text in command arguments or logs and checks that the enrolled installation still matches at dispatch.
- Reviewed permission denial, existing enrollment, model-facing scheduling instructions, malformed delay and message inputs, and the replacement-phone path. A host shutdown can interrupt an undispatched job.

## Test

- All 18 Android unit tests and 5 isolated server tests passed. Debug and release builds and lint passed. APK signature verification passed.
- An Android emulator build with disposable TLS and enrollment fixtures displayed the Enable notifications card on the first call request, dismissed it after Android permission and fixture registration, and retained the draft. The next explicit send after enabling calls reached the gateway with the Hermes scheduling instructions. [Enrollment prompt](2026-12-04-emulator-call-enrollment.png) · [Card closed](2026-12-04-emulator-call-enrollment-complete.png)
- A separate test on Edith submitted a 30-second job using disposable registration data and a Firebase fixture. It confirmed the scheduled result before dispatch, checked that dispatch took at least 30 seconds, and captured the expected call priority and synthetic spoken message. The test completed in 30.3 seconds.

## Ship

Installed plugin 0.2.0, the sender, and the skill on Edith. Hermes acknowledged a live plugin reload. Built a signed Android APK with the existing release key. Physical phone delivery for the new timed path remains unverified. Codex used GPT-6 for repository inspection, editing, Gradle, ADB, and targeted SSH verification. The exact model variant and reasoning effort were unavailable.
