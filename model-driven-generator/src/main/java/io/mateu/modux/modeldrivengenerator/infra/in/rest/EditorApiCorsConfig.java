package io.mateu.modux.modeldrivengenerator.infra.in.rest;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * CORS for the editor API: only the origins in {@code modux.editor.allowed-origins} (the Vite dev
 * server and the IDE webview origins by default) may call it from another origin. The editor
 * served by modux itself is same-origin and needs no CORS. It used to be a bare
 * {@code @CrossOrigin}, i.e. any site.
 */
@Configuration
public class EditorApiCorsConfig implements WebMvcConfigurer {

    private final List<String> allowedOrigins;

    public EditorApiCorsConfig(@Value("${modux.editor.allowed-origins:}") List<String> allowedOrigins) {
        this.allowedOrigins = allowedOrigins.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (allowedOrigins.isEmpty()) return;
        registry.addMapping(EditorApiGuard.PREFIX + "/**")
                .allowedOrigins(allowedOrigins.toArray(String[]::new))
                .allowedMethods("GET", "POST", "PUT", "DELETE")
                .allowedHeaders("Content-Type", EditorApiGuard.HEADER)
                .allowCredentials(false)
                .maxAge(600);
    }
}
