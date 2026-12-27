package ${project.packageName}.infra.in.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Spring Security configuration with role constants.
 * Generated from RoleEntity definitions<#if idp??> and the model's identity provider
 * («${javaComment(idp.name)}», ${javaComment(idp.type)})</#if>.
 */
<#macro apiMatcherList>"/mateu/**", "/*/mateu/**", "/mcp", "/mcp/**"<#list apiPrefixes![] as p>, "${p?j_string}"</#list><#if soap!false>, "/ws/**"</#if></#macro>
<#macro publicEndpointRules>
<#list publicEndpoints![] as e>
                // ${e.useCase?replace("[^A-Za-z0-9 _-]", "", "r")}: declared public in the model (publicAccess)
                .requestMatchers(org.springframework.http.HttpMethod.${e.method}, "${e.path?j_string}").permitAll()
</#list>
</#macro>
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

<#if roles?has_content>
<#list roles as role>
    public static final String ROLE_${role.name?upper_case?replace("[^A-Z0-9]","_",'r')} = "ROLE_${jstr(role.name?upper_case?replace("[^A-Z0-9]","_",'r'))}";
</#list>
<#else>
    // No roles defined
</#if>

<#if idp??>
    /** One login for the whole system (see ModuxAuthCookie): the identity provider's, at the shell or here. */
    private final ModuxAuthCookie authCookie;
    private final org.springframework.core.env.Environment env;

    public SecurityConfig(org.springframework.core.env.Environment env) {
        this.authCookie = ModuxAuthCookie.from(env);
        this.env = env;
    }

    /**
     * Machine/API border (Mateu sync, MCP, the use cases' REST<#if soap!false> and SOAP</#if> endpoints): the
     * system's cookie (a person who signed in) or the IdP's JWT (agents, curl, sibling services)<#if systemUser!false>,
     * or the system identity over HTTP Basic (the workflow engine)</#if>. Unauthenticated callers get a 401,
     * never a redirect to a login page. Only the endpoints the model declares public
     * ({@code publicAccess}) answer without signing in.
     */
    @Bean
    @org.springframework.core.annotation.Order(1)
    public SecurityFilterChain apiFilterChain(HttpSecurity http) {
        http
            .securityMatcher(<@apiMatcherList/>)
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth
<@publicEndpointRules/>
                .anyRequest().authenticated())
            .addFilterBefore(authCookie, org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter.class)
<#if systemUser!false>
            .httpBasic(basic -> { })
</#if>
            .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(SecurityConfig::realmRoles)));
        return http.build();
    }

    /**
     * Browser border: whoever opens this service directly signs in at ${javaComment(idp.name)} and gets the
     * system's cookie. Through the shell they already have it.
     */
    @Bean
    @org.springframework.core.annotation.Order(2)
    public SecurityFilterChain securityFilterChain(HttpSecurity http) {
        http
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth
                // the login dance itself (the REST border is the machine chain's, above), and the
                // content links, which carry their own signature
                .requestMatchers("/error", "/login/**", "/oauth2/**"<#if contents!false>, "/contents/*/links/**"</#if>).permitAll()
                .anyRequest().authenticated())
            .addFilterBefore(authCookie, org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter.class)
            // the REST API is a machine border too: a caller with the IdP's JWT (another service, an
            // agent, curl) is authenticated by it; without one, a person is sent to sign in
            .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(SecurityConfig::realmRoles)))
            .oauth2Login(login -> login
                .userInfoEndpoint(userInfo -> userInfo.oidcUserService(ModuxAuthCookie.withRealmRoles()))
<#if browserReview!false>
                .successHandler((request, response, authentication) -> {
                    authCookie.issue(response, authentication);
                    var saved = new org.springframework.security.web.savedrequest.HttpSessionRequestCache()
                            .getRequest(request, response);
                    var path = saved == null ? "/" : java.net.URI.create(saved.getRedirectUrl()).getRawPath();
                    response.sendRedirect(path.startsWith("/modux-review/") ? path : "/");
                }))
<#else>
                .successHandler(authCookie.loginSuccess("/")))
</#if>
            .logout(logout -> logout.addLogoutHandler((request, response, authentication) -> ModuxAuthCookie.clear(response))
                .logoutSuccessUrl(ModuxAuthCookie.idpLogoutUrl(env, "${jstr(oidcClientId!service.name?lower_case?replace("[^a-z0-9]","-",'r'))}",
                        "http://localhost:${(service.port!8080)?c}")));
        return http.build();
    }
