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
    properties: { enabled: { type: "boolean", description: "True for on, false for off. Omit to toggle." } },
    required: [],
    validate: (args) => !("enabled" in args) || typeof args.enabled === "boolean",
    invalid: "Pass a boolean enabled value, or omit it to toggle.",
    device: "the flashlight",
  },
  {
    name: "set_timer",
    label: "Ada timer",
    description: "Hand off an explicitly requested timer to Android Clock.",
    properties: { duration_seconds: { type: "integer", minimum: 1, maximum: 86400 } },
    required: ["duration_seconds"],
    validate: ({ duration_seconds }) => Number.isInteger(duration_seconds) &&
      duration_seconds >= 1 && duration_seconds <= 86400,
    invalid: "Pass duration_seconds as a whole number from 1 to 86400.",
    device: "Clock",
  },
  {
    name: "set_alarm",
    label: "Ada alarm",
    description: "Hand off one alarm for the next occurrence of a local time to Android Clock.",
    properties: {
      hour: { type: "integer", minimum: 0, maximum: 23 },
      minute: { type: "integer", minimum: 0, maximum: 59 },
    },
    required: ["hour", "minute"],
    validate: ({ hour, minute }) => Number.isInteger(hour) && hour >= 0 && hour <= 23 &&
      Number.isInteger(minute) && minute >= 0 && minute <= 59,
    invalid: "Pass whole numbers for hour (0 to 23) and minute (0 to 59).",
    device: "Clock",
  },
];

