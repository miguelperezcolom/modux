package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.model.vo.ModelId;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.ModelFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class PortableReferenceTest {
    private static final Path SPECS = Path.of("../sample/portable/complex");

    static {
        System.setProperty("modux.model-file", Path.of("src/test/resources/examples/hello-mapping-store.yaml").toAbsolutePath().toString());
    }

    @Autowired GenerateCodeUseCase generator;
    @Autowired CommonFileRepository store;


    private Path generate(Path root, String source) throws Exception {
        Files.createDirectories(root);
        store.loadFrom(Files.writeString(root.resolve("spec.yaml"), source).toString());
        generator.handle(new GenerateCodeCommand("checkout", root.resolve("out").toString(), null, false));
        return root.resolve("out/orders");
    }

    private String contract(Path service) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(Files.readString(service.resolve("openapi.json")))
                .at("/paths/~1v1~1orders/post/x-modux-durable/contract").asText();
    }

    @Test
    void preserveReferenceAgeThroughDomainSaveAndYamlReload(@TempDir Path temp) throws Exception {
        var spec = Files.writeString(temp.resolve("spec.yaml"), Files.readString(SPECS.resolve("model-driven-store.yaml"))
                .replace("referenceAggregateId: customer,", "referenceAggregateId: customer, referenceMaxAgeSeconds: 30,"));
        store.loadFrom(spec.toString());
        var repository = new ModelFileRepository(store);
        repository.save(repository.findById(new ModelId("command")).orElseThrow());
        store.loadFrom(spec.toString());
        var field = store.findById("command", ModelEntity.class).orElseThrow().fields().stream()
                .filter(f -> "customer-ref".equals(f.id())).findFirst().orElseThrow();
        assertThat(field.referenceAggregateId()).isEqualTo("customer");
        assertThat(field.referenceMaxAgeSeconds()).isEqualTo(30);
    }

    @Test
    void rejectRemotePolicyOnStandaloneSpringCommandInput(@TempDir Path temp) throws Exception {
        var source = Files.readString(SPECS.resolve("model-driven-store.yaml"))
                .replace("targetProfile: java-quarkus", "targetProfile: java-spring-boot")
                .replace("  modelId: command\n", "  modelId: receipt\n")
                .replace("referenceAggregateId: customer,", "referenceAggregateId: customer, referenceMaxAgeSeconds: 30,");
        assertThatThrownBy(() -> generate(temp, source)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("place: referenceMaxAgeSeconds");
    }

    @Test
    void generateBoundedReplicasOnlyOnRequest(@TempDir Path temp) throws Exception {
        var local = Files.readString(SPECS.resolve("model-driven-store.yaml"));
        var orders = generate(temp.resolve("same"), local);
        assertThat(orders.resolve("sync_references.py")).doesNotExist();
        assertThat(Files.readString(orders.resolve("durable.sql"))).contains("mx_customers.aggregates").doesNotContain("reference_state");
        assertThat(Files.readString(orders.resolveSibling("customers/durable.sql"))).doesNotContain("reference_feed");

        var remote = local.replace("referenceAggregateId: customer,", "referenceAggregateId: customer, referenceMaxAgeSeconds: 30,");
        String worker = null;
        for (var profile : List.of("java-quarkus", "java-micronaut", "csharp-aspnetcore", "rust-axum",
                "python-fastapi", "typescript-fastify")) {
            var service = generate(temp.resolve(profile), remote.replace("java-quarkus", profile));
            assertThat(contract(service)).isNotEqualTo(contract(orders));
            assertThat(Files.readString(service.getParent().resolve("README.md"))).contains("Retain the source outbox");
            assertThat(Files.readString(service.resolve("durable.sql")))
                    .contains("reference_state", "interval '30 seconds'").doesNotContain("mx_customers.aggregates");
            assertThat(Files.readString(service.resolve("openapi.json"))).contains("x-modux-reference-max-age-seconds");
            assertThat(Files.readString(service.resolveSibling("customers/durable.sql"))).contains("mx_customers.reference_feed");
            var code = Files.readString(service.resolve("sync_references.py"));
            assertThat(code).contains(contract(service), "mx_customers");
            if (worker == null) worker = code;
            assertThat(code).isEqualTo(worker);
        }
        var changed = generate(temp.resolve("changed"), remote.replace("referenceMaxAgeSeconds: 30", "referenceMaxAgeSeconds: 60"));
        assertThat(worker).doesNotContain(contract(changed));
    }

    @Test
    void rejectIncompatiblePolicies(@TempDir Path temp) throws Exception {
        var source = Files.readString(SPECS.resolve("model-driven-store.yaml"));
        var count = 0;
        for (var spec : List.of(
                source.replace("referenceAggregateId: customer", "referenceAggregateId: customer, referenceMaxAgeSeconds: 0"),
                source.replace("referenceAggregateId: customer", "referenceAggregateId: customer, referenceMaxAgeSeconds: 3601"),
                source.replace("referenceAggregateId: customer", "referenceMaxAgeSeconds: 60"),
                source.replace("name: sku,", "name: sku, referenceMaxAgeSeconds: 60,"),
                source.replace("name: shipping,", "name: shipping, referenceMaxAgeSeconds: 60,"))) {
            var root = temp.resolve("reject-" + count++);
            assertThatThrownBy(() -> generate(root, spec)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("referenceMaxAgeSeconds");
            assertThat(root.resolve("out/orders")).doesNotExist();
        }
    }
}
