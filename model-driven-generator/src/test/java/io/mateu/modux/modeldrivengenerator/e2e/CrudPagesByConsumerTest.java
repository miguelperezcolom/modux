package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CRUD pages are the surface of a UI consumer: an aggregate gets them when an app has it in its
 * menu, a page is bound to it or a UI shell federates its service — and not otherwise. Generation
 * only (no compile/boot), runs in the normal suite.
 */
@SpringBootTest
class CrudPagesByConsumerTest {

    static final Path STORE = Path.of("src/test/resources/examples/ui-crud-store.yaml").toAbsolutePath();

    static {
        System.setProperty("modux.model-file", STORE.toString());
    }

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    private Path generate(String storeFile) throws Exception {
        repository.loadFrom(storeFile);
        var output = Files.createTempDirectory("modux-crud-consumers");
        generateCodeUseCase.handle(new GenerateCodeCommand("editorial", output.toString(), null, true));
        return output;
    }

    /** With the DevOps artifacts too (deploy, compose, scripts). */
    private Path generateAll(String storeFile) throws Exception {
        repository.loadFrom(storeFile);
        var output = Files.createTempDirectory("modux-crud-consumers");
        generateCodeUseCase.handle(new GenerateCodeCommand("editorial", output.toString(), null, false));
        return output;
    }

    @Test
    void only_the_aggregates_a_ui_consumes_get_pages() throws Exception {
        var out = generate(STORE.toString());
        assertTrue(file(out, "AutorCrudOrchestrator.java").isPresent(), "in an app's menu: it needs its pages");
        assertTrue(file(out, "TemaViewModel.java").isPresent(), "a page bound to it needs its view model");
        assertFalse(file(out, "FacturaCrudOrchestrator.java").isPresent(), "nothing consumes it");
        assertFalse(file(out, "FacturaIdOptionsSupplier.java").isPresent(), "nothing consumes it");
        assertFalse(file(out, "FacturaE2ETest.java").isPresent(), "there is no page to drive");
        // its core stays: the CRUD is agnostic of who consumes it
        assertTrue(file(out, "CreateFacturaUseCase.java").isPresent());
    }

    @Test
    void the_menus_list_only_what_has_pages() throws Exception {
        var menu = read(generate(STORE.toString()), "CatalogoMenu.java");
        assertTrue(menu.contains("AutorCrudOrchestrator"), menu);
        assertFalse(menu.contains("FacturaCrudOrchestrator"), menu);
    }

    @Test
    void an_app_with_no_service_opens_its_aggregate_in_the_service_that_deploys_it() throws Exception {
        var home = read(generate(STORE.toString()), "Home.java");
        assertTrue(home.contains("import es.editorial.catalogo.infra.in.ui.pages.autor.AutorCrudOrchestrator;"), home);
        assertTrue(home.contains("AutorCrudOrchestrator autores;"), home);
    }

    @Test
    void a_shell_federating_the_service_consumes_all_its_aggregates() throws Exception {
        var store = Files.createTempFile("modux-shell", ".yaml");
        Files.writeString(store, Files.readString(STORE) + """

                uiShells:
                - {id: "sh-portal", name: "Portal", title: "Portal", serviceIds: ["svc-editorial"]}
                """);
        assertTrue(file(generate(store.toString()), "FacturaCrudOrchestrator.java").isPresent());
    }

    @Test
    void a_crud_route_never_collides_with_its_rest_listing() throws Exception {
        // labelled like the aggregate, the route would be /autor: the REST listing's path, so a
        // reload of the screen would show its JSON
        var store = Files.createTempFile("ui-crud-collision", ".yaml");
        Files.writeString(store, Files.readString(STORE).replace("label: \"Autores\"", "label: \"Autor\""));
        var home = read(generate(store.toString()), "Home.java");
        assertTrue(home.contains("AutorCrudOrchestrator autors;"), home);
        assertTrue(home.contains("@io.mateu.uidl.annotations.Label(\"Autor\")"), "the menu keeps the modelled label: " + home);
    }

