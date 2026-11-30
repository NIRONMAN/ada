# Physical phone and Hermes verification attempt · 2026-11-30

## Understand and plan

Acceptance for this check was an authenticated text reply from the deployed Hermes gateway rendered by Ada on a physical Android phone. The test message would be synthetic. The checked build is based on `8da288a`.

Codex used `gpt-6.2-sol` at medium reasoning effort for T3 environment discovery, Android device diagnostics, build verification, and evidence capture.

## Set up, test, and debug

- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` passed with the build and test outputs up to date.
- Linux identified the Motorola Edge 50 Pro over USB. ADB's native backend dropped the transport with a timeout. A separate libusb probe detected the phone, and restarting the main ADB server with libusb let T3 identify it as a physical Android 16 device.
- The transport dropped before the first APK install. After reconnecting, a non-streaming retry failed with `failed to read stat response` during file transfer. The install and app launch could not be confirmed.
- The local T3 server reported no linked environments. The encrypted desktop connection catalog does not expose the Edith connection to this session. The private connection-details request timed out before an endpoint or credential was supplied.

## Review and ship status

The debug APK is available for the next attempt. Physical execution and authenticated Hermes chat remain unverified. No app code, device configuration, or gateway configuration was changed.
