import test from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import register from "./index.js";

test("routes one toggle to the armed connection and returns its result", async () => {
  const handlers = new Map();
  let tool;
  const sessionKey = "agent:main:ada-1234";
  const client = { connId: "phone" };
  const turn = randomUUID();
  register({
    registerGatewayMethod(name, handler) { handlers.set(name, handler); },
    registerTool(factory) { tool = factory({ sessionKey }); },
  });
  const rpc = (name, extra = {}, caller = client) => {
    let result;
    handlers.get(`ada-phone.${name}`)({
      params: { sessionKey, turn, ...extra },
      client: caller,
      respond(ok, payload) {
        assert.equal(ok, true);
        result = payload;
      },
    });
    return result;
  };
  const tools = [{ name: "set_flashlight", parameters: { properties: { enabled: { type: "boolean" } } } }];
  assert.equal(rpc("arm", { tools }).ready, true);
  assert.equal((await tool.execute("different", { ada_turn: randomUUID() })).details.status, "unavailable");
  const outcome = tool.execute("tool-id", { ada_turn: turn });
  assert.deepEqual(rpc("poll", {}, { connId: "other" }), {});
  const { call } = rpc("poll");
  assert.deepEqual(call.arguments, {});
  const result = { status: "confirmed", message: "The flashlight is on.", enabled: true };
  assert.equal(rpc("result", { callId: "different", result }).accepted, false);
  assert.equal(rpc("result", { callId: call.callId, result }).accepted, true);
  assert.deepEqual((await outcome).details, result);
  assert.equal((await tool.execute("duplicate", { ada_turn: turn })).details.status, "unavailable");
});
