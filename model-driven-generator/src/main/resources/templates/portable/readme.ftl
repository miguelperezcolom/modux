# Portable HTTP services

These experimental services bind to loopback. Set `PORT` to override a service's port.
Run each command in its service directory. Shared Spring deployment artifacts are omitted.

<#list services as service>
## ${service.slug}
<#if service.ops[0].durable??>
<#if service.ops[0].durable.tenancy??>
Run one instance per tenant. The signed string claim `tenantId` must equal the fixed `PGDATABASE` slug. Use `tenant:<slug>` as the request's tenant scope. Keep database roles and event destinations separate per tenant.
</#if>
<#list service.ops[0].inputs as field>
<#if field.referenceMaxAgeSeconds??>
For `${field.name}`, schedule `python3 sync_references.py ${field.referenceNamespace}` with psycopg 3 on a trusted worker. Set SOURCE_DSN and RECEIVER_DSN through its environment. Use the same tenant name in both databases when isolated. Refresh more frequently than ${field.referenceMaxAgeSeconds?c} seconds. Missing, stale, pending and tombstoned references return an invalid receipt. Changes at the source can remain invisible within this window. Retain the source outbox and tombstones. Purging history can block refreshes or omit keys.
<#elseif field.referenceNamespace??>
Deploy `${field.referenceNamespace}` in this same database first. New writes require a committed reference in `${field.name}`. Only share schemas inside a single trust boundary.
</#if>
</#list>
<#if service.ops[0].rule!false>
Implement <#list service.ops[0].ruleNames as rule>`${rule}`<#sep>, </#list> under `${service.slug}-custom` before accepting new commands. Keep checks pure. Limit `submit_checked` to trusted services. When migrating an existing service, retire the old `submit(jsonb,text)` function and its grants before reopening writes.
</#if>
Install `durable.sql` once with `psql -X -1 -v ON_ERROR_STOP=1 -f durable.sql`. Set `PGHOST=127.0.0.1`, `PGPORT`, `PGDATABASE`, `PGUSER` and `PGPASSWORD`. Keep credentials outside the project. Drive the projection and pending saga from a trusted worker. The HTTP receipt only acknowledges the transaction.
</#if>

```sh
${service.command}
```

<#list service.ops as operation>
- POST `${operation.route}` — ${operation.name}<#if operation.access?has_content> (JWT, `${operation.access.context}:${operation.access.permission}`, scope `${operation.access.scopeField}`)</#if><#if operation.custom> (custom hook)</#if>
</#list>

</#list>
Review each service’s `openapi.json` for its public contract and `.modux/portable.json` for the generation plan. Pending hooks return HTTP 501.
Edit only the active hook files under the service's `-custom` directory. Generated sources and
pristine scaffold copies are replaced on regeneration. AI proposals are plain text for review.
