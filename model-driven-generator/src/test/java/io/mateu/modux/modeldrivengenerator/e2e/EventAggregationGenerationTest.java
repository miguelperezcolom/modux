package io.mateu.modux.modeldrivengenerator.e2e;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.AggregationRules;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.tools.ToolProvider;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;

/** Several changes that are one event: what is generated, and what it does when it runs. */
@SpringBootTest
class EventAggregationGenerationTest {

    static final Path MODEL = Path.of("../sample/patterns/agregacion/model-driven-store.yaml").toAbsolutePath().normalize();

    static {
        System.setProperty("modux.model-file", MODEL.toString());
    }

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    @Test
    void it_listens_to_every_source_and_publishes_one_event(@TempDir Path out) throws Exception {
        generate(out);

        // model text reaches Java as an escaped string literal ('importe' as \'importe\')
        assertThat(file(out, "PedidoCompletoAggregation.java").replace("\\'", "'"))
                .contains("pedidoCompletoPedido()", "pedidoCompletoLineas()", "pedidoCompletoPago()", "pedidoConfirmadoPublisher.publish(e)")
                .contains("Payloads.num(Payloads.value(\"#sum(lineas, 'importe')\", joined))", "\"unidades:integer\"");
        assertThat(file(out, "application.yaml")).contains("destination: cdc.erp.lineas", "enable-dlq: true");
        assertThat(file(out, "V1__baseline.sql")).contains("modux_aggregation_item");
        var connector = new ObjectMapper().readTree(out.resolve("cdc/erp-postgres.json").toFile());
        assertThat(connector.get("transforms.row.add.fields").asText()).as("what was already there is told apart").isEqualTo("op,source.ts_ms");
    }

    @Test
    void the_model_says_what_is_missing(@TempDir Path dir) throws Exception {
        assertThat(findings(dir, "", "")).isEmpty();
        assertThat(findings(dir, "pedido.estado == 'CONFIRMADO' and", "cabecera.estado == 'CONFIRMADO' and")).singleElement().asString().contains("'cabecera'");
        assertThat(findings(dir, "== pedido.num_lineas\"", "== \"")).singleElement().asString().contains("cannot be read");
        assertThat(findings(dir, "name: \"lineas\", changeCapture: \"POSTGRES\"", "name: \"lineas\"")).singleElement().asString().contains("not captured");
        assertThat(findings(dir, "field: \"total\"", "field: \"suma\"")).singleElement().asString().contains("no field 'suma'");
        assertThat(findings(dir, ", outboxEnabled: true", "")).singleElement().asString().contains("no outbox");
        assertThat(findings(dir, "  completeWhen:", "  description2:")).singleElement().asString().contains("complete with the first one");
    }

    @Test
    void whatever_the_order_it_is_published_once_when_it_is_complete(@TempDir Path out) throws Exception {
        var it = new Running(out, null, null, "WAIT", false, true);
        it.change("lineas", "10", "1", Map.of("pedido_id", 1, "importe", "3.50"));
        it.change("pago", "7", "1", Map.of("pedido_id", 1, "referencia", "R-1"));
        it.change("pedido", "1", "1", Map.of("id", 1, "estado", "CONFIRMADO", "num_lineas", 2));
        assertThat(it.published).isEmpty();
        it.change("lineas", "11", "1", Map.of("pedido_id", 1, "importe", "2.25"));
        assertThat(it.published).containsExactly("first 1 lines=2 sum=5.75");
        it.change("lineas", "11", "1", Map.of("pedido_id", 1, "importe", "2.25"));
        assertThat(it.published).as("the same change again").hasSize(1);

        it.change("lineas", "11", "1", Map.of("pedido_id", 1, "importe", "4"));
        it.change("lineas", "10", null, null);
        assertThat(it.published).containsExactly("first 1 lines=2 sum=5.75", "later 1 lines=2 sum=7.50", "later 1 lines=1 sum=4");
    }

    @Test
    void what_was_already_there_is_not_news_but_what_happens_to_it_is(@TempDir Path out) throws Exception {
        var it = new Running(out, null, null, "WAIT", false, true);
        it.order("1", false);
        assertThat(it.published).isEmpty();
        it.change("lineas", "1-a", "1", Map.of("pedido_id", 1, "importe", "9"));
        assertThat(it.published).containsExactly("later 1 lines=1 sum=9");

        var all = new Running(out, null, null, "WAIT", true, false);
        all.order("1", false);
        assertThat(all.published).containsExactly("first 1 lines=1 sum=1");
        assertThat(all.count("modux_aggregation_item")).as("done, and nobody asks for what comes later").isZero();
        all.order("1", true);
        assertThat(all.published).hasSize(1);
    }