    @Test
    void a_crud_route_never_collides_with_the_path_of_its_app() throws Exception {
        // a shell federating the app strips /autores and opens the app's home: the CRUD would be unreachable
        var store = Files.createTempFile("ui-crud-app-path", ".yaml");
        Files.writeString(store, Files.readString(STORE).replace("  title: \"Backoffice\"\n", "  title: \"Backoffice\"\n  path: \"/autores\"\n"));
        var home = read(generate(store.toString()), "Home.java");
        assertTrue(home.contains("AutorCrudOrchestrator autoresList;"), home);
        assertTrue(home.contains("@io.mateu.uidl.annotations.Label(\"Autores\")"), "the menu keeps the modelled label: " + home);
    }

    @Test
    void a_field_named_after_an_aggregate_with_pages_is_a_lookup() throws Exception {
        var store = Files.createTempFile("ui-crud-lookup", ".yaml");
        Files.writeString(store, Files.readString(STORE).replace("{id: \"f-t\",",
                "{id: \"f-ref\", name: \"autorId\", basicType: true, type: string}, {id: \"f-t\","));
        var viewModel = read(generate(store.toString()), "TemaViewModel.java");
        assertTrue(viewModel.contains("AutorIdOptionsSupplier.class"), viewModel);
    }

    @Test
    void a_delete_with_modelled_rules_is_the_one_the_screen_runs() throws Exception {
        var store = Files.createTempFile("ui-crud-delete", ".yaml");
        Files.writeString(store, Files.readString(STORE)
                .replace("aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]",
                        "aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]\n  useCaseIds: [\"uc-eliminarAgg-autor\"]")
                + """
                useCases:
                - id: "uc-eliminarAgg-autor"
                  name: "EliminarAutor"
                  steps:
                  - {id: "s1", name: "comprobar", type: "Custom", intent: "Rechaza si tiene libros"}
                  - {id: "s2", name: "deleteAutor", type: "Custom", aggregateId: "agg-autor"}
                """);
        var adapter = read(generate(store.toString()), "AutorCrudAdapter.java");
        assertTrue(adapter.contains("EliminarAutorCommand"), adapter);
    }

    @Test
    void an_event_another_service_consumes_is_sent_through_its_publisher() throws Exception {
        var store = Files.createTempFile("ui-crud-event", ".yaml");
        Files.writeString(store, Files.readString(STORE)
                .replace("aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]",
                        "aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]\n  useCaseIds: [\"uc-avisar\"]\n  domainEventIds: [\"ev-avisado\"]\n  integrationEventIds: [\"ie-avisado\"]")
                + """
                domainEvents:
                - {id: "ev-avisado", name: "Avisado"}
                integrationEvents:
                - {id: "ie-avisado", name: "Avisado", topicName: "editorial.catalogo.avisado"}
                useCases:
                - id: "uc-avisar"
                  name: "Avisar"
                  steps:
                  - {id: "s1", name: "publishAvisado", type: "PublishDomainEvent", domainEventId: "ev-avisado"}
                """);
        var useCase = read(generate(store.toString()), "AvisarUseCase.java");
        assertTrue(useCase.contains("avisadoPublisher.publish("), useCase);
        assertFalse(useCase.contains("streamBridge.send"), "a local channel no subscriber listens on: " + useCase);
    }

