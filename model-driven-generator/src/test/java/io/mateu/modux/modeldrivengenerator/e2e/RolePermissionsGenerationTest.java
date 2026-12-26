package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An aggregated event that starts a workflow, whose step runs a use case per line — and who may run
 * what: drawn from the role to the use case, or named in the use case, it is the same permission.
 */
@SpringBootTest
class RolePermissionsGenerationTest {

    static final Path MODEL = Path.of("src/test/resources/stores/aggregated-orders.yaml").toAbsolutePath();

    static {
        System.setProperty("modux.model-file", MODEL.toString());
    }

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    @Autowired
    io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService lint;

    @Test
    void who_may_run_a_use_case_is_said_from_either_side(@TempDir Path out) throws Exception {
        generate(out);

        assertThat(file(out, "CancelarPedidoUseCase.java")).as("drawn from the role").contains("hasAnyRole('Jefe de ventas')");
        assertThat(file(out, "PrepararLineaUseCase.java")).as("and it also runs in a workflow").contains("hasAnyRole('Jefe de ventas', 'SYSTEM')");
        assertThat(file(out, "AnotarUseCase.java")).as("a role named by its id is its name").contains("hasAnyRole('Jefe de ventas')");
        assertThat(file(out, "AbiertoUseCase.java")).as("nobody named").doesNotContain("PreAuthorize(");
        assertThat(repository.findById("uc-cancelar", UseCaseEntity.class).orElseThrow().allowedRoles()).as("the model is left as it was").isNullOrEmpty();
    }

    @Test
    void the_local_users_have_the_role_the_use_cases_ask_for_and_the_system_is_not_one(@TempDir Path out) throws Exception {
        generate(out);

        assertThat(file(out, "pedidos-app", "SecurityConfig.java"))
                // the local users' passwords are the machine's (ScaffoldUsers), never their names
                .contains("ScaffoldUsers.add(users, env, \"jefedeventas\", \"JEFE_DE_VENTAS\", \"Jefe de ventas\")")
                .contains(".withUsername(\"system\")", ".password(\"{noop}\" + systemPassword)")
                .doesNotContain("{noop}system\"")
                .doesNotContain("ScaffoldUsers.add(users, env, \"system\"");
    }

    @Test
    void an_aggregated_event_starts_a_workflow_and_each_line_brings_its_fields(@TempDir Path out) throws Exception {
        generate(out);

        assertThat(Files.readString(out.resolve("procesos/workflows/PrepararPedido.workflow.json")))
                .contains("\"articulo\" : \"${linea.articulo}\"", "\"unidades\" : \"${linea.unidades}\"", "\"cliente\" : \"${cliente}\"");
        assertThat(Files.readString(out.resolve("procesos/config/application.yaml"))).contains("topic: pedidos.confirmado.v1");
        assertThat(file(out, "PedidoConfirmadoKafkaPublisher.java")).as("a list is sent as a list").contains("said(event)", "List.of(\"lineas\")");
    }

    @Test
    void a_field_that_is_another_model_or_a_value_object_has_a_type_that_exists(@TempDir Path out) throws Exception {
        generate(out);

        assertThat(file(out, "preparacion", "Preparacion.java")).contains("String direccion;", "BigDecimal peso;").doesNotContain("vo.Direccion", "vo.Peso");
    }

    @Test
    void a_workflow_lives_where_the_event_that_starts_it_is_published(@TempDir Path dir) throws Exception {
        var text = Files.readString(MODEL).replace("targetUseCaseId: \"uc-preparar\", ", "");
        assertThat(homeless(dir, text)).isZero();
        assertThat(homeless(dir, text.replace("triggerEvent: \"PedidoConfirmado\"", "triggerEvent: \"OtraCosa\""))).isEqualTo(1);
    }

