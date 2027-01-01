app.patch<{ Body: Record<string, unknown> }>("${op.route?json_string}", async (request, reply) => {
  const edit = request.body;
  if (!edit || typeof edit.id !== "string"<#if op.access?has_content> || typeof edit.tenant !== "string"</#if>) {
    return reply.code(400).send({ detail: "Invalid request" });
  }
<#if op.access?has_content>
  const denied = await permit(request.headers.authorization, "${op.access.context}", "${op.access.permission}", edit.tenant);
  if (denied) {
    if (denied === 401) reply.header("WWW-Authenticate", "Bearer");
    return reply.status(denied).send({ detail: denied === 401 ? "Authentication required" : "Permission denied" });
  }
</#if>
  const unavailable = () => reply.code(500).send({ detail: "Persistence unavailable" });
  const { PGHOST, PGPORT, PGDATABASE, PGUSER, PGPASSWORD } = process.env;
  const port = Number(PGPORT);
  if (PGHOST !== "127.0.0.1" || !PGPORT?.match(/^[0-9]+$/) || port < 1 || port > 65535
      || !PGDATABASE?.trim() || !PGUSER?.trim() || !PGPASSWORD?.trim()) return unavailable();
  const client = new Client({ host: PGHOST, port, database: PGDATABASE, user: PGUSER,
    password: PGPASSWORD, connectionTimeoutMillis: 5000, statement_timeout: 10000 });
  client.on("error", () => {});
  try {
    await client.connect();
    const wire = JSON.stringify(edit);
    const { rows } = await client.query<{ result: { candidate?: ${op.name}Request; receipt?: ${op.name}Response; bad?: boolean } }>(
      "SELECT ${durable.namespace}.prepare_edit($1, '${durable.contract}') AS result", [wire]);
    const prepared = rows[0].result;
    if (prepared.bad) return reply.code(400).send({ detail: "Invalid request" });
    let receipt = prepared.receipt;
    if (prepared.candidate) {
      let status: number = 200;
<#if op.rule!false>
      try {
        for (const id of [<#list op.ruleNames as id>"${id?json_string}"<#sep>, </#sep></#list>]) {
          const decision = check${op.name}(id, structuredClone(prepared.candidate));
          if (decision !== true) {
            status = decision === null ? 501 : decision === false ? 422 : 500;
            break;
          }
        }
      } catch {
        status = 500;
      }
</#if>
      const response = await client.query<{ receipt: ${op.name}Response }>(
        "SELECT ${durable.namespace}.submit_edit($1, '${durable.contract}', $2, $3) AS receipt",
        [wire, JSON.stringify(prepared.candidate), status]);
      receipt = response.rows[0].receipt;
      if (receipt === null && status !== 200) {
        const detail = status === 501 ? "Rule not implemented" : status === 422 ? "Rule rejected" : "Rule evaluation failed";
        return reply.code(status).send({ detail });
      }
    }
    if (!receipt || receipt.id !== edit.id || !Number.isInteger(receipt.version) ||
        !["accepted", "pending", "conflict", "invalid"].includes(receipt.status)) return unavailable();
    return reply.code(200).send({ id: receipt.id, version: receipt.version, status: receipt.status });
  } catch {
    return unavailable();
  } finally {
    await client.end().catch(() => {});
  }
});
