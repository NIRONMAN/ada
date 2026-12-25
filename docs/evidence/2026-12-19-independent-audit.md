# Independent Ada audit

Reviewed checkout `37b8488` using Codex (GPT-6.2-sol, low reasoning effort), repository navigation, source review, and terminal checks. Scope covered chat, phone-action claims, and server enrollment. Used synthetic inputs and a temporary registration directory. The USB phone and live Hermes were outside this pass.

- The README describes local flashlight and timer execution. The Android action suggestions populate the draft, and the two Hermes reply paths return text. A typed request and a device-confirmed result are still missing.
- A server fixture with only a legacy token file returned `disabled` from registration update while the unscoped sender could still resolve the token. No push was sent.
- The call pattern extracted from the app matched “Call me Ishmael” and missed “Could you call me in five minutes?” Reading the dispatch branch confirmed how those matches affect readiness checks and call instructions. UI and delivery remain unverified.
- All 11 server unit tests passed.
- Android unit tests passed in a temporary archive of the audited commit. A shared-checkout run failed while writing its XML report.

Prioritize the Hermes flashlight round trip and its unavailable path, then the editable voice-to-Clock handoff, then a second backend using the same Android action path. Align the README with current capabilities and resolve the opt-out and call-routing findings before release.

This was a review-only checkpoint with no product changes or release.

## Follow-up fixes

Codex (GPT-6.2-sol, low reasoning effort) added regression coverage, edited the registration and chat routing paths, and reviewed the diff. The legacy opt-out regression failed before the fix. All 12 server tests and the Android unit suite passed afterward, with Android run from a temporary copy. The change is prepared for a direct push to main. Live Hermes deployment and delivery were outside this check.

## Edith deployment

Deployed the registration module from `c19a065` to the Hermes plugin and standalone sender on Edith. Both installed copies matched the source. An isolated test using both installed copies confirmed legacy opt-out, stale refresh rejection, and preservation of another installation's enrollment. Restarted the supervised Hermes gateway and verified its running state and local control socket. No live registration was changed and no push was sent.