    @Test
    void with_an_outbox_the_event_is_stored_in_the_transaction_of_the_state_change() throws Exception {
        var store = Files.createTempFile("ui-crud-outbox", ".yaml");
        Files.writeString(store, Files.readString(STORE)
                .replace("moduleIds: [\"bc-catalogo-main\"]}", "moduleIds: [\"bc-catalogo-main\"], outboxEnabled: true}")
                .replace("aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]",
                        "aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]\n  useCaseIds: [\"uc-avisar\"]\n  domainEventIds: [\"ev-avisado\"]")
                + """
                domainEvents:
                - {id: "ev-avisado", name: "Avisado"}
                useCases:
                - id: "uc-avisar"
                  name: "Avisar"
                  steps:
                  - {id: "s1", name: "publishAvisado", type: "PublishDomainEvent", domainEventId: "ev-avisado"}
                """);
        var out = generate(store.toString());
        assertTrue(read(out, "Outbox.java").contains("implements StreamOperations"), "every send goes through the outbox");
        assertTrue(read(out, "OutboxRelay.java").contains("skip locked"));
        assertFalse(file(out, "OutboxProtection.java").isPresent());
        assertTrue(read(out, "AvisadoEvent.java").contains("payload=redacted"));
        var protectedStore = Files.createTempFile("protected-outbox", ".yaml");
        Files.writeString(protectedStore, Files.readString(store).replace("outboxEnabled: true",
                "outboxEnabled: true, outboxEncryptionEnabled: true"));
        var encrypted = generate(protectedStore.toString());
        assertTrue(read(encrypted, "OutboxProtection.java").contains("AES/GCM/NoPadding"));
        assertTrue(read(encrypted, "Outbox.java").contains("protection.seal("));
        assertTrue(read(encrypted, "OutboxRelay.java").contains("protection.open("));
        var monitor = read(out, "OutboxMonitor.java");
        assertTrue(monitor.contains("select created_at from ") && monitor.contains("Outbox.TABLE") && monitor.contains("order by id limit 1"));
        assertTrue(monitor.contains("modux.outbox.warn-after-seconds:60"));
        assertTrue(monitor.contains("@Profile(\"!local\")"));
        assertTrue(read(out, "OutboxRecoveryTest.java").contains("outbox_head_healthy previous=OVERDUE"));
        assertTrue(read(out, "V1__baseline.sql").contains("CREATE TABLE IF NOT EXISTS modux_outbox"));
        // the event is relayed as the caller it was stored for: its bus signature names them, not the relay
        assertTrue(read(out, "V1__baseline.sql").contains("sent_by"), "who it was sent on behalf of is stored");
        assertTrue(read(out, "Outbox.java").contains("sentBy()"));
        assertTrue(read(out, "OutboxRelay.java").contains("sendAs(event.sentBy(), event.destination(), message)"));
        assertTrue(read(out, "AvisarUseCase.java").contains("@Transactional"), "state and event commit together");

        var without = generate(STORE.toString());
        assertFalse(file(without, "OutboxMonitor.java").isPresent());
        assertFalse(file(without, "OutboxRecoveryTest.java").isPresent());
        assertFalse(file(without, "Outbox.java").isPresent(), "the outbox is opt-in per service");
    }

    @Test
    void with_an_outbox_custom_steps_that_save_and_publish_are_one_transaction() throws Exception {
        // custom code injects publishers itself (a payment saved, then PaymentAccepted): without a
        // transaction the outbox row commits on its own and the state change can be lost after it
        var store = Files.createTempFile("ui-crud-outbox-custom", ".yaml");
        Files.writeString(store, Files.readString(STORE)
                .replace("moduleIds: [\"bc-catalogo-main\"]}", "moduleIds: [\"bc-catalogo-main\"], outboxEnabled: true}")
                .replace("aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]",
                        "aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]\n  useCaseIds: [\"uc-cobrar\"]")
                + """
                useCases:
                - id: "uc-cobrar"
                  name: "Cobrar"
                  steps:
                  - {id: "s1", name: "cobrar", type: "Custom", intent: "Records the charge and publishes its outcome."}
                """);
        assertTrue(read(generate(store.toString()), "CobrarUseCase.java").contains("@Transactional"),
                "what the custom step saves and publishes commits together");

        var without = generate(Files.writeString(Files.createTempFile("ui-crud-custom", ".yaml"),
                Files.readString(store).replace(", outboxEnabled: true}", "}")).toString());
        assertFalse(read(without, "CobrarUseCase.java").contains("@Transactional"), "no outbox, nothing changes");
    }

