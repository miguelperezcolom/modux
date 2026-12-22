package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.model.vo.PiiClassification;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.usecase.vo.UseCaseStepType;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.InvariantConditionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.InvariantEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.LifecycleEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.LifecycleTransitionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.OperationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseStepEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowStepEntity;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A small shop: {@code pedidos} holds the Pedido aggregate (lifecycle, invariant, a personal-data
 * field, a command that registers an event); {@code almacen} calls a use case of {@code pedidos},
 * subscribes to its event and uses an external carrier; a workflow starts on that event and runs
 * a use case of {@code almacen}.
 */
class SystemCatalogBuilderTest {

    private final List<Object> elements = new ArrayList<>();

    private final SystemCatalogBuilder.Lookup lookup = new SystemCatalogBuilder.Lookup() {
        @Override
        public <T> Optional<T> byId(String id, Class<T> type) {
            return elements.stream().filter(type::isInstance).map(type::cast)
                    .filter(e -> e instanceof Identifiable i && id.equals(i.id())).findFirst();
        }

        @Override
        public <T> List<T> all(Class<T> type) {
            return elements.stream().filter(type::isInstance).map(type::cast).toList();
        }
    };

    private static ModelFieldEntity field(String name, FieldDataType type, PiiClassification pii, Boolean identifier) {
        return new ModelFieldEntity("f-" + name, name, true, type, null, false, null, List.of(), pii, null,
                null, null, identifier, null, null, null, null);
    }

    private SystemCatalog build() {
        elements.add(new ModelEntity("m-pedido", "PedidoModel", List.of(
                field("id", FieldDataType.string, null, true),
                field("email", FieldDataType.string, PiiClassification.PII, null),
                field("importe", FieldDataType.money, PiiClassification.NONE, null)), List.of(), null));
        var confirmar = new OperationEntity("op-confirmar", "Confirmar", null, null, null, null,
                "PedidoConfirmado", "UPDATE", false, null, null, "Confirma el pedido");
        elements.add(AggregateEntity.builder().id("ag-pedido").name("Pedido").modelId("m-pedido")
                .operations(List.of(confirmar))
                .invariants(List.of(new InvariantEntity("inv-1", "ImportePositivo",
                        List.of(new InvariantConditionEntity("c1", "importe > 0", false, null, "El importe debe ser positivo")), null)))
                .lifecycle(new LifecycleEntity("estado", "Borrador", List.of("Borrador", "Confirmado"),
                        List.of(new LifecycleTransitionEntity("t1", "Borrador", "Confirmado", "op-confirmar", null, null))))
                .build());
        elements.add(new DomainEventEntity("ev-confirmado", "PedidoConfirmado", null, false, null, "tienda.pedido-confirmado",
                null, null, null, null, false, null, null, "v1", null, false, null, null));
        elements.add(UseCaseEntity.builder().id("uc-consultar").name("ConsultarPedido").build());
        elements.add(UseCaseEntity.builder().id("uc-reservar").name("ReservarStock").steps(List.of(
                new UseCaseStepEntity("s1", "consultar", UseCaseStepType.CallUseCase, null, null, null, null, null, "uc-consultar", null),
                new UseCaseStepEntity("s2", "enviar", UseCaseStepType.CallGateway, null, null, "gw-transportista", null, null, null, null))).build());
        elements.add(new GatewayEntity("gw-transportista", "TransportistaGateway", null, null, null, null, null, null,
                null, null, null, null, null, List.of(), false, null, null, false, null, null, null));
        elements.add(ExternalSystemEntity.builder().id("ext-1").name("Transportista").gatewayId("gw-transportista").build());
        var pedidos = BoundedContextEntity.builder().id("bc-pedidos").name("pedidos").aggregateIds(List.of("ag-pedido"))
                .useCaseIds(List.of("uc-consultar")).domainEventIds(List.of("ev-confirmado")).build();
        var almacen = BoundedContextEntity.builder().id("bc-almacen").name("almacen").useCaseIds(List.of("uc-reservar")).build();
        elements.add(pedidos);
        elements.add(almacen);
        elements.add(WorkflowEntity.builder().id("wf-1").name("PrepararPedido").triggerEvent("PedidoConfirmado")
                .steps(List.of(WorkflowStepEntity.builder().id("st-1").name("reservar").targetUseCaseId("uc-reservar").build()))
                .build());

        var servicePedidos = ServiceEntity.builder().id("sv-pedidos").name("pedidos").owner("equipo-pedidos").port(8080).build();
        var serviceAlmacen = ServiceEntity.builder().id("sv-almacen").name("almacen").port(8081).build();
        var inventory = new EventCatalog.Inventory("tienda", List.of(),
                List.of(new EventCatalog.Published("pedidos", "PedidoConfirmado", "tienda.pedido-confirmado", null, null)),
                List.of(new EventCatalog.Consumed("almacen", "subscription", "AlPedidoConfirmado", "tienda.pedido-confirmado", "PedidoConfirmado", null)));
        return new SystemCatalogBuilder(lookup, sv -> sv.name().equals("pedidos") ? List.of(pedidos) : List.of(almacen))
                .build("tienda", List.of(servicePedidos, serviceAlmacen), inventory, lookup.all(WorkflowEntity.class));
    }

