package ${project.packageName}.infra.wire;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Type;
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
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Headers;
import org.apache.kafka.common.serialization.Serializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.support.converter.MessagingMessageConverter;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

/** Preserve the Kafka record for retries. Only the application message sees clear bytes. */
@Component("protectedKafka")
public final class ProtectedKafka extends MessagingMessageConverter {
    static final String PROPERTY = "modux.wire.keyring";
    static final String IDENTITY = "modux-identity";
    private final Envelope envelope;

    public ProtectedKafka(@Value("${r"${modux.wire.keyring}"}") String keyring,
            @Value("${r"${spring.kafka.security.protocol}"}") String protocol,
            @Value("${r"${modux.wire.allow-plaintext:false}"}") boolean allowPlaintext,
            org.springframework.core.env.Environment environment) {
        // The generated Compose file and up.sh allow it for the broker of this machine. Never in production.
        boolean local = environment.matchesProfiles("(local | docker | default) & !prod & !production")
                && (allowPlaintext || environment.matchesProfiles("local"));
        if (!"SSL".equals(protocol) && !"SASL_SSL".equals(protocol) && !local) {
            throw new IllegalStateException("Protected Kafka requires SSL or SASL_SSL outside local");
        }
        this.envelope = new Envelope(keyring);
    }

    @Override
    public Message<?> toMessage(ConsumerRecord<?, ?> record, Object acknowledgment, Object consumer, Type type) {
        if (!(record.value() instanceof byte[] data)) throw new IllegalStateException("Expected encrypted Kafka bytes");
        byte[][] opened = envelope.open(record.topic(), data);
        var original = super.toMessage(record, acknowledgment, consumer, type);
        return MessageBuilder.withPayload(opened[0]).copyHeaders(original.getHeaders())
                .setHeader(IDENTITY, opened[1]).build();
    }

    /** Kafka invokes the value serializer after the signing interceptor. Serialization failures abort the send. */
    public static class Writer implements Serializer<byte[]> {
        private Envelope envelope;

        private Envelope configured() {
            if (envelope == null) throw new IllegalStateException("Missing Kafka encryption configuration");
            return envelope;
        }

        @Override public void configure(Map<String, ?> properties, boolean isKey) {
            envelope = new Envelope((String) properties.get(PROPERTY));
        }

        @Override public byte[] serialize(String topic, byte[] data) {
            return configured().seal(topic, data, null);
        }

        @Override public byte[] serialize(String topic, Headers headers, byte[] data) {
            var signed = headers.lastHeader(IDENTITY);
            byte[] result = configured().seal(topic, data, signed == null ? null : signed.value());
            headers.remove(IDENTITY);
            return result;
        }
    }

    /** Protect even malformed input. Never propagate exception text, stack traces or arbitrary headers. */
    public static final class DeadLetter extends Writer {
        @Override public byte[] serialize(String topic, Headers headers, byte[] data) {
            byte[] result = serialize(topic, data);
            for (var header : headers.toArray()) headers.remove(header.key());
            return result;
        }
    }

    static final class Envelope {
        private static final ObjectMapper JSON = new ObjectMapper()
                .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        private final SecureRandom random = new SecureRandom();
        private final Map<String, SecretKey> keys = new HashMap<>();
        private final String active;

        Envelope(String path) {
            try (var stream = Files.newInputStream(Path.of(path))) {
                var config = JSON.readTree(stream);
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
            } catch (java.io.IOException | RuntimeException failure) {
                throw new IllegalStateException("Cannot load wire keyring");
            }
        }

        private Cipher cipher(int mode, String topic, String alias, byte[] iv)
                throws java.security.GeneralSecurityException, java.io.IOException {
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, keys.get(alias), new GCMParameterSpec(128, iv));
            cipher.updateAAD(JSON.writeValueAsBytes(new String[] {"modux-wire-v1", topic, alias}));
            return cipher;
        }

        byte[] seal(String topic, byte[] data, byte[] identity) {
            try {
                if (data == null) throw new IllegalArgumentException();
                byte[] iv = new byte[12];
                random.nextBytes(iv);
                byte[] body = JSON.writeValueAsBytes(new byte[][] {data, identity});
                byte[] ciphertext = cipher(Cipher.ENCRYPT_MODE, topic, active, iv).doFinal(body);
                return JSON.writeValueAsBytes(new Object[] {"modux-wire-v1", active, iv, ciphertext});
            } catch (java.io.IOException | java.security.GeneralSecurityException | RuntimeException failure) {
                throw new IllegalStateException("Cannot protect Kafka record");
            }
        }

        byte[][] open(String topic, byte[] data) {
            try {
                var frame = JSON.readTree(data);
                if (!frame.isArray() || frame.size() != 4 || !"modux-wire-v1".equals(frame.get(0).textValue())) {
                    throw new IllegalArgumentException();
                }
                String alias = frame.get(1).textValue();
                byte[] iv = frame.get(2).binaryValue();
                if (iv.length != 12 || !keys.containsKey(alias)) throw new IllegalArgumentException();
                var cipher = cipher(Cipher.DECRYPT_MODE, topic, alias, iv);
                return JSON.readValue(cipher.doFinal(frame.get(3).binaryValue()), byte[][].class);
            } catch (java.io.IOException | java.security.GeneralSecurityException | RuntimeException failure) {
                throw new IllegalStateException("Cannot authenticate Kafka record");
            }
        }
    }
}
