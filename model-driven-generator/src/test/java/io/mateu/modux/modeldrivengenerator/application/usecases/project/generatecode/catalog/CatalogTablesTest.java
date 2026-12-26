package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The catalogue flattened into the listings of the generated catalogue app. */
class CatalogTablesTest {

    private static final SystemCatalog CATALOG = new SystemCatalog("tienda",
            List.of(new SystemCatalog.Service("pedidos", "equipo-pedidos", null, 8080,
                    List.of(new SystemCatalog.BoundedContext("pedidos", "CORE", null)))),
            List.of(new SystemCatalog.Aggregate("Pedido", null, "pedidos", "pedidos", "Un pedido\tcon tab", "JPA",
                    List.of(new SystemCatalog.Field("email", "string", true, false, false, "PII")),
                    List.of(new SystemCatalog.Invariant("ImportePositivo", null,
                            List.of(new SystemCatalog.Condition("importe > 0", null, "Debe ser positivo", false)))),
                    new SystemCatalog.Lifecycle("estado", "Borrador", List.of("Borrador", "Confirmado"),
                            List.of(new SystemCatalog.Transition("Borrador", "Confirmado", "Confirmar", null, null))),
                    List.of(new SystemCatalog.Command("Confirmar", "UPDATE", null, null, null, List.of("PedidoConfirmado"))),
                    List.of("PedidoConfirmado"))),
            List.of(),
            List.of(new SystemCatalog.Dependency("almacen", "service", "pedidos", "service", "calls", "ConsultarPedido")));

    private static final EventCatalog.Inventory INVENTORY = new EventCatalog.Inventory("tienda",
            List.of(new EventCatalog.Api("pedidos", "ConsultarPedido", null, "GET", "/v1/pedidos", "v1", null, null, List.of("vendedor"))),
            List.of(new EventCatalog.Published("pedidos", "PedidoConfirmado", "tienda.pedido-confirmado", null, null)),
            List.of());

    private static CatalogTables.Table table(String id) {
        return CatalogTables.of(INVENTORY, CATALOG).stream().filter(t -> t.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void everySectionIsAListingWithItsColumnsAndRows() {
        var tables = CatalogTables.of(INVENTORY, CATALOG);
        assertThat(tables).extracting(CatalogTables.Table::className).containsExactly("ServicesListing", "ApisListing",
                "EventsListing", "AggregatesListing", "FieldsListing", "InvariantsListing", "CommandsListing",
                "TransitionsListing", "WorkflowsListing", "DependenciesListing", "SearchListing");
        tables.forEach(t -> t.rows().forEach(r -> assertThat(r).hasSize(t.columns().size())));

        assertThat(table("apis").rows()).containsExactly(List.of("pedidos", "GET", "/v1/pedidos", "ConsultarPedido", "v1", "vendedor"));
        assertThat(table("invariants").rows().get(0)).containsExactly("Pedido", null, "ImportePositivo", "importe > 0", "Debe ser positivo");
        assertThat(table("commands").rows().get(0)).contains("Confirmar", "Borrador → Confirmado", "PedidoConfirmado");
        assertThat(table("fields").rows().get(0)).containsExactly("Pedido", "email", "string", "yes", null, "PII");
        assertThat(table("events").rows().get(0)).containsExactly("tienda.pedido-confirmado", "PedidoConfirmado", "pedidos", null);
    }

    @Test
    void theSearchListingHoldsEveryRowNamedAfterItsAggregate() {
        var search = table("search").rows();
        assertThat(search).contains(List.of("Invariants", "Pedido.ImportePositivo",
                "Invariant: ImportePositivo · Condition: importe > 0 · Message: Debe ser positivo"));
        assertThat(search).anySatisfy(r -> assertThat(r.get(1)).isEqualTo("Pedido.Confirmar"));
        assertThat(search).anySatisfy(r -> assertThat(r).containsExactly("Dependencies", "almacen",
                "From (kind): service · Kind: calls · To: pedidos · To (kind): service · Via: ConsultarPedido"));
    }

    @Test
    void aTableTravelsAsTabSeparatedLinesWithItsTabsAndNewlinesEscaped() {
        var tsv = CatalogTables.tsv(table("aggregates"));
        assertThat(tsv.lines()).singleElement()
                .satisfies(line -> assertThat(line.split("\t", -1)).hasSize(9).contains("Un pedido\\tcon tab", "Borrador, Confirmado"));
    }
}
