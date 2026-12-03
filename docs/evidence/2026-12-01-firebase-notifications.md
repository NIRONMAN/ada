# Firebase notifications · 2026-12-01

## Understand and plan

Ada needs to display a push sent by Hermicha on Edith while the app is open or
in the background. Use FCM notification payloads, Android's notification
permission and channel, and a manually enrolled phone for the first rollout.
The sender reports Firebase acceptance. Device display is a separate check.

## Build, test, and debug

- Added a Firebase receiver and notification controls to Ada Settings. Firebase
  registration starts when the user requests the token. Google Services applies
  when the ignored Android configuration file is present.
- Installed the single-phone sender and its Hermes skill on Edith over SSH.
  Edith's Python lacked ensurepip. The installer uses system pip to install into
  an isolated virtual environment.
- Ran `testDebugUnitTest assembleDebug` successfully without Firebase config.
  In a temporary project with synthetic config, Google Services processed the
  package and the debug APK built successfully.
- On Edith, verified the missing-configuration error and inspected the actual
  Firebase SDK message built by the sender with a fixture token and mocked
  transport. The dry-run flag, generic notification body, and channel matched.
- Codex used gpt-6.2-sol for documentation lookup, code navigation, editing,
  terminal builds, and SSH deployment. Reasoning effort was unavailable.

## Review and rollout

The Android receiver displays alerts, and the Edith sender uses generic text.
Provisioning the Firebase Android config, server credential, and registration
token is pending. Verify the notification with Ada open and backgrounded, with
permission denied, and by tapping the alert on a physical phone. Hermicha's
live invocation is pending the same setup. See the README for the steps.
