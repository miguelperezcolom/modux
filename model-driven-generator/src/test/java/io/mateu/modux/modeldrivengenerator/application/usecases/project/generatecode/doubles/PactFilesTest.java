package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.doubles;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.gateway.vo.GatewayAuthType;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayParameterEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import java.util.List;
import org.junit.jupiter.api.Test;

class PactFilesTest {

    private static final ModelEntity CONTACT = new ModelEntity("m", "Contact", List.of(
            new ModelFieldEntity("a", "name", true, FieldDataType.string, null, false, null, List.of()),
            new ModelFieldEntity("b", "visits", true, FieldDataType.integer, null, false, null, List.of())), List.of(), null);

    @Test
    void it_says_the_call_and_the_types_it_reads_and_never_a_credential() {
        var update = new GatewayOperationEntity("o1", "update", "PUT", "/contacts/{id}.json", "m", "m", null, null, null, false, null, null,
                List.of(new GatewayParameterEntity("x-hotel", "header", "string", true), new GatewayParameterEntity("full", "query", "boolean", true),
                        new GatewayParameterEntity("page", "query", "integer", false)));
        var remove = new GatewayOperationEntity("o2", "remove", "DELETE", "/contacts/all", null, null, null, null, null, false, null, null, null);
        var gateway = new GatewayEntity("gw", "Crm", "svc", "https://crm.example/v1", GatewayAuthType.BearerToken, null, null, null,
                "s3cret", null, null, null, null, List.of(update, remove), false, null, null, false, null, null, null, null);

        var pact = new ObjectMapper().valueToTree(PactFiles.pact("Hotel", "CRM", gateway, id -> "m".equals(id) ? CONTACT : null));

        assertThat(pact.at("/metadata/pactSpecification/version").asText()).isEqualTo("3.0.0");
        assertThat(pact.toString()).doesNotContain("s3cret", "page");
        var request = pact.at("/interactions/0/request");
        assertThat(request.path("path").asText()).isEqualTo("/v1/contacts/id-1.json");
        var regex = request.at("/matchingRules/path/matchers/0/regex").asText();
        assertThat(regex).isEqualTo("^/v1/contacts/[^/]+\\.json$");
        assertThat("/v1/contacts/id-1.json").matches(regex);
        assertThat(request.at("/query/full/0").asText()).isEqualTo("true");
        assertThat(request.at("/headers/Authorization").asText()).isEqualTo("Bearer example");
        assertThat(request.at("/body/visits").asInt()).isEqualTo(1);
        assertThat(pact.at("/interactions/0/response/matchingRules/body/$/matchers/0/match").asText()).isEqualTo("type");
        var second = pact.at("/interactions/1");
        assertThat(second.path("request").has("body")).isFalse();
        assertThat(second.path("response").has("body")).isFalse();
    }
}
