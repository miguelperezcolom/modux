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
 *
 * <p><b>Exposed mode.</b> When the server is reachable from other machines — it binds to a
 * non-loopback address ({@code server.address}, {@code MODUX_BIND_ADDRESS}) or answers Host names
 * other than the loopback ones ({@code *} included) — the loopback assumptions no longer hold. Then
 * the token must be configured by the operator ({@code modux.editor.token}, {@code
 * MODUX_EDITOR_TOKEN}, at least {@value #MIN_EXPOSED_TOKEN_LENGTH} characters) or the server refuses
 * to start, it is always required, and {@code /session} does not hand it out: people enter it in the
 * editor (or open it with {@code #token=…}).
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class EditorApiGuard extends OncePerRequestFilter {

    public static final String HEADER = "X-Modux-Token";
    static final String PREFIX = "/modux/editor";
    static final int MIN_EXPOSED_TOKEN_LENGTH = 24;

    private final byte[] token;
    private final String tokenText;
    private final List<String> allowedHosts;
    private final List<String> allowedOrigins;
    private final boolean tokenRequired;
    private final boolean exposed;
    private final Path moduxHome;

    public EditorApiGuard(
            @Value("${modux.editor.token:}") String configuredToken,
            @Value("${modux.editor.token-required:true}") boolean tokenRequired,
            @Value("${modux.editor.allowed-hosts:localhost,127.0.0.1,[::1]}") List<String> allowedHosts,
            @Value("${modux.editor.allowed-origins:}") List<String> allowedOrigins,
            @Value("${modux.home:${user.home}/.modux}") String moduxHome,
            @Value("${server.address:}") String bindAddress) {
        this.allowedHosts = allowedHosts.stream().map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty()).toList();
        this.exposed = !isLoopback(bindAddress) || this.allowedHosts.stream().anyMatch(h -> !isLoopback(h));
        if (exposed) {
            if (configuredToken == null || configuredToken.isBlank()) {
                throw new IllegalStateException("The modux server is reachable beyond loopback (bind address '"
                        + bindAddress + "', allowed hosts " + this.allowedHosts + "): set MODUX_EDITOR_TOKEN"
                        + " (modux.editor.token) to a random value of at least " + MIN_EXPOSED_TOKEN_LENGTH
                        + " characters, e.g. `openssl rand -hex 32`.");
            }
            if (configuredToken.trim().length() < MIN_EXPOSED_TOKEN_LENGTH) {
                throw new IllegalStateException("MODUX_EDITOR_TOKEN is too short for a server reachable beyond"
                        + " loopback: use at least " + MIN_EXPOSED_TOKEN_LENGTH + " random characters.");
            }
            if (!tokenRequired) {
                throw new IllegalStateException("modux.editor.token-required=false is only allowed on a"
                        + " loopback-only server.");
            }
        }
        this.tokenText = configuredToken == null || configuredToken.isBlank()
                ? HexFormat.of().formatHex(randomBytes())
                : configuredToken.trim();
        this.token = tokenText.getBytes(StandardCharsets.UTF_8);
        this.tokenRequired = tokenRequired;
        this.allowedOrigins = allowedOrigins.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
        this.moduxHome = Path.of(moduxHome);
    }

    /** Only a real server publishes the token file: tests (mock environment) leave the home alone. */
    @EventListener
    public void onServerStarted(WebServerInitializedEvent event) {
        // exposed: the operator configured the token and keeps it; it is not copied to disk
        if (!exposed) writeTokenFile(moduxHome);
    }

    /** Whether a bind address or Host name only ever means this machine. Blank = every interface. */
    static boolean isLoopback(String hostOrAddress) {
        if (hostOrAddress == null || hostOrAddress.isBlank()) return false;
        var h = hostOrAddress.trim().toLowerCase(Locale.ROOT);
        if (h.startsWith("[") && h.endsWith("]")) h = h.substring(1, h.length() - 1);
        return h.equals("localhost") || h.endsWith(".localhost") || h.equals("::1")
                || h.equals("0:0:0:0:0:0:0:1") || h.matches("127(\\.\\d{1,3}){3}");
    }

    boolean exposed() {
        return exposed;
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
        return !isEditorPath(request);
    }

    /**
     * Whether a request is for the editor API, judged on the path as the dispatcher will route it,
     * not on its raw spelling: percent-encoded characters decoded (repeatedly, in case something
     * downstream decodes again), path parameters ({@code ;…}) dropped, {@code .} and {@code ..}
     * segments resolved, case and repeated slashes ignored. Anything that cannot be read that way is
     * treated as an editor request: the guard fails closed.
     */
    static boolean isEditorPath(HttpServletRequest request) {
        var normalized = normalizedPath(request);
        return normalized == null || normalized.equals(PREFIX) || normalized.startsWith(PREFIX + "/");
    }

    /** The path within the application, normalized as {@link #isEditorPath} describes; null when unreadable. */
    static String normalizedPath(HttpServletRequest request) {
        var uri = request.getRequestURI();
        var context = request.getContextPath();
        if (uri == null) return null;
        if (context != null && !context.isEmpty() && uri.startsWith(context)) uri = uri.substring(context.length());
        var segments = new java.util.ArrayDeque<String>();
        for (var raw : uri.split("/", -1)) {
            var semicolon = raw.indexOf(';');
            var segment = semicolon >= 0 ? raw.substring(0, semicolon) : raw;
            for (int i = 0; i < 3 && segment.indexOf('%') >= 0; i++) {
                try {
                    segment = java.net.URLDecoder.decode(segment.replace("+", "%2B"), StandardCharsets.UTF_8);
                } catch (IllegalArgumentException malformed) {
                    return null;
                }
                var again = segment.indexOf(';');
                if (again >= 0) segment = segment.substring(0, again);
            }
            if (segment.indexOf('%') >= 0 || segment.indexOf('\\') >= 0 || segment.indexOf('/') >= 0) return null;
            if (segment.isEmpty() || segment.equals(".")) continue;
            if (segment.equals("..")) {
                if (segments.isEmpty()) return null;
                segments.removeLast();
                continue;
            }
            segments.addLast(segment.toLowerCase(Locale.ROOT));
        }
        return "/" + String.join("/", segments);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        if (!hostAllowed(req.getServerName())) {
            res.sendError(HttpServletResponse.SC_FORBIDDEN, "host not allowed");
            return;
        }
        var normalized = normalizedPath(req);
        var path = normalized == null || normalized.length() < PREFIX.length() ? "" : normalized.substring(PREFIX.length());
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
            if (exposed) {
                // beyond loopback the token is the operator's: it is entered, never handed out
                res.setHeader("Cache-Control", "no-store");
                res.sendError(HttpServletResponse.SC_NOT_FOUND, "the editor token is provided by the operator");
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
        if ((tokenRequired || exposed) && !tokenMatches(req.getHeader(HEADER))) {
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
