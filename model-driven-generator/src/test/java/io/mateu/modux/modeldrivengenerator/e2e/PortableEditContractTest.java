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
class PortableEditContractTest {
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


    private com.fasterxml.jackson.databind.JsonNode path(Path dir, String source) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(Files.readString(generate(dir, source).resolve("openapi.json")))
                .at("/paths/~1v1~1orders");
    }

    @Test
    void editContractRequiresExplicitOptIn(@TempDir Path temp) throws Exception {
        var source = Files.readString(SPECS.resolve("model-driven-store.yaml"));
        var original = path(temp.resolve("post"), source);
        assertThat(original.has("patch")).isFalse();
        var edit = source.replace("name: PlaceOrder", "name: PlaceOrder\n  childEdits: true");
        var enabled = path(temp.resolve("patch"), edit);
        assertThat(enabled.at("/post/x-modux-durable/contract")).isNotEqualTo(original.at("/post/x-modux-durable/contract"));
        assertThat(enabled.at("/patch/responses")).isEqualTo(enabled.at("/post/responses"));
        assertThat(enabled.at("/patch/security")).isEqualTo(enabled.at("/post/security"));
        var fields = enabled.at("/patch/requestBody/content/application~1json/schema/properties");
        assertThat(fields.at("/edits/items/oneOf").size()).isEqualTo(3);
        assertThat(fields.at("/edits/items/oneOf/0/properties/path/prefixItems/0/const").asText()).isEqualTo("lines");
        assertThat(fields.at("/edits/items/oneOf/0/properties/values/required").size()).isEqualTo(2);
        assertThat(fields.at("/edits/items/oneOf/1/properties/values/properties").has("id")).isFalse();
        assertThat(fields.at("/edits/items/oneOf/2/properties").has("values")).isFalse();
        assertThat(fields.at("/changes/properties").has("quantity")).isTrue();
        assertThat(fields.at("/changes/properties").has("shipping")).isFalse();
        assertThat(fields.at("/changes/properties").has("id")).isFalse();
        for (String profile : List.of("java-micronaut", "rust-axum", "python-fastapi", "typescript-fastify", "csharp-aspnetcore")) {
            assertThat(path(temp.resolve(profile), edit.replace("java-quarkus", profile))).isEqualTo(enabled);
        }
    }

    @Test
    void protectPatchWithThePostScopeAndTenant(@TempDir Path temp) throws Exception {
        var protectedSource = Files.readString(SPECS.resolve("model-driven-store.yaml"))
                .replace("name: PlaceOrder", "name: PlaceOrder\n  childEdits: true")
                .replace("publicAccess: true", "publicAccess: false\n  allowedScopes: ['modux-access:sales:orders.place:tenant']");
        for (String id : List.of("order-id", "cust-order-id")) {
            var key = "  - {id: " + id + ", name: id,";
            protectedSource = protectedSource.replace(key, "  - {id: " + id
                    + "-tenant, name: tenant, basicType: true, type: string, validations: [{id: required-"
                    + id + "-tenant, type: NotBlank}]}\n" + key);
        }
        var source = protectedSource;
        assertThatThrownBy(() -> path(temp.resolve("unauthorized"), source))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("DATABASE_PER_TENANT");
        var api = path(temp.resolve("isolated"), source.replace("tenancyStrategy: NONE", "tenancyStrategy: DATABASE_PER_TENANT"));
        assertThat(api.at("/patch/security/0").has("gateway")).isTrue();
        assertThat(api.at("/patch/x-modux-access/scopeField").asText()).isEqualTo("tenant");
        assertThat(api.at("/patch/requestBody/content/application~1json/schema/required").toString()).contains("tenant");
        assertThat(api.at("/patch/responses").has("403")).isTrue();
    }

    @Test
    void rejectOptInWithoutChildCollections(@TempDir Path temp) throws Exception {
        var flat = Files.readString(SPECS.getParent().resolve("durable/model-driven-store.yaml"));
        assertThatThrownBy(() -> generate(temp, flat.replace("name: PlaceOrder", "name: PlaceOrder\n  childEdits: true")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("childEdits");
        assertThat(temp.resolve("out/orders")).doesNotExist();
    }
}
