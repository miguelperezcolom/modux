package wirecheck;
import com.ejemplos.traduccion.infra.wire.ProtectedKafka;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.messaging.Message;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class WireLiveTest {
    static final BlockingQueue<String> seen = new LinkedBlockingQueue<>();
    @Configuration
    @EnableAutoConfiguration
    @Import(ProtectedKafka.class)
    static class Config {
        @Bean Consumer<Message<String>> entradasDelAlmacen() {
            return message -> {
                seen.add(message.getPayload());
                throw new IllegalStateException("dummy-error-marker");
            };
        }
    }

    @Test void send(@org.junit.jupiter.api.io.TempDir Path temp) throws Exception {
        var path = temp.resolve("keys.json");
        var key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        new com.fasterxml.jackson.databind.ObjectMapper().writeValue(path.toFile(), Map.of("active", "a", "keys", Map.of("a", key)));
        String broker = System.getProperty("wire.broker", "localhost:39761");
        String topic = "test." + java.util.UUID.randomUUID();
        try (var ctx = new SpringApplicationBuilder(Config.class).web(org.springframework.boot.WebApplicationType.NONE).run(
            "--spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
            "--spring.profiles.active=local", "--spring.kafka.bootstrap-servers=" + broker, "--KAFKA_SECURITY_PROTOCOL=PLAINTEXT",
            "--modux.wire.keyring=" + path, "--spring.cloud.stream.kafka.binder.auto-create-topics=true",
            "--spring.cloud.function.definition=entradasDelAlmacen",
            "--spring.cloud.stream.bindings.entradasDelAlmacen-in-0.destination=" + topic,
            "--spring.cloud.stream.bindings.entradasDelAlmacen-in-0.consumer.max-attempts=1",
            "--spring.cloud.stream.kafka.bindings.entradasDelAlmacen-in-0.consumer.dlq-name=" + topic + ".dlq")) {
            assertTrue(ctx.getBean(StreamBridge.class).send(topic, "{\"private\":42}"));
            assertEquals("{\"private\":42}", seen.poll(25, TimeUnit.SECONDS));
            try(var client = new org.apache.kafka.clients.consumer.KafkaConsumer<byte[],byte[]>(
                Map.of("bootstrap.servers",broker, "auto.offset.reset","earliest","group.id",topic),
                new org.apache.kafka.common.serialization.ByteArrayDeserializer(),new org.apache.kafka.common.serialization.ByteArrayDeserializer())){
                client.subscribe(java.util.List.of(topic,topic+".dlq"));
                var found = new java.util.HashSet<String>();
                for(int i=0;i<15 && found.size()<2;i++) for(var r:client.poll(java.time.Duration.ofSeconds(1))){
                    var raw = new String(r.value(),java.nio.charset.StandardCharsets.UTF_8);
                    assertTrue(raw.startsWith("[\"modux-wire-v1\""));
                    assertFalse(raw.contains("private"));
                    if(r.topic().endsWith(".dlq"))assertEquals(0,r.headers().toArray().length);
                    found.add(r.topic());
                }
                assertEquals(2,found.size());
            }
        }
    }
}
