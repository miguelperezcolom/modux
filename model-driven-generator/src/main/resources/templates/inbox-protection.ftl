package ${project.packageName}.${module.slug}.infra.out.inbox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/** One immutable deployment snapshot. Content keys rotate independently from the order index. */
final class InboxProtection {
    private static final String SERVICE = "${jstr(service.id)}";
    private static final String MODULE = "${jstr(module.slug)}";
    private static final String INDEX = "modux:order:v1:";
    private final DataKeyring ring;
    private final SecretKey index;

    InboxProtection(String keyring, String indexFile) {
        if ("disabled".equals(keyring) && "disabled".equals(indexFile)) {
            ring = null;
            index = null;
            return;
        }
        ring = new DataKeyring(keyring, "inbox");
        try {
            byte[] key = Base64.getDecoder().decode(Files.readString(Path.of(indexFile)).strip());
            if (key.length != 32) throw new IllegalArgumentException();
            index = new SecretKeySpec(key, "HmacSHA256");
        } catch (java.io.IOException | RuntimeException invalid) {
            throw new IllegalStateException("Cannot load inbox order index key");
        }
    }

    private String token(String subscription, String key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(index);
            var context = DataKeyring.JSON.writeValueAsBytes(
                    new String[] {INDEX, SERVICE, MODULE, subscription, key});
            return HexFormat.of().formatHex(mac.doFinal(context));
        } catch (java.io.IOException | java.security.GeneralSecurityException | RuntimeException failure) {
            throw new IllegalStateException("Cannot index inbox order");
        }
    }

    String prefix(String subscription) {
        return index == null ? INDEX : INDEX + token(subscription, null) + ":";
    }

    boolean enabled() {
        return ring != null;
    }

    String orderKey(String subscription, String key) {
        if (key == null) throw new IllegalArgumentException("Missing inbox order key");
        if (index != null) return prefix(subscription) + token(subscription, key);
        if (key.startsWith(INDEX)) throw new IllegalArgumentException("Reserved inbox order key");
        return key;
    }

    private Object[] context(String subscription, String key, long number, String id) {
        return new Object[] {"modux_inbox_held", SERVICE, MODULE, subscription, key, number, id};
    }

    String seal(String subscription, String key, long number, String id, String payload) {
        if (ring != null) return ring.seal(context(subscription, key, number, id), payload);
        if (payload.startsWith(DataKeyring.PREFIX)) throw new Failure();
        return payload;
    }

    String open(String subscription, String key, long number, String id, String payload) {
        if (ring == null) {
            if (payload.startsWith(DataKeyring.PREFIX)) throw new Failure();
            return payload;
        }
        try {
            return ring.open(context(subscription, key, number, id), payload)[0];
        } catch (RuntimeException failure) {
            throw new Failure();
        }
    }

    /** Configuration and authentication failures must never trigger the poison-message timeout. */
    static final class Failure extends IllegalStateException {
        private static final long serialVersionUID = 1L;
        Failure() { super("Cannot authenticate held inbox message"); }
    }

<#include "data-keyring.ftl">
}
