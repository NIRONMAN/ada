import { randomUUID } from "node:crypto";

const expiresAfter = 180_000;
const uuid = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/;
const toolResult = (details) => ({
  content: [{ type: "text", text: JSON.stringify(details) }],
  details,
});
const unavailable = () => toolResult({
  status: "unavailable",
  message: "No active Ada flashlight call is available for this turn.",
});

export default function register(api) {
  const turns = new Map();
  const options = { scope: "operator.write" };

  function liveTurn(params, client) {
    const turn = turns.get(params.sessionKey);
    return turn && turn.expires > Date.now() && turn.connection === client?.connId &&
      turn.nonce === params.turn ? turn : undefined;
  }

  api.registerGatewayMethod("ada-phone.arm", ({ params, client, respond }) => {
    const now = Date.now();
    for (const [key, turn] of turns) {
      if (turn.expires <= now) turns.delete(key);
    }
    const { sessionKey, turn, tools } = params;
    const definition = Array.isArray(tools) && tools.find(
      (tool) => tool?.name === "set_flashlight" && tool.parameters?.properties?.enabled?.type === "boolean",
    );
    if (!client?.connId || typeof sessionKey !== "string" || !/^agent:[^:]+:ada-[0-9a-f-]+$/.test(sessionKey) ||
        typeof turn !== "string" || !uuid.test(turn) || !definition || turns.get(sessionKey)?.pending) {
      respond(true, { ready: false });
      return;
    }
    turns.set(sessionKey, { nonce: turn, connection: client.connId, expires: now + expiresAfter });
    respond(true, { ready: true });
  }, options);

  api.registerGatewayMethod("ada-phone.poll", ({ params, client, respond }) => {
    const call = liveTurn(params, client)?.pending?.call;
    respond(true, call ? { call } : {});
  }, options);

  api.registerGatewayMethod("ada-phone.result", ({ params, client, respond }) => {
    const pending = liveTurn(params, client)?.pending;
    const { result } = params;
    if (!pending || pending.call.callId !== params.callId || !result ||
        typeof result.message !== "string" || result.message.length > 500 ||
        !["confirmed", "unavailable", "denied", "unconfirmed", "invalid_arguments", "unsupported"].includes(result.status) ||
        (result.status === "confirmed" && typeof result.enabled !== "boolean")) {
      respond(true, { accepted: false });
      return;
    }
    pending.finish({ status: result.status, message: result.message, enabled: result.enabled });
    respond(true, { accepted: true });
  }, options);

  api.registerTool((context) => ({
    name: "set_flashlight",
    label: "Ada flashlight",
    description: "Toggle the Ada phone flashlight or explicitly set it on or off when the user asks.",
    parameters: {
      type: "object",
      additionalProperties: false,
      required: ["ada_turn"],
      properties: {
        ada_turn: { type: "string", description: "Copy the ada_turn value from the Ada turn instructions." },
        enabled: { type: "boolean", description: "True for on, false for off. Omit to toggle." },
      },
    },
    async execute(_id, args) {
      const turn = turns.get(context.sessionKey);
      if (!turn || turn.nonce !== args.ada_turn || turn.expires <= Date.now() || turn.used) {
        return unavailable();
      }
      if ("enabled" in args && typeof args.enabled !== "boolean") {
        return toolResult({ status: "invalid_arguments", message: "Pass a boolean enabled value, or omit it to toggle." });
      }
      turn.used = true;
      const call = {
        callId: randomUUID(),
        name: "set_flashlight",
        arguments: "enabled" in args ? { enabled: args.enabled } : {},
      };
      const outcome = await new Promise((resolve) => {
        const finish = (result) => {
          clearTimeout(timer);
          delete turn.pending;
          resolve(result);
        };
        const timer = setTimeout(() => finish({
          status: "unconfirmed",
          message: "Ada did not return a device result. Check the flashlight before trying again.",
        }), 12_000);
        turn.pending = { call, finish };
      });
      return toolResult(outcome);
    },
  }));
}