    @Test
    void an_aggregate_with_operations_changes_only_through_them() throws Exception {
        var store = Files.createTempFile("ui-crud-operations", ".yaml");
        Files.writeString(store, Files.readString(STORE)
                .replace("- {id: \"agg-autor\", name: \"Autor\", modelId: \"model-autor\"}",
                        "- {id: \"agg-autor\", name: \"Autor\", modelId: \"model-autor\", operations: [{id: \"op-ren\", name: \"renombrar\", type: \"CUSTOM\", inputModelId: \"model-ren\", intent: \"Cambia el nombre\"}]}")
                .replace("aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]",
                        "aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]\n  useCaseIds: [\"uc-ren\"]")
                .replace("models:\n", "models:\n- {id: \"model-ren\", name: \"Renombrar\", fields: [{id: \"f-n\", name: \"nombre\", basicType: true, type: string}]}\n"
                        + "- {id: \"model-uc-ren\", name: \"RenombrarInput\", fields: [{id: \"f-r1\", name: \"autorId\", basicType: true, type: string}, {id: \"f-r2\", name: \"nombre\", basicType: true, type: string}]}\n")
                + """
                useCases:
                - id: "uc-ren"
                  name: "Renombrar"
                  inputModelId: "model-uc-ren"
                  steps:
                  - {id: "s1", name: "leer", type: "ReadAggregate", aggregateId: "agg-autor"}
                  - {id: "s2", name: "renombrar", type: "CallAggregateOperation", aggregateId: "agg-autor", operationId: "op-ren"}
                  - {id: "s3", name: "guardar", type: "SaveAggregate", aggregateId: "agg-autor"}
                """);
        var out = generate(store.toString());
        var aggregate = read(out, "Autor.java");
        assertFalse(aggregate.contains("public void update("), "a generic update would skip the operations' rules: " + aggregate);
        assertTrue(aggregate.contains("RenombrarAutorOperation.Input input"), aggregate);
        assertTrue(read(out, "RenombrarAutorOperation.java").contains("record Input(String nombre)"));
        var useCase = read(out, "RenombrarUseCase.java");
        assertTrue(useCase.replaceAll("\\s+", " ").contains("autor.renombrar( renombrarAutorOperation, new"), "the use case runs the operation itself: " + useCase);
        assertTrue(useCase.contains("command.autorId()"), "an {aggregate}Id loads it (a lookup on screen): " + useCase);
        assertFalse(file(out, "RenombrarSteps.java").isPresent(), "nothing is left to a use-case hook");
        // the model declares no language: English
        assertTrue(read(out, "UpdateAutorUseCase.java").contains("is not edited directly"));
        assertTrue(read(out, "AutorCrudOrchestrator.java").contains("canEdit()"));
    }

    @Test
    void a_user_without_the_role_is_told_so_and_a_listing_reads_like_the_screens() throws Exception {
        var store = Files.createTempFile("ui-crud-roles", ".yaml");
        Files.writeString(store, Files.readString(STORE)
                .replace("aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]",
                        "aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]\n  useCaseIds: [\"uc-firmar\"]")
                .replace("{id: \"f-t\",", "{id: \"f-ref\", name: \"autorId\", basicType: true, type: string}, {id: \"f-p\", name: \"precio\", basicType: true, type: money}, {id: \"f-t\",")
                + """
                useCases:
                - id: "uc-firmar"
                  name: "Firmar"
                  allowedRoles: ["EDITOR"]
                  steps:
                  - {id: "s1", name: "firmar", type: "Custom", intent: "Firma"}
                """);
        var out = generate(store.toString());
        var useCase = read(out, "FirmarUseCase.java");
        assertTrue(useCase.replaceAll("\\s+", "").contains("HandleAuthorizationDenied(handlerClass=es.editorial.application.Forbidden.class)"), useCase);
        assertTrue(read(out, "Forbidden.java").contains("BusinessRuleException.forbidden("), "the screens show a UserFacingException as it is");
        var listing = read(out, "TemaDBQueryService.java");
        assertTrue(listing.contains("label(autorIdLabels"), "a reference reads as the label of what it names: " + listing);
        assertTrue(listing.contains("decimal(") && listing.contains(", true)"), "money with two decimals: " + listing);
    }

