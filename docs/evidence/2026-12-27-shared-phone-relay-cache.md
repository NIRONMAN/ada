# Shared phone tool relay and catalog cache · 2026-12-27

- **Explain and diagram.** Ada sends its catalog ID to Hermes or OpenClaw → a cache miss prompts Ada to retry with its current catalog → the model looks up the chosen tool through the generic dispatcher → Ada validates and executes the request → the device result returns to the same turn. The cache is in memory, limited to 128 catalogs, and expires after 15 minutes of inactivity. [Feature flow](../feature-flows.md)
- **Test.** All 80 Android unit tests, debug lint, debug assembly, and nine relay tests passed. Tests exercised catalog misses and hits, session and connection isolation, generic dispatch of an unknown tool, schema lookup without execution, and replay prevention.
- **Redmi 4X.** Hermes on Edith and an isolated OpenClaw gateway each used GPT-5.6 Luna with low reasoning. Each backend’s transcript showed schema lookup and confirmed Android execution on two consecutive turns. The Redmi LED driver independently measured 0 → 100 → 0 in both cases. Removed the test install and USB port forwarding afterward. [Hermes](ada-relay-cache/hermes-cached.png) · [OpenClaw](ada-relay-cache/openclaw-cached.png)
- **Review.** Ada stays authoritative for schemas, validation, and execution. Gateways cache definitions and use a turn-scoped allowlist. Legacy clients retain their original tool names. A future user-tool editor still needs its own execution and authorization model.

Codex GPT-6.2 Sol with low reasoning effort was used for implementation, Gradle, relay tests, and USB verification.
