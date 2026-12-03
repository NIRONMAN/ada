# Animated action suggestions · 2026-12-03

- The composer’s disabled dropdown made action suggestions hard to scan. Replaced it with wrapping, informational pills and a single “Coming soon” label. The plus rotates into a close icon. Pills fade, rise, and scale in sequence, then fade and settle in reverse order. Android Back closes the panel, and opening it from the composer clears keyboard focus.
- Interaction flow · Tap plus → pills appear in sequence → tap close or Android Back → pills disappear in reverse order.
- Built the standard debug APK. All seven unit tests passed, lint reported zero errors and 14 warnings, and `git diff --check` passed.
- Installed the standard `dev.ada.mobile` APK as an in-place update over USB on a Realme 8 running Android 13. Verified toggle open, toggle close, and Android Back. Reviewed successive recording frames to confirm the entrance and exit ordering. No live requests were sent. [Expanded panel](ada-action-pills-realme.png) · [Motion recording](ada-action-pills-realme.mp4).
- Codex capabilities used include code navigation, editing, Gradle, ADB, and frame inspection. The model family was GPT-6. The exact variant and reasoning effort were unavailable.
