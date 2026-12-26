# OpenClaw production check on Redmi 4X

The goal was to verify the WebSocket adapter against Ada’s production OpenClaw Gateway on the physical Android phone before integrating the code into `main`. Codex used GPT-6.2 Sol at medium reasoning effort for Git integration, Gradle checks, USB debugging, and an independent read of the Gateway’s test transcript.

- The integration checkout fast-forwarded from the fetched `main` to the feature commit. Its 76 unit tests, debug lint, and APK assembly passed.
- The Redmi 4X ran Android 13. A side-by-side build used a different package ID and label so it could run alongside the release-signed Ada installation. The production URL and token were entered at runtime from the private credential file.
- The public production Gateway reached the signed WebSocket pairing step. Ada displayed the pairing request. The Gateway approved that specific Android operator for read and write.
- Two synthetic messages completed in the same server session. Ada displayed the first exact reply, a Gateway-reported `tool_search` result for the second turn, and the second reply. The **Server** tab reopened both turns as a read-only transcript. A separate Gateway read confirmed the first response and the completed server session. [Chat and tool event](2026-12-26-openclaw-redmi-production.png) · [Server transcript](2026-12-26-openclaw-redmi-history.png)
- Settings loaded the production model catalog and identified the current chat model as Gemini 3.5 Flash-Lite. The live test kept the existing model.
- The source needed no production-specific adapter changes. The release APK is signed by the existing Android CI/CD workflow on `main`.
