"""Hermes transport for Ada's Android phone tools."""

import json
from concurrent.futures import Future, TimeoutError
from threading import Lock
from time import monotonic
from uuid import UUID, uuid4


def register(ctx):
    lock = Lock()
    turns = {}
    description = "Toggle the Ada phone flashlight or set it on/off at the user's explicit request."

    def arm(params, *, session_id=None, **_):
        nonce = params.get("turn")
        try:
            if not isinstance(nonce, str) or str(UUID(nonce)) != nonce or not session_id:
                return {"ready": False}
        except ValueError:
            return {"ready": False}
        tools = params.get("tools")
        if not isinstance(tools, list) or not any(
            isinstance(tool, dict) and tool.get("name") == "set_flashlight" for tool in tools
        ):
            return {"ready": False}
        with lock:
            now = monotonic()
            for key in [key for key, turn in turns.items() if turn["expires"] <= now]:
                del turns[key]
            if session_id in turns and turns[session_id].get("pending"):
                return {"ready": False}
            turns[session_id] = {"nonce": nonce, "expires": now + 90}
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

    def flashlight(args, *, session_id=None, **_):
        enabled = args.get("enabled")
        if "enabled" in args and type(enabled) is not bool:
            return json.dumps({"status": "invalid_arguments", "message": "Pass a boolean enabled value."})
        with lock:
            turn = turns.get(session_id, {})
            if (turn.get("expires", 0) <= monotonic() or turn.get("nonce") != args.get("ada_turn")
                or turn.get("used")):
                return json.dumps({"status": "unavailable", "message": "No active Ada flashlight call is available for this turn."})
            call_id = str(uuid4())
            result = Future()
            turn.update(used=True, pending=(call_id, result))
        try:
            delivered = ctx.emit_to_session(session_id, "call", {
                "turn": turn["nonce"], "call_id": call_id, "name": "set_flashlight",
                "arguments": {} if enabled is None else {"enabled": enabled},
            })
            if delivered:
                return json.dumps(result.result(timeout=12))
        except TimeoutError:
            pass
        finally:
            with lock:
                turn.pop("pending")
        return json.dumps({"status": "unconfirmed", "message": "Ada did not return a device result. Check the flashlight before trying again."})

    ctx.register_rpc("arm", arm)
    ctx.register_rpc("result", submit_result)
    ctx.register_tool(
        name="set_flashlight", toolset="ada-phone", description=description,
        schema={"name": "set_flashlight", "description": description, "parameters": {
            "type": "object", "additionalProperties": False, "required": ["ada_turn"],
            "properties": {"enabled": {"type": "boolean", "description": "True for on, false for off. Omit to toggle."}, "ada_turn": {
                "type": "string", "description": "Copy the ada_turn value supplied by the Ada client for this message.",
            }},
        }},
        handler=flashlight,
    )
