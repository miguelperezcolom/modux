package io.mateu.modux.modeldrivengenerator.e2e;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.util.FileSystemUtils;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Permissions of our own: what the services, the gateway and the deployment get, and that nobody else gets any of it. */
@SpringBootTest
class LocalPermissionsGenerationTest {

    static final Path SAMPLE = Path.of("../sample/access-orders/.modux").toAbsolutePath().normalize();
    static final Path WITHOUT = Path.of("../sample/patterns/cqrs/model-driven-store.yaml").toAbsolutePath().normalize();

    static {
        System.setProperty("modux.model-file", WITHOUT.toString());
    }

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    @Test
    void every_way_in_asks_for_its_permission_and_the_row_says_where(@TempDir Path out, @TempDir Path dir) throws Exception {
        generate(copy(dir), "shop", out);

        assertThat(file(out, "CancelOrderUseCase.java")).contains(".RequiresPermission( value = {\"orders:orders.cancel\"}, scoped = true)").doesNotContain("hasRole");
        assertThat(file(out, "CreateOrderUseCase.java")).contains("orders:orders.place");
        // nobody was given a permission to change or delete an order: nobody can
        assertThat(file(out, "UpdateOrderUseCase.java")).contains(".RequiresPermission(").doesNotContain("orders:orders.");
        assertThat(file(out, "OrderAPIController.java")).contains(".RequiresPermission(");
        assertThat(file(out, "RequestScopeContext.java")).contains("PREFIX = \"store:\"").doesNotContain("ROLE_");
        // and the screen does not offer what would be refused
        assertThat(file(out, "OrderCrudOrchestrator.java")).contains("boolean canCreate() { var who", "permissions.grants(who, \"orders:orders.place\")",
                "boolean canDelete() { return false;", "boolean canEdit() { return false; }");
        // the services trust the gateway, never the provider
        assertThat(Files.readString(out.resolve("orders/orders-app/src/main/java/com/example/shop/infra/in/security/SecurityConfig.java")))
                .contains("InternalTokenDecoder.of(", "https://shop.example/gateway").doesNotContain("realm_access", "18643");
        assertThat(new ObjectMapper().readTree(out.resolve("permissions.json").toFile()).at("/orders/bits/2").asText()).isEqualTo("orders.cancel");
    }

    @Test
    void every_deployment_says_where_the_gateways_keys_are(@TempDir Path out, @TempDir Path dir) throws Exception {
        generate(copy(dir), "shop", out);

        var keys = "http://gateway:8088/.well-known/permissions/jwks.json";
        assertThat(Files.readString(out.resolve("orders/k8s/orders.yaml"))).contains("- name: MODUX_PERMISSIONS_JWKS\n              value: \"" + keys + "\"");
        assertThat(Files.readString(out.resolve("docker-compose.yml"))).contains("MODUX_PERMISSIONS_JWKS: " + keys);
    }

    @Test
    void a_permission_that_goes_leaves_its_bit_empty_and_a_new_one_takes_the_next(@TempDir Path out, @TempDir Path dir) throws Exception {
        var model = copy(dir);
        var context = model.resolve("boundedContexts/bc-orders.yaml");
        Files.writeString(context, Files.readString(context).replace("name: orders.place,", "name: orders.take,"));
        generate(model, "shop", out);

        var catalog = new ObjectMapper().readTree(out.resolve("permissions.json").toFile()).get("orders");
        assertThat(catalog.get("v").asInt()).isEqualTo(2);
        assertThat(catalog.get("bits").toString()).isEqualTo("[\"orders.view\",null,\"orders.cancel\",\"orders.take\"]");
    }

    @Test
    void a_project_that_goes_by_the_providers_roles_gets_none_of_it(@TempDir Path out) throws Exception {
        generate(WITHOUT, "cqrs", out);

        assertThat(out.resolve("permissions.json")).doesNotExist();
        assertThat(out.resolve("publish-permissions.sh")).doesNotExist();
        try (var files = Files.walk(out)) {
            for (var f : files.filter(Files::isRegularFile).filter(f -> f.toString().matches(".*\\.(java|xml|ya?ml)")).toList())
                assertThat(Files.readString(f)).as(f.toString()).doesNotContain("modux-permissions", "RequiresPermission", "PermissionCheck", "MODUX_PERMISSIONS");
        }
    }

    /** Generating writes the lock next to the model: the sample's stays as it is. */
    private static Path copy(Path dir) throws Exception {
        FileSystemUtils.copyRecursively(SAMPLE, dir.resolve(".modux"));
        return dir.resolve(".modux");
    }

    private void generate(Path model, String project, Path out) {
        try {
            repository.loadFrom(model.toString());
            generateCodeUseCase.handle(new GenerateCodeCommand(project, out.toString(), null, false));
        } finally {
            repository.loadFrom(WITHOUT.toString());
        }
    }

    private static String file(Path out, String name) throws Exception {
        try (var files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.endsWith(name) && !f.toString().contains("idp-catalog")).findFirst().orElseThrow()).replaceAll("\\s+", " ");
        }
    }
}