    @Test
    void anAggregateCarriesItsFieldsInvariantsLifecycleCommandsAndEvents() {
        var catalog = build();

        assertThat(catalog.services()).extracting(SystemCatalog.Service::name, SystemCatalog.Service::owner)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("pedidos", "equipo-pedidos"),
                        org.assertj.core.groups.Tuple.tuple("almacen", null));
        var pedido = catalog.aggregates().get(0);
        assertThat(pedido.name()).isEqualTo("Pedido");
        assertThat(pedido.service()).isEqualTo("pedidos");
        assertThat(pedido.fields()).extracting(SystemCatalog.Field::name).containsExactly("id", "email", "importe");
        assertThat(pedido.fields().get(0).identifier()).isTrue();
        assertThat(pedido.fields().get(1).classification()).isEqualTo("PII");
        assertThat(pedido.fields().get(2).classification()).isNull();
        assertThat(pedido.fields().get(2).type()).isEqualTo("money");
        assertThat(pedido.invariants()).singleElement().satisfies(inv -> {
            assertThat(inv.name()).isEqualTo("ImportePositivo");
            assertThat(inv.conditions().get(0).expression()).isEqualTo("importe > 0");
            assertThat(inv.conditions().get(0).message()).isEqualTo("El importe debe ser positivo");
        });
        assertThat(pedido.lifecycle().stateField()).isEqualTo("estado");
        assertThat(pedido.lifecycle().transitions()).singleElement()
                .satisfies(t -> assertThat(t.command()).isEqualTo("Confirmar"));
        assertThat(pedido.commands()).singleElement().satisfies(c -> {
            assertThat(c.name()).isEqualTo("Confirmar");
            assertThat(c.emits()).containsExactly("PedidoConfirmado");
            assertThat(c.description()).isEqualTo("Confirma el pedido");
        });
        assertThat(pedido.events()).containsExactly("PedidoConfirmado");
    }

    @Test
    void theDependencyGraphComesFromStepsSubscriptionsAndWorkflows() {
        var catalog = build();

        assertThat(catalog.dependencies()).extracting(d -> d.from() + " -" + d.kind() + "-> " + d.to() + " (" + d.via() + ")")
                .containsExactlyInAnyOrder(
                        "almacen -calls-> pedidos (ConsultarPedido)",
                        "almacen -uses-> Transportista (TransportistaGateway)",
                        "almacen -consumes-> pedidos (PedidoConfirmado)",
                        "PrepararPedido -triggered-by-> pedidos (PedidoConfirmado)",
                        "PrepararPedido -orchestrates-> almacen (ReservarStock)");
        assertThat(catalog.workflows()).singleElement().satisfies(w -> {
            assertThat(w.triggerEvent()).isEqualTo("PedidoConfirmado");
            assertThat(w.useCases()).containsExactly("ReservarStock");
            assertThat(w.steps()).singleElement().satisfies(st -> assertThat(st.useCase()).isEqualTo("ReservarStock"));
        });
        // the carrier is used by almacen, through its gateway: an ACL of almacen towards it
        assertThat(catalog.externalSystems()).singleElement().satisfies(x -> {
            assertThat(x.name()).isEqualTo("Transportista");
            assertThat(x.usedBy()).containsExactly("almacen");
            assertThat(x.acls()).singleElement().satisfies(acl -> assertThat(acl.useCases()).containsExactly("ReservarStock"));
        });
        assertThat(catalog.personalData()).extracting(p -> p.kind() + " " + p.element() + " " + p.field())
                .containsExactly("aggregate Pedido email");
    }

    @Test
    void theJsonKeepsTheExistingKeysAndTheMarkdownDrawsTheLifecycleAndTheGraph() {
        var catalog = build();
        var inventory = new EventCatalog.Inventory("tienda", List.of(), List.of(), List.of());

        var json = SystemCatalogMarkdown.json(inventory, catalog);
        assertThat(json.keySet()).containsExactly("project", "apis", "topics", "catalogVersion", "services",
                "aggregates", "workflows", "dependencies", "readModels", "queryServices", "externalSystems", "mappings",
                "codeTables", "enums", "lookups", "personalData", "contracts", "scorecards");
        assertThat(json.toString()).doesNotContain("empty=");

        var md = SystemCatalogMarkdown.markdown(catalog);
        assertThat(md).contains("## Services", "| pedidos | equipo-pedidos |", "## Aggregates", "### Pedido",
                "- **ImportePositivo**: `importe > 0` — El importe debe ser positivo",
                "stateDiagram-v2", "[*] --> Borrador", "Borrador --> Confirmado : Confirmar",
                "| Confirmar | UPDATE |  | Borrador → Confirmado | PedidoConfirmado |",
                "flowchart LR", "workflow_PrepararPedido{{\"PrepararPedido\"}}",
                "service_almacen -->|calls| service_pedidos");
    }
}
