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

    def register_rpc(self, name, handler):
        self.rpc[name] = handler

    def register_tool(self, **tool):
        self.handler = tool["handler"]

    def emit_to_session(self, session, event, payload):
        self.calls.append((session, event, payload["arguments"]))
        response = {
            "turn": payload["turn"],
            "call_id": payload["call_id"],
            "result": {"status": "confirmed", "enabled": False},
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
        self.assertEqual("unavailable", json.loads(ctx.handler(args, session_id="other"))["status"])
        self.assertEqual("unavailable", json.loads(ctx.handler({**args, "ada_turn": str(uuid4())}, session_id="phone"))["status"])
        self.assertEqual("invalid_arguments", json.loads(ctx.handler({**args, "enabled": 0}, session_id="phone"))["status"])
        self.assertEqual({"status": "confirmed", "enabled": False}, json.loads(ctx.handler(args, session_id="phone")))
        self.assertEqual("unavailable", json.loads(ctx.handler(args, session_id="phone"))["status"])
        self.assertEqual([("phone", "call", {"enabled": False})], ctx.calls)


if __name__ == "__main__":
    unittest.main()