<#elseif !roles?has_content>
    /**
     * The model declares no roles and no identity provider, so this service has no
     * authorization to enforce: every endpoint is open. (Without this chain Spring Security's
     * default would lock all of them behind a generated password.) Declare roles, or an
     * identity provider, in the model to secure it.
     */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) {
        org.slf4j.LoggerFactory.getLogger(SecurityConfig.class).warn(
                "No authorization declared in the model: every endpoint is public (declare roles or an identity provider).");
        http
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }
<#else>
    /** One login for the whole system (see ModuxAuthCookie): the shell's, or any service's. */
    private final ModuxAuthCookie authCookie;
    private final org.springframework.core.env.Environment env;

    public SecurityConfig(org.springframework.core.env.Environment env) {
        this.authCookie = ModuxAuthCookie.from(env);
        this.env = env;
    }

    /**
     * Machine/API border (Mateu sync, MCP, the use cases' REST<#if soap!false> and SOAP</#if> endpoints): no HTML
     * form here — unauthenticated callers get a 401 with a basic challenge instead of a
     * redirect to the login page, so sibling services, agents and curl can authenticate
     * programmatically. A browser already logged in through the form below keeps working:
     * both chains share the session's security context. Only the endpoints the model
     * declares public ({@code publicAccess}) answer without signing in.
     */
    @Bean
    @org.springframework.core.annotation.Order(1)
    public SecurityFilterChain apiFilterChain(HttpSecurity http) {
        http
            .securityMatcher(<@apiMatcherList/>)
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth
<@publicEndpointRules/>
                .anyRequest().authenticated())
            .addFilterBefore(authCookie, org.springframework.security.web.authentication.www.BasicAuthenticationFilter.class)
            .httpBasic(basic -> { })
            .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(basicChallenge()));
        return http.build();
    }

    /**
     * Browser border (pages, CRUDs, use-case pages): form login. Basic also answers
     * programmatic calls on these paths.
     */
    @Bean
    @org.springframework.core.annotation.Order(2)
    public SecurityFilterChain securityFilterChain(HttpSecurity http) {
        http
            // CSRF is disabled because the Mateu sync API is called via JSON (no CSRF token).
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth
                // /error stays open so a 401 sendError keeps its status through the error
                // re-dispatch (the REST border is the machine chain's, above); content links
                // carry their own signature
                .requestMatchers("/error"<#if contents!false>, "/contents/*/links/**"</#if>).permitAll()
                .anyRequest().authenticated())
            .addFilterBefore(authCookie, org.springframework.security.web.authentication.www.BasicAuthenticationFilter.class)
            // Browser: form login (it signs the user in for every service). Agents and APIs: HTTP Basic.
            .formLogin(login -> login.successHandler(authCookie.loginSuccess("/")))
            .httpBasic(basic -> { })
            .logout(logout -> logout.addLogoutHandler((request, response, authentication) -> ModuxAuthCookie.clear(response))
                    .logoutSuccessUrl("/login"));
        return http.build();
    }

    /**
     * The machine border's 401 carries a basic challenge (WWW-Authenticate), so agents and
     * sibling services discover programmatic auth instead of guessing.
     */
    private static org.springframework.security.web.authentication.www.BasicAuthenticationEntryPoint basicChallenge() {
        var entryPoint = new org.springframework.security.web.authentication.www.BasicAuthenticationEntryPoint();
        entryPoint.setRealmName("modux");
        return entryPoint;
    }
</#if>

