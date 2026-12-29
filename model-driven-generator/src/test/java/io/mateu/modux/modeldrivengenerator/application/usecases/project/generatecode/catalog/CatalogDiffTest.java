package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** What changed between two catalogues, and how bad it is for consumers and data. */
class CatalogDiffTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static JsonNode catalog(String json) throws Exception {
        return JSON.readTree(json.replace('\'', '"'));
    }

    private static final String BEFORE = """
            {'services': [{'name': 'pedidos'}, {'name': 'avisos'}],
             'apis': [{'service': 'pedidos', 'useCase': 'CrearPedido', 'method': 'POST', 'path': '/v1/pedidos', 'roles': ['VENDEDOR', 'ADMIN']},
                      {'service': 'pedidos', 'useCase': 'Borrar', 'method': 'DELETE', 'path': '/v1/pedidos'}],
             'topics': {'tienda.pedido-creado': {'event': 'PedidoCreado', 'producers': ['pedidos']},
                        'crm.contacto': {'event': 'ContactoCambiado', 'consumers': ['pedidos (subscription x)']}},
             'contracts': [
               {'kind': 'api', 'name': 'pedidos CrearPedido',
                'request': [{'name': 'cliente', 'type': 'string', 'required': true}, {'name': 'nota', 'type': 'string', 'required': false}],
                'response': [{'name': 'id', 'type': 'string', 'required': true}, {'name': 'total', 'type': 'money', 'required': false}]},
               {'kind': 'event', 'name': 'PedidoCreado', 'topic': 'tienda.pedido-creado',
                'response': [{'name': 'id', 'type': 'string'}, {'name': 'email', 'type': 'string'}]}],
             'aggregates': [{'name': 'Pedido', 'persistence': 'JPA',
                'fields': [{'name': 'id', 'type': 'string', 'required': true}, {'name': 'importe', 'type': 'money'}, {'name': 'notas', 'type': 'string'}],
                'commands': [{'name': 'Confirmar'}, {'name': 'Anular'}],
                'lifecycle': {'states': ['Borrador', 'Confirmado', 'Archivado']},
                'invariants': [{'name': 'ImportePositivo'}]}]}
            """;

    private static final String AFTER = """
            {'services': [{'name': 'pedidos'}, {'name': 'facturas'}],
             'apis': [{'service': 'pedidos', 'useCase': 'CrearPedido', 'method': 'POST', 'path': '/v1/pedidos', 'roles': ['VENDEDOR', 'SUPERVISOR']},
                      {'service': 'pedidos', 'useCase': 'Consultar', 'method': 'GET', 'path': '/v1/pedidos'}],
             'topics': {'tienda.pedidos': {'event': 'PedidoCreado', 'producers': ['pedidos']}},
             'contracts': [
               {'kind': 'api', 'name': 'pedidos CrearPedido',
                'request': [{'name': 'cliente', 'type': 'string', 'required': true}, {'name': 'canal', 'type': 'string', 'required': true},
                            {'name': 'cupon', 'type': 'string', 'required': false}],
                'response': [{'name': 'id', 'type': 'integer', 'required': true}]},
               {'kind': 'event', 'name': 'PedidoCreado', 'topic': 'tienda.pedidos',
                'response': [{'name': 'id', 'type': 'string'}, {'name': 'canal', 'type': 'string'}]}],
             'aggregates': [{'name': 'Pedido', 'persistence': 'JPA',
                'fields': [{'name': 'id', 'type': 'string', 'required': true}, {'name': 'importe', 'type': 'number'},
                           {'name': 'canal', 'type': 'string', 'required': true}, {'name': 'cupon', 'type': 'string'}],
                'commands': [{'name': 'Confirmar'}, {'name': 'Reabrir'}],
                'lifecycle': {'states': ['Borrador', 'Confirmado', 'Cerrado']},
                'invariants': [{'name': 'ImportePositivo'}, {'name': 'CanalConocido'}]},
              {'name': 'Factura', 'fields': []}]}
            """;

    @Test
    void eachChangeIsClassifiedForItsConsumersAndItsData() throws Exception {
        var changes = CatalogDiff.diff(catalog(BEFORE), catalog(AFTER));
        var lines = changes.stream().map(c -> c.level() + " " + c.area() + " " + c.element() + ": " + c.change()).toList();

        assertThat(lines).contains(
                "BREAKING service avisos: removed",
                "SAFE service facturas: added",
                "BREAKING api pedidos Borrar: removed (DELETE /v1/pedidos)",
                "SAFE api pedidos Consultar: added (GET /v1/pedidos)",
                "BREAKING api pedidos CrearPedido: role ADMIN may no longer call it",
                "SAFE api pedidos CrearPedido: role SUPERVISOR may call it",
                "BREAKING api pedidos CrearPedido: request: required field canal added",
                "SAFE api pedidos CrearPedido: request: optional field cupon added",
                "SAFE api pedidos CrearPedido: request: field nota no longer read",
                "BREAKING api pedidos CrearPedido: response: field id changed type string → integer",
                "BREAKING api pedidos CrearPedido: response: field total removed",
                "BREAKING event PedidoCreado: moved from topic tienda.pedido-creado to tienda.pedidos",
                "BREAKING event PedidoCreado: payload: field email removed",
                "SAFE event PedidoCreado: payload: field canal added",
                "BREAKING aggregate Pedido: field notas removed (its data is lost)",
                "BREAKING aggregate Pedido: field importe changed type money → number",
                "NEEDS_DEFAULT aggregate Pedido: required field canal added",
                "SAFE aggregate Pedido: optional field cupon added",
                "BREAKING aggregate Pedido: command Anular removed",
                "SAFE aggregate Pedido: command Reabrir added",
                "BREAKING aggregate Pedido: state Archivado removed (data in it is stranded)",
                "SAFE aggregate Pedido: invariant CanalConocido added (existing data may not satisfy it)",
                "SAFE aggregate Factura: added");
        // an event published from outside the system is not ours to break
        assertThat(lines).noneMatch(l -> l.contains("ContactoCambiado"));
        // the worst first
        assertThat(changes.get(0).level()).isEqualTo(CatalogDiff.BREAKING);
        assertThat(changes.get(changes.size() - 1).level()).isEqualTo(CatalogDiff.SAFE);
    }

    @Test
    void theSameCatalogueHasNoChangesAndAnOldBaselineWithoutContractsStillComparesOperations() throws Exception {
        assertThat(CatalogDiff.diff(catalog(AFTER), catalog(AFTER))).isEmpty();

        var old = (com.fasterxml.jackson.databind.node.ObjectNode) catalog(BEFORE);
        old.remove("contracts");
        var lines = CatalogDiff.diff(old, catalog(AFTER)).stream().map(SystemCatalog.Change::change).toList();
        assertThat(lines).contains("removed (DELETE /v1/pedidos)").noneMatch(l -> l.startsWith("request:"));
    }

    private static String version(String v, String fields) {
        return """
                {'apis':[{'service':'sales','useCase':'List','method':'GET','path':'/%1$s/orders','version':'%1$s'}],
                 'contracts':[{'kind':'api','name':'sales Orders %1$s List','service':'sales','request':[],'response':[%2$s]}]}
                """.formatted(v, fields);
    }

    /** Two versions of an API, whose operations are called the same. */
    private static JsonNode versions(String fields) throws Exception {
        var both = (com.fasterxml.jackson.databind.node.ObjectNode) catalog(version("v1", fields));
        var second = catalog(version("v2", ""));
        both.withArray("apis").addAll((com.fasterxml.jackson.databind.node.ArrayNode) second.path("apis"));
        both.withArray("contracts").addAll((com.fasterxml.jackson.databind.node.ArrayNode) second.path("contracts"));
        return both;
    }

    private static final String TOTAL = "{'name':'total','type':'number','required':false}";

    @Test
    void theVersionsOfAnApiAreComparedEachWithItself() throws Exception {
        assertThat(CatalogDiff.diff(catalog(version("v1", TOTAL)), versions(TOTAL))).containsExactly(
                new SystemCatalog.Change("SAFE", "api", "sales Orders v2 List", "added (GET /v2/orders)"));
        assertThat(CatalogDiff.diff(versions(TOTAL), catalog(version("v2", "")))).containsExactly(
                new SystemCatalog.Change("BREAKING", "api", "sales Orders v1 List", "removed (GET /v1/orders)"));
    }

    @Test
    void whatAnOperationOfAnApiAnswersIsComparedToo() throws Exception {
        assertThat(CatalogDiff.diff(catalog(version("v1", TOTAL)), catalog(version("v1", "")))).containsExactly(
                new SystemCatalog.Change("BREAKING", "api", "sales List", "response: field total removed"));
        assertThat(CatalogDiff.diff(versions(TOTAL), versions(""))).containsExactly(
                new SystemCatalog.Change("BREAKING", "api", "sales Orders v1 List", "response: field total removed"));
    }

    private static JsonNode withdrawn(String life) throws Exception {
        return catalog("""
                {'apis':[{'service':'sales','useCase':'Pay','method':'POST','path':'/v1/pay'}],
                 'topics':{'sales.paid':{'event':'Paid','producers':['sales']}},
                 'aggregates':[{'name':'Order','commands':[{'name':'Pay','emits':['Paid']}]}],
                 'contracts':[{'kind':'api','name':'sales Pay','request':[],'response':[]%1$s},
                              {'kind':'event','name':'Paid','request':[],'response':[]%1$s}]}
                """.formatted(life));
    }

    private static List<String> on(String day, JsonNode before, JsonNode after) {
        return CatalogDiff.diff(before, after, java.time.LocalDate.parse(day)).stream()
                .map(c -> c.level() + " " + c.element() + ": " + c.change()).toList();
    }

    @Test
    void whatWasAnnouncedCanGoOnItsDayAndNotBefore() throws Exception {
        var announced = withdrawn(",'state':'DEPRECATED','sunset':'2027-06-30'");
        var gone = catalog("{'aggregates':[{'name':'Order','commands':[{'name':'Pay'}]}]}");
        assertThat(on("2027-06-30", announced, gone)).containsExactlyInAnyOrder(
                "SAFE sales Pay: removed (POST /v1/pay), as announced for 2027-06-30",
                "SAFE Paid: no longer published (was on sales.paid), as announced for 2027-06-30",
                "SAFE Paid: aggregate Order command Pay no longer emits it, as announced for 2027-06-30");
        assertThat(on("2027-06-29", announced, gone)).hasSize(3).allMatch(l -> l.startsWith("BREAKING") && l.endsWith("before its date, 2027-06-30"));
        // deprecated is not a promise of when
        assertThat(on("2027-06-30", withdrawn(",'state':'DEPRECATED'"), gone)).hasSize(3).contains("BREAKING sales Pay: removed (POST /v1/pay)")
                .allMatch(l -> l.startsWith("BREAKING"));
    }

    @Test
    void theDayMayComeLaterButNotEarlier() throws Exception {
        var june = withdrawn(",'state':'DEPRECATED','sunset':'2027-06-30'");
        var may = withdrawn(",'state':'DEPRECATED','sunset':'2027-05-31'");
        assertThat(on("2027-01-01", june, may)).hasSize(2).contains("BREAKING sales Pay: to be withdrawn on 2027-05-31, not on 2027-06-30");
        assertThat(on("2027-01-01", may, june)).hasSize(2).contains("SAFE sales Pay: to be withdrawn on 2027-06-30, not on 2027-05-31");
        assertThat(on("2027-01-01", withdrawn(""), june)).hasSize(2).contains("SAFE Paid: to be withdrawn on 2027-06-30");
        assertThat(on("2027-01-01", withdrawn(""), withdrawn(",'state':'DEPRECATED'"))).hasSize(2).contains("SAFE Paid: deprecated");
    }

    private static JsonNode order(String transitions) throws Exception {
        return catalog("""
                {'aggregates':[{'name':'Order','commands':[{'name':'Pay'},{'name':'Cancel'}],
                 'lifecycle':{'stateField':'status','initialState':'Open','states':['Open','Hold','Paid'],
                              'transitions':[%s]}}]}
                """.formatted(transitions));
    }

    private static final String PAY = "{'command':'Pay','from':'Open','to':'Paid','guard':'amount > 0'}";
    private static final String HOLD = "{'command':'Pay','from':'Open','to':'Hold','guard':'amount < 100'}";
    private static final String RETRY = "{'command':'Pay','from':'Hold','to':'Paid'}";

    @Test
    void firstMatchingGuardWinsOnlyWithinTheSameCommandAndSourceState() throws Exception {
        var before = order(String.join(",", PAY, HOLD, RETRY));
        assertThat(CatalogDiff.diff(before, order(String.join(",", RETRY, PAY, HOLD)))).isEmpty();
        var reversed = order(String.join(",", HOLD, PAY, RETRY));
        assertThat(CatalogDiff.diff(before, reversed)).containsExactly(new SystemCatalog.Change(
                "BREAKING", "aggregate", "Order", "command Pay from Open changed from "
                + "[Paid when amount > 0, Hold when amount < 100] to [Hold when amount < 100, Paid when amount > 0]"));
    }

    @Test
    void changingOrLosingAnExistingRouteRequiresReviewButAddingANewSourceDoesNot() throws Exception {
        for (var changed : List.of("", PAY.replace("Paid", "Hold"), PAY.replace("> 0", "> 1"))) {
            assertThat(CatalogDiff.diff(order(PAY), order(changed))).extracting(SystemCatalog.Change::level)
                    .containsExactly(CatalogDiff.BREAKING);
        }
        assertThat(CatalogDiff.diff(order(PAY), order(PAY + "," + RETRY))).extracting(SystemCatalog.Change::level)
                .containsExactly(CatalogDiff.SAFE);
        assertThat(CatalogDiff.diff(order(PAY), order(PAY + "," + RETRY.replace("Pay", "Cancel"))))
                .extracting(SystemCatalog.Change::level).containsExactly(CatalogDiff.BREAKING);
    }

    @Test
    void lifecycleMetadataAffectsTheStateOfExistingAndNewRecords() throws Exception {
        var changed = order(PAY);
        var lifecycle = (com.fasterxml.jackson.databind.node.ObjectNode) changed.at("/aggregates/0/lifecycle");
        lifecycle.put("initialState", "Hold").put("stateField", "phase");
        assertThat(CatalogDiff.diff(order(PAY), changed)).extracting(SystemCatalog.Change::change)
                .containsExactlyInAnyOrder("initialState changed from Open to Hold", "stateField changed from status to phase");
        lifecycle.remove(List.of("transitions", "initialState", "stateField"));
        assertThat(CatalogDiff.diff(changed, order(PAY))).isEmpty();
    }

    @Test
    void descriptionsAndEventOrderingDoNotChangeCommandBehavior() throws Exception {
        var before = catalog("""
                {'aggregates':[{'name':'Order','commands':[{'name':'Pay','emits':['Paid','Closed']}]}]}
                """);
        var after = catalog("""
                {'aggregates':[{'name':'Order','commands':[{'name':'Pay','emits':['Closed','Paid'],'description':'Charge'}]}]}
                """);
        assertThat(CatalogDiff.diff(before, after)).isEmpty();
        assertThat(CatalogDiff.diff(order(RETRY), order(RETRY.replace("}", ",'description':'Try again'}")))).isEmpty();
    }

    @Test
    void theChangeLogAndTheScorecardsAreListingsAndSections() {
        var catalog = new SystemCatalog("tienda", List.of(), List.of(), List.of(), List.of(), null, null, null, null,
                null, null, null, null,
                List.of(new SystemCatalog.Contract("event", "PedidoCreado", "pedidos", "tienda.pedidos", List.of(),
                        List.of(new SystemCatalog.PayloadField("cliente.email", "string", true)))),
                List.of(new SystemCatalog.Scorecard("pedidos", null, 87, 1, 1, 0, "1/2", "0/1", "1/1", "0/1",
                        List.of(new SystemCatalog.RuleCount("pii-without-anonymization", "WARNING", 1),
                                new SystemCatalog.RuleCount("referential-integrity", "ERROR", 1)),
                        List.of(new SystemCatalog.Finding("ERROR", "referential-integrity", "UseCase", "Crear", "Field x references missing id y."),
                                new SystemCatalog.Finding("WARNING", "pii-without-anonymization", "Model", "Pedido", "email has no strategy")))),
                new SystemCatalog.ChangeLog("git tag v1.0.0", List.of(new SystemCatalog.Change("BREAKING", "event", "PedidoCreado",
                        "payload: field email removed"))));
        var tables = CatalogTables.of(new EventCatalog.Inventory("tienda", List.of(), List.of(), List.of()), catalog);
        assertThat(tables).extracting(CatalogTables.Table::id).contains("contracts", "changes", "scorecards", "findings");
        tables.forEach(t -> t.rows().forEach(r -> assertThat(r).hasSize(t.columns().size())));
        var scorecards = tables.stream().filter(t -> t.id().equals("scorecards")).findFirst().orElseThrow();
        assertThat(scorecards.rows().get(0)).containsSequence("pedidos", "87", "1", "1", "0", "none", "1/2");

        var md = SystemCatalogMarkdown.markdown(catalog);
        assertThat(md).contains("## Changes since git tag v1.0.0", "1 breaking, 0 needing a default, 0 safe.",
                "| **BREAKING** | event | PedidoCreado | payload: field email removed |",
                "## Scorecards", "| pedidos | 87 | 1 | 1 | 0 | **none** | 1/2 | 0/1 | 1/1 | 0/1 |",
                "`referential-integrity` ×1 (error)");
    }
}
