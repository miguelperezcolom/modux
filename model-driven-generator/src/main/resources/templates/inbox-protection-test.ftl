package ${project.packageName}.${module.slug}.infra.out.inbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InboxProtectionTest {
    @TempDir Path directory;

    private String secret() {
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }

    private InboxProtection load(String active, Map<String, String> keys, String index) throws Exception {
        Path ring = directory.resolve("ring.json");
        new ObjectMapper().writeValue(ring.toFile(), Map.of("active", active, "keys", keys));
        return new InboxProtection(ring.toString(), index);
    }

    @Test
    void rotationPreservesOrderingAndAuthenticatesEveryRowCoordinate() throws Exception {
        String index = Files.writeString(directory.resolve("index"), secret()).toString();
        String old = secret();
        var original = load("old", Map.of("old", old), index);
        String key = original.orderKey("orders", "private-account");
        String stored = original.seal("orders", key, 3, "id", "private-body");
        assertThat(key).doesNotContain("private-account").isNotEqualTo(original.orderKey("stock", "private-account"));
        assertThat(stored).startsWith("modux:v1:old:").doesNotContain("private-body")
                .isNotEqualTo(original.seal("orders", key, 3, "id", "private-body"));
        var rotated = load("new", Map.of("old", old, "new", secret()), index);
        assertThat(rotated.orderKey("orders", "private-account")).isEqualTo(key);
        assertThat(rotated.open("orders", key, 3, "id", stored)).isEqualTo("private-body");
        assertThat(rotated.seal("orders", key, 4, "id2", "next")).startsWith("modux:v1:new:");
        assertThatThrownBy(() -> rotated.open("orders", key, 4, "id", stored)).isInstanceOf(InboxProtection.Failure.class);
        assertThatThrownBy(() -> rotated.open("orders", key, 3, "other", stored)).isInstanceOf(InboxProtection.Failure.class);
        assertThatThrownBy(() -> rotated.open("orders", "other", 3, "id", stored)).isInstanceOf(InboxProtection.Failure.class);
        assertThatThrownBy(() -> rotated.open("stock", key, 3, "id", stored)).isInstanceOf(InboxProtection.Failure.class);
        assertThatThrownBy(() -> rotated.open("orders", key, 3, "id", "plain")).isInstanceOf(InboxProtection.Failure.class);
        var retired = load("new", Map.of("new", secret()), index);
        assertThatThrownBy(() -> retired.open("orders", key, 3, "id", stored))
                .hasMessage("Cannot authenticate held inbox message").hasNoCause();
        var legacy = new InboxProtection("disabled", "disabled");
        assertThatThrownBy(() -> legacy.open("orders", key, 3, "id", stored)).isInstanceOf(InboxProtection.Failure.class);
    }

    @Test
    void invalidConfigurationStopsStartup() throws Exception {
        String index = Files.writeString(directory.resolve("index"), "short").toString();
        assertThatThrownBy(() -> load("active", Map.of("active", secret()), index))
                .hasMessage("Cannot load inbox order index key").hasNoCause();
        assertThatThrownBy(() -> load("missing", Map.of("active", secret()), index))
                .hasMessage("Cannot load inbox keyring").hasNoCause();
    }
}