    @Test
    void a_screen_only_lists_a_query_to_the_roles_drawn_to_it(@TempDir Path out, @TempDir Path dir) throws Exception {
        var ventas = Files.readString(Path.of("../sample/patterns/cqrs/model-driven-store.yaml"))
                + """

                uiAdapters:
                - {id: "app-ventas", name: "Ventas", serviceId: "svc-read", title: "Ventas", menuItems: [{id: "mi", label: "Pedidos", queryServiceId: "qs-pedidos", queryOperationId: "qop-listarPedidos"}]}
                """;
        var roles = "roles:\n- {id: \"role-jefe\", name: \"Jefe de ventas\", allowedQueryServiceIds: [\"%s\"]}\n";
        var listing = "PedidosViewListing.java";

        generate(dir, ventas, "cqrs", out.resolve("open"));
        assertThat(file(out.resolve("open"), listing)).doesNotContain("Forbidden");

        generate(dir, ventas + roles.formatted("qs-pedidos"), "cqrs", out.resolve("guarded"));
        assertThat(file(out.resolve("guarded"), listing)).contains("application.Forbidden.unless(\"Jefe de ventas\");");
        assertThat(home(out.resolve("guarded"))).containsSubsequence("EyesOnly(roles = {\"Jefe de ventas\"})", "PedidosViewListing ");

        var tariffs = Files.readString(Path.of("src/test/resources/stores/money.yaml")) + """

                queryServices:
                - {id: "qs-tariffs", name: "Tariffs", boundedContextId: "%s", operations: [{id: "q-list", name: "list", outputModelId: "%s", cardinality: "List"}]}
                """.formatted("bc-fleet", "model-tariff") + roles.formatted("qs-tariffs");
        generate(dir, tariffs, "rental", out.resolve("crud"));
        assertThat(file(out.resolve("crud"), "TariffCrudAdapter.java").split("Forbidden.unless", -1)).as("the list, a row and its form").hasSize(4);
        assertThat(home(out.resolve("crud"))).containsSubsequence("EyesOnly(roles = {\"Jefe de ventas\"})", "TariffCrudOrchestrator ");
    }

    @Test
    void an_aggregates_own_crud_query_guards_its_screens_whatever_its_operations_return(@TempDir Path out, @TempDir Path dir) throws Exception {
        // like the scaffolded qs-crud-<aggregate>: a «list» operation that does not name the aggregate's model
        var tariffs = Files.readString(Path.of("src/test/resources/stores/money.yaml")) + """

                queryServices:
                - {id: "qs-crud-agg-tariff", name: "TariffQueries", boundedContextId: "bc-fleet", operations: [{id: "q-list", name: "list", cardinality: "Page"}]}
                roles:
                - {id: "role-jefe", name: "Jefe de ventas", allowedQueryServiceIds: ["qs-crud-agg-tariff"]}
                """;
        generate(dir, tariffs, "rental", out);
        assertThat(file(out, "TariffCrudAdapter.java").split("Forbidden.unless\\(\"Jefe de ventas\"\\)", -1)).as("the list, a row and its form").hasSize(4);
        assertThat(home(out)).containsSubsequence("EyesOnly(roles = {\"Jefe de ventas\"})", "TariffCrudOrchestrator ");
    }

    @Test
    void a_grant_of_the_aggregates_crud_query_counts_even_when_the_model_does_not_spell_it_out(@TempDir Path out, @TempDir Path dir) throws Exception {
        var tariffs = Files.readString(Path.of("src/test/resources/stores/money.yaml")) + """

                roles:
                - {id: "role-jefe", name: "Jefe de ventas", allowedQueryServiceIds: ["qs-crud-agg-tariff"]}
                """;
        generate(dir, tariffs, "rental", out);
        assertThat(file(out, "TariffCrudAdapter.java").split("Forbidden.unless\\(\"Jefe de ventas\"\\)", -1)).as("the list, a row and its form").hasSize(4);
        // (validate refuses such a model anyway: the grant names a query that does not exist)
        assertThat(findings(dir, tariffs)).anySatisfy(f -> {
            assertThat(f.severity().name()).isEqualTo("ERROR");
            assertThat(f.message()).contains("qs-crud-agg-tariff");
        });
    }