    @Test
    void each_environment_gets_its_manifest_and_the_hosts_that_belong_to_it() throws Exception {
        var store = Files.createTempFile("ui-crud-deploy", ".yaml");
        Files.writeString(store, Files.readString(STORE)
                .replace("moduleIds: [\"bc-catalogo-main\"]}", "moduleIds: [\"bc-catalogo-main\"], urlIds: [\"url-pro\", \"url-otra\", \"url-dev\"]}")
                + """
                urls:
                - {id: "url-pro", name: "pro", url: "https://editorial.ec1.acme.io"}
                - {id: "url-otra", name: "otra", url: "https://editorial.otro.dominio"}
                - {id: "url-dev", name: "dev", url: "https://editorial-dev.lab.local", environment: "DEV"}
                deployments:
                - id: "deployment-editorial"
                  dockerRegistry: "docker.io/acme"
                  environments:
                  - {environment: "DEV", kubernetesContext: "kind-lab"}
                  - {environment: "PROD", kubernetesContext: "cloud", ingressDomain: "ec1.acme.io", certIssuer: "letsencrypt", dnsProvider: "NETLIFY"}
                domains:
                - {id: "dom-acme", name: "acme.io", provider: "HETZNER", records: [{type: "MX", value: "10 mail.acme.io"}]}
                """);
        var out = generateAll(store.toString());
        var prod = read(out, "prod.yaml");
        assertTrue(prod.contains("host: editorial.ec1.acme.io"), "a URL in the environment's domain: " + prod);
        assertFalse(prod.contains("otro.dominio") || prod.contains("lab.local"), "nor another domain, nor another environment's");
        assertTrue(prod.contains("cert-manager.io/cluster-issuer: letsencrypt"));
        assertTrue(prod.contains("image: docker.io/acme/editorial-editorial:__TAG__"), prod);
        assertTrue(prod.contains("jdbc:postgresql://postgres:5432/editorial"));
        assertFalse(prod.contains("kafka"), "nothing in this system sends or reads messages");
        assertTrue(prod.contains("secretKeyRef: {name: editorial-db, key: password}"), "no password in the file");
        assertTrue(read(out, "dev.yaml").contains("host: editorial-dev.lab.local"), "a URL that names its environment");
        var targets = read(out, "targets.json");
        assertTrue(targets.contains("\"name\" : \"local\"") && targets.contains("\"context\" : \"kind-lab\""), targets);
        assertTrue(targets.contains("\"dnsOwner\"") && targets.contains("\"10 mail.acme.io\"") && targets.contains("\"provider\" : \"HETZNER\""), targets);
        // the IDP catalogue is one more runnable: its image, and (no shell) a host of its own
        assertTrue(prod.contains("image: docker.io/acme/editorial-idp-catalog:__TAG__"), prod);
        assertTrue(prod.contains("host: idp-catalog.ec1.acme.io"), prod);
        assertTrue(targets.contains("\"idp-catalog\""), targets);
    }

