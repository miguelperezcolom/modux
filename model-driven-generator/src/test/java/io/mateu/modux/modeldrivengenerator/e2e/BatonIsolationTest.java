package io.mateu.modux.modeldrivengenerator.e2e;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class BatonIsolationTest {
    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void sameRoleDoesNotPoolToolsOrPrivateSchemas(@TempDir Path tmp) throws Exception {
        var output = tmp.resolve("out");
        var model = tmp.resolve("model-driven-store.yaml");
        Files.writeString(model, """
                projects:
                - {id: p, name: Hotel, packageName: com.acme.hotel, outputPath: %s, serviceIds: [svc]}
                services:
                - {id: svc, name: booking, port: 8082, moduleIds: [mod]}
                boundedContexts:
                - {id: bc, name: Booking, useCaseIds: [find, list, private, legacy, mixed, closed, scoped]}
                modules:
                - {id: mod, name: Booking, boundedContextId: bc, main: true}
                roles:
                - {id: desk, name: DESK}
                models:
                - id: guest
                  name: Guest
                  fields:
                  - {id: secret, name: privateEmail, basicType: true, type: string, piiClassification: PII}
                - id: stay
                  name: Stay
                  fields:
                  - {id: traveler, name: traveler, modelId: guest}
                - id: arrival
                  name: Arrival
                  mixinModelIds: [guest]
                  fields:
                  - {id: gate, name: gate, basicType: true, type: string}
                - id: room
                  name: Room
                  fields:
                  - {id: code, name: code, basicType: true, type: string}
                useCases:
                - {id: find, name: FindRoom, apiVersion: v2, exposedAsRest: true, aiOperationType: QUERY, allowedRoles: [desk], outputModelId: room}
                - {id: list, name: ListRooms, exposedAsRest: true, aiOperationType: QUERY, allowedRoles: [desk], outputModelId: room}
                - {id: private, name: FindGuest, exposedAsRest: true, aiOperationType: QUERY, allowedRoles: [desk], outputModelId: stay}
                - {id: mixed, name: FindArrival, exposedAsRest: true, aiOperationType: QUERY, allowedRoles: [desk], outputModelId: arrival}
                - {id: closed, name: FindNothing, exposedAsRest: true, aiOperationType: QUERY, allowedRoles: ["-"], outputModelId: room}
                - {id: scoped, name: FindScoped, exposedAsRest: true, aiOperationType: QUERY, allowedRoles: [desk], allowedScopes: ["rooms:read"], outputModelId: room}
                - {id: legacy, name: OldTool, exposedAsRest: true, exposedAsMcp: true, allowedRoles: [desk]}
                readModels:
                - {id: history, name: History, boundedContextId: bc, modelId: stay}
                rags:
                - {id: visitors, name: Visitors, sourceReadModelIds: [history]}
                aiAgents:
                - {id: first, name: Finder, allowedUseCaseIds: [find, private, legacy, mixed, closed, scoped], ragIds: [visitors]}
                - {id: second, name: Assistant, allowedUseCaseIds: [list]}
                identityProviders:
                - {id: idp, name: Hotel, type: CORPORATE, issuer: "https://sso.acme.test/realms/hotel"}
                uiAdapters:
                - {id: ui, name: Desk, serviceId: svc, identityProviderId: idp, appType: APP}
                """.formatted(output));
        repository.loadFrom(model.toString());
        generateCode.handle(new GenerateCodeCommand("p", output.toString(), null, false));
        var catalogue = output.resolve("baton/catalogue");
        assertThat(catalogue.resolve("agent-assistant.yaml")).doesNotExist();
        var assistant = new YAMLMapper().readTree(catalogue.resolve("agent-modux-assistant.yaml").toFile());
        assertThat(assistant.required("id").asText()).isEqualTo("modux-assistant");
        assertThat(assistant.required("llm").asText()).isEqualTo("default-llm");
        assertThat(assistant.required("mcp").get(0).asText()).isEqualTo("mcp-booking-for-assistant");
        var finder = Files.readString(catalogue.resolve("api-booking-for-finder.yaml"));
        assertThat(finder).contains("find_room", "x-modux-intent", "/v2/", "DESK")
                .doesNotContain("privateEmail", "find_guest", "find_arrival", "find_nothing", "list_rooms", "old_tool", "Guest");
        assertThat(Files.readString(catalogue.resolve("api-booking-for-assistant.yaml")))
                .contains("list_rooms").doesNotContain("find_room", "privateEmail");
        var agent = new YAMLMapper().readTree(catalogue.resolve("agent-finder.yaml").toFile());
        assertThat(agent.required("rag").size()).isZero();
        assertThat(agent.required("mcp").toString()).isEqualTo("[\"mcp-booking-for-finder\"]");
        var contract = new ObjectMapper().readTree(output.resolve("baton/governance/contract.json").toFile());
        assertThat(contract.required("retrieval").get(0).required("classification").asText()).isEqualTo("PII");
        assertThat(contract.required("operations").toString()).contains("MISSING_INTENT", "RESTRICTED_SCHEMA", "ALLOW")
                .doesNotContain("privateEmail");
        var reasons = new java.util.HashMap<String, String>();
        contract.required("operations").forEach(row -> reasons.put(row.required("useCaseId").asText(), row.required("decision").asText()));
        assertThat(reasons).containsEntry("mixed", "RESTRICTED_SCHEMA").containsEntry("closed", "MISSING_ROLE_POLICY").containsEntry("scoped", "SCOPES_NOT_ENFORCED");

        // taking a grant away retires the offer and leaves explicit empty lists, on the same output folder
        Files.writeString(model, Files.readString(model).replace("allowedUseCaseIds: [list]", "allowedUseCaseIds: []"));
        repository.loadFrom(model.toString());
        generateCode.handle(new GenerateCodeCommand("p", output.toString(), null, false));
        assertThat(catalogue.resolve("api-booking-for-assistant.yaml")).doesNotExist();
        assertThat(catalogue.resolve("mcp-booking-for-assistant.yaml")).doesNotExist();
        var planner = new YAMLMapper().readTree(catalogue.resolve("agent-modux-assistant.yaml").toFile());
        for (var list : new String[] {"mcp", "rag", "peers"}) assertThat(planner.required(list).isArray() && planner.required(list).isEmpty()).isTrue();
        assertThat(catalogue.resolve("api-booking-for-finder.yaml")).exists();
    }
}
