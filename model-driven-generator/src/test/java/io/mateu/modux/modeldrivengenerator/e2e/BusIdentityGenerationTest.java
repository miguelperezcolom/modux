package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The bus of a system with a login («Hotel Checkin», roles): every message a service sends is
 * signed with who it is on behalf of; a consumer runs only messages whose signature holds, and an
 * event from outside the system is taken as the system's, said so in the log. Generation only.
 */
@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BusIdentityGenerationTest {

    static final Path STORE = Path.of("src/test/resources/examples/hotel-checkin-store.yaml").toAbsolutePath();

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    Path out;

    @BeforeAll
    void generate() throws Exception {
        var store = Files.createTempFile("modux-bus-store", ".yaml");
        Files.writeString(store, Files.readString(STORE)
                // one subscription to an event of a service of this system; one use case taken by the bus
                .replace("  sourceService: \"pagos\"", "  sourceService: \"hotel-svc\"")
                .replace("- id: \"uc-realizarCheckin\"\n  name: \"RealizarCheckin\"\n",
                        "- id: \"uc-realizarCheckin\"\n  name: \"RealizarCheckin\"\n  exposedAsAsync: true\n")
                // a role grants a hand-written use case through its allowedUseCaseIds
                .replace("- id: \"actor-3\"\n  name: \"Actor 3\"\n",
                        "- id: \"actor-3\"\n  name: \"Actor 3\"\n  allowedUseCaseIds:\n  - \"uc-realizarCheckin\"\n"));
        repository.loadFrom(store.toString());
        out = Files.createTempDirectory("modux-bus");
        generateCodeUseCase.handle(new GenerateCodeCommand("hotel-checkin", out.toString(), null, false));
    }

    @AfterAll
    void restore() {
        repository.loadFrom(STORE.toString());
    }

    private String read(String name) throws Exception {
        try (Stream<Path> files = Files.walk(out)) {
            return Files.readString(files.filter(p -> p.getFileName().toString().equals(name)).findFirst().orElseThrow());
        }
    }

    @Test
    void every_message_sent_is_signed_with_who_it_is_on_behalf_of() throws Exception {
        var interceptor = read("BusIdentityInterceptor.java");
        assertTrue(interceptor.contains("implements ProducerInterceptor<Object, Object>"), interceptor);
        assertTrue(interceptor.contains("HEADER = \"modux-identity\""), interceptor);
        assertTrue(interceptor.contains("sha256(payload)"), "the signature covers the payload: " + interceptor);
        var yaml = Files.readString(out.resolve("hotel/hotel-app/src/main/resources/application.yaml"));
        assertTrue(yaml.contains("interceptor.classes: ") && yaml.contains(".infra.in.security.BusIdentityInterceptor"), yaml);
        assertTrue(yaml.contains("modux.bus.secret: ${modux.bus.secret}"), yaml);
        assertTrue(yaml.contains("auto-create-topics: ${MODUX_KAFKA_AUTO_CREATE_TOPICS:false}"), yaml);
        assertTrue(yaml.contains("protocol: ${KAFKA_SECURITY_PROTOCOL:PLAINTEXT}"), yaml);
        assertTrue(yaml.contains("sasl.jaas.config: ${KAFKA_SASL_JAAS_CONFIG:}"), yaml);
    }

    @Test
    void a_subscription_runs_only_messages_signed_by_the_system() throws Exception {
        var subscription = read("FoliosPagoRegistradoSubscription.java");
        assertTrue(subscription.contains("identities.verify(message)"), subscription);
        assertTrue(subscription.contains("refused a message without a valid identity"), subscription);
        assertTrue(subscription.contains("throw new org.springframework.messaging.MessagingException"), subscription);
        assertFalse(subscription.contains("unsigned event from an external source"), subscription);
        var identity = read("MessageIdentity.java");
        assertTrue(identity.contains("MessageDigest.isEqual"), identity);
        assertTrue(identity.contains("parts[2].equals(sha256(payloadBytes(message.getPayload())))"), identity);
    }

    @Test
    void an_event_from_outside_the_system_is_taken_as_the_systems_and_logged() throws Exception {
        var subscription = read("HousekeepingHabitacionCreadaSubscription.java");
        assertTrue(subscription.contains("unsigned event from an external source"), subscription);
    }

    @Test
    void a_command_by_the_bus_runs_as_its_signed_sender_and_is_validated() throws Exception {
        var consumer = read("RealizarCheckinConsumer.java");
        assertTrue(consumer.contains("identities.verify(message)"), consumer);
        assertTrue(consumer.contains("signed.asCaller()"), consumer);
        assertTrue(consumer.contains("validate((Object) command)"), consumer);
    }

    @Test
    void the_infrastructure_answers_on_this_machine_only() throws Exception {
        var compose = Files.readString(out.resolve("docker-compose.yml"));
        var hostPorts = Files.readString(out.resolve("docker-compose.host-ports.yml"));
        assertTrue(hostPorts.contains("\"127.0.0.1:5432:5432\""), hostPorts);
        assertTrue(hostPorts.contains("\"127.0.0.1:29092:29092\""), hostPorts);
        assertTrue(compose.contains("MODUX_KAFKA_AUTO_CREATE_TOPICS: \"true\""), compose);
    }

    @Test
    void a_use_case_granted_through_a_roles_allowed_use_cases_is_enforced_in_the_backend() throws Exception {
        // the role «Actor 3» lists uc-realizarCheckin among its allowedUseCaseIds; the use case lists no roles
        var granted = read("RealizarCheckinUseCase.java").replaceAll("\\s+", " ").replace("\\'", "'");
        // and the bus runs it on its own (exposedAsAsync): the system keeps its access
        assertTrue(granted.contains("PreAuthorize(\"hasAnyRole('Actor 3', 'SYSTEM')\")"), granted);
        // the role «Actor» grants the CRUD of HabitacionHousekeeping: the screens' use cases check it
        var create = read("CreateHabitacionHousekeepingUseCase.java").replaceAll("\\s+", " ").replace("\\'", "'");
        assertTrue(create.contains("hasAnyRole('Actor')"), create);
        // a use case no role grants and that lists no roles stays open to any signed-in caller
        var open = read("CasoDeUsoUseCase.java");
        assertFalse(open.contains("PreAuthorize"), open);
    }
}
