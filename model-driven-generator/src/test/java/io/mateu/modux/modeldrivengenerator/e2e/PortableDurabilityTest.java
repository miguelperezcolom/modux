package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.PortableBackend;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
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
class PortableDurabilityTest {
    private static final Path SPEC = Path.of("../sample/portable/durable/model-driven-store.yaml");

    static {
        System.setProperty("modux.model-file", Path.of("src/test/resources/examples/hello-mapping-store.yaml").toAbsolutePath().toString());
    }

    @Autowired GenerateCodeUseCase generator;
    @Autowired CommonFileRepository store;

    @Test
    void allProfilesShareHistoryAndReceipts(@TempDir Path temp) throws Exception {
        var spec = Files.copy(SPEC, temp.resolve("spec.yaml"));
        store.loadFrom(spec.toString());
        var service = store.findById("orders", ServiceEntity.class).orElseThrow();
        String sql = null;
        String api = null;
        for (var profile : List.of("java-quarkus", "java-micronaut", "csharp-aspnetcore", "rust-axum",
                "python-fastapi", "typescript-fastify")) {
            store.save(service.toBuilder().targetProfile(profile).build());
            var output = temp.resolve(profile);
            generator.handle(new GenerateCodeCommand("checkout", output.toString(), null, false));
            var ddl = Files.readString(output.resolve("orders/durable.sql"));
            var openapi = Files.readString(output.resolve("orders/openapi.json"));
            if (sql == null) {
                sql = ddl;
                api = openapi;
                assertThat(sql).contains("mx_orders.submit", "OrderSaved", "ReservationRequested",
                        "OrderCompleted", "OrderCompensated", "mx_orders.rebuild", "mx_orders.resolve");
                assertThat(api).contains("x-modux-durable", "PlaceOrder");
            }
            assertThat(ddl).isEqualTo(sql)
                    .contains("mx_orders.submit(body jsonb, fingerprint text)")
                    .doesNotContain("submit_checked", "rule_status");
            var backend = PortableBackend.of(profile);
            var serviceRoot = output.resolve("orders");
            assertThat(serviceRoot.resolve(backend.ruleHook("orders", profile, "PlaceOrder"))).doesNotExist();
            assertThat(serviceRoot.resolve(".modux/scaffolds/PlaceOrder.rules.txt")).doesNotExist();
            for (var file : backend.files().values()) {
                assertThat(Files.readString(serviceRoot.resolve(file)))
                        .doesNotContain("submit_checked", "Rule not implemented", "Rule evaluation failed");
            }
            assertThat(openapi).isEqualTo(api);
        }
        var changed = Files.writeString(temp.resolve("changed.yaml"), Files.readString(SPEC).replace("name: label,", "name: product,"));
        store.loadFrom(changed.toString());
        generator.handle(new GenerateCodeCommand("checkout", temp.resolve("changed").toString(), null, false));
        assertThat(Files.readString(temp.resolve("changed/orders/durable.sql"))).isNotEqualTo(sql);
    }

    @Test
    void nativeRulesAreSeparateFromOperationHooks() {
        var java = PortableBackend.of("java-quarkus");
        assertThat(java.ruleHook("orders", "java-quarkus", "PlaceOrder"))
                .isEqualTo("orders-custom/java-quarkus/app/rules/PlaceOrderRules.java");
        var rust = PortableBackend.of("rust-axum");
        assertThat(rust.ruleHook("orders", "rust-axum", "PlaceOrder"))
                .isEqualTo("orders-custom/rust/rules/PlaceOrder.rs");
        assertThatThrownBy(() -> rust.ruleHook("orders", "rust-axum", "../PlaceOrder"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> java.ruleHook("orders", "rust-axum", "PlaceOrder"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unsupportedPlansFailBeforeWriting(@TempDir Path temp) throws Exception {
        var original = Files.readString(SPEC);
        var out = temp.resolve("out");
        for (var pair : List.of(
                List.of("name: Orders", "name: " + "X".repeat(65)),
                List.of("publicAccess: true", "publicAccess: true\n  allowedRoles: [operator]"),
                List.of("compensatingStepId: revert", "compensatingStepId: revert, modelMappingId: map"),
                List.of("tenancyStrategy: NONE", "tenancyStrategy: SHARED_SCHEMA"),
                List.of("tenancyStrategy: NONE", "tenancyStrategy: DATABASE_PER_TENANT"),
                List.of("optimisticLockingEnabled: true", "optimisticLockingEnabled: false"),
                List.of("idempotencyKeyField: commandId", "idempotencyKeyField: id"),
                List.of("name: label,", "name: label, piiClassification: SENSITIVE,"),
                List.of("name: expectedVersion,", "name: revision,"),
                List.of("name: version,", "name: revision,"),
                List.of("schemaVersion: \"1\"", "schemaVersion: \"0\""),
                List.of("OrderSaved", "Order'Saved"),
                List.of("rebuildStrategy: REPLAY", "rebuildStrategy: SNAPSHOT"),
                List.of("domainEventId: compensated, type: Upsert", "domainEventId: saved, type: Upsert"),
                List.of("compensatingStepId: revert", "compensatingStepId: confirm"),
                List.of("persistenceEnabled: true", "persistenceEnabled: false"),
                List.of("publicAccess: true", "publicAccess: false"))) {
            var changed = original.replace(pair.getFirst(), pair.getLast());
            assertThat(changed).isNotEqualTo(original);
            store.loadFrom(Files.writeString(temp.resolve("spec.yaml"), changed).toString());
            var command = new GenerateCodeCommand("checkout", out.toString(), null, false);
            assertThatThrownBy(() -> generator.handle(command)).as(pair.toString())
                    .isInstanceOf(IllegalArgumentException.class).hasMessageMatching("(?s).*(Portable|The model cannot be generated).*");
            assertThat(out.resolve("orders")).doesNotExist();
        }
    }
}
