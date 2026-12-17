package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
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
                    new EventCatalog.Consumed("integraciones", "subscription", "BookingCancelled", "estec.booking-cancelled", "BookingCancelled", null)));

    @Test
    @SuppressWarnings("unchecked")
    void theAsyncApiOfAServiceSaysWhatItSendsAndWhatItReceives() {
        var doc = EventCatalog.asyncApi(INVENTORY, "integraciones", id -> id.equals("model-anulada") ? ANULADA : null);

        assertThat(doc).containsEntry("asyncapi", "2.6.0");
        var channels = (Map<String, Map<String, Object>>) doc.get("channels");
        assertThat(channels.get("crs.reserva-anulada")).containsKey("subscribe").doesNotContainKey("publish");
        assertThat(channels.get("estec.booking-cancelled")).containsKey("publish");
        var schemas = (Map<String, Object>) ((Map<String, Object>) doc.get("components")).get("schemas");
        assertThat((Map<String, Object>) schemas.get("ReservaAnulada")).containsEntry("properties", Map.of(
                "localizador", Map.of("type", "string"),
                "cuando", Map.of("type", "string", "format", "date-time")));
    }

    @Test
    void theCatalogueSaysWhoPublishesAndWhoConsumesEachTopic() {
        var md = EventCatalog.markdown(INVENTORY);

        assertThat(md).contains("| frontoffice | `POST /v1/anularestancia` | Anular la estancia | v1 | SISTEMA |");
        assertThat(md).contains("| `crs.reserva-anulada` | ReservaAnulada | integraciones | procesos (workflow ProyectarCancelacion) |");
        assertThat(md).contains("| `estec.booking-cancelled` |  | (outside the system) | integraciones (subscription BookingCancelled) |");
    }
}
