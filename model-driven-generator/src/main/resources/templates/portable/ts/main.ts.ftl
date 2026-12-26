<#assign types = {"string":"string", "integer":"number", "bool":"boolean"}>
import Fastify from "fastify";
<#list ops as op>
<#if op.custom>
import { handle as handle${op.name} } from "./${slug?json_string}-custom/${profile?json_string}/${op.name}.js";
</#if>
</#list>

const app = Fastify({ ajv: { customOptions: { coerceTypes: false, removeAdditional: false } } });
const types = {
  // Ajv uses Unicode mode. ECMAScript whitespace omits NEXT LINE and includes the byte order mark.
  string: { type: "string", pattern: /\P{White_Space}/u.source },
  integer: { type: "integer", minimum: -2147483648, maximum: 2147483647 },
  bool: { type: "boolean" },
} as const;
<#list ops as op>

export interface ${op.name}Request {
<#list op.inputs as field>
  ${field.name}: ${types[field.type]};
</#list>
}

export interface ${op.name}Response {
<#list op.outputs as field>
  ${field.name}: ${types[field.type]};
</#list>
}

app.post<{ Body: ${op.name}Request; Reply: { 200: ${op.name}Response; 501: { detail: string } } }>(
  "${op.route?json_string}",
  {
    schema: {
      body: {
        type: "object",
        additionalProperties: false,
        required: [<#list op.inputs as field>"${field.name}"<#sep>, </#sep></#list>],
        properties: {
<#list op.inputs as field>
          ${field.name}: types.${field.type},
</#list>
        },
      },
    },
  },
  async (request, reply) => {
<#if op.custom>
    const result = await handle${op.name}(request.body);
    if (result === null) return reply.code(501).send({ detail: "Implementation pending" });
    return reply.code(200).send(result);
<#else>
    return reply.code(200).send({
<#list op.bindings as binding>
      ${binding.target}: <#if binding.template>"${binding.prefix?json_string}" + request.body.${binding.source} + "${binding.suffix?json_string}"<#else>request.body.${binding.source}</#if>,
</#list>
    });
</#if>
  },
);
</#list>

await app.listen({ host: "127.0.0.1", port: Number(process.env.PORT ?? "${port?json_string}") });