    @Test
    void the_local_stack_is_its_own_compose_project_and_says_what_it_exposes() throws Exception {
        // no shell: each service on its own port, at the path of its app
        var store = Files.createTempFile("ui-crud-local", ".yaml");
        Files.writeString(store, Files.readString(STORE)
                .replace("moduleIds: [\"bc-catalogo-main\"]}", "moduleIds: [\"bc-catalogo-main\"], port: 8091}")
                .replace("  title: \"Backoffice\"\n", "  title: \"Backoffice\"\n  path: \"/library\"\n"));
        var out = generateAll(store.toString());
        assertTrue(read(out, "docker-compose.yml").contains("\nname: editorial\n"),
                "named after the project, not after the folder: " + read(out, "docker-compose.yml"));
        // what people enter by is published; the infrastructure only when asked for
        assertTrue(read(out, "docker-compose.yml").contains("- \"8091:8091\""));
        assertFalse(read(out, "docker-compose.yml").contains("5432:5432"));
        assertFalse(read(out, "docker-compose.yml").contains("29092:29092"));
        // on this machine only
        assertTrue(read(out, "docker-compose.host-ports.yml").contains("- \"127.0.0.1:5432:5432\""));
        assertFalse(read(out, "docker-compose.host-ports.yml").contains("29092"), "this system has no broker");
        assertFalse(read(out, "docker-compose.host-ports.yml").contains("mailpit"), "this system sends no email");
        var targets = read(out, "targets.json");
        assertTrue(targets.contains("\"composeProject\" : \"editorial\""), targets);
        assertTrue(targets.contains("\"urls\" : [ \"http://localhost:8091/library\", \"http://localhost:8099/idp-catalog\" ]"), targets);
        assertFalse(targets.contains("8088"), "there is no gateway: " + targets);

        // with a shell, the gateway is the front door
        Files.writeString(store, Files.readString(store) + """

                uiShells:
                - {id: "sh-portal", name: "Portal", title: "Portal", serviceIds: ["svc-editorial"]}
                """);
        var shellOut = generateAll(store.toString());
        var withShell = read(shellOut, "targets.json");
        assertTrue(withShell.contains("\"urls\" : [ \"http://localhost:8088\" ]"), withShell);

        // and the IDP catalogue is one of the shell's menus, through the gateway, in the compose stack
        var home = read(shellOut, "PortalHome.java");
        assertTrue(home.contains("new RemoteMenu(\"/_idp-catalog\").withLabel(") && home.contains(".withPath(\"/idp-catalog\")"), home);
        var gateway = Files.readString(shellOut.resolve("gateway/src/main/resources/application.yaml"));
        assertTrue(gateway.contains("Path=/_idp-catalog/**") && gateway.contains("${IDP_CATALOG_URL:http://localhost:8099}"), gateway);
        var compose = read(shellOut, "docker-compose.yml");
        assertTrue(compose.contains("IDP_CATALOG_URL: http://idp-catalog:8099") && compose.contains("context: ./idp-catalog"), compose);
        assertFalse(compose.contains("\"8099:8099\""), "behind the gateway, like the services: " + compose);
        assertTrue(Files.exists(shellOut.resolve("idp-catalog/Dockerfile")));
        assertTrue(Files.readString(shellOut.resolve("up.sh")).contains("idp-catalog/target/editorial-catalog-0.0.1-SNAPSHOT.jar"));
    }

    @Test
    void a_projection_is_wired_to_its_event_and_a_query_in_the_menu_gets_a_listing() throws Exception {
        var store = Files.createTempFile("ui-crud-readmodel", ".yaml");
        Files.writeString(store, Files.readString(STORE)
                .replace("aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]",
                        "aggregateIds: [\"agg-autor\", \"agg-tema\", \"agg-factura\"]\n  domainEventIds: [\"ev-alta\"]\n  readModelIds: [\"rm-log\"]\n  projectionIds: [\"pr-log\"]")
                .replace("  - {id: \"mi-autores\",", "  - {id: \"mi-log\", label: \"Altas\", queryServiceId: \"qs-log\"}\n  - {id: \"mi-autores\",")
                .replace("models:\n", "models:\n- {id: \"model-log\", name: \"Log\", fields: [{id: \"f-l\", name: \"autor\", basicType: true, type: string}]}\n")
                + """
                domainEvents:
                - {id: "ev-alta", name: "Alta", modelId: "model-log"}
                readModels:
                - {id: "rm-log", name: "LogView", boundedContextId: "bc-catalogo", modelId: "model-log"}
                projections:
                - id: "pr-log"
                  name: "Log"
                  readModelId: "rm-log"
                  handlers:
                  - {id: "h", name: "onAlta", domainEventId: "ev-alta", type: "Create"}
                queryServices:
                - id: "qs-log"
                  name: "LogQueries"
                  boundedContextId: "bc-catalogo"
                  operations:
                  - {id: "op", name: "list", outputModelId: "model-log", cardinality: "Page"}
                """);
        var out = generate(store.toString());
        assertTrue(read(out, "application.yaml").contains("logProjectionOnAlta-in-0"), "the projection never receives its events");
        assertTrue(read(out, "LogProjection.java").contains("randomUUID"), "every event of an append-only view is its own row");
        assertTrue(file(out, "LogViewListing.java").isPresent());
        assertTrue(read(out, "Home.java").contains("LogViewListing"));
    }

