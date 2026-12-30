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
class PortableInvariantTest {
    private static final Path SPECS = Path.of("../sample/portable/durable");

    static {
        System.setProperty("modux.model-file", Path.of("src/test/resources/examples/hello-mapping-store.yaml").toAbsolutePath().toString());
    }

    @Autowired GenerateCodeUseCase generator;
    @Autowired CommonFileRepository store;

    private String withRule(String source, String condition) {
        return source.replace("optimisticLockingEnabled: true}", "optimisticLockingEnabled: true, invariants: "
                + "[{id: positive, name: Positive, conditions: [{id: rule, " + condition + "}]}]}");
    }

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
    void fingerprintUsesOnlyTheCompiledComparisons(@TempDir Path temp) throws Exception {
        for (var file : List.of("model-driven-store.yaml", "tenant-store.yaml")) {
            var root = temp.resolve(file + "-test");
            var source = Files.readString(SPECS.resolve(file));
            var plain = generate(root.resolve("plain"), source);
            var baseline = contract(plain);
            assertThat(baseline).matches("[a-f0-9]{64}");
            assertThat(Files.readString(plain.resolve("openapi.json"))).doesNotContain("invariants");
            var narrow = generate(root.resolve("narrow"), withRule(source,
                    "expression: 'quantity > 0 and quantity != 7', errorMessage: 'Only for the operator'"));
            assertThat(contract(narrow)).isNotEqualTo(baseline);
            var equivalent = generate(root.resolve("equivalent"), withRule(source,
                    "expression: 'quantity <> 7 && quantity>0'"));
            assertThat(contract(equivalent)).isEqualTo(contract(narrow));
            var changed = generate(root.resolve("changed"), withRule(source, "expression: 'quantity >= 0'"));
            assertThat(contract(changed)).isNotEqualTo(contract(narrow));
            assertThat(Files.readString(narrow.resolve("durable.sql")))
                    .contains("(body ->> 'quantity')::integer > 0", "(body ->> 'quantity')::integer <> 7")
                    .doesNotContain("quantity > 0 and quantity", "Only for the operator")
                    .isEqualTo(Files.readString(equivalent.resolve("durable.sql")));
        }
    }

    @Test
    void rejectUnsupportedRulesBeforeWriting(@TempDir Path temp) throws Exception {
        var source = Files.readString(SPECS.resolve("model-driven-store.yaml"));
        var index = 0;
        for (var condition : List.of(
                "custom: true, expression: 'quantity > 0'", "expression: ''", "expression: 'unknown >= 5'",
                "expression: 'quantity < label'", "expression: 'quantity = 01'", "expression: 'quantity < 2147483648'",
                "expression: 'quantity < -2147483649'", "expression: 'quantity > 0 OR quantity < 3'",
                "expression: 'quantity > 1.5'", "expression: 'quantity > 0; extra'", "expression: 'quantity > 0 and'",
                "expression: 'quantity > 0" + " and quantity > 0".repeat(64) + "'")) {
            var root = temp.resolve("reject-" + index++);
            assertThatThrownBy(() -> generate(root, withRule(source, condition))).as(condition)
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("unsupported aggregate invariant");
            assertThat(root.resolve("out/orders")).doesNotExist();
        }
    }
}
