# Floating action suggestions · 2026-12-03

- The inline suggestions panel changed the height of chat and shifted the welcome heading. Anchored a modal popup to the composer button so the suggestions occupy a separate window. Animated dots rise into a single vertical stack of pills and reverse on dismissal.
- Tap plus → dots become pills → select a pill to insert its editable prompt, or tap elsewhere to dismiss. Selection appends to an existing draft and leaves sending to the user. Timer and alarm use example values in their editable prompts.
- Built the standard debug APK. All seven unit tests passed, Android lint completed, and `git diff --check` passed.
- Installed the final standard APK over USB on the Realme 8 and verified the dots and pills across successive frames. The unobscured heading region had zero changed pixels comparing closed, open, inside-gap dismissal, outside dismissal, and Timer selection. Timer inserted “Set a timer for 5 minutes.” into the draft. No request was sent. [Device recording](ada-floating-suggestions-realme.mp4).
- Codex capabilities used include code navigation, editing, Gradle, ADB, and video frame comparison. The model family was GPT-6. The exact variant and reasoning effort were unavailable.

## Compact pills follow-up

Removed the drop shadows and reduced the default pill height from 44 dp to 36 dp. The stack is about 14% shorter at the default font size and can grow for larger text. Built the standard APK, ran all seven unit tests and lint, and inspected the update on the Realme 8. Timer still inserted its prompt into the draft. The compact stack still overlaps the left edge of the welcome text, so its placement is pending a design choice. [Compact layout on Realme 8](ada-compact-pills-realme.png).
