import test from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import register from "./index.js";

function fixture() {
  const handlers = new Map();
  const tools = new Map();
  const sessionKey = "agent:main:ada-1234";
  const client = { connId: "phone" };
  const turn = randomUUID();
  register({
    registerGatewayMethod(name, handler) { handlers.set(name, handler); },
    registerTool(factory) { const tool = factory({ sessionKey }); tools.set(tool.name, tool); },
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
  return { rpc, tools, turn };
}

test("routes one toggle to the armed connection and returns its result", async () => {
  const { rpc, tools: registered, turn } = fixture();
  const tool = registered.get("set_flashlight");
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

test("validates timer duration and hands it off once per armed turn", async () => {
  const { rpc, tools: registered, turn } = fixture();
  const timer = registered.get("set_timer");
  const tools = [{ name: timer.name, parameters: timer.parameters }];
  assert.equal(rpc("arm", { tools }).ready, true);
  for (const invalid of [undefined, null, true, "60", 1.5, 0, 86401]) {
    const reply = await timer.execute("invalid", { ada_turn: turn, duration_seconds: invalid });
    assert.equal(reply.details.status, "invalid_arguments");
    assert.deepEqual(rpc("poll"), {});
  }
  const args = { ada_turn: turn, duration_seconds: 60 };
  const outcome = timer.execute("first", args);
  const { call } = rpc("poll");
  assert.equal(call.name, "set_timer");
  assert.deepEqual(call.arguments, { duration_seconds: 60 });
  assert.deepEqual(rpc("poll").call, call);
  assert.equal((await timer.execute("duplicate", args)).details.status, "unavailable");
  assert.equal(rpc("result", { callId: call.callId, result: { status: "confirmed", enabled: true, message: "Started." } }).accepted, false);
  const result = { status: "handed_off", message: "Check Clock." };
  assert.equal(rpc("result", { callId: call.callId, result }).accepted, true);
  assert.equal((await outcome).details.status, "handed_off");
  assert.equal(rpc("arm", { tools }).ready, false);
  assert.deepEqual(rpc("poll"), {});
});

test("validates both alarm fields and relays the Clock handoff", async () => {
  const { rpc, tools, turn } = fixture();
  const alarm = tools.get("set_alarm");
  assert.equal(rpc("arm", { tools: [alarm] }).ready, true);
  const args = { ada_turn: turn, hour: 23, minute: 59 };
  for (const invalid of [{ minute: undefined }, { minute: 60 }, { hour: "23" }, { hour: 24 }, { repeat: true }]) {
    assert.equal((await alarm.execute("invalid", { ...args, ...invalid })).details.status, "invalid_arguments");
    assert.deepEqual(rpc("poll"), {});
  }
  const outcome = alarm.execute("first", args);
  const { call } = rpc("poll");
  assert.equal(call.name, "set_alarm");
  assert.deepEqual(call.arguments, { hour: 23, minute: 59 });
  assert.equal((await alarm.execute("duplicate", args)).details.status, "unavailable");
  const result = { status: "handed_off", message: "Check Clock." };
  assert.equal(rpc("result", { callId: call.callId, result }).accepted, true);
  assert.equal((await outcome).details.status, "handed_off");
});

test("reuses the catalog and delivers a reminder once after schema lookup", async () => {
  const { rpc, tools, turn } = fixture();
  const catalogId = randomUUID();
  const dispatcher = "ada_phone_call";
  const definition = {
    name: "set_reminder",
    parameters: {
      type: "object",
      properties: { text: { type: "string" }, local_datetime: { type: "string" } },
      required: ["text", "local_datetime"],
      additionalProperties: false,
    },
  };
  const options = { catalogId, dispatcher };
  assert.equal(rpc("arm", options).ready, false);
  assert.equal(rpc("arm", { ...options, tools: [definition] }).catalogLookup, true);
  const next = randomUUID();
  assert.equal(rpc("arm", { ...options, turn: next }, { connId: "other" }).ready, false);
  assert.equal(rpc("arm", { ...options, turn: next }).ready, true);
  const tool = tools.get(dispatcher);
  const args = { ada_turn: next, tool: definition.name, arguments_json: "" };
  assert.deepEqual((await tool.execute("schema", args)).details.definition, definition);
  assert.deepEqual(rpc("poll", { turn: next }), {});
  const reminder = { text: "Check the test parcel", local_datetime: "2028-02-29T08:30" };
  const request = { ...args, arguments_json: JSON.stringify(reminder) };
  const result = tool.execute("call", request);
  const { call } = rpc("poll", { turn: next });
  assert.equal(call.name, "set_reminder");
  assert.deepEqual(call.arguments, reminder);
  assert.equal(rpc("result", { turn: next, callId: call.callId, result: { status: "confirmed", message: "Done" } }).accepted, true);
  assert.equal((await result).details.status, "confirmed");
  assert.equal((await tool.execute("repeat", request)).details.status, "unavailable");
  assert.deepEqual(rpc("poll", { turn: next }), {});
});
