# Firebase physical-device check · 2026-12-03

- Built the Firebase-configured debug APK and installed it over USB on a Realme
  8 running Android 13. Confirmed Android granted Ada notification permission.
- Enrolled the device in Edith’s sender without displaying its registration
  token. Restricted the sender credential to mode 600 and verified Firebase
  accepted a validation-only request.
- Invoked the sender directly on Edith once with Ada open and once with Android
  Settings in front. Firebase accepted both requests and Android displayed two
  Ada alerts with the text “You have an update from Hermicha.”
- Tapped an alert and confirmed Ada opened. Invoking the sender through a
  Hermicha conversation was outside this device check.
- Codex used gpt-6.2-sol for the build, USB install, SSH sender verification and
  T3 device interaction. Reasoning effort was unavailable.
