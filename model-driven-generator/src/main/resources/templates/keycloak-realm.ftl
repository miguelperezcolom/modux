<#-- the system identity is no person: it has no user with a password everybody knows -->
<#assign people = roles?filter(r -> !["system", "sistema"]?seq_contains(r?lower_case?replace("[^a-z0-9]","",'r')))>
<#-- a person's token carries, in its audience, every service (each takes only tokens meant for it) and,
     with agents, Baton's runtime and api-mcp (which exchange it to act on behalf of that person) -->
<#assign audiences = appClients?map(a -> a.clientId) + (baton!false)?then(["baton-agent", "baton-api-mcp"], [])>
<#macro audienceMappers names>
      "protocolMappers": [
<#if contents!false>
        { "name": "groups", "protocol": "openid-connect", "protocolMapper": "oidc-group-membership-mapper",
          "config": { "claim.name": "groups", "full.path": "false", "access.token.claim": "true", "id.token.claim": "false" } }<#if names?has_content>,</#if>
</#if>
<#list names as n>
        { "name": "${n?json_string} audience", "protocol": "openid-connect", "protocolMapper": "oidc-audience-mapper",
          "config": { "included.client.audience": "${n?json_string}", "access.token.claim": "true", "id.token.claim": "false" } }<#sep>,</#sep>
</#list>
      ]
</#macro>
{
  "realm": "${idp.realm?json_string}",
  "enabled": true,
  "displayName": "${project.name?json_string}",
  "roles": {
    "realm": [
<#list roles as r>
      { "name": "${r?json_string}" }<#sep>,</#sep>
</#list>
<#if baton!false>
      <#if roles?has_content>,</#if>{ "name": "workflow-agent-executor", "description": "EventConductor and Baton's durable worker: the published workflow agents." }
</#if>
    ]
  },
  "users": [
<#list people as r>
    {
      "username": "${r?lower_case?replace("[^a-z0-9]","",'r')}",
      "enabled": true,
      "emailVerified": true,
      "firstName": "${r?lower_case?cap_first?json_string}",
      "lastName": "${project.name?json_string}",
      "email": "${r?lower_case?replace("[^a-z0-9]","",'r')}@example.com",
      "credentials": [{ "type": "password", "value": "${r"${"}MODUX_USER_${r?upper_case?replace("[^A-Z0-9]","_",'r')}_PASSWORD${r"}"}", "temporary": false }],
      "realmRoles": ["${r?json_string}"]
    }<#sep>,</#sep>
</#list>
<#if baton!false>
    <#if people?has_content>,</#if>{
      "username": "service-account-workflow-agent-executor",
      "enabled": true,
      "serviceAccountClientId": "workflow-agent-executor",
      "realmRoles": ["workflow-agent-executor"]
    }
</#if>
  ],
  "clients": [
<#if hasShell>
    {
      "clientId": "shell",
      "publicClient": true,
      "standardFlowEnabled": true,
      "directAccessGrantsEnabled": false,
      "rootUrl": "http://localhost:8088",
      "redirectUris": ["http://localhost:8088/*", "http://localhost:8100/*"],
      "webOrigins": ["+"],
      "attributes": { "pkce.code.challenge.method": "S256", "post.logout.redirect.uris": "+" },
<@audienceMappers audiences/>
    }<#if appClients?has_content || (baton!false)>,</#if>
</#if>
<#list appClients as a>
    {
      "clientId": "${a.clientId?json_string}",
      "publicClient": true,
      "standardFlowEnabled": true,
      "directAccessGrantsEnabled": false,
      "rootUrl": "http://localhost:${a.port?c}",
      "redirectUris": ["http://localhost:${a.port?c}/*", "http://localhost:8088/_${a.clientId?json_string}/*", "http://localhost:8088/*"],
      "webOrigins": ["+"],
      "attributes": { "pkce.code.challenge.method": "S256", "post.logout.redirect.uris": "+" },
<@audienceMappers audiences/>
    }<#sep>,</#sep>
</#list>
<#if baton!false>
    <#if appClients?has_content>,</#if>
    {
      "clientId": "baton-agent",
      "name": "Baton agent runtime: exchanges a person's token for one api-mcp alone accepts",
      "publicClient": false,
      "secret": "${r"${"}BATON_AGENT_CLIENT_SECRET${r"}"}",
      "standardFlowEnabled": false,
      "directAccessGrantsEnabled": false,
      "serviceAccountsEnabled": false,
      "attributes": { "standard.token.exchange.enabled": "true" },
<@audienceMappers ["baton-api-mcp"]/>
    },
    {
      "clientId": "baton-api-mcp",
      "name": "Baton api-mcp: exchanges a person's token for one the service alone accepts (TOKEN_EXCHANGE)",
      "publicClient": false,
      "secret": "${r"${"}BATON_API_MCP_CLIENT_SECRET${r"}"}",
      "standardFlowEnabled": false,
      "directAccessGrantsEnabled": false,
      "serviceAccountsEnabled": false,
      "attributes": { "standard.token.exchange.enabled": "true" },
<@audienceMappers appClients?map(a -> a.clientId)/>
    },
    {
      "clientId": "workflow-agent-executor",
      "name": "EventConductor's AGENT step and Baton's durable worker (exchanges for api-mcp on behalf of the process's initiator)",
      "publicClient": false,
      "secret": "${r"${"}BATON_WORKFLOW_CLIENT_SECRET${r"}"}",
      "standardFlowEnabled": false,
      "directAccessGrantsEnabled": false,
      "serviceAccountsEnabled": true,
      "attributes": { "standard.token.exchange.enabled": "true" },
      "protocolMappers": [
        { "name": "workflow-agent-executor audience", "protocol": "openid-connect", "protocolMapper": "oidc-audience-mapper",
          "config": { "included.custom.audience": "workflow-agent-executor", "access.token.claim": "true", "id.token.claim": "false" } },
        { "name": "baton-api-mcp audience", "protocol": "openid-connect", "protocolMapper": "oidc-audience-mapper",
          "config": { "included.client.audience": "baton-api-mcp", "access.token.claim": "true", "id.token.claim": "false" } }
      ]
    }
</#if>
  ]
}