    @Test
    void it_waits_until_it_is_quiet(@TempDir Path out) throws Exception {
        var it = new Running(out, 30, null, "WAIT", false, false);
        it.order("1", true);
        it.onTime();
        assertThat(it.published).isEmpty();
        it.later(31);
        it.read = false;
        it.onTime();
        assertThat(it.published).as("something else of it may be still to be read").isEmpty();
        it.read = true;
        it.onTime();
        it.onTime();
        assertThat(it.published).hasSize(1);
    }

    @Test
    void the_time_is_up(@TempDir Path out) throws Exception {
        for (var what : Map.of("WAIT", List.of(), "DISCARD", List.of(), "PUBLISH", List.of("first null lines=1 sum=1")).entrySet()) {
            var it = new Running(out, null, 60, what.getKey(), false, false);
            it.change("lineas", "a", "1", Map.of("pedido_id", 1, "importe", "1"));
            it.onTime();
            assertThat(it.published).isEmpty();
            it.later(61);
            it.onTime();
            assertThat(it.published).as(what.getKey()).isEqualTo(what.getValue());
            it.change("pedido", "1", "1", Map.of("id", 1, "estado", "CONFIRMADO", "num_lineas", 1));
            it.change("pago", "1", "1", Map.of("pedido_id", 1, "referencia", "R"));
            // only what goes on waiting is published when it finally comes
            assertThat(it.published).as(what.getKey()).hasSize(what.getKey().equals("DISCARD") ? 0 : 1);
        }
    }

    @Test
    void sources_that_arrive_at_once_do_not_miss_each_other(@TempDir Path out) throws Exception {
        var it = new Running(out, null, null, "WAIT", false, false);
        try (var pool = Executors.newFixedThreadPool(3)) {
            var done = new ArrayList<java.util.concurrent.Future<?>>();
            for (var source : List.of("pedido", "lineas", "pago")) {
                done.add(pool.submit(() -> {
                    for (int i = 1; i <= 100; i++) it.piece(source, String.valueOf(i), true);
                    return null;
                }));
            }
            for (var d : done) d.get();
        }
        assertThat(it.published).hasSize(100).doesNotHaveDuplicates();
    }

    /** The generated class, compiled, on a database in memory with the tables of its migration. */
    private class Running {
        final List<String> published = java.util.Collections.synchronizedList(new ArrayList<>());
        final JdbcTemplate jdbc;
        final Object aggregations, definition, publication;
        final Method changed, onTime;
        /** Everything published so far has been read. */
        boolean read = true;

