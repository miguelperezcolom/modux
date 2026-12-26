package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.doubles;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.gateway.vo.GatewayAuthType;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayTestBehaviourEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The double of an external system, from its gateway: demands what the real one would, answers a sample, fails on cue. */
class TestDoublesTest {

    private static final ModelEntity RESULT = new ModelEntity("model-result", "UpsertResult", List.of(
            new ModelFieldEntity("r-id", "id", true, FieldDataType.string, null, false, null, List.of()),
            new ModelFieldEntity("r-ok", "success", true, FieldDataType.bool, null, false, null, List.of())),
            List.of(), null);

    private static GatewayEntity crm(List<GatewayTestBehaviourEntity> behaviours) {
        var upsert = new GatewayOperationEntity("op-1", "upsertContact", "PATCH",
                "/api/v2/contacts/external-id/{externalId}", "model-contact", "model-result",
                null, null, null, false, null, null, List.of());
        return new GatewayEntity("gw", "CrmContact", "svc", "https://acme.crm.example",
                GatewayAuthType.OAuth2ClientCredentials, null, null, null, null, null, null,
                "https://login.crm.example/oauth2/token", null, List.of(upsert),
                false, null, null, false, null, null, null, behaviours);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mappingsOf(GatewayEntity gateway) {
        return (List<Map<String, Object>>) TestDoubles.mappings(gateway, id -> id.equals("model-result") ? RESULT : null).get("mappings");
    }

    @Test
    @SuppressWarnings("unchecked")
    void itHandsOutATokenAndDemandsItThenAnswersASampleOfTheOutput() {
        var mappings = mappingsOf(crm(null));

        var token = (Map<String, Object>) mappings.get(0).get("request");
        assertThat(token).containsEntry("method", "POST").containsEntry("urlPath", "/crmcontact/oauth2/token");
        var upsert = mappings.get(1);
        var request = (Map<String, Object>) upsert.get("request");
        assertThat(request).containsEntry("method", "PATCH")
                .containsEntry("urlPathPattern", "/crmcontact/api/v2/contacts/external-id/[^/]+")
                .containsEntry("headers", Map.of("Authorization", Map.of("equalTo", "Bearer " + TestDoubles.TOKEN)));
        assertThat((Map<String, Object>) upsert.get("response")).containsEntry("status", 200)
                .containsEntry("jsonBody", Map.of("id", "id-1", "success", true));
    }

    @Test
    @SuppressWarnings("unchecked")
    void declaredAnswersAndFailuresComeFirstInTheirOrder() {
        var mappings = mappingsOf(crm(List.of(
                GatewayTestBehaviourEntity.builder().operation("upsertContact").whenBodyContains("falla").status(503)
                        .body("CRM no disponible").build(),
                GatewayTestBehaviourEntity.builder().operation("upsertContact").status(201)
                        .body("{\"id\": \"c-e2e-0001\", \"success\": true}").build())));

        assertThat(mappings).hasSize(4);   // token, failure, fixed answer, default
        assertThat(mappings.get(1)).containsEntry("priority", 1);
        assertThat((Map<String, Object>) mappings.get(1).get("request")).containsEntry("bodyPatterns", List.of(Map.of("contains", "falla")));
        assertThat((Map<String, Object>) mappings.get(1).get("response")).containsEntry("status", 503)
                .containsEntry("body", "CRM no disponible");
        assertThat((Map<String, Object>) mappings.get(2).get("response")).containsEntry("status", 201)
                .containsEntry("headers", Map.of("Content-Type", "application/json"));
        assertThat(mappings.get(3)).containsEntry("priority", 100);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aPathConditionMatchesAnySegmentAndRequiredHeadersAreDemanded() {
        var cancel = new GatewayOperationEntity("op-c", "cancel", "POST",
                "/hotels/{hotelId}/reservations/{reservationId}/cancellations", null, null,
                null, null, null, false, null, null, List.of(
                new io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayParameterEntity("x-hotelid", "header", "string", true),
                new io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayParameterEntity("hotelId", "path", "string", true)));
        var pms = new GatewayEntity("gw-p", "Pms", "svc", "http://pms/rsv/v1", GatewayAuthType.ApiKey,
                null, null, "x-app-key", null, null, null, null, null, List.of(cancel), false, null, null, false, null, null, null,
                List.of(GatewayTestBehaviourEntity.builder().operation("cancel").whenPathContains("OP-RECHAZA").status(409).build()));

        var request = (Map<String, Object>) mappingsOf(pms).get(0).get("request");
        var pattern = java.util.regex.Pattern.compile((String) request.get("urlPathPattern"));

        assertThat(pattern.matcher("/pms/rsv/v1/hotels/HTLPALMA/reservations/OP-RECHAZA/cancellations").matches()).isTrue();
        assertThat(pattern.matcher("/pms/rsv/v1/hotels/HTLPALMA/reservations/OP-1/cancellations").matches()).isFalse();
        assertThat((Map<String, Object>) request.get("headers")).containsKeys("x-app-key", "x-hotelid");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aQueryConditionMatchesOneParameter() {
        var mappings = mappingsOf(crm(List.of(GatewayTestBehaviourEntity.builder().operation("upsertContact")
                .whenQueryIs("corporateIds=8").body("{}").build())));
        assertThat((Map<String, Object>) mappings.get(1).get("request"))
                .containsEntry("queryParameters", Map.of("corporateIds", Map.of("equalTo", "8")));
    }

    @Test
    void theServicesPointAtTheDoubleKeepingTheRealPaths() {
        assertThat(TestDoubles.baseUrlAgainst(crm(null), "http://doubles:8080")).isEqualTo("http://doubles:8080/crmcontact");
        assertThat(TestDoubles.tokenUrlAgainst(crm(null), "http://doubles:8080"))
                .isEqualTo("http://doubles:8080/crmcontact/oauth2/token");
        assertThat(TestDoubles.pathOf("http://localhost:9083/rsv/v1")).isEqualTo("/rsv/v1");
    }
}
