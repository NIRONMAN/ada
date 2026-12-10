# Ada native UI redesign · 2026-12-11

## Understand and plan

Ada’s welcome, Settings, Goals, and onboarding screens had different heading and control styles. The redesign gives each screen a clear first action and uses a shared type scale, surface palette, and button styles in light and dark mode. Acceptance criteria covered permission onboarding, navigation, theme switching, the chat draft, and local goal controls on the Pixel 5 emulator.

The design-taste-frontend skill informed the aligned edges, concise copy, shared visual system, and short welcome transition. Ada uses native Jetpack Compose, so the visual review used the Android emulator and its accessibility snapshots.

```mermaid
flowchart LR
    A[Permission setup] --> B[Chat welcome]
    B -->|Set up Hermes| C[Connection settings]
    B -->|Action suggestion| D[Editable chat draft]
    B --> E[Navigation drawer]
    E --> F[Local goals]
    E --> C
```

## Build and review

- Carried the existing Ada mark into the welcome, onboarding, and drawer. Used warm light and dark surfaces with terracotta controls, serif headings, and readable sans-serif labels.
- Applied shared cards and status indicators to Android permissions and Hermes connection states. Grouped Goals controls by task and kept the public update entry at the top of Settings.
- The first emulator pass found that floating suggestions obscured the welcome text. The welcome now recedes while suggestions are open. Selecting a suggestion still fills the draft for the user to review.
- Reviewed the full diff for scope, touch targets, scroll behavior, status semantics, and permission and connection callbacks.

## Verification

- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` passed. All 56 tests passed with zero skipped. Android lint reported no errors.
- Pixel 5 API 33, using T3 Device and its bound `agent-device` command. Built the same Compose source as the debug APK in a temporary checkout with a separate package suffix and app label. The fixture used fresh app storage, empty Hermes credentials, and no Firebase configuration. Ada’s background update check read public release metadata. The update action was left untouched.
- Confirmed Continue was disabled until notifications and Usage Access were granted to the fixture. Opened connection Settings from the chat CTA, switched to Dark in Ada, and navigated to Goals through the drawer. Saved the default goals, logged one synthetic application, and verified Undo check-in returned to its disabled state after undoing it.
- Visual evidence shows the permission setup, light chat welcome, floating suggestions, dark Settings, drawer, and Goals. [Pixel 5 screenshots](2026-12-11-ada-native-ui-pixel5.png)
- This smoke test covered the unconnected UI and the API 33 permission path. Live Hermes, Firebase delivery, Android 14+ full-screen permission onboarding, and real phone actions were outside the test.

## Ship and session record

Codex in T3 Code used GPT-6.2-sol with medium reasoning effort to resume the interrupted UI work, inspect and edit Kotlin, run Gradle, drive the emulator, and review the staged changes. The verified design and evidence are in a local branch commit for integration.
