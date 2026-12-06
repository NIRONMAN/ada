"""Hermes Agent tools and the private Ada registration RPC."""

import json
import sqlite3
import subprocess
from uuid import uuid4

from .goals import read_recap, update_goals
from .registration import config_dir, registered_installation, update
from .scheduling import schedule_call


def send_call(args, request_controls):
    delay = args.get("delay_seconds", 0)
    schedule = args.get("schedule")
    message = args.get("message", "You have a call from Ada.")
    if type(delay) is not int or delay < 0:
        return {"status": "invalid_delay", "message": "Choose a nonnegative whole number of seconds."}
    if "schedule" in args and (not isinstance(schedule, str) or not schedule.strip() or "delay_seconds" in args):
        return {"status": "invalid_schedule", "message": "Choose one Hermes schedule or one relative delay."}
    if not isinstance(message, str) or not message.strip():
        return {"status": "invalid_message", "message": "Enter a short message for Ada to read aloud."}
    try:
        if len(message.encode("utf-16-le")) > 1000:
            return {"status": "invalid_message", "message": "Shorten the spoken message to 500 characters."}
        installation = registered_installation()
        if not installation:
            request_controls()
            return {"status": "enable_notifications", "message": "Enable notifications in Ada and send the call request again."}
        config = config_dir()
        sender = config / "ada-notify.py"
        if not sender.is_file() or not (config / "service-account.json").is_file():
            return {"status": "unavailable", "message": "The Hermes gateway needs its Ada Firebase sender configured."}
        if schedule or delay:
            try:
                return schedule_call(config, installation, message, schedule, delay)
            except (OverflowError, ValueError):
                return {"status": "invalid_schedule", "message": "Hermes did not accept the requested schedule."}
        command = [str(config / "venv/bin/python"), "-X", "utf8", str(sender),
                   "--priority", "call", "--message-stdin", "--installation", installation]
        sent = subprocess.run(command, input=message, encoding="utf-8", capture_output=True, timeout=20, check=False)
        if sent.returncode == 0:
            return {"status": "accepted", "message": "Firebase accepted the Ada call request."}
        return {"status": "send_failed", "message": "The Ada call could not be sent. Check notification setup."}
    except UnicodeError:
        return {"status": "invalid_message", "message": "Use valid text for the spoken message."}
    except (ImportError, OSError, sqlite3.Error, subprocess.SubprocessError):
        return {"status": "unavailable", "message": "The Hermes gateway could not run or schedule the Ada call."}


def register(ctx):
    def request_controls(session_id):
        return session_id and ctx.emit_to_session(session_id, "enable_requested", {"request_id": str(uuid4())})

    def show_button(_args, *, session_id=None, **_kwargs):
        if request_controls(session_id):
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

    def handle_call(args, *, session_id=None, **_kwargs):
        return json.dumps(send_call(args, lambda: request_controls(session_id)))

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
    ctx.register_rpc("goals", lambda params, **_kwargs: update_goals(params))
    ctx.register_tool(
        name="read_ada_goal_recap", toolset="ada-notifications",
        description="Read the enrolled phone’s shared goal recap when the user explicitly asks.",
        schema={
            "name": "read_ada_goal_recap",
            "description": "Read selected-app minutes and self-reported application counts. Use only on explicit request.",
            "parameters": {"type": "object", "properties": {"days": {"type": "integer", "enum": [1, 7]}},
                           "additionalProperties": False},
        },
        handler=lambda args, **_kwargs: read_recap(args),
    )
    ctx.register_tool(
        name="send_ada_call",
        toolset="ada-notifications",
        description="Send or schedule an incoming Ada call notification to the enrolled phone.",
        schema={
            "name": "send_ada_call",
            "description": (
                "Send an immediate Ada call, or register a persistent Hermes cron job for a timed call. "
                "Use schedule for a specific time or recurrence, or delay_seconds for an elapsed delay. "
                "Pass the requested spoken content. For tasks that must gather fresh information at the due time, "
                "schedule that task with Hermes cron instead and invoke this tool when the job runs."
            ),
            "parameters": {
                "type": "object",
                "properties": {
                    "delay_seconds": {"type": "integer", "minimum": 0, "description": "Elapsed delay in seconds."},
                    "schedule": {"type": "string", "description": "Native Hermes schedule, such as an ISO timestamp or 'every monday 9am'."},
                    "message": {"type": "string", "maxLength": 500},
                },
                "additionalProperties": False,
            },
        },
        handler=handle_call,
    )