        Running(Path dir, Integer quiet, Integer timeout, String onTimeout, boolean existing, boolean later) throws Exception {
            var out = Files.createDirectories(dir.resolve("generated"));
            var classes = dir.resolve("classes");
            if (!Files.exists(classes)) {
                generate(out);
                Files.createDirectories(classes);
                var source = Files.writeString(dir.resolve("Aggregations.java"), file(out, "Aggregations.java"));
                var payloads = Files.writeString(dir.resolve("Payloads.java"), file(out, "Payloads.java"));
                assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, "-parameters", "-d", classes.toString(), source.toString(), payloads.toString())).isZero();
            }
            var type = new URLClassLoader(new URL[]{classes.toUri().toURL()}, getClass().getClassLoader()).loadClass("com.ejemplos.agregacion.pedidos.infra.in.aggregation.Aggregations");
            var database = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=20000");
            jdbc = new JdbcTemplate(database);
            jdbc.execute(file(out, "V1__baseline.sql"));
            aggregations = type.getConstructors()[0].newInstance(jdbc, new ObjectMapper(), new DataSourceTransactionManager(database));
            var types = List.of(type.getClasses());
            var sourceType = types.stream().filter(c -> c.getSimpleName().equals("Source")).findFirst().orElseThrow().getConstructors()[0];
            var publicationType = types.stream().filter(c -> c.getSimpleName().equals("Publication")).findFirst().orElseThrow();
            definition = types.stream().filter(c -> c.getSimpleName().equals("Definition")).findFirst().orElseThrow().getConstructors()[0].newInstance("orders",
                    List.of(sourceType.newInstance("pedido", false, true), sourceType.newInstance("lineas", true, true), sourceType.newInstance("pago", false, true)),
                    "pedido.estado == 'CONFIRMADO' and lineas.size() == pedido.numLineas", quiet, timeout, onTimeout, existing, later, false);
            var value = type.getClassLoader().loadClass("com.ejemplos.agregacion.pedidos.application.mappers.Payloads").getMethod("value", String.class, Map.class);
            publication = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{publicationType}, (proxy, method, args) -> {
                if (method.getName().equals("event")) return ((boolean) args[1] ? "later " : "first ") + value.invoke(null, "pedido.id", args[0])
                        + " lines=" + value.invoke(null, "lineas.size()", args[0]) + " sum=" + value.invoke(null, "#sum(lineas, 'importe')", args[0]);
                published.add((String) args[0]);
                return null;
            });
            changed = List.of(type.getMethods()).stream().filter(m -> m.getName().equals("changed")).findFirst().orElseThrow();
            onTime = List.of(type.getMethods()).stream().filter(m -> m.getName().equals("onTime")).findFirst().orElseThrow();
        }

        void change(String source, String id, String key, Map<String, Object> row) throws Exception {
            changed.invoke(aggregations, definition, source, id, key, row, true, publication);
        }

        void piece(String source, String order, boolean live) throws Exception {
            var row = switch (source) {
                case "pedido" -> Map.<String, Object>of("id", order, "estado", "CONFIRMADO", "num_lineas", 1);
                case "lineas" -> Map.<String, Object>of("pedido_id", order, "importe", "1");
                default -> Map.<String, Object>of("pedido_id", order, "referencia", "R");
            };
            changed.invoke(aggregations, definition, source, source.equals("lineas") ? order + "-a" : order, order, row, live, publication);
        }

        void order(String order, boolean live) throws Exception {
            for (var source : List.of("pedido", "lineas", "pago")) piece(source, order, live);
        }

        void onTime() throws Exception {
            onTime.invoke(aggregations, definition, (java.util.function.Predicate<java.time.Instant>) until -> read, publication);
        }

        /** As if that long had passed. */
        void later(int seconds) {
            for (var column : List.of("started_at", "changed_at", "due_at")) {
                jdbc.update("update modux_aggregation set " + column + " = dateadd('SECOND', ?, " + column + ")", -seconds);
            }
        }

        int count(String table) {
            return jdbc.queryForObject("select count(*) from " + table, Integer.class);
        }
    }

    private List<String> findings(Path dir, String from, String to) throws Exception {
        var text = Files.readString(MODEL);
        assertThat(text).contains(from);
        repository.loadFrom(Files.writeString(dir.resolve("model.yaml"), from.isEmpty() ? text : text.replace(from, to)).toString());
        try {
            return AggregationRules.check(repository.allElements()).stream().map(LintFinding::message).toList();
        } finally {
            repository.loadFrom(MODEL.toString());
        }
    }

    @Test
    void with_a_login_each_source_is_checked_and_a_change_feed_is_joined_as_unsigned(@TempDir Path out) throws Exception {
        var store = Files.createTempFile("modux-agg-login", ".yaml");
        // the payment comes as an event of this system (signed) instead of from a table
        Files.writeString(store, Files.readString(MODEL)
                .replace("{id: \"src-pago\", name: \"pago\", externalTableId: \"tbl-pagos\", keyField: \"pedido_id\"}",
                        "{id: \"src-pago\", name: \"pago\", eventId: \"ev-pago\", keyField: \"pedido_id\"}")
                .replace("integrationEvents:\n", "integrationEvents:\n- {id: \"ev-pago\", name: \"PagoRecibido\", boundedContextId: \"pedidos\", payloadModelId: \"model-pedido\", topicName: \"pedidos.pago.v1\"}\n")
                + "\nroles:\n- {id: \"role-operador\", name: \"Operador\", projectId: \"agregacion\"}\n");
        repository.loadFrom(store.toString());
        try {
            generateCodeUseCase.handle(new GenerateCodeCommand("agregacion", out.toString(), null, false));
        } finally {
            repository.loadFrom(MODEL.toString());
        }
        var aggregation = file(out, "PedidoCompletoAggregation.java").replaceAll("\\s+", " ");
        // every source is checked; the tables' change feeds cannot be signed: joined, and marked
        assertThat(aggregation).contains("var signed = identities.verify(message);", "row.put(UNSIGNED, true);",
                "joined an unsigned message from outside the system");
        // what is published from them is signed under a name that says so, never as the system
        assertThat(aggregation).contains("EXTERNAL_INPUT = \"external-input\"", "if (FROM_OUTSIDE.get()) {",
                "FROM_OUTSIDE.set(unsigned(marked));", "withoutMarks(marked)");
        // joined again into another event, what came from outside keeps saying so
        assertThat(aggregation).contains("if (EXTERNAL_INPUT.equals(signed.name())) { row.put(UNSIGNED, true); }");
        // a source of this system without a valid signature is refused
        // a refused source is put aside in its dead-letter topic, at once
        assertThat(aggregation).contains("new SecurityException(\"message without a valid identity\")");
        assertThat(file(out, "application.yaml")).contains("java.lang.SecurityException: false", "enable-dlq: true");
    }

    private void generate(Path out) {
        repository.loadFrom(MODEL.toString());
        generateCodeUseCase.handle(new GenerateCodeCommand("agregacion", out.toString(), null, false));
    }

    private static String file(Path out, String name) throws Exception {
        try (var files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.endsWith(name) && !f.toString().contains("idp-catalog")).findFirst().orElseThrow());
        }
    }
}
