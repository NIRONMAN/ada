import { randomUUID } from "node:crypto";

const expiresAfter = 180_000;
const uuid = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/;
const toolResult = (details) => ({
  content: [{ type: "text", text: JSON.stringify(details) }],
  details,
});
const unavailable = () => toolResult({
  status: "unavailable",
  message: "No active Ada phone tool call is available. Send a new request from Ada.",
});

const schemas = [
  {
    name: "set_flashlight",
    label: "Ada flashlight",
    description: "Toggle the Ada phone flashlight or explicitly set it on or off when the user asks.",
    property: "enabled",
    type: "boolean",
    definition: { type: "boolean", description: "True for on, false for off. Omit to toggle." },
    required: false,
    validate: (args) => !("enabled" in args) || typeof args.enabled === "boolean",
    invalid: "Pass a boolean enabled value, or omit it to toggle.",
    device: "the flashlight",
  },
  {
    name: "set_timer",
    label: "Ada timer",
    description: "Hand off an explicitly requested timer to Android Clock.",
    property: "duration_seconds",
    type: "integer",
    definition: { type: "integer", minimum: 1, maximum: 86400 },
    required: true,
    validate: ({ duration_seconds }) => Number.isInteger(duration_seconds) &&
      duration_seconds >= 1 && duration_seconds <= 86400,
    invalid: "Pass duration_seconds as a whole number from 1 to 86400.",
    device: "Clock",
  },
];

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
    const definitions = Array.isArray(tools) ? tools : [];
    const advertised = schemas.filter(({ name, property, type }) => definitions.some(
      (tool) => tool?.name === name && tool.parameters?.properties?.[property]?.type === type,
    )).map(({ name }) => name);
    const prior = turns.get(sessionKey);
    if (!client?.connId || typeof sessionKey !== "string" || !/^agent:[^:]+:ada-[0-9a-f-]+$/.test(sessionKey) ||
        typeof turn !== "string" || !uuid.test(turn) || !advertised.length || prior?.pending || prior?.nonce === turn) {
      respond(true, { ready: false });
      return;
    }
    turns.set(sessionKey, { nonce: turn, connection: client.connId, expires: now + expiresAfter, advertised });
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
        !["confirmed", "unavailable", "denied", "unconfirmed", "invalid_arguments", "unsupported", "handed_off"].includes(result.status) ||
        (result.status === "confirmed" && (pending.call.name !== "set_flashlight" || typeof result.enabled !== "boolean")) ||
        (result.status === "handed_off" && pending.call.name !== "set_timer")) {
      respond(true, { accepted: false });
      return;
    }
    pending.finish({ status: result.status, message: result.message, enabled: result.enabled });
    respond(true, { accepted: true });
  }, options);

  for (const schema of schemas) {
    const { name, label, description, property, definition, required, validate, invalid, device } = schema;
    api.registerTool((context) => ({
      name,
      label,
      description,
      parameters: {
        type: "object",
        additionalProperties: false,
        required: required ? ["ada_turn", property] : ["ada_turn"],
        properties: {
          ada_turn: { type: "string", description: "Copy the ada_turn value from the Ada turn instructions." },
          [property]: definition,
        },
      },
      async execute(_id, args) {
        const turn = turns.get(context.sessionKey);
        if (!turn || turn.nonce !== args.ada_turn || turn.expires <= Date.now() || turn.used ||
            !turn.advertised.includes(name)) {
          return unavailable();
        }
        const { ada_turn, ...toolArguments } = args;
        if (Object.keys(toolArguments).some((key) => key !== property) || !validate(toolArguments)) {
          return toolResult({ status: "invalid_arguments", message: invalid });
        }
        turn.used = true;
        const call = { callId: randomUUID(), name, arguments: toolArguments };
        const outcome = await new Promise((resolve) => {
          const finish = (result) => {
            clearTimeout(timer);
            delete turn.pending;
            resolve(result);
          };
          const timer = setTimeout(() => finish({
            status: "unconfirmed",
            message: `Ada did not return a device result. Check ${device} before trying again.`,
          }), 12_000);
          turn.pending = { call, finish };
        });
        return toolResult(outcome);
      },
    }));
  }
}
