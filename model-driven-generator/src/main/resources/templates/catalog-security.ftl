package ${securityPackage};

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;

/**
 * The IDP catalogue lists the system's APIs, roles, fields and findings: it is for the people who
 * sign in to the system, not for anyone. It takes the system's single login (the cookie the shell
 * or any service leaves, ModuxAuthCookie) and sends whoever has none to the login page. Generated
 * by modux.
 */
@Configuration
@EnableWebSecurity
public class CatalogSecurityConfig {

    private final ModuxAuthCookie authCookie;
    private final Environment env;

    public CatalogSecurityConfig(Environment env) {
        this.authCookie = ModuxAuthCookie.from(env);
        this.env = env;
    }

    @Bean
    public SecurityFilterChain catalogFilterChain(HttpSecurity http) {
        try {
            http
                // read-only pages; state-changing requests from other sites are refused (CrossSiteRequestGuard)
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                    .requestMatchers("/error").permitAll()
                    .anyRequest().authenticated())
                .addFilterBefore(authCookie, BasicAuthenticationFilter.class)
                // the system's login page (the shell's, through the gateway)
                .exceptionHandling(e -> e.authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint(
                        env.getProperty("MODUX_LOGIN_URL", "/login"))));
            return http.build();
        } catch (Exception e) {
            throw new IllegalStateException("The catalogue's security could not be configured", e);
        }
    }

    @Bean
    public CrossSiteRequestGuard crossSiteRequestGuard() {
        return new CrossSiteRequestGuard(env);
    }
}
