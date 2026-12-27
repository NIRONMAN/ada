# Generic Hermes phone relay · 2026-12-27

- **Explain and diagram.** Updated Ada advertises its catalog for the current turn → Hermes calls the fixed `ada_phone_call` dispatcher → Edith checks the advertised tool name, session, turn, and call ID → Ada validates and executes the tool → the result returns to the Hermes turn. Existing clients can still use the original tool names.
- **Test.** Android unit tests, debug lint and debug assembly passed. Four Hermes relay tests passed, covering legacy behavior, a previously unknown tool, malformed arguments, session isolation, and repeat calls. A live GPT-5.6 Luna session with low reasoning on Edith invoked the synthetic `fixture_echo_value` tool and returned a marker supplied by the fixture through the result RPC. That tool exists only in the fixture's advertised catalog.
- **Review and release.** Backed up the Edith plugin, installed the generic relay, and hot-reloaded Hermes plugins. The live check used a WebSocket fixture. The updated Android debug build was built locally. OpenClaw keeps its existing per-tool registration.

Codex GPT-6.2 Sol with low reasoning effort was used for inspection, implementation, Gradle, relay tests, and live WebSocket verification.
