# Ada submission readiness · 25 December 2026

**Verdict:** Ada has a public repository and a signed Android release. The entry package is incomplete, the original phone-action milestones are outstanding, and the exact deadline and submission receipt are unverified.

## Deadline and submission

GeeksforGeeks sets the contest deadline at one month from the participant’s workshop date. Ada’s first commits are dated 28 November 2026. If the workshop was also on 28 November, the implied deadline is 28 December 2026. The commit date does not establish attendance. The connected Gmail search did not surface a matching workshop invitation or submission receipt. The official page links to a Google Form, whose acceptance status could not be verified. [Official rules and judging](https://www.geeksforgeeks.org/build-with-codex-access-code) · [Organizer submission form](https://docs.google.com/forms/d/e/1FAIpQLScmhNGybHj5MBDIqfYy_u_bZWBR7xec9_VbiInaSVbRYESVjg/viewform)

## Repository and release

- Local `main` matches `origin/main` at `f1d2981`. After fetching, GitHub lists two branch heads. Both historical pull requests are merged and there is no open pull request. [Public repository](https://github.com/NIRONMAN/ada) · [Pull requests](https://github.com/NIRONMAN/ada/pulls?q=is%3Apr)
- The clean persona worktree is at `9a75243`, one commit ahead of and one behind `main`. The pushed commit adds selectable personas with scoped chats and prompts. That commit is unmerged and excluded from the current APK. [Branch comparison](https://github.com/NIRONMAN/ada/compare/main...niro/add-personas-and-avatar-selector)
- The main worktree already had tracked edits to `AGENTS.md` and the independent audit, plus an untracked OpenClaw evidence note and two attachment images. Those changes are outside the published release. No stashes were listed. This audit made no branch changes.
- Android CI passed the test, lint, build, signing, verification and publication steps for `f1d2981`. GitHub lists the uploaded signed v15 APK. The published APK was not reinstalled during this audit. [CI run](https://github.com/NIRONMAN/ada/actions/runs/50506145965) · [v15 release](https://github.com/NIRONMAN/ada/releases/tag/ada-ci-50506145965-1-v15)

## Product and judging

| Criterion | Weight | Current evidence and gap |
| --- | ---: | --- |
| Lifecycle Coverage and Depth | 30 | Dated notes cover planning, implementation, regression, review and release. A single Evidence Pack mapping artifacts to all eight organizer stages is still needed. The organizer includes Automate, which can cite the Android CI/CD workflow. |
| Codex Capability Use and Fit | 25 | Repository navigation, edits, terminal testing, device verification and reviews show concrete use. The pack should link the strongest examples to outcomes. |
| Model and Reasoning-Effort Discipline | 20 | Significant sessions record model and effort, and the provenance rebuild has its own note. The submission still needs a concise model trail supported by those notes. |
| Working Result and Engineering Craft | 15 | Signed release, passing CI, live Hermes and OpenClaw chat, and isolated device checks. The flashlight and Clock suggestions populate an editable draft. Android torch execution, Clock handoff and shared backend action execution are missing. Successful editable voice transcription was not verified in the cited regression. |
| Problem Worth Solving and Originality | 10 | Ada gives people one Android client for their own assistants, with separate conversation histories and consent before sharing app usage. The intended device-confirmed assistant action flow remains incomplete. |

Physical evidence confirms live replies from both assistants and restoration of their separate chats. The isolated device regression also exercised onboarding and local call presentation. Existing screenshots and a feature clip support the Evidence Pack. A submission walkthrough for the current release was not found in the published tree. [Assistant switching](2026-12-19-android-assistant-switching.md) · [Physical regression](2026-12-19-edith-regression.md) · [Provenance rebuild](2026-12-11-codex-provenance-rebuild.md)

## What remains

Confirm the workshop date and check for a submission receipt. Assemble the Evidence Pack and a short walkthrough around the release that will be submitted. Decide whether the persona branch belongs in that release. If submitting v15 within the deadline, describe the demonstrated work as Android chat with two assistant backends, with the flashlight and Clock actions listed as incomplete. If claiming the original action milestone, first implement and verify the round trip on a physical device.

Audit performed with Codex GPT-6.2 Sol at low reasoning effort using Git, GitHub CLI, the organizer’s published rules and a connected Gmail search.

## Integration follow-up · 25 December 2026

Merged the persona worktree at `9a75243` into local `main` in `e9b9729`. The persona evidence records the source commit’s Codex provenance and the earlier isolated emulator check. No fetched branch remained outside the merged history. Kept two raw chat screenshots outside the public commit because they display live conversation content.

On the merged code, Gradle passed all 68 Android JVM tests, debug lint and APK assembly. The isolated Python server suite passed all 12 tests. No fresh physical-device test was run in this pass. Used Codex GPT-6.2 Sol at low reasoning effort for Git integration, diff review and terminal verification. [Persona evidence](2026-12-19-ada-personas.md)
