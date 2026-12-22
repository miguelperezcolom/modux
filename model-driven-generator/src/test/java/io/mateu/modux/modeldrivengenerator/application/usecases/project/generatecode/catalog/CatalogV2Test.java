package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The v2 sections of the catalogue (read side, integrations, code tables, personal data) as the
 * app's listings and the Markdown, and the Backstage entities.
 */
class CatalogV2Test {

    private static final SystemCatalog CATALOG = new SystemCatalog("Tienda online",
            List.of(new SystemCatalog.Service("pedidos", "equipo-pedidos", null, 8080,
                            List.of(new SystemCatalog.BoundedContext("Pedidos", "CORE", null))),
                    new SystemCatalog.Service("almacen", null, null, 8081,
                            List.of(new SystemCatalog.BoundedContext("AclTransportista", "GENERIC", null)))),
            List.of(), List.of(),
            List.of(new SystemCatalog.Dependency("almacen", "service", "pedidos", "service", "calls", "ConsultarPedido"),
                    new SystemCatalog.Dependency("almacen", "service", "pedidos", "service", "consumes", "PedidoConfirmado"),
                    new SystemCatalog.Dependency("almacen", "service", "Transportista", "external-system", "uses", "Envios")),
            List.of(new SystemCatalog.ReadModel("PedidosView", "pedidos", "Pedidos", null, "PedidosViewModel", "Document",
                    "Eventual", "Pedido", List.of(new SystemCatalog.Projection("PedidosViewProjection", "events",
                    List.of("PedidoCreado", "PedidoConfirmado"), null)))),
            List.of(new SystemCatalog.QueryService("PedidosQueries", "pedidos", "Pedidos", null,
                    List.of(new SystemCatalog.QueryOperation("listar", "Page", "Filtro", "PedidosViewModel", null)))),
            List.of(new SystemCatalog.ExternalSystem("Transportista", null, null, "REST", "OUTBOUND", "Envios",
                    "http://localhost:9091", "ApiKey", "doubles/mappings/envios.json",
                    List.of(new SystemCatalog.GatewayOperation("crearEnvio", "POST", "/shipments", "EnvioRequest", null, 3000, 2)),
                    List.of(), List.of(),
                    List.of(new SystemCatalog.Acl("AclTransportista", "almacen", List.of("Enviar"), List.of("PedidoAEnvio"))),
                    List.of("almacen"))),
            List.of(new SystemCatalog.Mapping("PedidoAEnvio", "Pedido", "EnvioRequest", List.of("almacen.Enviar"),
                    List.of("Transportista"), List.of(new SystemCatalog.MappingRule("provincia", "region", "LOOKUP", "M=MAD; B=BCN"),
                    new SystemCatalog.MappingRule("fecha", "date", "FORMAT_DATE", "yyyyMMdd")))),
            List.of(new SystemCatalog.CodeTable("Motivo", "Motivos", "pedidos", "Pedidos", true, List.of("color"), null)),
            List.of(new SystemCatalog.CodeList("Estado", List.of("ABIERTO", "CERRADO (Cerrado)"), List.of("Pedido.estado"))),
            List.of(SystemCatalogBuilder.lookup("PedidoAEnvio", "provincia", "region", List.of("Transportista"), "M=MAD; B=BCN;*=OTRA")),
            List.of(new SystemCatalog.PersonalData("event", "PedidoConfirmado", "pedidos", "cliente.email", "PII", "HASH")));

    private static final EventCatalog.Inventory INVENTORY = new EventCatalog.Inventory("Tienda online", List.of(), List.of(), List.of());

    @Test
    void aLookupTableReadsItsPairsAndItsFallback() {
        var lookup = SystemCatalogBuilder.lookup("m", "a", "b", List.of(), " DBL = DBLK ;SGL=SNGK; *=X ; broken");
        assertThat(lookup.entries()).containsExactly(new SystemCatalog.LookupEntry("DBL", "DBLK"),
                new SystemCatalog.LookupEntry("SGL", "SNGK"));
        assertThat(lookup.fallback()).isEqualTo("X");
        assertThat(SystemCatalogBuilder.lookup("m", "a", "b", List.of(), null).entries()).isEmpty();
    }

