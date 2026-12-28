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
        // the token says who with an id: the name to show travels apart
        assertThat(file(out, "SpringSecurityCurrentUser.java")).contains("String displayName()", "getClaimAsString(\"name\")");
        // the services trust the gateway, never the provider
        assertThat(Files.readString(out.resolve("orders/orders-app/src/main/java/com/example/shop/infra/in/security/SecurityConfig.java")))
                .contains("InternalTokenDecoder.of(", "https://shop.example/gateway").doesNotContain("realm_access", "18643");
        assertThat(new ObjectMapper().readTree(out.resolve("permissions.json").toFile()).at("/orders/bits/2").asText()).isEqualTo("orders.cancel");
    }

    @Test
    void a_field_with_a_permission_of_its_own_is_empty_for_anyone_else_where_the_row_is(@TempDir Path out, @TempDir Path dir) throws Exception {
        var model = copy(dir);
        var order = model.resolve("aggregates/order.yaml");
        Files.writeString(order, Files.readString(order) + "  fieldPermissions: [{fieldId: order-margin, permissionId: perm-orders-cancel}]\n");
        var fields = model.resolve("models/model-order.yaml");
        Files.writeString(fields, Files.readString(fields) + "  - {id: order-margin, name: margin, basicType: true, type: money, readOnly: true}\n");
        generate(model, "shop", out);

        var rows = file(out, "OrderDBQueryService.java");
        // the listing (and the REST API, which reads it) and the record: both ask, and with the scope of the row
        assertThat(rows.split("sees\\(\"orders:orders.cancel\", rs.getString\\(\"modux_row_scope\"\\)\\) \\?", -1)).hasSize(3);
        assertThat(rows.split("col_store AS modux_row_scope", -1)).hasSize(3);
        assertThat(rows).contains("\"store:\" + scope");
        assertThat(file(out, "OrderRow.java")).contains("EyesOnly(permissions = {\"orders:orders.cancel\"})");
        assertThat(file(out, "OrderViewModel.java")).contains("EyesOnly(permissions = {\"orders:orders.cancel\"})");
    }

    @Test
    void deleting_has_the_name_of_the_domain_and_shows_first_what_changes(@TempDir Path out, @TempDir Path dir) throws Exception {
        var model = copy(dir);
        withPreview(model, "string");
        generate(model, "shop", out);

        var screen = file(out, "OrderCrudOrchestrator.java");
        // the button asks, the dialog says what the use case answered, and only then it is deleted
        assertThat(screen).contains("askToDelete(", "WithdrawalPreviewCommand(row.id())", "answer.details()", ".header(\"Withdraw this order?\")", ".confirmText(\"Withdraw\")",
                ".confirmActionId(\"action-on-row-deleteConfirmed\")");
        // Mateu runs only what is declared as an action, and what deletes asks for the permission by itself
        assertThat(screen).contains("@io.mateu.uidl.annotations.EyesOnly(permissions = {\"orders:orders.cancel\"}) @io.mateu.uidl.annotations.Action public io.mateu.uidl.data.Message deleteConfirmed(");
        assertThat(screen).contains("boolean canDelete() { return false; }");
        // the row action that asks first
        assertThat(screen).contains("confirm = \"Cancel this order?\"");
        // a migration of the model runs in a database that already has the project's own
        assertThat(Files.readString(out.resolve("orders/orders-app/src/main/resources/application.yaml"))).contains("out-of-order: true");
    }

    @Test
    void a_preview_that_does_not_take_the_id_of_a_row_is_told_before_generating(@TempDir Path dir) throws Exception {
        var model = copy(dir);
        withPreview(model, "integer");
        try {
            repository.loadFrom(model.toString());
            assertThat(io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.DeletionRules.check(repository.allElements()))
                    .singleElement().satisfies(f -> assertThat(f.message()).contains("the id of the row"));
        } finally {
            repository.loadFrom(WITHOUT.toString());
        }
    }

    private static void withPreview(Path model, String idType) throws Exception {
        var order = model.resolve("aggregates/order.yaml");
        Files.writeString(order, Files.readString(order) + "  deletePermissionId: perm-orders-cancel\ndeletion: {title: Withdraw, confirm: 'Withdraw this order?', previewUseCaseId: uc-preview}\n");
        var cancel = model.resolve("useCases/uc-cancel-order.yaml");
        Files.writeString(cancel, Files.readString(cancel) + "confirm: Cancel this order?\n");
        Files.writeString(model.resolve("models/m-in.yaml"), "id: m-in\nname: WithdrawalPreviewIn\nfields:\n  - {id: f-in, name: id, basicType: true, type: " + idType + "}\n");
        Files.writeString(model.resolve("models/m-out.yaml"), "id: m-out\nname: WithdrawalPreviewOut\nfields:\n  - {id: f-out, name: details, basicType: true, type: string}\n");
        Files.writeString(model.resolve("useCases/uc-preview.yaml"),
                "id: uc-preview\nname: WithdrawalPreview\ninputModelId: m-in\noutputModelId: m-out\npermissionId: perm-orders-view\nsteps:\n  - {id: step-tell, name: tell, type: Custom}\n");
        var context = model.resolve("boundedContexts/bc-orders.yaml");
        Files.writeString(context, Files.readString(context).replace("uc-cancel-order]", "uc-cancel-order, uc-preview]"));
    }

    @Test
    void a_step_written_by_hand_is_allowed_by_scope_when_it_says_which_rows_it_changes(@TempDir Path out, @TempDir Path dir) throws Exception {
        var model = copy(dir);
        Files.writeString(model.resolve("useCases/uc-receive.yaml"), """
                id: uc-receive
                name: ReceiveOrder
                permissionId: perm-orders-place
                exposedAsRest: true
                steps:
                  - {id: s-receive, name: receive, type: Custom, changesAggregateIds: [%1$s], readsIds: [%1$s]}
                """.formatted("order"));
        Files.writeString(model.resolve("useCases/uc-recount.yaml"),
                "id: uc-recount\nname: RecountOrders\npermissionId: perm-orders-place\nexposedAsRest: true\nsteps:\n  - {id: s-recount, name: recount, type: Custom}\n");
        var context = model.resolve("boundedContexts/bc-orders.yaml");
        Files.writeString(context, Files.readString(context).replace("uc-cancel-order]", "uc-cancel-order, uc-receive, uc-recount]"));

        generate(model, "shop", out);

        assertThat(file(out, "ReceiveOrderUseCase.java")).contains(".RequiresPermission( value = {\"orders:orders.place\"}, scoped = true)");
        // nothing says which rows this one works with: only who may do it everywhere
        assertThat(file(out, "RecountOrdersUseCase.java")).contains("orders:orders.place").doesNotContain("scoped = true");
    }

    @Test
    void every_deployment_says_where_the_gateways_keys_are(@TempDir Path out, @TempDir Path dir) throws Exception {
        generate(copy(dir), "shop", out);
        // the gateway's variables stay together: a system with a catalogue got a file nobody could read
        var gateway = new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory()).readTree(out.resolve("docker-compose.yml").toFile()).at("/services/gateway");
        assertThat(gateway.at("/environment/IDP_CATALOG_URL").asText()).isEqualTo("http://idp-catalog:8099");
        assertThat(gateway.at("/extra_hosts/0").asText()).contains("host-gateway");
        assertThat(out.resolve("gateway/Dockerfile")).exists();

        var keys = "http://gateway:8088/.well-known/permissions/jwks.json";
        assertThat(Files.readString(out.resolve("orders/k8s/orders.yaml"))).contains("- name: MODUX_PERMISSIONS_JWKS\n              value: \"" + keys + "\"");
        assertThat(Files.readString(out.resolve("docker-compose.yml"))).contains("MODUX_PERMISSIONS_JWKS: " + keys);
    }

    @Test
    void the_realm_asks_for_a_second_factor_when_the_project_says_so(@TempDir Path out, @TempDir Path dir) throws Exception {
        var model = copy(dir);
        var project = model.resolve("projects/shop.yaml");
        Files.writeString(project, Files.readString(project).replace("accessServiceUrl: http://localhost:18642", "accessServiceId: svc-orders"));
        generate(model, "shop", out);
        var realm = new ObjectMapper().readTree(out.resolve("keycloak/access-realm.json").toFile());
        assertThat(realm.has("browserFlow")).isFalse();
        assertThat(realm.at("/defaultLocale").asText()).isEqualTo("${MODUX_ACCOUNTS_LOCALE:en}");

        Files.writeString(project, Files.readString(project) + "  secondFactor: true\n");
        generate(model, "shop", out);
        realm = new ObjectMapper().readTree(out.resolve("keycloak/access-realm.json").toFile());
        assertThat(realm.at("/browserFlow").asText()).isEqualTo(realm.at("/authenticationFlows/0/alias").asText());
        // a password never comes alone: neither step is optional
        var steps = realm.at("/authenticationFlows/1/authenticationExecutions");
        assertThat(steps.findValuesAsText("authenticator")).containsExactly("auth-username-password-form", "auth-otp-form");
        assertThat(steps.findValuesAsText("requirement")).containsOnly("REQUIRED");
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
        assertThat(file(out, "SpringSecurityCurrentUser.java")).doesNotContain("JwtAuthenticationToken");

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
