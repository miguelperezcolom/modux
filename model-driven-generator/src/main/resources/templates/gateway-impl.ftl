package ${project.packageName}.${module.slug}.infra.out.gateway;
<#macro jtype t><#if t=="string"||t=="json">String<#elseif t=="integer">Integer<#elseif t=="number"||t=="money">BigDecimal<#elseif t=="bool">Boolean<#elseif t=="date">LocalDate<#elseif t=="time">LocalTime<#elseif t=="dateTime">LocalDateTime<#else>String</#if></#macro>
<#assign hasDate=false><#assign hasTime=false><#assign hasDateTime=false><#assign hasBigDecimal=false>
<#if gateway.operations?has_content>
<#list gateway.operations as op>
<#if op.inputModel?? && op.inputModel.fields?has_content><#list op.inputModel.fields as field><#if field.basicType><#if field.type=="date"><#assign hasDate=true></#if><#if field.type=="time"><#assign hasTime=true></#if><#if field.type=="dateTime"><#assign hasDateTime=true></#if><#if field.type=="number"||field.type=="money"><#assign hasBigDecimal=true></#if></#if></#list></#if>
<#if op.parameters?has_content><#list op.parameters as p><#if p.type=="date"><#assign hasDate=true></#if><#if p.type=="time"><#assign hasTime=true></#if><#if p.type=="dateTime"><#assign hasDateTime=true></#if><#if p.type=="number"||p.type=="money"><#assign hasBigDecimal=true></#if></#list></#if>
</#list>
</#if>

import ${project.packageName}.${module.slug}.application.out.${gateway.name?cap_first}Gateway;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
<#if hasDate>import java.time.LocalDate;
</#if><#if hasTime>import java.time.LocalTime;
</#if><#if hasDateTime>import java.time.LocalDateTime;
</#if><#if hasBigDecimal>import java.math.BigDecimal;
</#if>

@Component<#if beanName??>("${jstr(beanName)}")</#if>
@RequiredArgsConstructor
public class ${gateway.name?cap_first}GatewayImpl implements ${gateway.name?cap_first}Gateway {

    final RestTemplate restTemplate;