    @Test
    void theNewSectionsAreListingsOnlyWhenTheSystemHasThem() {
        var tables = CatalogTables.of(INVENTORY, CATALOG);
        assertThat(tables).extracting(CatalogTables.Table::id).containsSequence("workflows", "readModels", "queryServices",
                "externalSystems", "gatewayOperations", "mappings", "codeTables", "enums", "lookups", "personalData",
                "dependencies", "search");
        tables.forEach(t -> t.rows().forEach(r -> assertThat(r).hasSize(t.columns().size())));
        var lookups = tables.stream().filter(t -> t.id().equals("lookups")).findFirst().orElseThrow().rows();
        assertThat(lookups).containsExactly(
                List.of("PedidoAEnvio", "provincia → region", "M", "MAD", "Transportista"),
                List.of("PedidoAEnvio", "provincia → region", "B", "BCN", "Transportista"),
                List.of("PedidoAEnvio", "provincia → region", "(any other)", "OTRA", "Transportista"));
        var readModels = tables.stream().filter(t -> t.id().equals("readModels")).findFirst().orElseThrow().rows();
        assertThat(readModels.get(0)).contains("PedidosViewProjection ← events PedidoCreado, PedidoConfirmado");

        // a system with none of them keeps the v1 menu
        var empty = CatalogTables.of(INVENTORY, new SystemCatalog("x", List.of(), List.of(), List.of(), List.of()));
        assertThat(empty).extracting(CatalogTables.Table::id).doesNotContain("readModels", "externalSystems", "lookups");
    }

    @Test
    void theMarkdownHasASectionPerKind() {
        var md = SystemCatalogMarkdown.markdown(CATALOG);
        assertThat(md).contains("## Read models and projections", "| PedidosView | pedidos | Pedidos | Document | Eventual | Pedido |",
                "## External systems and ACLs", "### Transportista", "test double `doubles/mappings/envios.json`",
                "| crearEnvio | `POST /shipments` | EnvioRequest |  | 3000 ms | 2 |",
                "- ACL **AclTransportista** (almacen): Enviar — mappings PedidoAEnvio",
                "| PedidoAEnvio | Pedido → EnvioRequest | 2 | LOOKUP, FORMAT_DATE | Transportista |",
                "## Code tables", "| Motivos (Motivo) | pedidos | Pedidos | yes | color |", "| *(any other)* | OTRA |",
                "## Personal data", "| PII | event | PedidoConfirmado | pedidos | cliente.email | HASH |");
    }

    @Test
    void backstageGetsTheSystemAComponentPerServiceAndExternalSystemAndTheirApis() {
        var entities = BackstageCatalog.entities(CATALOG, Set.of("pedidos"), Set.of("pedidos"));
        assertThat(entities).extracting(e -> e.get("kind") + ":" + ((java.util.Map<?, ?>) e.get("metadata")).get("name"))
                .containsExactly("System:Tienda-online", "Component:pedidos", "Component:almacen", "API:pedidos-openapi",
                        "API:pedidos-asyncapi", "Component:Transportista");
        @SuppressWarnings("unchecked")
        var almacen = (java.util.Map<String, Object>) entities.get(2).get("spec");
        assertThat(almacen.get("owner")).isEqualTo("unknown");
        assertThat(almacen.get("consumesApis")).isEqualTo(List.of("pedidos-openapi", "pedidos-asyncapi"));
        assertThat(almacen.get("dependsOn")).isEqualTo(List.of("component:pedidos", "component:Transportista"));
        @SuppressWarnings("unchecked")
        var system = (java.util.Map<String, Object>) entities.get(0).get("spec");
        assertThat(system.get("owner")).isEqualTo("equipo-pedidos");
        assertThat(BackstageCatalog.tag("AclTransportista_v2")).isEqualTo("acltransportista-v2");
    }
}