<#if roles?has_content && !(idp??)>
    /**
     * Scaffold users, one per model role (user = the role's name in lower case; password =
     * MODUX_USER_<ROLE>_PASSWORD, generated and logged once under the local profile — see
     * ScaffoldUsers). They back the form login and HTTP Basic (no identity provider in the
     * model). Replace with a real identity provider before shipping.
     */
    @Bean
    public org.springframework.security.core.userdetails.UserDetailsService users(org.springframework.core.env.Environment env,
            @org.springframework.beans.factory.annotation.Value("${r"${"}MODUX_SYSTEM_PASSWORD:${r"}"}") String systemPassword) {
        var users = new org.springframework.security.provisioning.InMemoryUserDetailsManager();
<#-- the system identity is no person: it has no user with a password everybody knows -->
<#list roles?filter(r -> !["system", "sistema"]?seq_contains(r.name?lower_case?replace("[^a-z0-9]","",'r'))) as role>
<#assign code = role.name?upper_case?replace("[^A-Z0-9]","_",'r')>
        ScaffoldUsers.add(users, env, "${role.name?lower_case?replace("[^a-z0-9]","",'r')}", "${code}"<#if code != role.name>, "${role.name?j_string}"</#if>);
</#list>
        // The system identity, for the workflow engine's calls: only when its password is
        // configured (never a known default), and with no role but SYSTEM (SISTEMA in a Spanish
        // model: both name it) — a use case lets it in by listing that role.
        if (systemPassword != null && !systemPassword.isBlank()) {
            users.createUser(org.springframework.security.core.userdetails.User
                    .withUsername("${jstr(project.systemUser!"sistema")}").password("{noop}" + systemPassword).roles("SYSTEM", "SISTEMA").build());
        }
        return users;
    }

</#if>
<#if idp?? && systemUser!false>

    /**
     * The system identity, for the workflow engine's calls over HTTP Basic: only when its password
     * is configured (never a known default), and with no role but SYSTEM (SISTEMA in a Spanish
     * model: both name it). People sign in at the identity provider.
     */
    @Bean
    public org.springframework.security.core.userdetails.UserDetailsService users(
            @org.springframework.beans.factory.annotation.Value("${r"${"}MODUX_SYSTEM_PASSWORD:${r"}"}") String systemPassword) {
        var users = new org.springframework.security.provisioning.InMemoryUserDetailsManager();
        if (systemPassword != null && !systemPassword.isBlank()) {
            users.createUser(org.springframework.security.core.userdetails.User
                    .withUsername("${jstr(project.systemUser!"sistema")}").password("{noop}" + systemPassword).roles("SYSTEM", "SISTEMA").build());
        }
        return users;
    }
</#if>
<#if roles?has_content || idp??>

    /**
     * State-changing requests that a browser sends for another site are refused: the API takes
     * HTTP Basic and the login cookie and has no CSRF tokens (CrossSiteRequestGuard).
     */
    @Bean
    public CrossSiteRequestGuard crossSiteRequestGuard() {
        return new CrossSiteRequestGuard(env);
    }

    /**
     * Failed sign-ins (the login form, HTTP Basic<#if grpcServer!false>, gRPC's Basic metadata</#if>), counted per user and
     * client and per client: after a few, the attempts wait (LoginThrottle).
     */
    @Bean
    public LoginThrottle loginThrottle() {
        return new LoginThrottle(env);
    }

    /**
     * What the system identity does is on record: every call that signs in as it (the workflow
     * engine's steps) is logged with what it called. The person behind a workflow travels only when
     * the engine calls on their behalf (EventConductor's {@code auth: on-behalf-of}, with an identity
     * provider); otherwise the history names the system user.
     */
    @Bean
    public org.springframework.context.ApplicationListener<org.springframework.security.authentication.event.AuthenticationSuccessEvent> systemCallerAudit() {
        var log = org.slf4j.LoggerFactory.getLogger("${project.packageName}.audit.SystemCaller");
        return event -> {
            if (!"${(project.systemUser!"sistema")?j_string}".equals(event.getAuthentication().getName())) {
                return;
            }
            var uri = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes()
                    instanceof org.springframework.web.context.request.ServletRequestAttributes attributes
                    ? attributes.getRequest().getMethod() + " " + attributes.getRequest().getRequestURI() : "(no request)";
            log.info("system identity call: {}", uri);
        };
    }
</#if>
<#if idp??>

    /** Keycloak carries the realm's roles in realm_access.roles: they are the ROLE_* the use cases check. */
    static org.springframework.security.authentication.AbstractAuthenticationToken realmRoles(org.springframework.security.oauth2.jwt.Jwt jwt) {
        var access = jwt.getClaimAsMap("realm_access");
        var authorities = new java.util.ArrayList<org.springframework.security.core.GrantedAuthority>();
        if (access != null && access.get("roles") instanceof java.util.Collection<?> roles) {
            roles.forEach(r -> authorities.add(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + r)));
        }
<#if contents!false>
        // who sees each content may depend on these
        authorities.addAll(ModuxAuthCookie.claimed(jwt.getClaims().get("groups"), "GROUP_"));
        authorities.addAll(ModuxAuthCookie.claimed(jwt.getClaims().get("permissions"), "PERMISSION_"));
</#if>
        var name = jwt.getClaimAsString("preferred_username");
        return new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(
                jwt, authorities, name != null ? name : jwt.getSubject());
    }
</#if>
}
