package ${project.packageName}.gateway;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * The cache of the model's API proxies: a successful GET through a proxy is kept for its TTL and
 * served from memory meanwhile, without reaching the service behind. Only anonymous requests are
 * cached — one that carries credentials (an Authorization header or any cookie) always goes to the
 * service and is never stored, since its answer may be that caller's alone — and an answer that
 * says it is private ({@code Cache-Control: private/no-store}) or sets a cookie is not kept.
 * Answers that differ by language or by scope are kept apart. Every answer says which it was in
 * {@code X-Cache} (HIT, MISS or BYPASS). In memory, bounded, per gateway instance — a shared cache
 * (Redis, a CDN) is a deployment decision, not the model's.
 */
@Component
public class ProxyCacheFilter extends OncePerRequestFilter {

    /** Public path of each cached proxy → how long its answers live. */
    static final Map<String, Duration> TTL = Map.of(
<#list proxies?filter(p -> (p.ttl > 0)) as px>
            "${jstr(px.path)}/", Duration.ofSeconds(${px.ttl?c})<#sep>,</#sep>
</#list>
    );

    /** At most this many answers in memory: past it, the expired ones go, then the oldest. */
    static final int MAX_ENTRIES = 10_000;

    record Entry(byte[] body, String contentType, long expiresAt) {}

    final Map<String, Entry> cache = new ConcurrentHashMap<>();

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"GET".equals(request.getMethod()) || ttlOf(request.getRequestURI()) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (carriesCredentials(request)) {
            // someone in particular asks: their answer is theirs alone, never kept nor served to others
            response.setHeader("X-Cache", "BYPASS");
            chain.doFilter(request, response);
            return;
        }
        var key = keyOf(request);
        var hit = cache.get(key);
        if (hit != null && hit.expiresAt() > System.currentTimeMillis()) {
            response.setHeader("X-Cache", "HIT");
            if (hit.contentType() != null) response.setContentType(hit.contentType());
            response.setContentLength(hit.body().length);
            response.getOutputStream().write(hit.body());
            return;
        }
        var wrapper = new ContentCachingResponseWrapper(response);
        wrapper.setHeader("X-Cache", "MISS");
        chain.doFilter(request, wrapper);
        if (wrapper.getStatus() == 200 && cacheable(wrapper)) {
            evictIfFull();
            cache.put(key, new Entry(wrapper.getContentAsByteArray(), wrapper.getContentType(),
                    System.currentTimeMillis() + ttlOf(request.getRequestURI()).toMillis()));
        }
        wrapper.copyBodyToResponse();
    }

    /** A request that names who asks: its answer may depend on it. */
    static boolean carriesCredentials(HttpServletRequest request) {
        return request.getHeader("Authorization") != null || request.getHeader("Cookie") != null
                || request.getHeader("X-Modux-Identity") != null;
    }

    /** What an anonymous answer depends on: the URI, the query, the language and the scope asked for. */
    static String keyOf(HttpServletRequest request) {
        return request.getRequestURI() + (request.getQueryString() != null ? "?" + request.getQueryString() : "")
                + "|" + java.util.Objects.toString(request.getHeader("Accept-Language"), "")
                + "|" + java.util.Objects.toString(request.getHeader("Accept"), "")
                + "|" + java.util.Objects.toString(request.getHeader("${(scopeHeader!"X-Scope")?j_string}"), "");
    }

    /** The service did not say the answer is private, nor sign anyone in with it. */
    static boolean cacheable(HttpServletResponse response) {
        var control = java.util.Objects.toString(response.getHeader("Cache-Control"), "").toLowerCase(java.util.Locale.ROOT);
        return !control.contains("private") && !control.contains("no-store")
                && response.getHeader("Set-Cookie") == null;
    }

    private void evictIfFull() {
        if (cache.size() < MAX_ENTRIES) return;
        var now = System.currentTimeMillis();
        cache.values().removeIf(e -> e.expiresAt() <= now);
        if (cache.size() >= MAX_ENTRIES) {
            cache.entrySet().stream().min(java.util.Comparator.comparingLong(e -> e.getValue().expiresAt()))
                    .ifPresent(oldest -> cache.remove(oldest.getKey()));
        }
    }

    private static Duration ttlOf(String uri) {
        return TTL.entrySet().stream()
                .filter(e -> (uri + "/").startsWith(e.getKey()))
                .map(Map.Entry::getValue)
                .findFirst().orElse(null);
    }
}
