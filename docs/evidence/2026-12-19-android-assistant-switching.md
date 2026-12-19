# Switching between Hermes and OpenClaw in Ada

Ada now lets a user keep both connections on one device and switch directly from chat or Settings. The work used an isolated Git worktree because the main checkout had concurrent changes.

- Reused the HTTP chat adapter for OpenClaw's authenticated Chat Completions endpoint. Kept the existing Hermes Gateway path and its credential and history storage. OpenClaw has separate credentials and local chat history. Android permits cleartext only to the phone's loopback address.
- Codex GPT-6.2 Sol at low reasoning effort handled code navigation, implementation, Gradle checks, and physical verification. The regression test covers separate credentials, drafts, and restored selection, plus rejection of non-loopback HTTP.
- Gradle passed 64 unit tests, debug lint, and debug assembly. Lint identified a missing explicit subdomain attribute in the network policy, which was corrected before the successful rerun.
- The USB-connected Redmi 4X ran Ada OpenClaw Test alongside the installed release. The release and debug signing certificates differ, so no existing release app data was migrated. Only the isolated package's onboarding flag was seeded for this check.
- The phone displayed distinct live OpenClaw and Hermes replies to synthetic prompts. Switching in both directions restored the corresponding saved chat without showing the other assistant's test message.

[OpenClaw reply](ada-openclaw-phone.png) · [Hermes reply](ada-hermes-switch-phone.png)

After updating the side-by-side APK, a force-stop and cold launch restored OpenClaw and its previous transcript. The original release remained installed.
