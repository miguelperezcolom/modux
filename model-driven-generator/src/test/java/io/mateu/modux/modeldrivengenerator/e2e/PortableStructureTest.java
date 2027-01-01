package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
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
class PortableStructureTest {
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
    void preserveReleasedContracts(@TempDir Path temp) throws Exception {
        // Generated from the unmodified v0.8.8 compiler. A changed hash requires SQL migration.
        var samples = SPECS.getParent();
        var flat = Files.readString(samples.resolve("durable/model-driven-store.yaml"));
        var invariant = flat.replace("optimisticLockingEnabled: true}", "optimisticLockingEnabled: true, invariants: "
                + "[{id: positive, name: Positive, conditions: [{id: rule, expression: 'quantity > 0'}]}]}");
        var tenant = Files.readString(samples.resolve("durable/tenant-store.yaml"));
        var history = Files.readString(samples.resolve("history/model-driven-store.yaml"));
        var empty = flat.replace("name: label,", "name: label, referenceAggregateId: '',");
        assertThat(contract(generate(temp.resolve("flat"), flat)))
                .isEqualTo("58de9e3abb0b98f8f02809963d3fd14d2ec1b4787514c95a8c3198669d32420d");
        assertThat(contract(generate(temp.resolve("invariant"), invariant)))
                .isEqualTo("015d787b6325781403add1c862c31dd56f52d9894d32f58f5cd856b41b2853d0");
        assertThat(contract(generate(temp.resolve("tenant"), tenant)))
                .isEqualTo("ed117254c26ce0f401810454874249e468af5178b40f3db3643af93fcf11a02b");
        assertThat(contract(generate(temp.resolve("history"), history)))
                .isEqualTo("433d315ccc04ad4dfe22f8d6b39c8f9aa68b9500d350848f3970104a513cdb0b");
        assertThat(contract(generate(temp.resolve("empty"), empty)))
                .isEqualTo("58de9e3abb0b98f8f02809963d3fd14d2ec1b4787514c95a8c3198669d32420d");
    }

    @Test
    void preserveShapeAndRulesAcrossBackends(@TempDir Path temp) throws Exception {
        var source = Files.readString(SPECS.resolve("model-driven-store.yaml"));
        var orders = generate(temp.resolve("baseline"), source);
        var sql = Files.readString(orders.resolve("durable.sql"));
        var api = Files.readString(orders.resolve("openapi.json"));
        assertThat(Files.readString(orders.getParent().resolve("README.md"))).contains("mx_customers", "line-total");
        assertThat(sql).contains("mx_orders.submit_checked", "mx_customers.aggregates", "jsonb_array_elements");
        assertThat(api).contains("line-total", "x-modux-key", "x-modux-reference", "422", "501");
        var nested = new com.fasterxml.jackson.databind.ObjectMapper().readTree(api)
                .at("/paths/~1v1~1orders/post/requestBody/content/application~1json/schema/properties");
        assertThat(nested.at("/lines/items/properties/id/maxLength").asInt()).isEqualTo(256);
        assertThat(nested.at("/shipping/properties/city/not/pattern").asText()).isEqualTo("\\u0000");
        for (var profile : List.of("java-micronaut", "csharp-aspnetcore", "rust-axum",
                "python-fastapi", "typescript-fastify")) {
            var service = generate(temp.resolve(profile), source.replace("java-quarkus", profile));
            assertThat(Files.readString(service.resolve("durable.sql"))).isEqualTo(sql);
            assertThat(Files.readString(service.resolve("openapi.json"))).isEqualTo(api);
        }
        var original = contract(orders);
        assertThat(original).isEqualTo("e3057fcf596554909bd6b9433a3d6296f16fa8e5405aef7978e4fe88fd8b327f");
        int i = 0;
        for (var changed : List.of(source.replace("name: sku,", "name: product,"),
                source.replace("Require positive", "Check positive"),
                source.replace("customerId, basicType: true, type: string, referenceAggregateId: customer", "customerId, basicType: true, type: string"))) {
            assertThat(contract(generate(temp.resolve("change-" + i++), changed))).isNotEqualTo(original);
        }
    }

