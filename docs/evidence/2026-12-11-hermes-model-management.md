# Hermes model management · 2026-12-11

## Problem and approach

Settings needs to show the Hermes catalog, distinguish the profile default from the current chat model, and test a selection inline. Chat needs to explain provider failures and recover without submitting the admitted message twice.

Read-only review of the installed Hermes source identified the canonical owner protocol. Model inventory comes from `model.options`, the profile default uses the authenticated model-assignment REST route, and a chat change uses `session.mutate` with the revision and generation from `session.resume`. Hermes exposes rate, billing, and availability errors through `message.complete.error_surface`. It also emits a fallback status when its own recovery runs inside the original turn.

## Build and review

Ada's Settings picker shows each model and provider returned by Hermes along with the catalog's authentication and availability signals. The Test button sends a fixed synthetic prompt in a hidden, tool-free safe-mode session. Ada checks the responding provider and model and requests removal of the probe session. Default and chat changes reflect confirmed gateway responses and honor confirmation requests.

On a recognized terminal model failure, Ada shows the failed model and reason while it tries up to three listed alternatives. A verified candidate and a confirmed mutation are required before Ada reports a switch. A terminal turn may have executed tools before failing, so Ada restores the draft for the user to review and send. It only shows notices from Hermes' own fallback when they match the admitted turn.

## Verification and release

Focused model and gateway checks and the complete Android unit suite use synthetic TLS WebSocket and REST fixtures. Coverage includes catalog status, Settings test success and provider failures, default and chat model confirmation, rate-limit and model-unavailable recovery, a substituted probe route, and no verified replacement. The checkout's diff was reviewed for scope, consent, credential handling, and replay behavior.

- Focused Gradle unit run for `HermesGatewayAssistantTest` and `HermesModelsTest` passed. The final full run included 35 cases in those suites.
- `./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` passed. All 63 JVM tests passed. Lint reported zero errors and 19 warnings. The debug APK assembled successfully.
- `git diff --check` passed.

The worktree retains the local commit and debug build for integration. Device and live-provider verification were outside this session. A profile-defined route that needs settings unavailable in safe mode can remain selectable while its probe cannot verify it. An interrupted probe can remain hidden if Hermes cannot accept its removal.

Codex session used GPT-6.2-sol with medium reasoning for source navigation, Kotlin and Compose edits, terminal builds, tests, and diff review.
