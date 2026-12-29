package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.plugin.PortableTestIdentity.Grant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PortableTestIdentityTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Grant GLOBAL = new Grant("sales", "orders.view", "*");
    private static final Grant SCOPED = new Grant("sales", "orders.view", "store:palma");
    @TempDir Path temp;

    @Test void writesOnlyPublicFixtureDataAndUsesFreshKeysAndAudiencePerService() throws Exception {
        var grants = List.of(GLOBAL, SCOPED, SCOPED, new Grant("stock", "inventory.read", "*"));
        var first = PortableTestIdentity.create(grants).environment(temp);
        assertEquals(Set.of("MODUX_PUBLIC_KEY", "MODUX_PERMISSIONS", "MODUX_AUDIENCE", "MODUX_ISSUER"), first.keySet());
        try (var files = Files.list(temp)) {
            assertEquals(2, files.count());
        }
        var catalog = JSON.readTree(Files.readString(Path.of(first.get("MODUX_PERMISSIONS"))));
        assertEquals(JSON.readTree("""
                {"sales":{"v":1,"bits":["orders.view","fixture.other"]},"stock":{"v":1,"bits":["inventory.read","fixture.other"]}}
                """), catalog);
        var second = PortableTestIdentity.create(grants).environment(temp);
        assertNotEquals(first.get("MODUX_AUDIENCE"), second.get("MODUX_AUDIENCE"));
        assertNotEquals(publicKey(first), publicKey(second));
    }

    @Test void signsBothDecisionsButNeverGrantsTheRequestedScopeOnDenial() throws Exception {
        var other = new Grant("sales", "orders.view", "store:other");
        var identity = PortableTestIdentity.create(List.of(GLOBAL, SCOPED, other));
        var env = identity.environment(temp);
        var permitted = verified(identity.allowed(SCOPED), env);
        assertEquals("AQ", permitted.path("store:palma").asText());
        assertFalse(permitted.has("*"));
        for (var grant : List.of(SCOPED, other)) {
            var denied = verified(identity.denied(grant), env);
            assertFalse(denied.has(grant.scope()));
            assertFalse(denied.has("*"));
            assertEquals(2, denied.size());
        }
        assertEquals("AQ", verified(identity.allowed(GLOBAL), env).path("*").asText());
        assertEquals("AQ", verified(identity.denied(GLOBAL), env).path("store:other").asText());
        for (var grant : List.of(SCOPED, GLOBAL)) {
            assertEquals("Ag", verified(identity.missingPermission(grant), env).path(grant.scope()).asText());
        }
    }

    @Test void encodesOnePermissionAcrossByteBoundaries() throws Exception {
        var grants = new ArrayList<Grant>();
        for (int i = 0; i <= 8; i++) grants.add(new Grant("sales", "orders.p" + i, "*"));
        var identity = PortableTestIdentity.create(grants);
        var env = identity.environment(temp);
        var bitmap = verified(identity.allowed(grants.getLast()), env).path("*").asText();
        assertEquals("AAE", bitmap);
        assertEquals("AQ", verified(identity.missingPermission(grants.getLast()), env).path("*").asText());
    }

    @Test void rejectsUndeclaredAndInvalidScopesWithoutEchoingTheInput() throws Exception {
        assertFalse(SCOPED.toString().contains("store:palma"));
        var identity = PortableTestIdentity.create(List.of(GLOBAL));
        assertThrows(IllegalArgumentException.class, () -> identity.allowed(SCOPED));
        var error = assertThrows(IllegalArgumentException.class, () -> new Grant("sales", "orders.view", "private-value"));
        assertFalse(error.getMessage().contains("private-value"));
    }

    private static PublicKey publicKey(Map<String, String> env) throws Exception {
        var path = Path.of(env.get("MODUX_PUBLIC_KEY"));
        assertTrue(path.isAbsolute());
        var pem = Files.readString(path);
        assertTrue(pem.startsWith("-----BEGIN PUBLIC KEY-----\n"));
        assertTrue(pem.endsWith("-----END PUBLIC KEY-----\n"));
        var body = pem.replace("-----BEGIN PUBLIC KEY-----", "").replace("-----END PUBLIC KEY-----", "");
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getMimeDecoder().decode(body)));
    }

    private static JsonNode verified(String token, Map<String, String> env) throws Exception {
        var parts = token.split("\\.");
        assertEquals(3, parts.length);
        var decoder = Base64.getUrlDecoder();
        assertEquals("RS256", JSON.readTree(decoder.decode(parts[0])).path("alg").asText());
        var signature = Signature.getInstance("SHA256withRSA");
        signature.initVerify(publicKey(env));
        signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertTrue(signature.verify(decoder.decode(parts[2])));
        var claims = JSON.readTree(decoder.decode(parts[1]));
        assertEquals(env.get("MODUX_ISSUER"), claims.path("iss").asText());
        assertEquals(env.get("MODUX_AUDIENCE"), claims.path("aud").asText());
        assertFalse(claims.path("sub").asText().isBlank());
        assertEquals(60, claims.path("exp").asLong() - claims.path("iat").asLong());
        assertTrue(claims.path("exp").asLong() > Instant.now().getEpochSecond());
        assertEquals(1, claims.path("perm").size());
        var area = claims.path("perm").path("sales");
        assertEquals(1, area.path("v").asInt());
        return area;
    }
}
