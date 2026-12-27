package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.model.vo.ModelFieldValidationType;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldValidationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.storage.ModelYaml;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** One inventory of what the system offers and exchanges, two projections: AsyncAPI per service and the catalogue. */
class EventCatalogTest {

    private static final ModelEntity ANULADA = new ModelEntity("model-anulada", "ReservaAnulada", List.of(
            new ModelFieldEntity("f-loc", "localizador", true, FieldDataType.string, null, false, null, List.of()),
            new ModelFieldEntity("f-at", "cuando", true, FieldDataType.dateTime, null, false, null, List.of())),
            List.of(), null);

    private static final EventCatalog.Inventory INVENTORY = new EventCatalog.Inventory("crs-pms-crm",
            List.of(new EventCatalog.Api("frontoffice", "AnularEstancia", "Anular la estancia", "POST", "/v1/anularestancia",
                    "v1", "model-x", "model-y", List.of("SISTEMA"))),
            List.of(new EventCatalog.Published("integraciones", "ReservaAnulada", "crs.reserva-anulada", "model-anulada", "El CRS canceló")),
            List.of(new EventCatalog.Consumed("procesos", "workflow", "ProyectarCancelacion", "crs.reserva-anulada", "ReservaAnulada", "model-anulada"),
                    new EventCatalog.Consumed("integraciones", "subscription", "BookingCancelled", "crs.booking-cancelled", "BookingCancelled", null)));

    @Test
    @SuppressWarnings("unchecked")
    void theAsyncApiOfAServiceSaysWhatItSendsAndWhatItReceives() {
        var doc = EventCatalog.asyncApi(INVENTORY, "integraciones", id -> id.equals("model-anulada") ? ANULADA : null);

        assertThat(doc).containsEntry("asyncapi", "2.6.0");
        var channels = (Map<String, Map<String, Object>>) doc.get("channels");
        assertThat(channels.get("crs.reserva-anulada")).containsKey("subscribe").doesNotContainKey("publish");
        assertThat(channels.get("crs.booking-cancelled")).containsKey("publish");
        var schemas = (Map<String, Object>) ((Map<String, Object>) doc.get("components")).get("schemas");
        assertThat((Map<String, Object>) schemas.get("ReservaAnulada")).containsEntry("properties", Map.of(
                "localizador", Map.of("type", "string"),
                "cuando", Map.of("type", "string", "format", "date-time")));
    }

    @Test
    void matchConsumerSchemasByTopicAndEventTogether() {
        var wire = new EventCatalog.WireEvent("crs.reserva-anulada", "ReservaAnulada");
        var schema = Map.<String, Object>of("type", "record", "name", "ReservaAnulada", "fields", List.of());
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var inventory = new EventCatalog.Inventory("demo", List.of(), List.of(),
                List.of(new EventCatalog.Consumed("reader", "subscription", "Cancel", wire.topic(), wire.name(), null)));
        for (var key : List.of(wire, new EventCatalog.WireEvent("other", wire.name()),
                new EventCatalog.WireEvent(wire.topic(), "Other"))) {
            var api = EventCatalog.asyncApi(inventory, "reader", id -> null, Map.of(key, schema));
            var message = mapper.valueToTree(api).at("/components/messages/ReservaAnulada");
            assertThat(message.has("schemaFormat")).isEqualTo(key.equals(wire));
        }
    }

    @Test
    void theCatalogueSaysWhoPublishesAndWhoConsumesEachTopic() {
        var md = EventCatalog.markdown(INVENTORY);

        assertThat(md).contains("| frontoffice | `POST /v1/anularestancia` | Anular la estancia | v1 | SISTEMA |");
        assertThat(md).contains("| `crs.reserva-anulada` | ReservaAnulada | integraciones | procesos (workflow ProyectarCancelacion) |");
        assertThat(md).contains("| `crs.booking-cancelled` |  | (outside the system) | integraciones (subscription BookingCancelled) |");
    }

    // ── OpenAPI: the contract the generated controllers serve, and what Spectral asks of it ──────────

