# Ada project instructions

## Project

Ada is a native Android client for personal AI assistants. Hermes is the first integration. Ada will let people choose a connected assistant for a conversation and use text or voice to request phone actions. A second real assistant integration should demonstrate that the same Android action flow works across backends.

Treat the user's control, privacy, and trust as core product requirements. Phone actions must be understandable, permission-aware, and clear about whether they succeeded. Never claim an action happened unless the implementation or device confirms it. Prefer explicit confirmation for consequential, privacy-sensitive, or hard-to-reverse actions; keep harmless actions fast.

## Technical direction

- Build the Android app in Kotlin with Jetpack Compose, ViewModel, and coroutines. Start with one Gradle app module.
- Use a small assistant adapter interface. Verify that Hermes can send a structured phone action request and receive the result before settling the adapter contract.
- Follow the [Ada feature flows](docs/feature-flows.md) for assistant-driven phone actions. Send the user message and structured Ada tool definitions to the selected assistant. The assistant selects the tool, Ada validates and executes the call on Android, and Ada returns the device result to the same assistant turn. Update the feature flow documentation whenever a feature is added or its behavior changes.
- Keep phone action execution in Ada. Validate typed requests against supported actions, check device capabilities and permissions, and return the outcome for each action. Use request IDs to prevent duplicate execution on retries.
- First milestone: turn on the flashlight from a Hermes text conversation and report the outcome confirmed by Android on a physical phone. Verify the unavailable flashlight path as well.
- Add push-to-talk with a visible, editable transcript, then a timer handoff to Android Clock. Report the handoff unless Ada can verify that the timer started. Demonstrate the same action flow with a second assistant before expanding the action catalog.

## Competition objective

Build and document a polished, working solo project over the one-month challenge. Keep the final entry ready to include:

- A public GitHub repository with meaningful commit history and this `AGENTS.md`.
- A Codex Evidence Pack showing the lifecycle stages and models used.
- A live URL or runnable release.

Optimize for the published judging weights: Lifecycle Coverage and Depth (30), Codex Capability Use and Fit (25), Model and Reasoning-Effort Discipline (20), Working Result and Engineering Craft (15), and Problem Worth Solving and Originality (10). Do not sacrifice a reliable core experience just to add more features.

## Working workflow: eight lifecycle stages

Use this sequence for each substantial feature and for the project as a whole. Keep lightweight evidence as work happens so the final Evidence Pack reflects actual decisions and tools, not reconstructed claims.

1. **Understand** — Start read-only. Read the relevant code, docs, tests, and issue details before editing. State the user problem, current behavior, constraints, and acceptance criteria.
2. **Plan** — Choose the smallest safe change. Identify the module(s) in scope, risks, and how behavior will be checked.
3. **Set up** — Prepare the working context and safe test setup. Never run tests against the real data file; use fixtures, temporary copies, or isolated test data.
4. **Build** — Make only the change needed for the ticket, limited to its relevant module(s). Avoid unrelated cleanup and new dependencies unless necessary.
5. **Test** — Pin today's behavior with tests before changing it when practical, then run relevant tests after the fix. Codex's own checks are not enough: verify outcomes independently and report what was actually checked.
6. **Debug** — Reproduce the reported issue, use evidence to find its cause, and keep the fix as small as possible. Do not mask failures or silently change adjacent behavior.
7. **Review** — Inspect the complete diff before opening a pull request. Check scope, tests, safety, accessibility, and error handling; correct issues found.
8. **Ship** — Prepare a clear runnable release or deployment, keep instructions current, and capture evidence of the shipped result.

Use the workshop flow for checkpoints: **Explain → Diagram → Test → Fix → Pull request**. Capture the five checkpoint outcomes and screenshots in the Evidence Pack; leave with a PR link when work is submitted through a pull request.

## Evidence and model discipline

- Use only Codex and OpenAI GPT models for project work, including research, implementation, review, and delegated work. Check the executing provider and model before starting or resuming a thread. If usage is exhausted, preserve the work and wait for an approved model.
- Verify the origin of incoming patches before integration. A change authored by an unapproved model needs replacement from the requirements or restoration from a verified Codex checkpoint. Retain the actual model trail in evidence. Git author names alone do not establish model provenance.
- Maintain an evidence trail in the repository (recommended location: `docs/evidence/`) with dated notes for meaningful work: problem and plan, implementation summary, checks, review findings, and release status.
- Record the Codex capability used where relevant (for example, code navigation, editing, terminal, or review), the model, and reasoning effort for significant sessions. Record only what is known; never invent tool/model usage after the fact.
- Use the least costly model and reasoning effort that can do the task well. Increase effort for ambiguous architecture, security/privacy boundaries, difficult debugging, or consequential decisions; use simpler settings for routine edits. Note why a more capable setting was needed when it materially affects the work.
- Keep evidence concise and useful to a judge: link each claim to a commit, artifact, check output, screenshot, or release where possible. Do not include credentials, tokens, private user content, or unnecessary personal data.
- Make commits small and coherent, with messages that explain the change. Preserve meaningful history; do not squash away the work trail needed for judging.

## Engineering expectations

- Before interacting with a physical Android phone connected over authorized USB debugging, wake the display if it is asleep and dismiss a swipe-only lock screen so the session can proceed automatically. On a USB phone, target its specific ADB serial with `adb -s <serial> shell input keyevent KEYCODE_WAKEUP` and `adb -s <serial> shell wm dismiss-keyguard`. Verify wakefulness with `dumpsys power` and lock-screen state with `dumpsys window policy`. If Android requires a PIN, pattern, password, or biometric, ask the user to unlock the phone. Use the device panel controls for emulators and simulators.

- First inspect the existing project structure and conventions. Do not assume a framework, platform, or command until the repository establishes it.
- Keep the core interaction legible: user request → Ada's interpretation → any needed confirmation → phone action → truthful result or actionable failure.
- Handle denied permissions, unavailable hardware, malformed requests, timeouts, and action failures gracefully. Never silently substitute a different action.
- For fixes, follow the workshop's safe-fix rules: read before touching code; pin current behavior with tests; change only ticket-related modules; make the smallest fix that works; never test against real data; and review the diff before opening a pull request.
- Keep secrets out of source control. Treat voice recordings and conversation content as sensitive; collect and retain only what the feature needs, and explain relevant behavior in the product.
- For physical-device Hermes testing, read `HERMES_ENDPOINT` and `HERMES_TOKEN` from the ignored local `.env` when available. Enter them at runtime in Ada’s Settings tab when the endpoint supports Ada’s chat protocol. Keep the file owner-readable only. Never include test credentials or deployment URLs in commits, logs, screenshots, evidence, or APKs.
- Prefer accessible controls, clear status feedback, and a usable experience on a real phone. Avoid adding dependencies or abstractions without a concrete benefit.
- Do not mark work complete based only on code changes. Summarize what changed, what was checked, and any known limitations.

