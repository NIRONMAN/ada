---
name: ada-persona
description: Create an importable Ada persona for a connected Hermes or OpenClaw backend when someone asks for a custom Ada assistant, bot profile, or persona prompt.
---

# Create an Ada persona

Use the requested name, role, and backend. Choose a short icon such as an emoji or initials. If the user leaves the backend unspecified, use their current Ada connection when known, otherwise ask whether they use Hermes or OpenClaw.

Write the system prompt in plain language. Set the persona's role, response style, and any task-specific limits. Preserve Ada's permission and confirmation flow and require truthful reporting of phone action outcomes. Keep credentials, private transcripts, and endpoint URLs out of the profile.

Return a single JSON object with these fields.

| Field | Value |
| --- | --- |
| `name` | Display name, 1–48 characters |
| `icon` | Short icon or initials, up to 12 UTF-16 code units |
| `backend` | `HERMES` or `OPENCLAW` |
| `prompt` | System instructions, 1–4,000 characters |

Use Ada's avatar menu or sidebar, then **Add persona → Import profile JSON**. Paste the object, save the persona, and select it to start a chat. Ada creates a local profile that reuses the selected backend's configured connection. Creating a new server-side agent is a separate operation.