    @Test
    void the_history_of_an_event_sourced_aggregate_asks_for_the_roles_of_its_rows(@TempDir Path out, @TempDir Path dir) throws Exception {
        var store = Path.of("src/test/resources/examples/entradas");
        try (var files = Files.walk(store)) {
            for (var f : files.toList()) {
                var target = dir.resolve(store.relativize(f).toString());
                if (Files.isDirectory(f)) Files.createDirectories(target); else Files.copy(f, target);
            }
        }
        // DIRECCION may read Compra's own CRUD query (no outputModelId either): nobody else sees its rows
        Files.writeString(dir.resolve("roles/role-direccion.yaml"),
                Files.readString(dir.resolve("roles/role-direccion.yaml")) + "allowedQueryServiceIds:\n- \"qs-crud-compra\"\n");
        try {
            repository.loadFrom(dir.toString());
            generateCodeUseCase.handle(new GenerateCodeCommand("entradas", out.toString(), null, false));
        } finally {
            repository.loadFrom(MODEL.toString());
        }
        assertThat(file(out, "CompraHistoryListing.java")).contains("application.Forbidden.unless(\"DIRECCION\");");
        assertThat(file(out, "CompraCrudAdapter.java")).contains("application.Forbidden.unless(\"DIRECCION\");");
        var home = file(out, "ventas-app", "Home.java");
        assertThat(home).containsSubsequence("EyesOnly(roles = {\"DIRECCION\"})", "CompraHistoryListing ");
    }

    @Test
    void a_drawn_page_reads_a_restricted_query_only_for_its_roles_and_says_who_may_open_it(@TempDir Path out, @TempDir Path dir) throws Exception {
        // the example draws a Pedidos page with a listing of qs-pedidos (generate-samples compiles it)
        var ventas = Files.readString(Path.of("../sample/patterns/cqrs/model-driven-store.yaml")) + """

                roles:
                - {id: "role-jefe", name: "Jefe de ventas", allowedQueryServiceIds: ["qs-pedidos"]}
                """;
        generate(dir, ventas, "cqrs", out);
        var page = file(out, "PedidosPagePage.java");
        // the read itself refuses whoever may not read the query; the class says who may open it
        assertThat(page).containsSubsequence("application.Forbidden.unless(\"Jefe de ventas\");", "queryService.listarPedidos(null)");
        assertThat(page).containsSubsequence("EyesOnly(roles = {\"Jefe de ventas\"})", "public class PedidosPagePage");
        // written against the listing API of the Mateu the app runs on
        assertThat(page).contains("implements io.mateu.uidl.interfaces.Listing<", "search(SearchRequest request, HttpRequest httpRequest)")
                .doesNotContain("ListingBackend");
        // and only in the menu of whoever may read it
        try (var files = Files.walk(out)) {
            var home = Files.readString(files.filter(f -> f.toString().endsWith("/infra/in/ui/Home.java")).findFirst().orElseThrow());
            assertThat(home.replaceAll("\\s+", " ")).contains("@Menu @io.mateu.uidl.annotations.EyesOnly(roles = {\"Jefe de ventas\"}) PedidosPagePage ");
        }
    }

    @Test
    void every_screen_class_of_restricted_rows_names_their_roles(@TempDir Path out, @TempDir Path dir) throws Exception {
        var tariffs = Files.readString(Path.of("src/test/resources/stores/money.yaml")) + """

                queryServices:
                - {id: "qs-tariffs", name: "Tariffs", boundedContextId: "bc-fleet", operations: [{id: "q-list", name: "list", outputModelId: "model-tariff", cardinality: "List"}]}
                roles:
                - {id: "role-jefe", name: "Jefe de ventas", allowedQueryServiceIds: ["qs-tariffs"]}
                """;
        generate(dir, tariffs, "rental", out);
        for (var cls : java.util.List.of("TariffCrudOrchestrator", "TariffViewModel", "TariffRow")) {
            assertThat(file(out, cls + ".java")).as(cls).containsSubsequence("EyesOnly(roles = {\"Jefe de ventas\"})", cls);
        }
        // the choices and labels of a field naming a tariff elsewhere: nothing for whoever may not read them
        assertThat(file(out, "TariffIdOptionsSupplier.java").replaceAll("\\s+", " ")).containsSubsequence(
                "if (!", "RowNames.mayRead(\"Jefe de ventas\")", "List.of()", "queryService.findAll(");
        assertThat(file(out, "TariffIdLabelSupplier.java").replaceAll("\\s+", " ")).containsSubsequence(
                "RowNames.nameOf(", "queryService::getLabel, \"Jefe de ventas\")");
    }

