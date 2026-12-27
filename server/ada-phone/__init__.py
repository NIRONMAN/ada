"""Hermes transport for Ada's Android phone tools."""

import json
import re
from concurrent.futures import Future, TimeoutError
from functools import partial
from threading import Lock
from time import monotonic
from uuid import UUID, uuid4


def register(ctx):
    lock = Lock()
    turns = {}
    catalogs = {}
    # Compatibility for clients that predate the generic dispatcher.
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
        "set_alarm": (
            "Hand off one alarm for the next occurrence of a local time to Android Clock.",
            {
                "hour": {"type": "integer", "minimum": 0, "maximum": 23},
                "minute": {"type": "integer", "minimum": 0, "maximum": 59},
            },
            ["hour", "minute"],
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
        generic = params.get("dispatcher") == "ada_phone_call"
        catalog_id = params.get("catalogId")
        caching = generic and isinstance(catalog_id, str) and re.fullmatch(r"[0-9a-f-]{36}", catalog_id)
        with lock:
            now = monotonic()
            for key in [key for key, turn in turns.items() if turn["expires"] <= now and not turn.get("pending")]:
                del turns[key]
            for key in [key for key, catalog in catalogs.items() if catalog["expires"] <= now]:
                del catalogs[key]
            prior = turns.get(session_id, {})
            if prior.get("pending") or prior.get("nonce") == nonce:
                return {"ready": False}
            cached = catalogs.get(session_id) if caching else None
            if tools is None and cached and cached["id"] == catalog_id:
                advertised = cached["definitions"]
            else:
                if not isinstance(tools, list) or not 1 <= len(tools) <= 64:
                    return {"ready": False}
                if generic and len(json.dumps(tools, ensure_ascii=True)) > 32768:
                    return {"ready": False}
                advertised = {
                    tool["name"]: tool for tool in tools
                    if isinstance(tool, dict) and isinstance(tool.get("name"), str)
                    and re.fullmatch(r"[a-z][a-z0-9_]{0,63}", tool["name"])
                    and (generic or tool["name"] in schemas)
                }
                if not advertised:
                    return {"ready": False}
            if caching:
                catalogs.pop(session_id, None)
                catalogs[session_id] = {"id": catalog_id, "definitions": advertised, "expires": now + 900}
                if len(catalogs) > 128:
                    del catalogs[next(iter(catalogs))]
            turns[session_id] = {
                "nonce": nonce, "expires": now + 90, "tools": advertised, "generic": generic,
            }
        if caching:
            return {"ready": True, "dispatcher": "ada_phone_call", "catalogLookup": True}
        return {"ready": True, "dispatcher": "ada_phone_call"} if generic else {"ready": True}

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

    def relay_legacy(name, args, *, session_id=None, **_):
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
        if name == "set_alarm" and (
            set(arguments) != {"hour", "minute"} or any(
                type(arguments[key]) not in (int, float)
                or not 0 <= arguments[key] <= maximum or arguments[key] % 1 != 0
                for key, maximum in (("hour", 23), ("minute", 59))
            )
        ):
            return json.dumps({"status": "invalid_arguments", "message": "Pass whole numbers for hour (0 to 23) and minute (0 to 59)."})
        device = "the flashlight" if name == "set_flashlight" else "Clock"
        return relay(session_id, args.get("ada_turn"), name, arguments, False, device)

    def reject_json_constant(value):
        raise ValueError(value)

    def dispatch(args, *, session_id=None, **_):
        name = args.get("tool")
        payload = args.get("arguments_json")
        if isinstance(name, str) and payload == "":
            with lock:
                turn = turns.get(session_id, {})
                if turn.get("generic") and turn.get("nonce") == args.get("ada_turn") and turn["expires"] > monotonic():
                    definition = turn["tools"].get(name)
                    if definition:
                        return json.dumps({"status": "schema", "definition": definition})
        try:
            arguments = json.loads(payload, parse_constant=reject_json_constant) if isinstance(payload, str) and len(payload) <= 16384 else None
        except (ValueError, RecursionError):
            arguments = None
        if not isinstance(name, str) or not isinstance(arguments, dict):
            return json.dumps({"status": "invalid_arguments", "message": "Pass a tool name and a JSON object encoded as arguments_json."})
        return relay(session_id, args.get("ada_turn"), name, arguments, True, "the phone")

    def relay(session_id, nonce, name, arguments, generic, device):
        with lock:
            turn = turns.get(session_id, {})
            if (turn.get("expires", 0) <= monotonic() or turn.get("nonce") != nonce
                or turn.get("generic") != generic or name not in turn.get("tools", ()) or turn.get("used")):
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
    description = "Run an Android tool listed in the current Ada turn. Ada executes it and returns the result."
    ctx.register_tool(
        name="ada_phone_call", toolset="ada-phone", description=description,
        schema={"name": "ada_phone_call", "description": description, "parameters": {
            "type": "object", "additionalProperties": False,
            "required": ["ada_turn", "tool", "arguments_json"],
            "properties": {
                "ada_turn": {"type": "string", "description": "Copy the ada_turn value from the current Ada turn."},
                "tool": {"type": "string", "description": "The exact tool name from the current Ada catalog."},
                "arguments_json": {"type": "string", "description": "An empty string reads the selected tool schema. A JSON object string executes the tool."},
            },
        }},
        handler=dispatch,
    )
    for name, (description, properties, required) in schemas.items():
        ctx.register_tool(
            name=name, toolset="ada-phone", description=description,
            schema={"name": name, "description": description, "parameters": {
                "type": "object", "additionalProperties": False, "required": ["ada_turn", *required],
                "properties": {**properties, "ada_turn": {
                    "type": "string", "description": "Copy the ada_turn value supplied by the Ada client for this message.",
                }},
            }},
            handler=partial(relay_legacy, name),
        )
