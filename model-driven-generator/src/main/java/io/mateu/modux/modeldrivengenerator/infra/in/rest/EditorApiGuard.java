package io.mateu.modux.modeldrivengenerator.infra.in.rest;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Guards the editor API ({@code /modux/editor/**}): it edits the model on disk, so a page the
 * developer happens to visit must not be able to drive it.
 *
 * <ul>
 *   <li><b>Host check</b> — the {@code Host} header must be one of {@code modux.editor.allowed-hosts}
 *       (loopback names by default), which defeats DNS rebinding against the loopback-bound server.
 *   <li><b>Session token</b> — every request but {@code /version} (health probes) and
 *       {@code /session} carries {@code X-Modux-Token}. The token is {@code modux.editor.token}
 *       when set, a random one per start otherwise; it is written to {@code
 *       <modux.home>/editor.token} (owner-only) for scripts. A custom header forces a CORS
 *       preflight, so a cross-site form or {@code text/plain} POST can no longer reach the API.
 *   <li>{@code GET /session} hands the token out, but only to a same-origin request or one from
 *       {@code modux.editor.allowed-origins}: the browser refuses other origins the CORS read.
 * </ul>
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class EditorApiGuard extends OncePerRequestFilter {

    public static final String HEADER = "X-Modux-Token";
    static final String PREFIX = "/modux/editor";

    private final byte[] token;
    private final String tokenText;
    private final List<String> allowedHosts;
    private final List<String> allowedOrigins;
    private final boolean tokenRequired;
    private final Path moduxHome;

    public EditorApiGuard(
            @Value("${modux.editor.token:}") String configuredToken,
            @Value("${modux.editor.token-required:true}") boolean tokenRequired,
            @Value("${modux.editor.allowed-hosts:localhost,127.0.0.1,[::1]}") List<String> allowedHosts,
            @Value("${modux.editor.allowed-origins:}") List<String> allowedOrigins,
            @Value("${modux.home:${user.home}/.modux}") String moduxHome) {
        this.tokenText = configuredToken == null || configuredToken.isBlank()
                ? HexFormat.of().formatHex(randomBytes())
                : configuredToken.trim();
        this.token = tokenText.getBytes(StandardCharsets.UTF_8);
        this.tokenRequired = tokenRequired;
        this.allowedHosts = allowedHosts.stream().map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty()).toList();
        this.allowedOrigins = allowedOrigins.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
        this.moduxHome = Path.of(moduxHome);
    }

    /** Only a real server publishes the token file: tests (mock environment) leave the home alone. */
    @EventListener
    public void onServerStarted(WebServerInitializedEvent event) {
        writeTokenFile(moduxHome);
    }

    private static byte[] randomBytes() {
        var b = new byte[32];
        new SecureRandom().nextBytes(b);
        return b;
    }

    private void writeTokenFile(Path home) {
        try {
            Files.createDirectories(home);
            var file = home.resolve("editor.token");
            Files.deleteIfExists(file);
            try {
                Files.createFile(file, PosixFilePermissions.asFileAttribute(
                        PosixFilePermissions.fromString("rw-------")));
            } catch (UnsupportedOperationException notPosix) {
                Files.createFile(file);
            }
            Files.writeString(file, tokenText);
            log.info("modux editor API token written to {}", file);
        } catch (IOException | RuntimeException e) {
            log.warn("could not write the editor API token file under {}: {}", home, e.toString());
        }
    }

    String token() {
        return tokenText;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        var path = request.getRequestURI().substring(request.getContextPath().length());
        return !(path.equals(PREFIX) || path.startsWith(PREFIX + "/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        if (!hostAllowed(req.getServerName())) {
            res.sendError(HttpServletResponse.SC_FORBIDDEN, "host not allowed");
            return;
        }
        var path = req.getRequestURI().substring(req.getContextPath().length() + PREFIX.length());
        var origin = req.getHeader("Origin");
        if (origin != null && !sameOrigin(req, origin) && !allowedOrigins.contains(origin)) {
            res.sendError(HttpServletResponse.SC_FORBIDDEN, "origin not allowed");
            return;
        }
        if ("OPTIONS".equalsIgnoreCase(req.getMethod()) || path.equals("/version")) {
            chain.doFilter(req, res);
            return;
        }
        if (path.equals("/session")) {
            if (!"GET".equalsIgnoreCase(req.getMethod())) {
                res.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return;
            }
            res.setContentType("application/json");
            res.setHeader("Cache-Control", "no-store");
            res.setHeader("Vary", "Origin");
            if (origin != null && allowedOrigins.contains(origin)) {
                // answered here, before Spring MVC's CORS handling, so the header is set by hand
                res.setHeader("Access-Control-Allow-Origin", origin);
            }
            res.getWriter().write("{\"header\":\"" + HEADER + "\",\"token\":\"" + tokenText + "\"}");
            return;
        }
        if (tokenRequired && !tokenMatches(req.getHeader(HEADER))) {
            res.sendError(HttpServletResponse.SC_UNAUTHORIZED, "missing or wrong " + HEADER);
            return;
        }
        chain.doFilter(req, res);
    }

    private boolean hostAllowed(String host) {
        if (allowedHosts.contains("*")) return true;
        var h = host == null ? "" : host.toLowerCase(Locale.ROOT);
        // getServerName() strips the port; IPv6 literals come with or without brackets
        return allowedHosts.contains(h) || allowedHosts.contains("[" + h + "]");
    }

    private static boolean sameOrigin(HttpServletRequest req, String origin) {
        var port = req.getServerPort();
        var scheme = req.getScheme();
        var defaultPort = ("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443);
        var self = scheme + "://" + req.getServerName() + (defaultPort ? "" : ":" + port);
        return origin.equalsIgnoreCase(self);
    }

    private boolean tokenMatches(String presented) {
        return presented != null
                && MessageDigest.isEqual(token, presented.getBytes(StandardCharsets.UTF_8));
    }
}