    @Test
    void validate_refuses_a_read_restriction_it_cannot_enforce_and_points_out_open_reads(@TempDir Path dir) throws Exception {
        var base = Files.readString(Path.of("src/test/resources/stores/money.yaml"));
        // a restricted query that does not say which rows it answers with: the screens could not follow it
        var untied = base + """

                queryServices:
                - {id: "qs-tariff-list", name: "TariffList", boundedContextId: "bc-fleet", operations: [{id: "q-list", name: "list", cardinality: "Page"}]}
                - {id: "qs-other", name: "Other", boundedContextId: "bc-fleet", operations: [{id: "q-o", name: "other", outputModelId: "model-tariff", cardinality: "List"}]}
                roles:
                - {id: "role-jefe", name: "Jefe de ventas", allowedQueryServiceIds: ["qs-tariff-list"]}
                """;
        var findings = findings(dir, untied);
        assertThat(findings).anySatisfy(f -> {
            assertThat(f.ruleId()).isEqualTo("restricted-query-rows");
            assertThat(f.severity()).isEqualTo(io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity.ERROR);
            assertThat(f.elementId()).isEqualTo("qs-tariff-list");
        });
        // some queries restricted, another open: any signed-in user reads the open one
        assertThat(findings).anySatisfy(f -> {
            assertThat(f.ruleId()).isEqualTo("unrestricted-query");
            assertThat(f.elementId()).isEqualTo("qs-other");
        });
        // the aggregate's own CRUD query is tied to its rows whatever its operations return: no error
        var crud = untied.replace("qs-tariff-list", "qs-crud-agg-tariff");
        assertThat(findings(dir, crud)).noneSatisfy(f -> assertThat(f.ruleId()).isEqualTo("restricted-query-rows"));
        // nothing restricted: nothing to point out
        assertThat(findings(dir, base)).noneSatisfy(f -> assertThat(f.ruleId()).isIn("restricted-query-rows", "unrestricted-query"));
    }

    private java.util.List<io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding> findings(Path dir, String text) throws Exception {
        repository.loadFrom(Files.writeString(dir.resolve("model.yaml"), text).toString());
        try {
            return lint.lint();
        } finally {
            repository.loadFrom(MODEL.toString());
        }
    }

    @Test
    void a_list_that_refers_to_restricted_rows_names_them_only_for_their_roles(@TempDir Path out, @TempDir Path dir) throws Exception {
        for (var access : java.util.List.of("JPA", "JDBC")) {
            var model = Files.readString(Path.of("src/test/resources/stores/money.yaml"))
                    .replace("aggregateIds: [\"agg-tariff\"]", "aggregateIds: [\"agg-tariff\", \"agg-booking\"]")
                    .replace("- {id: \"agg-tariff\", name: \"Tariff\", modelId: \"model-tariff\"}",
                            "- {id: \"agg-tariff\", name: \"Tariff\", modelId: \"model-tariff\"}\n"
                                    + "- {id: \"agg-booking\", name: \"Booking\", modelId: \"model-booking\", dataAccess: \"" + access + "\"}")
                    .replace("models:\n", "models:\n- id: \"model-booking\"\n  name: \"Booking\"\n  fields:\n"
                            + "  - {id: \"f-b-tariff\", name: \"tariff\", basicType: true, type: \"integer\", referenceAggregateId: \"agg-tariff\"}\n")
                    + """

                    queryServices:
                    - {id: "qs-tariffs", name: "Tariffs", boundedContextId: "bc-fleet", operations: [{id: "q-list", name: "list", outputModelId: "model-tariff", cardinality: "List"}]}
                    roles:
                    - {id: "role-jefe", name: "Jefe de ventas", allowedQueryServiceIds: ["qs-tariffs"]}
                    """;
            var target = out.resolve(access);
            generate(dir, model, "rental", target);
            var queries = file(target, "BookingDBQueryService.java").replaceAll("\\s+", " ");
            // the booking's list shows the tariff's name only to whoever may read tariffs: the id to anyone else
            assertThat(queries).as(access).containsPattern("label\\(tariffLabels, [^;]*, \"Jefe de ventas\"\\)")
                    .contains("RowNames.nameOf(");
            assertThat(file(target, "RowNames.java")).contains("Forbidden.allows(roles)");
        }
    }

