# Ada personas · December 19, 2026

**Explain.** Ada could switch between Hermes and OpenClaw at the connection level. A persona adds a named profile, avatar, and instructions while keeping each profile's conversations and drafts separate.

**Diagram.** Persona selector → persona ID and backend → backend credential store and persona-scoped chat → adapter request. HTTP adapters send a system message. The Hermes TUI adapter sends instructions in its prompt text and resumes only the gateway session associated with the selected chat.

**Test.** Ran `./gradlew testDebugUnitTest assembleDebug` with the local Android SDK. All 68 tests passed. Local HTTP and WebSocket fixtures captured the prompts. The ViewModel test exercised the default and custom Hermes profiles on the same fixture connection, checked draft and saved-chat isolation, and restored the selected profile. The skill-creator validator accepted the profile-generation skill. On the isolated Pixel 5 API 33 fixture, opened the avatar menu, imported a Planner profile, selected it from the sidebar, relaunched into Planner, and swiped the avatar back to Hermes. The fixture preferences retained the original prompt. [Sidebar](ada-persona-sidebar.png) · [Avatar menu](ada-persona-selector.png)

**Fix and review.** The emulator relaunch exposed a parser bug that dropped validated prompts. Passed the prompt into the persona and added a round-trip assertion. Saved the persona and backend selection together. Kept the default history scopes for existing installs. Hid the account-wide Hermes server browser when a custom Hermes persona exists because its listing lacks persona boundaries. Reviewed the staged diff for credentials, session ownership, and adapter routing. Profile import accepts profile fields and uses a locally generated ID. Credentials stay in the existing backend stores.

**Ship.** Built a local debug APK. This change is based on `b5ae24a` and does not include a merge or release deployment. The physical phone and live backend credentials were not used.

**Model and tools.** Codex through T3 Code with GPT-6.2 Sol at low reasoning effort. Used repository navigation and editing, Gradle, Android emulator tooling, Git diff review, and the skill-creator validator.
