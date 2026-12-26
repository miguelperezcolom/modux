package ${shellPackage}.infra.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) {
        http
<#if idp??>
            // people sign in at the identity provider (${javaComment(idp.name)}), once, for every app the shell
            // federates: the login leaves the system's own cookie (ModuxAuthCookie)
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth.requestMatchers("/login/**", "/oauth2/**", "/error").permitAll().anyRequest().authenticated())
            .addFilterBefore(authCookie, org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter.class)
            .oauth2Login(login -> login
                    .userInfoEndpoint(userInfo -> userInfo.oidcUserService(ModuxAuthCookie.withRealmRoles()))
                    .successHandler(authCookie.loginSuccess("/")))
            .logout(logout -> logout.addLogoutHandler((request, response, authentication) -> ModuxAuthCookie.clear(response))
                    .logoutSuccessUrl(ModuxAuthCookie.idpLogoutUrl(env, "shell", "http://localhost:8088")));
<#elseif (roles![])?has_content>
            // the model has roles and no identity provider: the shell is where people sign in,
            // once, for every app it federates (ModuxAuthCookie)
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth.requestMatchers("/login", "/error").permitAll().anyRequest().authenticated())
            .addFilterBefore(authCookie, org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class)
            .formLogin(login -> login.successHandler(authCookie.loginSuccess("/")))
            .logout(logout -> logout.addLogoutHandler((request, response, authentication) -> ModuxAuthCookie.clear(response))
                    .logoutSuccessUrl("/login"));
<#else>
            // no roles and no identity provider in the model: no authorization declared
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        org.slf4j.LoggerFactory.getLogger(SecurityConfig.class).warn(
                "No authorization declared in the model: every endpoint is public (declare roles or an identity provider).");
</#if>
        return http.build();
    }
<#if idp?? || (roles![])?has_content>

    private final ModuxAuthCookie authCookie;
    private final org.springframework.core.env.Environment env;

    public SecurityConfig(org.springframework.core.env.Environment env) {
        this.authCookie = ModuxAuthCookie.from(env);
        this.env = env;
    }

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
</#if>
<#if !(idp??) && (roles![])?has_content>

    /** The model's roles as scaffold users (passwords: MODUX_USER_<ROLE>_PASSWORD — see ScaffoldUsers). */
    @Bean
    public org.springframework.security.core.userdetails.UserDetailsService users() {
        var users = new org.springframework.security.provisioning.InMemoryUserDetailsManager();
<#-- the system identity is no person: it has no user with a password everybody knows -->
<#list roles?filter(r -> !["system", "sistema"]?seq_contains(r.name?lower_case?replace("[^a-z0-9]","",'r'))) as role>
<#assign code = role.name?upper_case?replace("[^A-Z0-9]","_",'r')>
        ScaffoldUsers.add(users, env, "${role.name?lower_case?replace("[^a-z0-9]","",'r')}", "${code}"<#if code != role.name>, "${role.name?j_string}"</#if>);
</#list>
        return users;
    }

</#if>
}
