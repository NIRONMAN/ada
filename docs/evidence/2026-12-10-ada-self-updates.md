# Ada self-updates · December 10, 2026

## Explain and diagram

The existing GitHub releases all used Android build 2. Users had to download `Ada.apk` in a browser. The updater needed a higher Android build number per publication, an explicit update tap, Android’s confirmation when required, and a way to reopen Ada after replacement.

```mermaid
flowchart LR
    Release[Signed GitHub release] --> Check[Manual or background check]
    Check --> Tap[Update tap]
    Tap --> Permission[Android install-source permission]
    Permission --> Verify[Download and verify APK]
    Verify --> Installer[Android PackageInstaller]
    Installer -->|Approval required| Confirm[Android confirmation]
    Confirm --> Replace[Package replacement]
    Installer -->|Eligible self-update| Replace
    Replace --> Open[Open Ada notification]
```

## Build, test, and fix

- The release workflow reads the latest build number from its tag and extracts the new number from the signed APK before publishing. Existing package and signing configuration are reused. A simulated workflow published the first versioned build, skipped a release-only rerun, published a rebuilt rerun with a higher number, and skipped an obsolete main commit.
- Gradle passed debug unit tests, lint, and assembly, plus release lint and unsigned assembly. All 35 unit tests passed. The version and release-origin tests cover the legacy tag, equal and older builds, malformed metadata, and off-origin redirects. The workflow’s APK inspection command reported build 3 from the local release artifact.
- T3 Device and Android package-manager inspection verified a Pixel 5 emulator on Android 13. The isolated app used an alternate package, local release metadata and APKs, and fixture signing keys. Onboarding completion was seeded in the fixture. Production chat, credentials, and signing secrets were outside the test.
- Starting on build 3, the first periodic check surfaced the [Update notification](2026-12-10-ada-update-available.png). The notification action led to Android’s per-source setting. After the setting was enabled, Ada rejected an APK signed with a different key and Android still reported build 3.
- After a manual check and retry, Android presented the [confirmation prompt](2026-12-10-ada-update-confirmation.png) for a fixture configured to require approval. Android reported build 4 after confirmation. Next, a manual check found build 5 and its notification action installed it in the background without an additional prompt. The launcher stayed foreground until the [Open Ada action](2026-12-10-ada-update-installed.png) was used. Android reported build 5, and Ada preserved the Dark appearance preference through both replacements. [Reopened Settings](2026-12-10-ada-update-reopened.png)
- AndroidX lint flagged the activity result API as requiring a newer Fragment library. The updater uses a fragment-free `ComponentActivity`, so the final change uses a local suppression and adds no dependency. T3’s tap reporting flagged some expected transitions to Android Settings or the launcher. Screenshots and package-manager state confirmed which actions took effect.

## Review and release status

Reviewed the release guard, exact package and current signer checks, duplicate tap handling, Android install results, and reopen behavior. The Android 13 fixture exercised both platform install paths. Live signing and publication, physical-device installation, and OEM-specific confirmation behavior remain unverified. Existing users must install the first updater-enabled signed APK manually. The change is in the checkout, with no pull request or release published.

Codex used GPT-6.2 Sol with medium reasoning effort for repository navigation and edits, terminal and Gradle verification, and T3 Device verification.
