package ${project.packageName}.infra.in.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

/** Only an interactive OIDC session can decide. Keep Spring's CSRF and frame protection. */
@Configuration
public class BatonReviewSecurity {
    @Bean
    @org.springframework.core.annotation.Order(0)
    SecurityFilterChain reviewChain(HttpSecurity http, OAuth2AuthorizedClientService clients, JwtDecoder decoder) {
        return http.securityMatcher("/modux-review/**")
            .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
            .exceptionHandling(errors -> errors.authenticationEntryPoint(
                    new LoginUrlAuthenticationEntryPoint("/oauth2/authorization/modux")))
            .addFilterAfter((request,response,chain) -> {
                var req = (jakarta.servlet.http.HttpServletRequest) request;
                var res = (jakarta.servlet.http.HttpServletResponse) response;
                res.setHeader("Referrer-Policy","no-referrer");
                res.setHeader("Content-Security-Policy","default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'; form-action 'self'; base-uri 'none'");
                var previous = SecurityContextHolder.getContext();
                if (!(previous.getAuthentication() instanceof OAuth2AuthenticationToken login)
                        || !(login.getPrincipal() instanceof OidcUser user)
                        || !"modux".equals(login.getAuthorizedClientRegistrationId())
                        || req.getHeader("Authorization") != null) {
                    res.sendError(403);
                    return;
                }
                OAuth2AuthorizedClient client = clients.loadAuthorizedClient("modux", login.getName());
                // the session outlives the token: sign in again (the provider usually does not even ask) and come back
                if (client == null || client.getAccessToken().getExpiresAt() == null
                        || !client.getAccessToken().getExpiresAt().isAfter(java.time.Instant.now())) {
                    if (!"GET".equals(req.getMethod())) { res.sendError(401); return; }
                    new org.springframework.security.web.savedrequest.HttpSessionRequestCache().saveRequest(req,res);
                    res.sendRedirect(req.getContextPath() + "/oauth2/authorization/modux");
                    return;
                }
                try {
                    var jwt = decoder.decode(client.getAccessToken().getTokenValue());
                    if (user.getSubject() == null || !user.getSubject().equals(jwt.getSubject())
                            || user.getIssuer() == null || !user.getIssuer().equals(jwt.getIssuer())
                            || !jwt.getAudience().contains(client.getClientRegistration().getClientId())
                            || jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(java.time.Instant.now())) {
                        res.sendError(403);
                        return;
                    }
                    var temporary = SecurityContextHolder.createEmptyContext();
                    temporary.setAuthentication(SecurityConfig.realmRoles(jwt));
                    SecurityContextHolder.setContext(temporary);
                } catch (org.springframework.security.oauth2.jwt.JwtException e) {
                    res.sendError(401);
                    return;
                }
                try { chain.doFilter(request,response); }
                finally { SecurityContextHolder.setContext(previous); }
            },AuthorizationFilter.class).build();
    }
}
