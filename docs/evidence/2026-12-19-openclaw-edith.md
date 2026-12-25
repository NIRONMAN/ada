# OpenClaw on EDITH

Ada needs a second live backend to verify that one Android client can switch assistants and keep each assistant's sessions separate. This checkpoint brings up OpenClaw beside Hermes on EDITH and tests the Gateway before changing the Android adapter.

- Used Codex GPT-6.2 Sol at low reasoning effort for host inspection, terminal setup, and verification.
- Connected with the corrected SSH alias. EDITH runs Debian 12 on ARM64 and reported 3.5 GiB of RAM. Hermes was already running.
- Installed OpenClaw 2026.12.15 with Node 24.24.0 under a separate user directory. The system Node was 18 and failed OpenClaw's package preinstall check. Retried with the isolated Node on PATH.
- Configured an authenticated, loopback-only Gateway and a local Qwen3 0.6B provider for smoke testing. The upstream ARM64 llama.cpp release required newer system libraries, so the model server uses Alpine's packaged ARM64 build with its own libraries.
- The Gateway returned HTTP 200 from its readiness endpoint on EDITH. Its liveness endpoint returned HTTP 200 through an SSH port forward from the development host.
- Verified the downloaded model against the publisher's SHA-256 and confirmed the full byte count on EDITH. After correcting the CPU backend path, llama.cpp began loading the model and returned its loading status.
- SSH stopped responding during model loading. Retries timed out, so the inference response and chat history were unverified. The timing does not establish the cause. Check host responsiveness and resource usage before retrying inference.
- No Android adapter, assistant switcher, or external tunnel was deployed in this checkpoint.

## Recovery after reboot

EDITH accepted SSH again and reported uptime under one minute. A reduced-memory llama.cpp run used a 4,096-token context, smaller batches, and no warmup. Its health endpoint returned HTTP 200, and a direct synthetic chat completion returned `OK.` with no hosted model credentials. Gateway restart identified two stale ownership locks. Verified that the recorded PID was absent after reboot and preserved both lock files under backup names before retrying.

The recovered Gateway kept reporting SQLite maintenance on the pre-reboot state. Preserved that state and started a fresh staging state with the same loopback settings. The Gateway reached readiness and accepted the synthetic request over WebSocket. Its first turn exceeded the 4,096-token context before reaching inference. Increased the context to 12,288 tokens with a quantized KV cache and disabled workspace-file injection for the isolated smoke instance. The second request reached llama.cpp.

The on-device run took over three minutes to process about a quarter of its prompt. To test the full protocol independently of that bottleneck, hosted the same model on the development machine and forwarded its loopback endpoint privately to EDITH over SSH. OpenClaw accepted the test message over WebSocket and returned the assistant's `OK.` in `chat.history` with session state `done`. Restored the EDITH-local inference route and closed the temporary forward after the smoke test.

## Gemini provider

Received the Gemini credential through T3 Code's secure input. Google returned HTTP 200 for the Gemini 3.5 Flash-Lite model lookup. An initial format check had incorrectly assumed legacy keys, so the validation was corrected to accept Google AI Studio's newer authentication-key format. The credential is stored only in a user-private Gateway environment file on EDITH for runtime use. The local model server was stopped before the Gemini smoke test. A repeat SQLite maintenance startup error on the previous staging state required a fresh Gemini state directory. The Gateway remains an SSH-accessible, authenticated loopback service.

The Gemini smoke session completed through authenticated Gateway WebSocket chat. History included `ADA_GEMINI_OK` from `google/gemini-3.5-flash-lite` and reported `done`. The first reply also included workspace bootstrap text and attempted an irrelevant Code Mode operation. Preserved the generated bootstrap file outside the test workspace and disabled bootstrap creation and Code Mode on the Gemini test instance. SSH-forwarded Gateway readiness returned HTTP 200. Hermes remained running, and the OpenClaw Gateway listened only on loopback.

A second Gemini turn returned exactly `ADA_GEMINI_OK` in chat history and reached `done`.
