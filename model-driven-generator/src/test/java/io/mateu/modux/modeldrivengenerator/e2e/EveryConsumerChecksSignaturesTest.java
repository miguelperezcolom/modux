package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * In a system with a login, every message consumer the generator writes checks the signature of what
 * it consumes before acting on it — subscriptions, projections, notifications, use cases taken from
 * the bus, event aggregations — whatever template wrote it. The only consumers that may not are those
 * that read a table's change feed (Debezium cannot carry the signature), and they say so. A new kind
 * of consumer that forgets the check fails here. Every example with consumers is generated with a
 * login (a role is added where it declares none).
 *
 * <p>What a consumer refuses is put aside in its dead-letter topic, not lost: the refusal carries a
 * cause (the binder needs one to write the dead letter) and is never retried (a bad signature never
 * turns good) — every consumer binding says so.
 */
@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EveryConsumerChecksSignaturesTest {

    /** A consumer bean: its signature, up to the next bean or the end of the class. */
    static final Pattern CONSUMER = Pattern.compile("public Consumer<Message<[^>]+>> (\\w+)\\(\\)");
    /** What a consumer that reads a change feed says instead of checking. */
    static final String UNSIGNED_BY_NATURE = "cannot carry the system's signature";

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    @AfterAll
    void restore() {
        repository.loadFrom(HighLevelPatternsTest.STORE.toString());
    }

    @ParameterizedTest
    @CsvSource({
            "pedidos, pedidos-erp",
            "event-driven, event-driven",
            "integraciones, integraciones",
            "traduccion, traduccion",
            "cqrs, cqrs",
            "agregacion, agregacion",
    })
    void every_consumer_checks_the_signature_or_says_why_it_cannot(String example, String projectId) throws Exception {
        var text = Files.readString(Path.of("../sample/patterns/" + example + "/model-driven-store.yaml"));
        if (!text.contains("\nroles:")) {
            text = text + "\nroles:\n- {id: \"role-operador\", name: \"Operador\", projectId: \"" + projectId + "\"}\n";
        }
        var store = Files.createTempFile("modux-consumers-" + example, ".yaml");
        Files.writeString(store, text);
        repository.loadFrom(store.toString());
        var out = Files.createTempDirectory("modux-consumers-" + example);
        generateCodeUseCase.handle(new GenerateCodeCommand(projectId, out.toString(), null, false));

        var unchecked = new ArrayList<String>();
        var withoutCause = new ArrayList<String>();
        var bindingsRetryingRefusals = new ArrayList<String>();
        var consumers = 0;
        try (Stream<Path> files = Files.walk(out)) {
            for (var file : files.filter(p -> p.toString().endsWith(".java") && p.toString().contains("/src/main/java/")).toList()) {
                var source = Files.readString(file);
                if (source.contains("\"message without a valid identity\");")) withoutCause.add(out.relativize(file).toString());
                var matcher = CONSUMER.matcher(source);
                var starts = new ArrayList<int[]>();
                while (matcher.find()) starts.add(new int[]{matcher.start(), matcher.end()});
                for (int i = 0; i < starts.size(); i++) {
                    consumers++;
                    var end = i + 1 < starts.size() ? starts.get(i + 1)[0] : source.length();
                    var body = source.substring(starts.get(i)[1], end);
                    if (!body.contains("identities.verify(message)") && !body.contains(UNSIGNED_BY_NATURE)) {
                        unchecked.add(out.relativize(file) + " " + source.substring(starts.get(i)[0], starts.get(i)[1]));
                    }
                }
            }
        }
        try (Stream<Path> files = Files.walk(out)) {
            for (var file : files.filter(p -> p.toString().endsWith("src/main/resources/application.yaml")).toList()) {
                var yaml = Files.readString(file);
                var bindings = Pattern.compile("-in-0:\\n\\s+destination: ").matcher(yaml).results().count();
                var notRetried = Pattern.compile("retryable-exceptions:\\n\\s+java\\.lang\\.SecurityException: false").matcher(yaml).results().count();
                if (bindings != notRetried) bindingsRetryingRefusals.add(out.relativize(file) + " " + bindings + " bindings, " + notRetried + " not retrying a refusal");
            }
        }
        assertThat(consumers).as("the example has consumers").isPositive();
        assertThat(withoutCause).as("refusals the binder cannot put in the dead-letter topic (no cause)").isEmpty();
        assertThat(bindingsRetryingRefusals).as("consumer bindings that retry a refused message").isEmpty();
        assertThat(unchecked).as("consumers that act on a message without checking its signature").isEmpty();
    }
}
