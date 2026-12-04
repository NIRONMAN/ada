# Ada dark mode · 2026-12-04

## Explain and plan

Ada used a fixed light palette for chat and Settings. People can now follow Android’s appearance or choose Light or Dark in Settings. The choice needs to apply in place and survive a relaunch.

```mermaid
flowchart LR
    A[Appearance choice] --> B[Local preference]
    B --> C[Resolve against Android night mode]
    C --> D[Compose palette and system-bar icons]
```

## Build and review

Added a plum dark palette and an accessible single-choice control. The connection badge uses the active palette. The call screen uses light system-bar icons with its existing dark background. The reviewed light and dark text pairs for backgrounds, surfaces, primary controls, and connection badges exceeded 4.5:1 contrast.

## Test and ship

- All 12 unit tests passed, Android debug lint reported zero errors, and Gradle built the debug APK.
- On an Android 13 emulator with an isolated test package, confirmed System follows both Android appearances, Dark applies in chat and Settings and survives a process relaunch, and Light overrides Android’s dark mode. Confirmed the call demo shows light system-bar icons while Android is in Light mode. [Chat and Settings screenshots](2026-12-04-ada-dark-mode.png)
- The debug APK is available locally at `app/build/outputs/apk/debug/app-debug.apk`. No release or pull request was submitted in this session.
- Codex used GPT-6 for Compose implementation, Gradle checks, review, and ADB verification. The exact model variant and reasoning effort were unavailable.