    private static final ModelEntity ANULAR = new ModelEntity("model-x", "AnularEstancia", List.of(
            new ModelFieldEntity("f-loc", "localizador", true, FieldDataType.string, null, false, null, List.of(
                    new ModelFieldValidationEntity("v1", ModelFieldValidationType.NotBlank, null),
                    new ModelFieldValidationEntity("v2", ModelFieldValidationType.Size, "max=12"))),
            new ModelFieldEntity("f-noches", "noches", true, FieldDataType.integer, null, false, null, List.of(
                    new ModelFieldValidationEntity("v3", ModelFieldValidationType.Min, "1"))),
            new ModelFieldEntity("f-hotel", "hotel", false, null, "model-hotel", false, null, List.of()),
            new ModelFieldEntity("f-email", "email", true, FieldDataType.string, null, false, null, List.of(
                    new ModelFieldValidationEntity("v4", ModelFieldValidationType.Email, null)))),
            List.of(), null);

    private static final ModelEntity ANULADA_OUT = new ModelEntity("model-y", "EstanciaAnulada", List.of(
            new ModelFieldEntity("f-id", "estanciaId", true, FieldDataType.string, null, false, null, List.of())),
            List.of(), null);

    private static ModelEntity model(String id) {
        return switch (id) {
            case "model-x" -> ANULAR;
            case "model-y" -> ANULADA_OUT;
            default -> null;
        };
    }

    private static EventCatalog.Inventory inventory(String authentication, List<String> roles, List<EventCatalog.Server> servers) {
        return new EventCatalog.Inventory("crs-pms-crm",
                List.of(new EventCatalog.Api("frontoffice", "AnularEstancia", "Anular la estancia", "POST", "/v1/anularestancia",
                        "v1", "model-x", "model-y", roles),
                        new EventCatalog.Api("frontoffice", "Ping", null, "POST", "/v1/ping", "v1", null, null, List.of())),
                List.of(), List.of(),
                new EventCatalog.Contracts(Map.of("frontoffice", new EventCatalog.ServiceContract("equipo recepción", servers)),
                        Map.of("frontoffice/AnularEstancia", "Anula una estancia que aún no ha empezado."), authentication, true));
    }

    @Test
    @SuppressWarnings("unchecked")
    void theOpenApiBodyIsTheCommandTheControllerTakesWithTheModelsValidations() {
        var doc = EventCatalog.openApi(inventory(EventCatalog.Contracts.BASIC, List.of("SISTEMA"), List.of()), "frontoffice",
                EventCatalogTest::model);

        var schemas = (Map<String, Map<String, Object>>) ((Map<String, Object>) doc.get("components")).get("schemas");
        var command = schemas.get("AnularEstanciaCommand");
        var properties = (Map<String, Map<String, Object>>) command.get("properties");
        assertThat(properties.get("localizador")).containsEntry("type", "string").containsEntry("minLength", 1).containsEntry("maxLength", 12);
        assertThat(properties.get("noches")).containsEntry("format", "int32").containsEntry("minimum", 1L);
        // a reference travels as its id, as in the generated record
        assertThat(properties).containsKey("hotelId").doesNotContainKey("hotel");
        assertThat(properties.get("hotelId")).containsEntry("maxLength", 255);
        assertThat(properties.get("email")).containsEntry("format", "email");
        assertThat((List<String>) command.get("required")).containsExactly("localizador");
        assertThat(schemas).containsKeys("AnularEstanciaResult", "Problem");
        // without an input model the record has its one id field
        assertThat((Map<String, Object>) ((Map<String, Object>) schemas.get("PingCommand").get("properties")).get("id"))
                .containsEntry("format", "int64");
    }

    @Test
    @SuppressWarnings("unchecked")
    void inASystemWithALoginAnOperationWithoutRolesStillNeedsASignedInCallerUnlessItIsPublic() {
        var doc = EventCatalog.openApi(new EventCatalog.Inventory("crs-pms-crm",
                List.of(new EventCatalog.Api("frontoffice", "Consultar", null, "POST", "/v1/consultar", "v1", null, null, List.of(), true),
                        new EventCatalog.Api("frontoffice", "Precio", null, "POST", "/v1/precio", "v1", null, null, List.of(), false)),
                List.of(), List.of(), new EventCatalog.Contracts(Map.of(), Map.of(), EventCatalog.Contracts.BASIC, true)),
                "frontoffice", EventCatalogTest::model);

        var paths = (Map<String, Map<String, Map<String, Object>>>) doc.get("paths");
        var signedIn = paths.get("/v1/consultar").get("post");
        assertThat(signedIn.get("security")).isEqualTo(List.of(Map.of("basicAuth", List.of())));
        assertThat((Map<String, Object>) signedIn.get("responses")).containsKey("401").doesNotContainKey("403");
        assertThat(signedIn).doesNotContainKeys("x-public", "x-roles");
        var open = paths.get("/v1/precio").get("post");
        assertThat(open.get("security")).isEqualTo(List.of(Map.of()));
        assertThat(open).containsEntry("x-public", true);
    }