export default function register(api) {
  const turns = new Map();
  const catalogs = new Map();
  const options = { scope: "operator.write" };

  function liveTurn(params, client) {
    const turn = turns.get(params.sessionKey);
    return turn && turn.expires > Date.now() && turn.connection === client?.connId &&
      turn.nonce === params.turn ? turn : undefined;
  }

  api.registerGatewayMethod("ada-phone.arm", ({ params, client, respond }) => {
    const now = Date.now();
    for (const [key, turn] of turns) {
      if (turn.expires <= now && !turn.pending) turns.delete(key);
    }
    for (const [key, catalog] of catalogs) {
      if (catalog.expires <= now) catalogs.delete(key);
    }
    const { sessionKey, turn, tools, catalogId, dispatcher } = params;
    const generic = dispatcher === "ada_phone_call";
    const caching = generic && typeof catalogId === "string" && uuid.test(catalogId);
    const prior = turns.get(sessionKey);
    if (!client?.connId || typeof sessionKey !== "string" || !/^agent:[^:]+:ada-[0-9a-f-]+$/.test(sessionKey) ||
        typeof turn !== "string" || !uuid.test(turn) || prior?.pending || prior?.nonce === turn) {
      respond(true, { ready: false });
      return;
    }
    const cached = caching ? catalogs.get(sessionKey) : undefined;
    let advertised;
    if (tools === undefined && cached?.id === catalogId && cached?.connection === client.connId) {
      advertised = cached.definitions;
    } else if (Array.isArray(tools) && tools.length <= 64) {
      if (generic && JSON.stringify(tools).length <= 32768) {
        advertised = new Map(tools.filter((tool) =>
          typeof tool?.name === "string" && /^[a-z][a-z0-9_]{0,63}$/.test(tool.name),
        ).map((tool) => [tool.name, tool]));
      } else if (!generic) {
        advertised = new Map(schemas.filter(({ name, properties }) => tools.some(
          (tool) => tool?.name === name && Object.entries(properties).every(
            ([key, definition]) => tool.parameters?.properties?.[key]?.type === definition.type,
          ),
        )).map(({ name }) => [name, null]));
      }
    }
    if (!advertised?.size) {
      respond(true, { ready: false });
      return;
    }
    if (caching) {
      catalogs.delete(sessionKey);
      catalogs.set(sessionKey, {
        id: catalogId, connection: client.connId, definitions: advertised, expires: now + 900_000,
      });
      if (catalogs.size > 128) catalogs.delete(catalogs.keys().next().value);
    }
    turns.set(sessionKey, { nonce: turn, connection: client.connId, expires: now + expiresAfter, advertised, generic });
    respond(true, generic ? { ready: true, dispatcher, catalogLookup: true } : { ready: true });
  }, options);

  api.registerGatewayMethod("ada-phone.poll", ({ params, client, respond }) => {
    const call = liveTurn(params, client)?.pending?.call;
    respond(true, call ? { call } : {});
  }, options);

  api.registerGatewayMethod("ada-phone.result", ({ params, client, respond }) => {
    const turn = liveTurn(params, client);
    const pending = turn?.pending;
    const { result } = params;
    if (!pending || pending.call.callId !== params.callId || !result ||
        typeof result.message !== "string" || result.message.length > 500 ||
        !["confirmed", "unavailable", "denied", "unconfirmed", "invalid_arguments", "unsupported", "handed_off"].includes(result.status) ||
        (!turn.generic && result.status === "confirmed" && (pending.call.name !== "set_flashlight" || typeof result.enabled !== "boolean")) ||
        (!turn.generic && result.status === "handed_off" && pending.call.name === "set_flashlight")) {
      respond(true, { accepted: false });
      return;
    }
    pending.finish({ status: result.status, message: result.message, enabled: result.enabled });
    respond(true, { accepted: true });
  }, options);

  async function deliver(turn, name, toolArguments, device) {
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
  }

  api.registerTool((context) => ({
    name: "ada_phone_call",
    label: "Ada phone action",
    description: "Read the schema or run an Android tool advertised by Ada for this turn.",
    parameters: {
      type: "object",
      additionalProperties: false,
      required: ["ada_turn", "tool", "arguments_json"],
      properties: {
        ada_turn: { type: "string", description: "Copy the ada_turn value from the Ada turn instructions." },
        tool: { type: "string", description: "The exact tool name from the current Ada catalog." },
        arguments_json: { type: "string", description: "An empty string reads the selected tool schema. A JSON object string executes the tool." },
      },
    },
    async execute(_id, args) {
      const turn = turns.get(context.sessionKey);
      const definition = turn?.advertised.get(args.tool);
      if (!turn?.generic || turn.nonce !== args.ada_turn || turn.expires <= Date.now() || !definition) {
        return unavailable();
      }
      if (args.arguments_json === "") return toolResult({ status: "schema", definition });
      if (turn.used) return unavailable();
      let parsed;
      try {
        if (typeof args.arguments_json === "string" && args.arguments_json.length <= 16384) {
          parsed = JSON.parse(args.arguments_json);
        }
      } catch {
        // The client receives only well-formed object arguments.
      }
      if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
        return toolResult({ status: "invalid_arguments", message: "Pass a JSON object encoded as arguments_json." });
      }
      return deliver(turn, args.tool, parsed, "the phone");
    },
  }));

  for (const schema of schemas) {
    const { name, label, description, properties, required, validate, invalid, device } = schema;
    api.registerTool((context) => ({
      name,
      label,
      description,
      parameters: {
        type: "object",
        additionalProperties: false,
        required: ["ada_turn", ...required],
        properties: {
          ada_turn: { type: "string", description: "Copy the ada_turn value from the Ada turn instructions." },
          ...properties,
        },
      },
      async execute(_id, args) {
        const turn = turns.get(context.sessionKey);
        if (!turn || turn.nonce !== args.ada_turn || turn.expires <= Date.now() || turn.used ||
            turn.generic || !turn.advertised.has(name)) {
          return unavailable();
        }
        const { ada_turn, ...toolArguments } = args;
        if (Object.keys(toolArguments).some((key) => !Object.hasOwn(properties, key)) || !validate(toolArguments)) {
          return toolResult({ status: "invalid_arguments", message: invalid });
        }
        return deliver(turn, name, toolArguments, device);
      },
    }));
  }
}
