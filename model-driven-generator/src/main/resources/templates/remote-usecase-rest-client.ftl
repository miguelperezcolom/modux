<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.${module.slug}.infra.out.remote;

import ${project.packageName}.${module.slug}.application.out.remote.${remote.className}Client;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Calls ${javaComment(remote.className)} on <#if remote.external!false>the external system </#if>${javaComment(remote.service)}: POST ${javaComment(remote.path)} at ${r"${"}${javaComment(remote.urlProperty)}${r"}"}. */
@Component
public class ${remote.className}RestClient implements ${remote.className}Client {

    final RestClient http;

<#assign propagate = (propagateIdentity!false) && !(remote.external!false)>
    public ${remote.className}RestClient(@Value("${r"${"}${jstr(remote.urlProperty)}:${jstr(remote.defaultUrl)}${r"}"}") String baseUrl<#if propagate>,
            org.springframework.core.env.Environment env</#if>) {
<#if propagate>
        var identity = new IdentityPropagation(env, <#if scopeHeader??>"${scopeHeader?j_string}"<#else>null</#if>);
</#if>
        // buffered: the body goes with its Content-Length, not chunked — not every server takes chunks
        this.http = RestClient.builder().baseUrl(baseUrl)
                .requestFactory(new org.springframework.http.client.BufferingClientHttpRequestFactory(
                        new org.springframework.http.client.SimpleClientHttpRequestFactory()))
<#if propagate>
                // the person who asked, on the other side too: its roles decide there as well — their
                // identity travels (IdentityPropagation), never their cookies or passwords
                .requestInterceptor((request, body, execution) -> {
                    identity.apply(request.getHeaders());
                    return execution.execute(request, body);
                })
<#elseif remote.external!false>
                // an external system: nothing of the caller's credentials travels to it
</#if>
                .build();
    }

    @Override
<#if remote.hasResponse>
    public Response call(Request request) {
        return http.post().uri("${jstr(remote.path)}").body(request).retrieve()
                .onStatus(status -> status.is4xxClientError(), (req, res) -> { throw rejected(res); })
                .body(Response.class);
    }
<#else>
    public void call(Request request) {
        http.post().uri("${jstr(remote.path)}").body(request).retrieve()
                .onStatus(status -> status.is4xxClientError(), (req, res) -> { throw rejected(res); })
                .toBodilessEntity();
    }
</#if>

    /**
     * The other side said no (a 4xx): the same business rule, with its message, for the person who
     * asked — not an unexpected error. The message is the problem's detail when there is one.
     */
    static ${project.packageName}.application.BusinessRuleException rejected(org.springframework.http.client.ClientHttpResponse response)
            throws java.io.IOException {
        var body = org.springframework.util.StreamUtils.copyToString(response.getBody(), java.nio.charset.StandardCharsets.UTF_8);
        var detail = java.util.regex.Pattern.compile("\"detail\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(body);
        var message = detail.find() ? unescape(detail.group(1))
                : body.isBlank() ? "${jstr(remote.service)} <#if uiEs>rechazó la petición<#else>rejected the request</#if> (" + response.getStatusCode().value() + ")" : body;
        return switch (response.getStatusCode().value()) {
            case 404 -> ${project.packageName}.application.BusinessRuleException.notFound(message);
            case 409 -> ${project.packageName}.application.BusinessRuleException.conflict(message);
            case 401, 403 -> ${project.packageName}.application.BusinessRuleException.forbidden(message);
            default -> ${project.packageName}.application.BusinessRuleException.invalid(message);
        };
    }

    private static String unescape(String json) {
        var out = new StringBuilder();
        var at = 0;
        while (at < json.length()) {
            var c = json.charAt(at);
            if (c != '\\' || at + 1 == json.length()) {
                out.append(c);
                at++;
                continue;
            }
            var next = json.charAt(at + 1);
            at += 2;
            switch (next) {
                case 'n' -> out.append('\n');
                case 't' -> out.append('\t');
                case 'u' -> {
                    out.append((char) Integer.parseInt(json.substring(at, at + 4), 16));
                    at += 4;
                }
                default -> out.append(next);
            }
        }
        return out.toString();
    }
}