    @Test
    void a_listing_shows_an_enum_with_the_label_of_its_detail_view() throws Exception {
        // the row carries the enum itself, not its name: Mateu labels the column as it labels the
        // detail's field («On sale», not ON_SALE)
        var store = Files.createTempFile("ui-crud-enum", ".yaml");
        Files.writeString(store, Files.readString(STORE)
                .replace("{id: \"f-a\", name: \"nombre\", basicType: true, type: \"string\"}",
                        "{id: \"f-a\", name: \"nombre\", basicType: true, type: \"string\"}, {id: \"f-e\", name: \"estado\", enumId: \"enum-estado\"}")
                + """

                enums:
                - id: "enum-estado"
                  values:
                  - {id: "ON_SALE", name: "ON_SALE"}
                  - {id: "SOLD_OUT", name: "SOLD_OUT"}
                """);
        var out = generate(store.toString());
        var row = read(out, "AutorRow.java");
        assertTrue(row.contains("es.editorial.catalogo.domain.aggregates.autor.vo.Estado estado"), row);
        var queries = read(out, "AutorDBQueryService.java").replaceAll("\\s+", "");
        assertTrue(queries.contains("enumOf(es.editorial.catalogo.domain.aggregates.autor.vo.Estado.class,rs.getObject(\"col_estado\"))"), queries);
        // no enum, no helper
        assertFalse(read(out, "TemaDBQueryService.java").contains("enumOf("));
    }

    @Test
    void the_generated_system_ignores_its_build_output_but_not_its_code() throws Exception {
        var out = generateAll(STORE.toString());
        var gitignore = out.resolve(".gitignore");
        assertTrue(Files.exists(gitignore), "the generated system has no .gitignore");
        // generated zone: tracked in the manifest like any other generated file
        assertTrue(Files.readString(out.resolve(".modux/generated-manifest.json")).contains("\".gitignore\""));

        org.junit.jupiter.api.Assumptions.assumeTrue(git(out, "init", "-q") == 0, "git is not available");
        assertTrue(ignored(out, "editorial/catalogo/target/classes/A.class"), "a module's build output");
        assertTrue(ignored(out, "editorial/target/x.jar"));
        assertTrue(ignored(out, ".env"), "the Compose pin mvn modux:deploy writes, and any secret");
        assertFalse(ignored(out, "editorial/editorial-custom/src/main/java/es/editorial/custom/Foo.java"),
                "the custom module is the developer's code");
        assertFalse(ignored(out, "editorial/catalogo/src/main/java/es/editorial/catalogo/domain/aggregates/target/Target.java"),
                "an aggregate named Target is source, not build output");
        assertFalse(ignored(out, ".modux/generated-manifest.json"), "the manifest tells regeneration what it generated");
    }

    private static boolean ignored(Path repo, String path) throws Exception {
        return git(repo, "check-ignore", "-q", "--no-index", path) == 0;
    }

    private static int git(Path dir, String... args) {
        try {
            var command = new java.util.ArrayList<String>();
            command.add("git");
            command.addAll(java.util.List.of(args));
            var process = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true).start();
            process.getInputStream().readAllBytes();
            return process.waitFor();
        } catch (Exception e) {
            return -1;
        }
    }

    private static Optional<Path> file(Path root, String name) throws Exception {
        try (var s = Files.walk(root)) {
            return s.filter(p -> p.getFileName().toString().equals(name)).findFirst();
        }
    }

    private static String read(Path root, String name) throws Exception {
        return Files.readString(file(root, name).orElseThrow(() -> new AssertionError(name + " not generated")));
    }
}
