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
}
