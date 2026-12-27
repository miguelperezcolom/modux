package ${project.packageName}.infra.out.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Immutable key snapshot. Rotation installs a new snapshot on restart. */
@Component
@Profile("!local")
public final class OutboxProtection {
    private static final String PREFIX = "modux:v1:";
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final SecureRandom random = new SecureRandom();
    private final Map<String, SecretKey> keys = new HashMap<>();
    private final String active;

    public OutboxProtection(@Value("${r"${modux.outbox.keyring}"}") String keyring) {
        try (var input = Files.newInputStream(Path.of(keyring))) {
            var config = JSON.readTree(input);
            active = config.required("active").textValue();
            var entries = config.required("keys").fields();
            while (entries.hasNext()) {
                var entry = entries.next();
                byte[] key = Base64.getDecoder().decode(entry.getValue().textValue());
                if (key.length != 32 || !entry.getKey().matches("[A-Za-z0-9_-]{1,64}")) {
                    throw new IllegalArgumentException();
                }
                keys.put(entry.getKey(), new SecretKeySpec(key, "AES"));
            }
            if (!keys.containsKey(active)) throw new IllegalArgumentException();
        } catch (Exception invalid) {
            // A parser exception can include a fragment of the secret file.
            throw new IllegalStateException("Cannot load outbox keyring");
        }
    }

    private Cipher cipher(int mode, String alias, byte[] iv, long id, String destination)
            throws java.security.GeneralSecurityException, java.io.IOException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, keys.get(alias), new GCMParameterSpec(128, iv));
        cipher.updateAAD(JSON.writeValueAsBytes(new Object[] {
            PREFIX, "${jstr(service.id)}", Outbox.TABLE, id, destination, alias
        }));
        return cipher;
    }

    String seal(long id, String destination, String payload, String caller) {
        try {
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            var encoder = Base64.getEncoder();
            var encrypted = cipher(Cipher.ENCRYPT_MODE, active, iv, id, destination)
                    .doFinal(JSON.writeValueAsBytes(new String[] {payload, caller}));
            return PREFIX + active + ":" + encoder.encodeToString(iv) + ":" + encoder.encodeToString(encrypted);
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot protect outbox row");
        }
    }

    OutboxRelay.Pending open(long id, String destination, String stored, String caller) {
        try {
            String[] parts = stored.split(":", 6);
            if (caller != null || !stored.startsWith(PREFIX) || parts.length != 5 || !keys.containsKey(parts[2])) {
                throw new IllegalArgumentException();
            }
            var decoder = Base64.getDecoder();
            byte[] iv = decoder.decode(parts[3]);
            if (iv.length != 12) throw new IllegalArgumentException();
            byte[] plain = cipher(Cipher.DECRYPT_MODE, parts[2], iv, id, destination)
                    .doFinal(decoder.decode(parts[4]));
            String[] pair = JSON.readValue(plain, String[].class);
            return new OutboxRelay.Pending(id, destination, pair[0], pair[1]);
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot authenticate outbox row " + id);
        }
    }
}