    // The model's baseUrl is the local-run default; each environment overrides it via
    // property (docker-compose injects MODUX_GATEWAY_${javaComment(gateway.name?upper_case?replace("[^A-Z0-9]","",'r'))}_BASEURL).
    @org.springframework.beans.factory.annotation.Value("${r"${"}modux.gateway.${jstr(gateway.name?lower_case?replace("[^a-z0-9]","",'r'))}.base-url:${jstr(gateway.baseUrl!'')}}")
    private String baseUrl;
<#assign __gw = gateway.name?lower_case?replace("[^a-z0-9]","",'r')>
<#assign __auth = (gateway.authType)!''>
    // Credentials never live in the model or the code: each comes from configuration
    // (modux.gateway.${javaComment(__gw)}.* — or the environment, MODUX_GATEWAY_${javaComment(__gw?upper_case)}_*).
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.core.env.Environment environment;
<#if __auth == "OAuth2ClientCredentials">

    // OAuth2 client credentials: one token, reused until a minute before it expires.
    private String accessToken;
    private java.time.Instant accessTokenExpiry = java.time.Instant.EPOCH;
</#if>

    private String setting(String key, String defaultValue) {
        return environment.getProperty("modux.gateway.${jstr(__gw)}." + key, defaultValue);
    }

    private GatewayHubTelemetry hub;

    @jakarta.annotation.PostConstruct
    void configureHub() {
        hub = GatewayHubTelemetry.open("${jstr(__gw)}", key -> setting("hub." + key, ""));
    }

    @jakarta.annotation.PreDestroy
    void stopHub() {
        if (hub != null) hub.close();
    }

    /** Fixed headers every call carries (an application key, a tenant id): modux.gateway.${javaComment(__gw)}.headers.{name}. */
    private java.util.Map<String, String> fixedHeaders(String group) {
        return org.springframework.boot.context.properties.bind.Binder.get(environment)
                .bind("modux.gateway.${jstr(__gw)}." + group, org.springframework.boot.context.properties.bind.Bindable.mapOf(String.class, String.class))
                .orElse(java.util.Map.of());
    }

    private org.springframework.http.HttpHeaders authHeaders() {
        var headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        fixedHeaders("headers").forEach(headers::set);
<#if gateway.authApiKeyHeaderName?? && gateway.authApiKeyHeaderName?has_content>
        var apiKey = setting("api-key", "");
        if (!apiKey.isBlank()) headers.set("${jstr(gateway.authApiKeyHeaderName)}", apiKey);
</#if>
<#if __auth == "BearerToken">
        headers.setBearerAuth(setting("bearer-token", ""));
<#elseif __auth == "Basic">
        headers.setBasicAuth(setting("username", ""), setting("password", ""));
<#elseif __auth == "OAuth2ClientCredentials">
        headers.setBearerAuth(token());
</#if>
        return headers;
    }
<#if __auth == "OAuth2ClientCredentials">

    /**
     * The access token, asked for again a minute before it expires. The client authenticates with
     * HTTP Basic (modux.gateway.${javaComment(__gw)}.client-auth=basic, the default) or in the form (=body).
     */
    private synchronized String token() {
        if (accessToken != null && java.time.Instant.now().isBefore(accessTokenExpiry)) return accessToken;
        var headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_FORM_URLENCODED);
        fixedHeaders("token-headers").forEach(headers::set);
<#if gateway.authApiKeyHeaderName?? && gateway.authApiKeyHeaderName?has_content>
        var apiKey = setting("api-key", "");
        if (!apiKey.isBlank()) headers.set("${jstr(gateway.authApiKeyHeaderName)}", apiKey);
</#if>
        var form = new org.springframework.util.LinkedMultiValueMap<String, String>();
        form.add("grant_type", "client_credentials");
        var scopes = setting("scopes", "${(gateway.authOAuth2Scopes!'')?j_string}");
        if (!scopes.isBlank()) form.add("scope", scopes);
        var clientId = setting("client-id", "");
        var clientSecret = setting("client-secret", "");
        if ("body".equalsIgnoreCase(setting("client-auth", "basic"))) {
            form.add("client_id", clientId);
            form.add("client_secret", clientSecret);
        } else {
            headers.setBasicAuth(clientId, clientSecret);
        }
        @SuppressWarnings("unchecked")
        var response = (java.util.Map<String, Object>) restTemplate.postForObject(
                setting("token-url", "${(gateway.authOAuth2TokenUrl!'')?j_string}"),
                new org.springframework.http.HttpEntity<>(form, headers), java.util.Map.class);
        if (response == null || response.get("access_token") == null) {
            throw new IllegalStateException("${jstr(gateway.name)}: the token endpoint answered no access_token");
        }
        accessToken = String.valueOf(response.get("access_token"));
        var expiresIn = response.get("expires_in") instanceof Number n ? n.longValue() : 3600L;
        accessTokenExpiry = java.time.Instant.now().plusSeconds(Math.max(0, expiresIn - 60));
        return accessToken;
    }
</#if>

<#if gateway.operations?has_content>
<#list gateway.operations as op>
<#assign __m = (op.httpMethod!'GET')?upper_case>
<#assign __url = 'baseUrl + "' + (op.path!('/' + op.name?lower_case?replace("[^a-z0-9]","-",'r'))) + '"'>
    @Override
    public <#if op.outputClass??>${dtoPackage}.${op.outputClass}<#else>void</#if> ${op.name?uncap_first}(<#assign __f=true><#if op.parameters?has_content><#list op.parameters as p><#if !__f>, </#if><@jtype p.type/> ${p.argName}<#assign __f=false></#list></#if><#if op.inputModel?? && op.inputModel.fields?has_content><#list op.inputModel.fields as f><#if !__f>, </#if><#if f.javaType??>${f.javaType} ${f.param}<#elseif f.basicType><@jtype f.type/> ${f.name}<#elseif (f.type!"") == "array">String ${f.name}<#else>String ${f.name}Id</#if><#assign __f=false></#list></#if>) {
        var requestHeaders = authHeaders();
<#if op.parameters?has_content>
<#list op.parameters as p>
<#if p.location == "header">
        requestHeaders.set("${jstr(p.name)}", String.valueOf(${p.argName}));
<#elseif p.location == "cookie">
        requestHeaders.add("Cookie", "${jstr(p.name)}=" + String.valueOf(${p.argName}));
</#if>
</#list>
</#if>
        var uriVariables = new java.util.HashMap<String, Object>();
<#if op.parameters?has_content>
<#list op.parameters as p>
<#if p.location != "header" && p.location != "cookie">
        uriVariables.put("${jstr(p.name)}", ${p.argName});
</#if>
</#list>
</#if>
        var requestBody = new java.util.HashMap<String, Object>();
<#if op.inputModel?? && op.inputModel.fields?has_content>
<#list op.inputModel.fields as f>
        <#assign __v><#if f.param??>${f.param}<#else>${f.name}<#if !f.basicType && (f.type!"") != "array">Id</#if></#if></#assign>
        if (${__v} != null) requestBody.put("${jstr(f.name)}", ${__v});
</#list>
</#if>
        var requestEntity = new org.springframework.http.HttpEntity<Object>(requestBody, requestHeaders);
        // the query carries only the parameters that have a value (an empty one is not «any»)
        var uriBuilder = org.springframework.web.util.UriComponentsBuilder.fromUriString(${__url});
<#if op.parameters?has_content>
<#list op.parameters as p>
<#if p.location == "query">
        if (${p.argName} != null) uriBuilder.queryParam("${jstr(p.name)}", "{${jstr(p.name)}}");
</#if>
</#list>
</#if>
        var uri = uriBuilder.buildAndExpand(uriVariables).encode().toUri();   // as RestTemplate did: only what is illegal in each part
<#if op.outputClass??>
        return GatewayHubTelemetry.observe(this.hub, "${jstr(op.name)}", () -> restTemplate.exchange(uri, org.springframework.http.HttpMethod.${__m}, requestEntity, ${dtoPackage}.${op.outputClass}.class)).getBody();
<#else>
        GatewayHubTelemetry.observe(this.hub, "${jstr(op.name)}", () -> restTemplate.exchange(uri, org.springframework.http.HttpMethod.${__m}, requestEntity, Void.class));
</#if>
    }

</#list>
<#else>
    // TODO: implement gateway operations
</#if>
}
