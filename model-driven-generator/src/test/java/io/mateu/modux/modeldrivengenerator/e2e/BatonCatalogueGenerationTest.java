package io.mateu.modux.modeldrivengenerator.e2e;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The AI a modux system uses is governed in Baton: the generator writes its catalogue entries
 * (the services' use cases as MCP tools, the agents) and a workflow step an agent does becomes
 * EventConductor's AGENT step, run by Baton.
 */
@SpringBootTest
class BatonCatalogueGenerationTest {

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;
    @Autowired ModelLintService lint;

    private static final String MODEL = """
            projects:
            - {id: p, name: Hotel, packageName: com.acme.hotel, outputPath: %s, serviceIds: [svc]}
            services:
            - {id: svc, name: reservas, port: 8082, moduleIds: [mod]}
            boundedContexts:
            - {id: bc, name: Reservas, useCaseIds: [uc-alta, uc-anular, uc-peticion], domainEventIds: [ev]}
            modules:
            - {id: mod, name: Reservas, boundedContextId: bc, main: true}
            roles:
            - {id: r-recep, name: RECEPCION}
            models:
            - id: m-reserva
              name: Reserva
              fields:
              - {id: f1, name: reservaId, basicType: true, type: string}
              - {id: f2, name: peticion, basicType: true, type: string}
            - id: m-clasif
              name: Clasificacion
              fields:
              - {id: c1, name: categoria, basicType: true, type: string}
              - {id: c2, name: urgente, basicType: true, type: bool}
              - {id: c3, name: peticion, basicType: true, type: string}
            domainEvents:
            - {id: ev, name: PeticionRecibida, modelId: m-reserva}
            useCases:
            - {id: uc-alta, name: AltaReserva, exposedAsRest: true, inputModelId: m-reserva, allowedRoles: [r-recep], description: Da de alta una reserva}
            - {id: uc-anular, name: AnularReserva, exposedAsRest: true, inputModelId: m-reserva}
            - {id: uc-peticion, name: AtenderPeticion, exposedAsRest: true, exposedAsMcp: true, inputModelId: m-reserva}
            aiAgents:
            - id: ag
              name: Clasificador de peticiones
              description: Clasifica las peticiones especiales de los huéspedes.
              systemPrompt: Clasifica la petición; responde solo con el JSON.
              outputModelId: m-clasif
              allowedUseCaseIds: [uc-alta]
            - {id: ag-libre, name: Charla, description: Sin salida estructurada}
            workflows:
            - id: wf
              name: Peticiones
              triggerEvent: PeticionRecibida
              steps:
              - {id: clasificar, name: Clasificar, description: Clasifica esta petición especial, agentId: ag}
              - {id: atender, name: Atender, targetUseCaseId: uc-peticion, dependsOnStepIds: [clasificar]}
            """;

    @Test
    @SuppressWarnings("unchecked")
    void theCatalogueAndTheAgentStep(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        var model = tmp.resolve("model-driven-store.yaml");
        Files.writeString(model, MODEL.formatted(output));
        repository.loadFrom(model.toString());

        generateCode.handle(new GenerateCodeCommand("p", output.toString(), null, false));

        var yaml = new YAMLMapper();
        Map<String, Object> api = yaml.readValue(output.resolve("baton/catalogue/api-reservas.yaml").toFile(), Map.class);
        assertThat(api).containsEntry("kind", "apimcp").containsEntry("baseUrl", "http://reservas:8082")
                .containsEntry("credentialEnv", "MODUX_SYSTEM_PASSWORD");
        assertThat((Map<String, Object>) api.get("auth")).containsEntry("type", "BASIC");
        var tools = (List<Map<String, Object>>) api.get("tools");
        assertThat(tools).extracting(t -> t.get("toolName")).containsExactlyInAnyOrder("alta_reserva", "anular_reserva", "atender_peticion");
        var alta = tools.stream().filter(t -> t.get("toolName").equals("alta_reserva")).findFirst().orElseThrow();
        assertThat(alta).containsEntry("operation", "POST /v1/altareserva").containsEntry("requiredRoles", List.of("RECEPCION"))
                .doesNotContainKey("exposed");   // an agent may call it
        assertThat(tools.stream().filter(t -> t.get("toolName").equals("anular_reserva")).findFirst().orElseThrow())
                .containsEntry("exposed", false);   // nobody offered it to AI
        Map<String, Object> spec = yaml.readValue((String) api.get("spec"), Map.class);
        assertThat((Map<String, Object>) spec.get("paths")).containsKey("/v1/altareserva");

        // an agent reaches the API's tools through an MCP server entry: api-mcp serving it
        Map<String, Object> mcp = yaml.readValue(output.resolve("baton/catalogue/mcp-reservas.yaml").toFile(), Map.class);
        assertThat(mcp).containsEntry("kind", "mcp").containsEntry("url", "http://api-mcp:8113/api-reservas/mcp")
                .containsEntry("transport", "STREAMABLE_HTTP");

        Map<String, Object> agent = yaml.readValue(output.resolve("baton/catalogue/agent-clasificador-de-peticiones.yaml").toFile(), Map.class);
        assertThat(agent).containsEntry("kind", "agent").containsEntry("llm", "default")
                .containsEntry("mcp", List.of("mcp-reservas"))
                .containsEntry("systemPrompt", "Clasifica la petición; responde solo con el JSON.\n\n"
                        + "Answer only with a JSON object with exactly these properties, named exactly as written: "
                        + "\"categoria\" (text), \"urgente\" (true or false), \"peticion\" (text).");
        var schema = (Map<String, Object>) agent.get("outputSchema");
        assertThat(schema).containsEntry("additionalProperties", false).containsEntry("required", List.of("categoria", "urgente", "peticion"));
        assertThat(output.resolve("baton/catalogue/agent-charla.yaml")).exists();
        assertThat(output.resolve("baton/README.md")).exists();

        var definition = new ObjectMapper().readTree(Files.readString(output.resolve("procesos/workflows/Peticiones.workflow.json")));
        var steps = definition.get("steps");
        var clasificar = java.util.stream.StreamSupport.stream(steps.spliterator(), false)
                .filter(s -> s.get("id").asText().equals("clasificar")).findFirst().orElseThrow();
        assertThat(clasificar.get("type").asText()).isEqualTo("AGENT");
        assertThat(clasificar.get("agent").get("ref").asText()).isEqualTo("clasificador-de-peticiones");
        assertThat(clasificar.get("agent").get("taskPrompt").asText()).isEqualTo("Clasifica esta petición especial");
        assertThat(clasificar.get("agent").get("input").get("reservaId").asText()).isEqualTo("${reservaId ?? ''}");
        // an event field left empty must not fail the step
        assertThat(clasificar.get("agent").get("input").get("peticion").asText()).isEqualTo("${peticion ?? ''}");
        assertThat(clasificar.get("agent").get("outputVariable").asText()).isEqualTo("clasificar");
        assertThat(clasificar.get("retries").asInt()).isZero();
        assertThat(clasificar.has("topic")).isFalse();
        // the next use case takes what the agent answered (peticion) from its JSON, the rest as before
        var atender = java.util.stream.StreamSupport.stream(steps.spliterator(), false)
                .filter(s -> s.get("id").asText().equals("atender")).findFirst().orElseThrow();
        assertThat(atender.get("http").get("body").get("peticion").asText()).isEqualTo("${json:parse(clasificar).peticion}");
        assertThat(atender.get("http").get("body").get("reservaId").asText()).isEqualTo("${reservaId}");

        // A missing contract cannot silently turn into an ACTION step.
        Files.writeString(model, MODEL.formatted(output).replace("agentId: ag}", "agentId: ag-libre}"));
        repository.loadFrom(model.toString());
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                generateCode.handle(new GenerateCodeCommand("p", output.toString(), null, false)))
                .hasStackTraceContaining("clasificar");
        assertThat(lint.lint()).anyMatch(f -> f.ruleId().equals("agent-step") && f.message().contains("Charla"));
        assertThat(lint.lint()).noneMatch(f -> f.ruleId().equals("agent-step") && f.message().contains("Clasificador"));
    }

    /**
     * With an identity provider, the tools run on behalf of the person (owner decision 2026-12-17): the
     * MCP entry asks for a token for api-mcp (in a workflow: for the process's initiator), and api-mcp
     * exchanges it for the service instead of using the system identity.
     */
    @Test
    @SuppressWarnings("unchecked")
    void withAnIdentityProviderToolsRunOnBehalfOfThePerson(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        var model = tmp.resolve("model-driven-store.yaml");
        Files.writeString(model, MODEL.formatted(output) + """
                identityProviders:
                - {id: idp, name: Hotel, type: CORPORATE, issuer: "https://sso.acme.test/realms/hotel"}
                uiAdapters:
                - {id: ui, name: Recepcion, serviceId: svc, identityProviderId: idp, appType: APP}
                """);
        repository.loadFrom(model.toString());

        generateCode.handle(new GenerateCodeCommand("p", output.toString(), null, false));

        var yaml = new YAMLMapper();
        Map<String, Object> api = yaml.readValue(output.resolve("baton/catalogue/api-reservas.yaml").toFile(), Map.class);
        assertThat((Map<String, Object>) api.get("auth")).containsEntry("type", "TOKEN_EXCHANGE")
                .containsEntry("tokenUrl", "https://sso.acme.test/realms/hotel/protocol/openid-connect/token")
                .containsEntry("clientId", "baton-api-mcp").containsEntry("audience", "reservas");
        assertThat(api).containsEntry("credentialEnv", "BATON_API_MCP_CLIENT_SECRET");
        // the roles are still the tool's: now checked against the person's
        var alta = ((List<Map<String, Object>>) api.get("tools")).stream()
                .filter(t -> t.get("toolName").equals("alta_reserva")).findFirst().orElseThrow();
        assertThat(alta).containsEntry("requiredRoles", List.of("RECEPCION"));
        Map<String, Object> mcp = yaml.readValue(output.resolve("baton/catalogue/mcp-reservas.yaml").toFile(), Map.class);
        assertThat(mcp).containsEntry("callerToken", "EXCHANGE").containsEntry("tokenAudience", "baton-api-mcp");
        assertThat(Files.readString(output.resolve("baton/README.md"))).contains("on behalf of the person");
    }

    /**
     * The wiring the generator can write itself: the engine reads Baton's agents (AGENT step), every
     * service takes only tokens meant for it, and the local realm has Baton's clients with token exchange.
     */
    @Test
    @SuppressWarnings("unchecked")
    void theComposeAndTheLocalRealmAreWiredForBaton(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        var model = tmp.resolve("model-driven-store.yaml");
        Files.writeString(model, MODEL.formatted(output) + """
                identityProviders:
                - {id: idp, name: Hotel, type: CORPORATE, issuer: "http://localhost:8080/realms/hotel"}
                uiAdapters:
                - {id: ui, name: Recepcion, serviceId: svc, identityProviderId: idp, appType: APP}
                """);
        repository.loadFrom(model.toString());

        generateCode.handle(new GenerateCodeCommand("p", output.toString(), null, false));

        var compose = Files.readString(output.resolve("docker-compose.yml"));
        assertThat(compose).contains(
                "WORKFLOW_AGENTS_CATALOGUE_URL: ${BATON_WORKFLOW_AGENTS_URL:-http://baton-control-plane:8110/internal/workflow-agents}",
                "WORKFLOW_AGENTS_TOKEN_URI: ${BATON_TOKEN_URI:-http://keycloak:8080/realms/hotel/protocol/openid-connect/token}",
                "WORKFLOW_AGENTS_CLIENT_ID: ${BATON_WORKFLOW_CLIENT_ID:-workflow-agent-executor}",
                "SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_AUDIENCES: ${RESERVAS_JWT_AUDIENCES:-reservas}",
                "quay.io/keycloak/keycloak:26.4");

        Map<String, Object> realm = new ObjectMapper().readValue(output.resolve("keycloak/hotel-realm.json").toFile(), Map.class);
        var clients = (List<Map<String, Object>>) realm.get("clients");
        java.util.function.Function<String, Map<String, Object>> client = id -> clients.stream()
                .filter(c -> id.equals(c.get("clientId"))).findFirst().orElseThrow(() -> new AssertionError("no client " + id));
        java.util.function.Function<Map<String, Object>, List<Object>> audiences = c -> ((List<Map<String, Object>>) c.getOrDefault("protocolMappers", List.of()))
                .stream().map(m -> ((Map<String, Object>) m.get("config")).getOrDefault("included.client.audience",
                        ((Map<String, Object>) m.get("config")).get("included.custom.audience"))).toList();
        // a person's token: for the service, and for Baton to exchange
        assertThat(audiences.apply(client.apply("reservas"))).containsExactly("reservas", "baton-agent", "baton-api-mcp");
        for (var id : List.of("baton-agent", "baton-api-mcp", "workflow-agent-executor")) {
            assertThat((Map<String, Object>) client.apply(id).get("attributes")).containsEntry("standard.token.exchange.enabled", "true");
        }
        // api-mcp may ask for each service; the agent runtime and the workflow worker, for api-mcp
        assertThat(audiences.apply(client.apply("baton-api-mcp"))).containsExactly("reservas");
        assertThat(audiences.apply(client.apply("baton-agent"))).containsExactly("baton-api-mcp");
        assertThat(audiences.apply(client.apply("workflow-agent-executor"))).containsExactly("workflow-agent-executor", "baton-api-mcp");
        assertThat(client.apply("workflow-agent-executor")).containsEntry("serviceAccountsEnabled", true);
        assertThat((List<Map<String, Object>>) realm.get("users")).anyMatch(u -> "workflow-agent-executor".equals(u.get("serviceAccountClientId"))
                && ((List<?>) u.get("realmRoles")).contains("workflow-agent-executor"));
    }

    @Test
    void generatedChoiceUsesATypedAnswerAndOneDefault(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        var model = tmp.resolve("model-driven-store.yaml");
        var source = MODEL.formatted(output).replace(", dependsOnStepIds: [clasificar]", "") + """
                  - {id: revisar, name: Revisar, targetUseCaseId: uc-alta}
                workflowGateways:
                - id: decision
                  type: SPLIT
                  semantics: EXCLUSIVE
                  sourceIds: [clasificar]
                  targetIds: [atender, revisar]
                  branchConditions:
                  - {targetId: atender, expression: "json:parse(clasificar).urgente == true"}
                """;
        Files.writeString(model, source);
        repository.loadFrom(model.toString());
        generateCode.handle(new GenerateCodeCommand("p", output.toString(), null, false));
        var definition = new ObjectMapper().readTree(output.resolve("procesos/workflows/Peticiones.workflow.json").toFile());
        var byId = new java.util.HashMap<String, com.fasterxml.jackson.databind.JsonNode>();
        definition.get("steps").forEach(step -> byId.put(step.get("id").asText(), step));
        assertThat(byId.get("decision").path("type").asText()).isEqualTo("CHOICE");
        assertThat(byId.get("atender").at("/preconditions/0/expression").asText()).isEqualTo("json:parse(clasificar).urgente == true");
        assertThat(byId.get("revisar").path("preconditionStepId").asText()).isEqualTo("decision");
        assertThat(byId.get("clasificar").path("maxSuccessfulExecutions").asInt()).isOne();
    }

    /** A workflow with nothing but an agent: the context that publishes its trigger event hosts it. */
    @Test
    void anAgentOnlyWorkflowLivesWithItsTriggerEvent(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        var model = tmp.resolve("model-driven-store.yaml");
        Files.writeString(model, MODEL.formatted(output).lines()
                .filter(l -> !l.contains("id: atender"))
                .collect(java.util.stream.Collectors.joining("\n")));
        repository.loadFrom(model.toString());

        assertThat(lint.lint()).noneMatch(f -> f.ruleId().equals("workflow-home"));
        generateCode.handle(new GenerateCodeCommand("p", output.toString(), null, false));
        assertThat(Files.readString(output.resolve("procesos/workflows/Peticiones.workflow.json"))).contains("\"AGENT\"");
    }
}
