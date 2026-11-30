# Android CI/CD

Ada needed an installable APK for each successful change on `main` and a single release download. Pull requests targeting `main` now run the same Android checks. GitHub Actions cancels superseded runs on `main` and within each pull request.

The [workflow](../../.github/workflows/android.yml) reuses the Android build, unit-test, and lint tasks, then checks the APK signature. A separate job with write access checks the head of `main` before uploading and again before publishing. The job publishes the draft with the APK attached before removing older release records. The [README](../../README.md#download-the-apk) links to the rolling download and documents debug signing and release retention.

Codex used repository navigation, editing, terminal checks, and diff review with GPT-6.2 Sol at medium reasoning effort. Local Gradle checks ran again with Corretto 21, Android SDK 35, and Build Tools 34.0.0. All 51 tasks completed, and `apksigner verify` passed. Actionlint passed. An isolated shell exercise with a stub GitHub CLI covered successful publication and pruning, stale commits before and after upload, upload failure, and publication failure.

The repository had zero release entries at review time. The workflow is prepared locally. A GitHub-hosted run, actual cancellation, and releases API mutations still need live verification after the workflow reaches `main`.
