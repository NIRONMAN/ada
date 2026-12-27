import importlib.util
import json
from pathlib import Path
import unittest
from uuid import uuid4

spec = importlib.util.spec_from_file_location("ada_phone", Path(__file__).with_name("__init__.py"))
relay = importlib.util.module_from_spec(spec)
spec.loader.exec_module(relay)


class Context:
    def __init__(self):
        self.rpc = {}
        self.calls = []
        self.handlers = {}
        self.result = {"status": "confirmed", "enabled": False}

    def register_rpc(self, name, handler):
        self.rpc[name] = handler

    def register_tool(self, **tool):
        self.handlers[tool["name"]] = tool["handler"]

    def emit_to_session(self, session, event, payload):
        self.calls.append((session, event, payload["arguments"]))
        response = {
            "turn": payload["turn"],
            "call_id": payload["call_id"],
            "result": self.result,
        }
        assert not self.rpc["result"](response, session_id="unrelated")["accepted"]
        assert self.rpc["result"](response, session_id=session)["accepted"]
        return True


class RelayTest(unittest.TestCase):
    def test_requires_matching_session_and_turn_and_relays_result_once(self):
        ctx = Context()
        relay.register(ctx)
        nonce = str(uuid4())
        args = {"ada_turn": nonce, "enabled": False}
        definitions = [{"name": "set_flashlight"}]
        self.assertTrue(ctx.rpc["arm"]({"turn": nonce, "tools": definitions}, session_id="phone")["ready"])
        self.assertEqual("unavailable", json.loads(ctx.handlers["set_flashlight"](args, session_id="other"))["status"])
        self.assertEqual("unavailable", json.loads(ctx.handlers["set_flashlight"]({**args, "ada_turn": str(uuid4())}, session_id="phone"))["status"])
        self.assertEqual("invalid_arguments", json.loads(ctx.handlers["set_flashlight"]({**args, "enabled": 0}, session_id="phone"))["status"])
        self.assertEqual({"status": "confirmed", "enabled": False}, json.loads(ctx.handlers["set_flashlight"](args, session_id="phone")))
        self.assertEqual("unavailable", json.loads(ctx.handlers["set_flashlight"](args, session_id="phone"))["status"])
        self.assertEqual([("phone", "call", {"enabled": False})], ctx.calls)

    def test_timer_validation_and_replay(self):
        ctx = Context()
        ctx.result = {"status": "handed_off", "message": "Check Clock."}
        relay.register(ctx)
        nonce = str(uuid4())
        arm = {"turn": nonce, "tools": [{"name": "set_timer"}]}
        self.assertTrue(ctx.rpc["arm"](arm, session_id="phone")["ready"])
        timer = ctx.handlers["set_timer"]
        for invalid in (None, True, "60", 1.5, 0, 86401):
            result = timer({"ada_turn": nonce, "duration_seconds": invalid}, session_id="phone")
            self.assertEqual("invalid_arguments", json.loads(result)["status"])
        args = {"ada_turn": nonce, "duration_seconds": 60}
        self.assertEqual(ctx.result, json.loads(timer(args, session_id="phone")))
        self.assertFalse(ctx.rpc["arm"](arm, session_id="phone")["ready"])
        self.assertEqual("unavailable", json.loads(timer(args, session_id="phone"))["status"])
        self.assertEqual([("phone", "call", {"duration_seconds": 60})], ctx.calls)


if __name__ == "__main__":
    unittest.main()
