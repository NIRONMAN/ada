"""Hermes transport for Ada's Android phone tools."""

import json
from concurrent.futures import Future, TimeoutError
from functools import partial
from threading import Lock
from time import monotonic
from uuid import UUID, uuid4


def register(ctx):
    lock = Lock()
    turns = {}
    schemas = {
        "set_flashlight": (
            "Toggle the Ada phone flashlight or set it on/off at the user's explicit request.",
            {"enabled": {"type": "boolean", "description": "True for on, false for off. Omit to toggle."}},
            [],
        ),
        "set_timer": (
            "Hand off an explicitly requested timer to Android Clock.",
            {"duration_seconds": {"type": "integer", "minimum": 1, "maximum": 86400}},
            ["duration_seconds"],
        ),
    }

    def arm(params, *, session_id=None, **_):
        nonce = params.get("turn")
        try:
            if not isinstance(nonce, str) or str(UUID(nonce)) != nonce or not session_id:
                return {"ready": False}
        except ValueError:
            return {"ready": False}
        tools = params.get("tools")
        if not isinstance(tools, list):
            return {"ready": False}
        names = [tool.get("name") for tool in tools if isinstance(tool, dict)]
        advertised = {name for name in schemas if name in names}
        if not advertised:
            return {"ready": False}
        with lock:
            now = monotonic()
            for key in [key for key, turn in turns.items() if turn["expires"] <= now]:
                del turns[key]
            prior = turns.get(session_id, {})
            if prior.get("pending") or prior.get("nonce") == nonce:
                return {"ready": False}
            turns[session_id] = {"nonce": nonce, "expires": now + 90, "tools": advertised}
        return {"ready": True}

    def submit_result(params, *, session_id=None, **_):
        with lock:
            turn = turns.get(session_id, {})
            pending = turn.get("pending")
            result = params.get("result")
            if (turn.get("nonce") != params.get("turn") or not pending
                or pending[0] != params.get("call_id") or pending[1].done()
                or not isinstance(result, dict)):
                return {"accepted": False}
            pending[1].set_result(result)
        return {"accepted": True}

    def relay(name, args, *, session_id=None, **_):
        arguments = {key: value for key, value in args.items() if key != "ada_turn"}
        if name == "set_flashlight" and (
            set(arguments) - {"enabled"} or ("enabled" in arguments and type(arguments["enabled"]) is not bool)
        ):
            return json.dumps({"status": "invalid_arguments", "message": "Pass a boolean enabled value, or omit it to toggle."})
        if name == "set_timer":
            seconds = arguments.get("duration_seconds")
            if (set(arguments) != {"duration_seconds"} or type(seconds) not in (int, float)
                or not 1 <= seconds <= 86400 or seconds % 1 != 0):
                return json.dumps({"status": "invalid_arguments", "message": "Pass duration_seconds as a whole number from 1 to 86400."})
        device = "Clock" if name == "set_timer" else "the flashlight"
        with lock:
            turn = turns.get(session_id, {})
            if (turn.get("expires", 0) <= monotonic() or turn.get("nonce") != args.get("ada_turn")
                or name not in turn.get("tools", ()) or turn.get("used")):
                return json.dumps({"status": "unavailable", "message": "No active Ada phone tool call is available. Send a new request from Ada."})
            call_id = str(uuid4())
            result = Future()
            turn.update(used=True, pending=(call_id, result))
        try:
            delivered = ctx.emit_to_session(session_id, "call", {
                "turn": turn["nonce"], "call_id": call_id, "name": name,
                "arguments": arguments,
            })
            if delivered:
                return json.dumps(result.result(timeout=12))
        except TimeoutError:
            pass
        finally:
            with lock:
                turn.pop("pending")
        return json.dumps({"status": "unconfirmed", "message": f"Ada did not return a device result. Check {device} before trying again."})

    ctx.register_rpc("arm", arm)
    ctx.register_rpc("result", submit_result)
    for name, (description, properties, required) in schemas.items():
        ctx.register_tool(
            name=name, toolset="ada-phone", description=description,
            schema={"name": name, "description": description, "parameters": {
                "type": "object", "additionalProperties": False, "required": ["ada_turn", *required],
                "properties": {**properties, "ada_turn": {
                    "type": "string", "description": "Copy the ada_turn value supplied by the Ada client for this message.",
                }},
            }},
            handler=partial(relay, name),
        )
