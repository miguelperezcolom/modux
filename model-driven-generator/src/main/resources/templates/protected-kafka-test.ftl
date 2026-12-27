package ${project.packageName}.infra.wire;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class ProtectedKafkaTest {
    @TempDir Path temp;

    @Test
    void wireAndDeadLetterRoundTrip() throws Exception {
        var path = temp.resolve("keys.json");
        var key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        new ObjectMapper().writeValue(path.toFile(), Map.of("active", "a", "keys", Map.of("a", key)));
        var config = Map.of(ProtectedKafka.PROPERTY, path.toString());
        var writer = new ProtectedKafka.Writer();
        assertThrows(IllegalStateException.class, () -> writer.serialize("orders", new byte[1]));
        writer.configure(config, false);
        var env = new org.springframework.mock.env.MockEnvironment();
        var reader = new ProtectedKafka(path.toString(), "SSL", false, env);
        assertThrows(IllegalStateException.class, () -> new ProtectedKafka(path.toString(), "PLAINTEXT", false, env));
        env.setActiveProfiles("local", "prod");
        assertThrows(IllegalStateException.class, () -> new ProtectedKafka(path.toString(), "PLAINTEXT", false, env));
        env.setActiveProfiles("docker");
        assertThrows(IllegalStateException.class, () -> new ProtectedKafka(path.toString(), "PLAINTEXT", false, env));
        assertDoesNotThrow(() -> new ProtectedKafka(path.toString(), "PLAINTEXT", true, env));
        for (String deployed : new String[] {"prod", "production", "staging"}) {
            env.setActiveProfiles(deployed);
            assertThrows(IllegalStateException.class, () -> new ProtectedKafka(path.toString(), "PLAINTEXT", true, env));
        }
        env.setActiveProfiles("docker", "prod");
        assertThrows(IllegalStateException.class, () -> new ProtectedKafka(path.toString(), "PLAINTEXT", true, env));
        var headers = new RecordHeaders();
        byte[] caller = {1, 2, 3};
        headers.add(ProtectedKafka.IDENTITY, caller);
        byte[] body = {0, 0, 0, 0, 4, -1, 23};
        byte[] wire = writer.serialize("orders", headers, body);
        assertNull(headers.lastHeader(ProtectedKafka.IDENTITY));
        assertFalse(java.util.Arrays.equals(body, wire));
        var record = new ConsumerRecord<String, byte[]>("orders", 0, 1, null, wire);
        var message = reader.toMessage(record, null, null, null);
        assertArrayEquals(body, (byte[]) message.getPayload());
        assertArrayEquals(caller, (byte[]) message.getHeaders().get(ProtectedKafka.IDENTITY));
        assertSame(wire, record.value());
        var envelope = new ProtectedKafka.Envelope(path.toString());
        assertThrows(IllegalStateException.class, () -> envelope.open("other", wire));
        assertThrows(IllegalStateException.class, () -> envelope.open("orders", body));
        var failed = new ProtectedKafka.DeadLetter();
        failed.configure(config, false);
        headers.add("x-exception-message", caller).add("x-exception-stacktrace", body);
        var dlq = failed.serialize("orders.dlq", headers, wire);
        assertEquals(0, headers.toArray().length);
        assertArrayEquals(wire, envelope.open("orders.dlq", dlq)[0]);
        assertThrows(IllegalStateException.class, () -> envelope.open("orders", dlq));
        assertThrows(IllegalStateException.class, () -> new ProtectedKafka(temp.resolve("missing").toString(), "SSL", false, env));
    }
}