    @Test
    @SuppressWarnings("unchecked")
    void anOperationSaysWhoMayCallItAndWhatItAnswersWhenRefused() {
        var doc = EventCatalog.openApi(inventory(EventCatalog.Contracts.BEARER, List.of("SISTEMA"), List.of()), "frontoffice",
                EventCatalogTest::model);

        var paths = (Map<String, Map<String, Map<String, Object>>>) doc.get("paths");
        var secured = paths.get("/v1/anularestancia").get("post");
        assertThat(secured.get("security")).isEqualTo(List.of(Map.of("bearerAuth", List.of())));
        assertThat((Map<String, Object>) secured.get("responses")).containsKeys("200", "400", "401", "403", "500");
        assertThat(secured).containsEntry("description", "Anula una estancia que aún no ha empezado.")
                .containsEntry("tags", List.of("frontoffice"));
        var open = paths.get("/v1/ping").get("post");
        assertThat(open.get("security")).isEqualTo(List.of(Map.of()));
        assertThat((Map<String, Object>) open.get("responses")).doesNotContainKeys("401", "403");
        var schemes = (Map<String, Map<String, Object>>) ((Map<String, Object>) doc.get("components")).get("securitySchemes");
        assertThat(schemes.get("bearerAuth")).containsEntry("scheme", "bearer").containsEntry("bearerFormat", "JWT");
        assertThat((Map<String, Object>) doc.get("info")).containsEntry("contact", Map.of("name", "equipo recepción"));
    }

    @Test
    void withoutAnIdentityProviderTheContractNamesTheDevelopmentLogin() {
        var doc = EventCatalog.openApi(inventory(EventCatalog.Contracts.BASIC, List.of("SISTEMA"), List.of()), "frontoffice",
                EventCatalogTest::model);

        assertThat(doc.get("components").toString()).contains("basicAuth", "local development login");
    }

    @Test
    void theYamlKeepsAnExplicitPublicSecurityAndTheServersAudience() throws Exception {
        var doc = EventCatalog.openApi(inventory(EventCatalog.Contracts.BASIC, List.of(),
                List.of(new EventCatalog.Server("api.recepcion.example", "PROD", "via the gateway"))), "frontoffice",
                EventCatalogTest::model);

        var yaml = ModelYaml.writer().writeValueAsString(doc);

        // the writer leaves empty and false values out: these two must survive it
        assertThat(yaml).contains("security:\n      - {}", "x-internal: false",
                "url: \"https://api.recepcion.example\"", "description: \"Production: via the gateway\"");
        assertThat(yaml).doesNotContain("securitySchemes");
    }

    @Test
    @SuppressWarnings("unchecked")
    void theAsyncApiNamesItsBrokerTagsAndDescribesEveryOperation() {
        var doc = EventCatalog.asyncApi(INVENTORY, "integraciones", id -> id.equals("model-anulada") ? ANULADA : null);

        assertThat(doc).containsKeys("servers", "tags");
        var channels = (Map<String, Map<String, Map<String, Object>>>) doc.get("channels");
        assertThat(channels.get("crs.reserva-anulada").get("subscribe").get("description").toString())
                .startsWith("integraciones publishes ReservaAnulada on crs.reserva-anulada.");
        assertThat(channels.get("crs.booking-cancelled").get("publish")).containsKey("description");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aMessageConsumedTwiceLeavesNoUnusedSchema() {
        var other = new ModelEntity("model-other", "OtraForma", List.of(
                new ModelFieldEntity("f-x", "x", true, FieldDataType.string, null, false, null, List.of())), List.of(), null);
        var inventory = new EventCatalog.Inventory("p", List.of(), List.of(), List.of(
                new EventCatalog.Consumed("reporting", "subscription", "A", "t", "ReservaAnulada", "model-anulada"),
                new EventCatalog.Consumed("reporting", "subscription", "B", "t2", "ReservaAnulada", "model-other")));

        var doc = EventCatalog.asyncApi(inventory, "reporting", id -> id.equals("model-anulada") ? ANULADA : other);

        var schemas = (Map<String, Object>) ((Map<String, Object>) doc.get("components")).get("schemas");
        assertThat(schemas).containsOnlyKeys("ReservaAnulada");
    }
}
