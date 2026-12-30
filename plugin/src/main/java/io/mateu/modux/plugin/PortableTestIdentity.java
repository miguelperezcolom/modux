package io.mateu.modux.plugin;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Synthetic Modux Access fixture for a single disposable loopback service. No real gateway settings. */
final class PortableTestIdentity {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Base64.Encoder URL = Base64.getUrlEncoder().withoutPadding();
    private static final String ISSUER = "https://gateway.example.test";
    private final String audience = "modux-evolve-" + UUID.randomUUID();
    private final KeyPair keys;
    private final Set<Grant> grants;
    private final Map<String, Map<String, Integer>> positions = new LinkedHashMap<>();

    record Grant(String context, String permission, String scope) {
        Grant {
            if (context == null || !context.matches("[a-z][a-z0-9_-]*")
                    || permission == null || !permission.matches("[a-z][a-zA-Z0-9_.-]*")
                    || scope == null || !("*".equals(scope) || scope.matches("[a-z][a-z0-9_-]*:[a-z0-9_-]+")))
                throw new IllegalArgumentException("Invalid portable test grant");
        }

        @Override public String toString() { return "Portable test grant"; }
    }

    static PortableTestIdentity create(List<Grant> grants) throws GeneralSecurityException {
        if (grants.isEmpty()) throw new IllegalArgumentException("Missing portable test grants");
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return new PortableTestIdentity(generator.generateKeyPair(), grants);
    }

    private PortableTestIdentity(KeyPair keys, List<Grant> grants) {
        this.keys = keys;
        this.grants = Set.copyOf(grants);
        for (var grant : grants) {
            var bits = positions.computeIfAbsent(grant.context(), ignored -> new LinkedHashMap<>());
            bits.putIfAbsent(grant.permission(), bits.size());
            // The generated guards accept at most 8192 unpadded base64url characters per bitmap.
            if (bits.size() > 8192 * 6) throw new IllegalArgumentException("Portable permission catalog too large");
        }
        // Keep a second real position even for a service with just one permission.
        for (var bits : positions.values()) {
            if (bits.size() == 1) bits.put(bits.containsKey("fixture.other") ? "fixture.extra" : "fixture.other", 1);
        }
    }

    /** Only the public key and permission names cross the process boundary. The caller owns cleanup. */
    Map<String, String> environment(Path tempDir) throws IOException {
        if (!Files.isDirectory(tempDir, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Missing local fixture directory");
        var directory = tempDir.toAbsolutePath();
        var pem = Files.createTempFile(directory, "fixture-", ".pem");
        var catalog = Files.createTempFile(directory, "permissions-", ".json");
        var encoded = Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(keys.getPublic().getEncoded());
        Files.writeString(pem, "-----BEGIN PUBLIC KEY-----\n" + encoded + "\n-----END PUBLIC KEY-----\n",
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        var permissions = JSON.createObjectNode();
        positions.forEach((context, bits) -> permissions.putObject(context).put("v", 1)
                .set("bits", JSON.valueToTree(bits.keySet())));
        Files.write(catalog, JSON.writeValueAsBytes(permissions), StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        return Map.of("MODUX_ISSUER", ISSUER, "MODUX_AUDIENCE", audience,
                "MODUX_PUBLIC_KEY", pem.toString(), "MODUX_PERMISSIONS", catalog.toString());
    }

    String database() {
        var scopes = grants.stream().map(Grant::scope).distinct().toList();
        if (scopes.size() != 1 || !scopes.getFirst().startsWith("tenant:"))
            throw new IllegalArgumentException("Use one tenant per durable verification service");
        return scopes.getFirst().substring("tenant:".length());
    }

    String allowed(Grant grant) throws GeneralSecurityException, JsonProcessingException {
        return token(grant, grant.scope(), true);
    }

    /** The right permission in another scope, or only locally for a global operation. */
    String denied(Grant grant) throws GeneralSecurityException, JsonProcessingException {
        var scope = grant.scope();
        if ("*".equals(scope)) return token(grant, "store:other", true);
        var prefix = scope.substring(0, scope.indexOf(':') + 1);
        return token(grant, prefix + (scope.endsWith(":other") ? "elsewhere" : "other"), true);
    }

    /** Right scope, valid bitmap, missing permission. */
    String missingPermission(Grant grant) throws GeneralSecurityException, JsonProcessingException {
        return token(grant, grant.scope(), false);
    }

    private String token(Grant grant, String scope, boolean enabled) throws GeneralSecurityException, JsonProcessingException {
        if (!grants.contains(grant)) throw new IllegalArgumentException("Undeclared portable test grant");
        var now = Instant.now().getEpochSecond();
        var claims = JSON.createObjectNode().put("iss", ISSUER).put("aud", audience)
                .put("sub", "synthetic-operator").put("iat", now).put("exp", now + 60);
        if (grant.scope().startsWith("tenant:")) claims.put("tenantId", grant.scope().substring("tenant:".length()));
        var area = claims.putObject("perm").putObject(grant.context()).put("v", 1);
        int bit = positions.get(grant.context()).get(grant.permission());
        // The negative example grants a different valid permission in the same scope.
        // An implementation that checks just for any nonzero bitmap must fail this test.
        int granted = enabled ? bit : (bit == 0 ? 1 : 0);
        var bitmap = new byte[granted / 8 + 1];
        bitmap[granted / 8] = (byte) (1 << (granted % 8));
        area.put(scope, URL.encodeToString(bitmap));
        var header = JSON.writeValueAsBytes(Map.of("alg", "RS256", "typ", "JWT"));
        var content = URL.encodeToString(header) + "." + URL.encodeToString(JSON.writeValueAsBytes(claims));
        var signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(keys.getPrivate());
        signature.update(content.getBytes(StandardCharsets.US_ASCII));
        return content + "." + URL.encodeToString(signature.sign());
    }
}
