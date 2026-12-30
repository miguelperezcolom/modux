package app;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.SignedJWT;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/** Resolve the catalog at startup. Authorization only uses local state on the request path. */
final class ModuxAccess {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY).build();
    private final String issuer = setting("MODUX_ISSUER");
    private final String audience = setting("MODUX_AUDIENCE");
    private final RSASSAVerifier verifier;
    private final Map<String, Integer> positions = new HashMap<>();

    ModuxAccess() {
        try {
            var pem = Files.readString(Path.of(setting("MODUX_PUBLIC_KEY")))
                    .replace("-----BEGIN PUBLIC KEY-----", "").replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s", "");
            var key = (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(
                    new X509EncodedKeySpec(Base64.getDecoder().decode(pem)));
            if (key.getModulus().bitLength() < 2048) throw new IllegalStateException();
            verifier = new RSASSAVerifier(key);
            var catalog = JSON.readTree(Files.readString(Path.of(setting("MODUX_PERMISSIONS"))));
<#list ops as op>
<#if op.access?has_content>
            register(catalog, "${op.access.context}", "${op.access.permission}");
</#if>
</#list>
        } catch (Exception invalid) {
            throw new IllegalStateException("Invalid gateway key or permissions catalog");
        }
    }

    private static String setting(String name) {
        var value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing " + name);
        return value;
    }

    private void register(JsonNode catalog, String context, String permission) {
        var bits = catalog.path(context).path("bits");
        int found = -1;
        if (bits.isArray()) {
            for (int i = 0; i < bits.size(); i++) {
                if (permission.equals(bits.get(i).textValue())) {
                    if (found >= 0) throw new IllegalArgumentException();
                    found = i;
                }
            }
        }
        if (found < 0) throw new IllegalArgumentException();
        positions.put(context + ":" + permission, found);
    }

    private static boolean contains(JsonNode value, int bit) {
        var text = value.textValue();
        if (text == null || text.length() > 8192 || !text.matches("[a-zA-Z0-9_-]+")) return false;
        try {
            var bytes = Base64.getUrlDecoder().decode(text);
            return bit / 8 < bytes.length && (bytes[bit / 8] & (1 << (bit % 8))) != 0
                    && Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(text);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private boolean matchesAudience(JsonNode claim) {
        if (!claim.isArray()) return audience.equals(claim.textValue());
        boolean found = false;
        for (var item : claim) {
            if (!item.isTextual()) return false;
            if (audience.equals(item.textValue())) found = true;
        }
        return found;
    }

    int check(String header, String context, String permission, String scope) {
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) return 401;
        JsonNode claims;
        try {
            var jwt = SignedJWT.parse(header.substring(7));
            if (!JWSAlgorithm.RS256.equals(jwt.getHeader().getAlgorithm()) || !jwt.verify(verifier)) return 401;
            claims = JSON.readTree(jwt.getPayload().toBytes());
            long now = Instant.now().getEpochSecond();
            if (!issuer.equals(claims.path("iss").textValue()) || !matchesAudience(claims.path("aud"))
                    || !claims.path("sub").isTextual() || claims.path("sub").textValue().isBlank()
                    || !claims.path("exp").isIntegralNumber()
                    || !claims.path("exp").canConvertToLong() || claims.path("exp").longValue() <= now) return 401;
            for (var name : java.util.List.of("iat", "nbf")) {
                if (claims.has(name) && (!claims.get(name).isIntegralNumber()
                        || !claims.get(name).canConvertToLong() || claims.get(name).longValue() > now)) return 401;
            }
        } catch (Exception invalid) {
            return 401;
        }
        if (scope != null && !scope.matches("[a-z][a-z0-9_-]*:[a-z0-9_-]+")) return 403;
<#if (ops[0].durable.tenancy)??>
        var tenant = setting("PGDATABASE");
        if (!tenant.equals(claims.path("tenantId").textValue()) || !("tenant:" + tenant).equals(scope)) return 403;
</#if>
        var grants = claims.path("perm").path(context);
        var version = grants.path("v");
        if (!version.isIntegralNumber() || !version.canConvertToLong() || version.longValue() < 1) return 403;
        int bit = positions.get(context + ":" + permission);
        return contains(grants.path("*"), bit) || (scope != null && contains(grants.path(scope), bit)) ? 200 : 403;
    }
}
