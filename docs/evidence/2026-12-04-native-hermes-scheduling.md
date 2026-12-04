# Persistent Hermes scheduling · 2026-12-04

## Explain

The first Ada call scheduler ran a background process for each delay. The user asked Hermes to own timed work through its persistent scheduler, including future and recurring requests.

## Diagram

```mermaid
flowchart LR
    A[Ada sends the timed request to Hermes] --> B[Hermes stores a cron job]
    B --> C[Scheduler loads the due job]
    C --> D[Run the requested task or dispatch the Ada call]
```

## Fix and review

- Ada directs future or recurring work to Hermes cron. For a call with known content, the Ada tool creates a native Hermes script job. For a timed task that must gather fresh results, Hermes can run the task at the due time and invoke the immediate Ada sender afterward.
- Relative delays become UTC timestamps. Absolute and recurring expressions use the Hermes schedule parser. One-shot calls have a stable delivery ID across dispatcher retries, and the sender verifies the original installation before dispatch.
- Edith’s built-in scheduler polls once per minute. A job is eligible at the requested time and dispatch follows the scheduler cadence and catch-up rules.

## Test

- Eighteen Android unit tests and six server tests passed. Debug and release lint, release assembly, and release signature verification passed.
- Hermes on Edith persisted a 30-second one-shot job and a recurring job in an isolated profile. A fresh process read both jobs from the scheduler store before dispatch. After the one-shot became due, a separate native scheduler tick dispatched exactly one call to the Firebase fixture. A second tick did not resend it.

## Ship

Installed Ada plugin 0.3.0 and its cron dispatcher on Edith, reloaded the running gateway, and built a signed Android APK. Codex used GPT-6 for repository inspection, editing, Gradle and isolated SSH checks. The exact model variant and reasoning effort were unavailable.
