<#assign types = {"string":"string", "integer":"number", "bool":"boolean"}>
import Fastify from "fastify";
<#if durable??>
import { Client } from "pg";
</#if>
<#if protectedApi>
import { permit } from "./modux_access.js";
</#if>
<#list ops as op>
<#if op.rule!false>
import { check as check${op.name} } from "./${slug?json_string}-custom/${profile?json_string}/rules/${op.name}.js";
</#if>
<#if op.custom>
import { handle as handle${op.name} } from "./${slug?json_string}-custom/${profile?json_string}/${op.name}.js";
</#if>
</#list>

const app = Fastify({ ajv: { customOptions: { coerceTypes: false, removeAdditional: false } } });
app.addHook("onRequest", async (_request, reply) => {
  reply.header("Cache-Control", "no-store");
});
app.setErrorHandler((error, _request, reply) => {
  // Do not reflect parser input, rejected values or custom exception messages.
  if (error instanceof Error && "statusCode" in error && typeof error.statusCode === "number"
      && error.statusCode >= 400 && error.statusCode < 500) {
    return reply.code(error.statusCode).send({ detail: "Invalid request" });
  }
  return reply.code(500).send({ detail: "Internal error" });
});
const types = {
  // Ajv uses Unicode mode. ECMAScript whitespace omits NEXT LINE and includes the byte order mark.
  string: { type: "string", pattern: /\P{White_Space}/u.source<#if durable??>, not: { pattern: "\\u0000" }</#if> },
  integer: { type: "integer", minimum: -2147483648, maximum: 2147483647 },
  bool: { type: "boolean" },
} as const;
<#list ops as op>

export interface ${op.name}Request {
<#list op.inputs as field>
<#if field.type == "children" || field.type == "object">
  ${field.name}: {
<#list field.fields as part>
    ${part.name}: ${types[part.type]};
</#list>
  }<#if field.type == "children">[]</#if>;
<#else>
  ${field.name}: ${types[field.type]};
</#if>
</#list>
}

export interface ${op.name}Response {
<#list op.outputs as field>
  ${field.name}: ${types[field.type]};
</#list>
}

app.post<{ Body: ${op.name}Request; Reply: { <#if op.inputs?filter(f -> f.type == "children")?has_content>400: { detail: string }; </#if><#if op.access?has_content>401: { detail: string }; 403: { detail: string }; </#if>200: ${op.name}Response;<#if op.rule!false> 422: { detail: string };</#if><#if op.custom || op.durable??> 500: { detail: string };</#if> 501: { detail: string } } }>(
  "${op.route?json_string}",
  {
<#if op.access?has_content>
    preHandler: async (request, reply) => {
      const status = await permit(request.headers.authorization, "${op.access.context}", "${op.access.permission}", <#if op.access.scopeField == "*">null<#else>request.body.${op.access.scopeField}</#if>);
      if (status) {
        if (status === 401) reply.header("WWW-Authenticate", "Bearer");
        return reply.status(status).send({ detail: status === 401 ? "Authentication required" : "Permission denied" });
      }
    },
</#if>
    schema: {
      body: {
        type: "object",
        additionalProperties: false,
        required: [<#list op.inputs as field>"${field.name}"<#sep>, </#sep></#list>],
        properties: {
<#list op.inputs as field>
<#if field.type == "children" || field.type == "object">
          ${field.name}: <#if field.type == "children">{ type: "array", minItems: 1, maxItems: 100, items: </#if>{
            type: "object",
            additionalProperties: false,
            required: [<#list field.fields as part>"${part.name}"<#sep>, </#sep></#list>],
            properties: {
<#list field.fields as part>
              ${part.name}: types.${part.type},
</#list>
            },
          }<#if field.type == "children"> }</#if>,
<#else>
          ${field.name}: types.${field.type},
</#if>
</#list>
        },
      },
    },
  },
  async (request, reply) => {
<#if op.durable??>
<#list op.inputs as field>
<#if field.type == "children">
    if (new Set(request.body.${field.name}.map(item => item.id)).size !== request.body.${field.name}.length) {
      return reply.code(400).send({ detail: "Invalid request" });
    }
</#if>
</#list>
    const unavailable = () => reply.code(500).send({ detail: "Persistence unavailable" });
    const { PGHOST, PGPORT, PGDATABASE, PGUSER, PGPASSWORD } = process.env;
    const port = Number(PGPORT);
    if (PGHOST !== "127.0.0.1" || !PGPORT?.match(/^[0-9]+$/) || port < 1 || port > 65535
        || !PGDATABASE?.trim() || !PGUSER?.trim() || !PGPASSWORD?.trim()) return unavailable();
<#if op.rule!false>
    let ruleStatus: 200 | 422 | 500 | 501 = 200;
    try {
      for (const ruleId of [<#list op.ruleNames as id>"${id?json_string}"<#sep>, </#sep></#list>]) {
        const decision = check${op.name}(ruleId, structuredClone(request.body));
        if (decision !== true) {
          ruleStatus = decision === null ? 501 : decision === false ? 422 : 500;
          break;
        }
      }
    } catch {
      ruleStatus = 500;
    }
</#if>
    const client = new Client({ host: PGHOST, port, database: PGDATABASE, user: PGUSER,
      password: PGPASSWORD, connectionTimeoutMillis: 5000, statement_timeout: 10000 });
    // Async connection errors are also delivered to the active query.
    client.on("error", () => {});
    try {
      await client.connect();
      const { rows } = await client.query<{ receipt: unknown }>(
        "SELECT ${durable.namespace}.submit<#if op.rule!false>_checked</#if>(CAST($1 AS jsonb), '${durable.contract}'<#if op.rule!false>, $2</#if>) AS receipt",
        [JSON.stringify(request.body)<#if op.rule!false>, ruleStatus</#if>]);
      const value = rows[0]?.receipt;
<#if op.rule!false>
      if (value === null && ruleStatus !== 200) {
        const detail = ruleStatus === 501 ? "Rule not implemented" :
          ruleStatus === 422 ? "Rule rejected" : "Rule evaluation failed";
        return reply.code(ruleStatus).send({ detail });
      }
</#if>
      if (value === null || typeof value !== "object" || Object.keys(value).length !== 3
          || !("id" in value) || value.id !== request.body.id
          || !("version" in value) || typeof value.version !== "number" || !Number.isInteger(value.version)
          || value.version < -2147483648 || value.version > 2147483647
          || !("status" in value) || typeof value.status !== "string"
          || !["accepted", "pending", "conflict", "invalid"].includes(value.status)) return unavailable();
      return reply.code(200).send({ id: value.id, version: value.version, status: value.status });
    } catch {
      return unavailable();
    } finally {
      await client.end().catch(() => {});
    }
<#elseif op.custom>
    const invalid = () => reply.code(500).send({ detail: "Invalid custom response" });
    let response: ${op.name}Response;
    try {
      const result = await handle${op.name}(request.body);
      if (result === null) return reply.code(501).send({ detail: "Implementation pending" });
      if (typeof result !== "object" || Array.isArray(result)
          || Object.keys(result).length !== ${op.outputs?size?c}
<#list op.outputs as field>
          || !Object.prototype.propertyIsEnumerable.call(result, "${field.name}")
</#list>
      ) return invalid();
      // Snapshot declared fields once. A hook's custom serializer must never define the wire response.
      response = {
<#list op.outputs as field>
        ${field.name}: result.${field.name},
</#list>
      };
      if (<#list op.outputs as field><#if field.type == "integer">!Number.isInteger(response.${field.name}) || response.${field.name} < -2147483648 || response.${field.name} > 2147483647<#else>typeof response.${field.name} !== "${types[field.type]}"</#if><#sep>
          || </#sep></#list>) return invalid();
    } catch {
      return invalid();
    }
    return reply.code(200).send(response);
<#else>
    return reply.code(200).send({
<#list op.bindings as binding>
      ${binding.target}: <#if binding.template>"${binding.prefix?json_string}" + request.body.${binding.source} + "${binding.suffix?json_string}"<#else>request.body.${binding.source}</#if>,
</#list>
    });
</#if>
  },
);
<#if (durable.childEdits)!false>
<#include "edit.ts.ftl">
</#if>
</#list>

await app.listen({ host: "127.0.0.1", port: Number(process.env.PORT ?? "${port?json_string}") });