    private void generate(Path dir, String model, String project, Path out) throws Exception {
        try {
            repository.loadFrom(Files.writeString(dir.resolve("model.yaml"), model).toString());
            generateCodeUseCase.handle(new GenerateCodeCommand(project, out.toString(), null, false));
        } finally {
            repository.loadFrom(MODEL.toString());
        }
    }

    @Test
    void an_actor_who_does_not_sign_in_brings_no_login(@TempDir Path out, @TempDir Path dir) throws Exception {
        var model = Files.readString(MODEL).replaceAll("(?m)^- \\{id: \"role-.*\\n", "")
                .replace("roles:\n", "roles:\n- {id: \"role-vecina\", name: \"Vecina\", anonymous: true, allowedUseCaseIds: [\"uc-abierto\"]}\n")
                .replace(", allowedRoles: [\"role-jefe\"]", "");
        generate(dir, model, "agregacion", out);

        assertThat(file(out, "SecurityConfig.java")).contains("No authorization declared in the model: every endpoint is public").doesNotContain("Vecina");
        assertThat(file(out, "AbiertoUseCase.java")).doesNotContain("PreAuthorize(");
        assertThat(findings(dir, model)).as("and it is still said out loud").anyMatch(f -> f.ruleId().equals("no-authorization-declared"))
                .noneMatch(f -> f.ruleId().equals("anonymous-actor-shut-out"));
    }

    @Test
    void what_only_who_does_not_sign_in_uses_is_public_and_what_a_role_keeps_stays_kept(@TempDir Path out, @TempDir Path dir) throws Exception {
        var model = Files.readString(MODEL).replace("roles:\n",
                "roles:\n- {id: \"role-vecina\", name: \"Vecina\", anonymous: true, allowedUseCaseIds: [\"uc-abierto\", \"uc-cancelar\"]}\n")
                .replace("name: \"Abierto\",", "name: \"Abierto\", exposedAsRest: true,").replace("name: \"CancelarPedido\",", "name: \"CancelarPedido\", exposedAsRest: true,");
        generate(dir, model, "agregacion", out);

        assertThat(file(out, "CancelarPedidoUseCase.java")).contains("hasAnyRole('Jefe de ventas')").doesNotContain("Vecina");
        assertThat(file(out, "pedidos-app", "SecurityConfig.java").replaceAll("\\s+", "")).contains("\"/v1/abierto\").permitAll()").doesNotContain("\"/v1/cancelarpedido\").permitAll()");
        assertThat(findings(dir, model)).anySatisfy(f -> {
            assertThat(f.ruleId()).isEqualTo("anonymous-actor-shut-out");
            assertThat(f.message()).contains("Vecina", "CancelarPedido").doesNotContain("Abierto");
        });
    }

    private static String home(Path out) throws Exception {
        try (var files = Files.walk(out)) {
            for (var f : files.filter(f -> f.toString().endsWith("Home.java") && !f.toString().contains("idp-catalog")).toList()) {
                var text = Files.readString(f);
                if (text.contains("@Menu")) return text;
            }
        }
        throw new AssertionError("no home with a menu");
    }

    private long homeless(Path dir, String text) throws Exception {
        repository.loadFrom(Files.writeString(dir.resolve("model.yaml"), text).toString());
        try {
            return lint.lint().stream().filter(f -> "workflow-home".equals(f.ruleId())).count();
        } finally {
            repository.loadFrom(MODEL.toString());
        }
    }

    private void generate(Path out) {
        repository.loadFrom(MODEL.toString());
        generateCodeUseCase.handle(new GenerateCodeCommand("agregacion", out.toString(), null, false));
    }

    private static String file(Path out, String name) throws Exception {
        return file(out, "", name);
    }

    private static String file(Path out, String within, String name) throws Exception {
        try (var files = Files.walk(out)) {
            // role names are written as escaped Java string literals ('Jefe de ventas' as \'Jefe de ventas\')
            return Files.readString(files.filter(f -> f.endsWith(name) && f.toString().contains(within) && !f.toString().contains("idp-catalog"))
                    .findFirst().orElseThrow()).replace("\\'", "'");
        }
    }
}