    @Test
    void rejectAmbiguityBeforeRendering(@TempDir Path temp) throws Exception {
        var source = Files.readString(SPECS.resolve("model-driven-store.yaml"));
        int i = 0;
        for (var changed : List.of(
                source.replace("line-id, name: id", "line-id, name: code"),
                source.replace("parentAggregateId: order", "parentAggregateId: customer"),
                source.replace("collection: true", "collection: false"),
                source.replace("name: sku,", "name: sku, piiClassification: PII,"),
                source.replace("name: sku,", "name: sku, referenceAggregateId: customer,"),
                source.replace("referenceAggregateId: customer", "referenceAggregateId: order"),
                source.replace("id: line-total", "id: bad.rule"),
                source.replace("custom: true", "custom: true, expression: quantity"),
                source.replace("type: RECORD", "type: ENUM"),
                source.replace("name: city,", "name: IsValid,"))) {
            var root = temp.resolve("reject-" + i++);
            assertThat(changed).isNotEqualTo(source);
            assertThatThrownBy(() -> generate(root, changed)).isInstanceOf(IllegalArgumentException.class);
            assertThat(root.resolve("out/orders")).doesNotExist();
        }
    }

    @Test
    void deepPathsAndFingerprint(@TempDir Path temp) throws Exception {
        var source = Files.readString(SPECS.resolveSibling("deep/model-driven-store.yaml"));
        var orders = generate(temp.resolve("deep"), source);
        var schema = new com.fasterxml.jackson.databind.ObjectMapper().readTree(Files.readString(orders.resolve("openapi.json")))
                .at("/paths/~1v1~1orders/post/requestBody/content/application~1json/schema");
        var lots = schema.at("/properties/lines/items/properties/allocations/items/properties/parcel/properties/lots");
        assertThat(lots.at("/x-modux-key").asText()).isEqualTo("id");
        assertThat(lots.at("/items/properties/id/maxLength").asInt()).isEqualTo(256);
        var region = lots.at("/items/properties/origin/properties/region");
        assertThat(region.at("/properties/code/not/pattern").asText()).isEqualTo("\\u0000");
        assertThat(region.at("/properties/insular/type").asText()).isEqualTo("boolean");
        var original = contract(orders);
        assertThat(original).hasSize(64);
        assertThat(contract(generate(temp.resolve("changed"), source.replace("name: insular,", "name: coastal,"))))
                .isNotEqualTo(original);

        // A record type may reappear on a sibling path, without creating a cycle.
        var repeated = source.replace("  - {id: region-field,",
                "  - {id: delivery, name: delivery, basicType: false, valueObjectId: region}\n  - {id: region-field,");
        assertThat(contract(generate(temp.resolve("reused"), repeated))).isNotEqualTo(original);
    }

    @Test
    void rejectCyclesUnboundedExpansionAndInvalidNestedFields(@TempDir Path temp) throws Exception {
        var source = Files.readString(SPECS.resolveSibling("deep/model-driven-store.yaml"));
        var tooDeep = source
                .replace("valueObjects:\n", """
                        valueObjects:
                        - {id: zone, name: Zone, type: RECORD, modelId: zone-model}
                        """)
                .replace("  - {id: region-code,", """
                          - {id: zone-field, name: zone, basicType: false, valueObjectId: zone}
                        - id: zone-model
                          name: ZoneDetails
                          fields:
                          - {id: region-code,""");
        var repeated = new StringBuilder();
        for (int i = 0; i < 90; i++) repeated.append(
                "  - {id: copy-" + i + ", name: copy" + i + ", basicType: false, valueObjectId: region}\n");
        var tooWide = source.replace("  - {id: region-field,", repeated + "  - {id: region-field,");
        int i = 0;
        for (var entry : java.util.Map.of(
                source.replace("valueObjectId: region}", "valueObjectId: origin}"), "recursive aggregate model",
                tooDeep, "exceeds 6 levels",
                tooWide, "expanded nested fields",
                source.replace("lot-id, name: id,", "lot-id, name: sequence,"), "child collection requires a string id",
                source.replace("name: region,", "name: region, piiClassification: PII,"), "classified nested fields",
                source.replace("name: code,", "name: code, referenceAggregateId: order,"), "references are supported only on root fields"
        ).entrySet()) {
            var root = temp.resolve("reject-" + i++);
            assertThatThrownBy(() -> generate(root, entry.getKey())).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining(entry.getValue());
            assertThat(root.resolve("out/orders")).doesNotExist();
        }
    }
}
