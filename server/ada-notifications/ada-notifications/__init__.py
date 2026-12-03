"""Hermes Agent tools and the private Ada registration RPC."""

import json
from uuid import uuid4

from .registration import update


def register(ctx):
    def show_button(_args, *, session_id=None, **_kwargs):
        if session_id and ctx.emit_to_session(session_id, "enable_requested", {"request_id": str(uuid4())}):
            return json.dumps({
                "status": "notification_controls_requested",
                "message": (
                    "Ada shows the current notification status. If it says Notifications enabled, "
                    "the phone is already set up. Otherwise tap Enable notifications and allow Android permission."
                ),
            })
        return json.dumps({"status": "unavailable", "message": "Open this conversation in Ada to enable notifications."})

    def registration(params, **_kwargs):
        return update(params)

    ctx.register_tool(
        name="enable_ada_notifications",
        toolset="ada-notifications",
        description="Show the Enable notifications button when the user asks to turn on Ada notifications.",
        schema={
            "name": "enable_ada_notifications",
            "description": "Show an Ada permission button on explicit request. This does not enable notifications.",
            "parameters": {"type": "object", "properties": {}, "additionalProperties": False},
        },
        handler=show_button,
    )
    ctx.register_rpc("registration", registration)
