{
  "realm": "${idp.realm?json_string}",
  "enabled": true,
  "displayName": "${project.name?json_string}",
  "sslRequired": "external",
  "registrationAllowed": false,
  "bruteForceProtected": true,
  "smtpServer": { "host": "${r"${MODUX_SMTP_HOST:localhost}"}", "port": "${r"${MODUX_SMTP_PORT:1025}"}", "from": "${r"${MODUX_SMTP_FROM:access@example.com}"}",
    "auth": "${r"${MODUX_SMTP_AUTH:false}"}", "user": "${r"${MODUX_SMTP_USER:}"}", "password": "${r"${MODUX_SMTP_PASSWORD:}"}", "starttls": "${r"${MODUX_SMTP_STARTTLS:false}"}" },
  "users": [
    {
      "username": "admin@example.com",
      "email": "admin@example.com",
      "enabled": true,
      "emailVerified": true,
      "firstName": "First",
      "lastName": "Administrator",
      "credentials": [{ "type": "password", "value": "${r"${MODUX_USER_ADMIN_PASSWORD}"}", "temporary": false }]
    },
    {
      "username": "service-account-access-provisioner",
      "enabled": true,
      "serviceAccountClientId": "access-provisioner",
      "clientRoles": { "realm-management": ["manage-users"] }
    }
  ],
  "clients": [
    {
      "clientId": "${gatewayClient?json_string}",
      "name": "Where people sign in: the gateway",
      "publicClient": true,
      "standardFlowEnabled": true,
      "directAccessGrantsEnabled": false,
      "rootUrl": "${r"${MODUX_PUBLIC_URL:http://localhost:8088}"}",
      "redirectUris": ["${r"${MODUX_PUBLIC_URL:http://localhost:8088}"}/login/oauth2/code/modux"],
      "webOrigins": [],
      "attributes": { "pkce.code.challenge.method": "S256", "post.logout.redirect.uris": "${r"${MODUX_PUBLIC_URL:http://localhost:8088}"}/" },
      "protocolMappers": [
        { "name": "${authorization.externalAudience?json_string} audience", "protocol": "openid-connect", "protocolMapper": "oidc-audience-mapper",
          "config": { "included.custom.audience": "${authorization.externalAudience?json_string}", "access.token.claim": "true", "id.token.claim": "false" } }
      ]
    },
<#list [["permission-reader", "The gateways: they ask what a subject may do, and nothing else", "MODUX_PERMISSION_READER_SECRET", true], ["catalog-publisher", "Releases: they publish the permissions each context declares", "MODUX_CATALOG_PUBLISHER_SECRET", true], ["access-provisioner", "The Access service: it creates and disables the accounts of this realm", "MODUX_PROVISIONER_SECRET", false]] as c>
    {
      "clientId": "${c[0]}",
      "name": "${c[1]}",
      "publicClient": false,
      "secret": "${r"${"}${c[2]}}",
      "standardFlowEnabled": false,
      "directAccessGrantsEnabled": false,
      "serviceAccountsEnabled": true<#if c[3]>,
      "protocolMappers": [
        { "name": "access-permissions audience", "protocol": "openid-connect", "protocolMapper": "oidc-audience-mapper",
          "config": { "included.custom.audience": "access-permissions", "access.token.claim": "true", "id.token.claim": "false" } }
      ]</#if>
    }<#sep>,</#sep>
</#list>
  ]
}
