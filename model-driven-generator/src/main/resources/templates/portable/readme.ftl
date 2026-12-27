# Portable HTTP services

These experimental services bind to loopback. Set `PORT` to override a service's port.
Run each command in its service directory. Shared Spring deployment artifacts are omitted.

<#list services as service>
## ${service.slug}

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
