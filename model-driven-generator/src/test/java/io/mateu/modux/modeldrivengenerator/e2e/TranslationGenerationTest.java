package io.mateu.modux.modeldrivengenerator.e2e;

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
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What others say, translated wherever it arrives (a message, a change of a table, a read model), done
 * once and in its order: {@code sample/patterns/traduccion}. The generated classes, compiled and run.
 */
@SpringBootTest
class TranslationGenerationTest {

    static final Path MODEL = Path.of("../sample/patterns/traduccion/model-driven-store.yaml").toAbsolutePath().normalize();
    static final String PACKAGE = "com.ejemplos.traduccion.tienda.";

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;
    @Autowired
    CommonFileRepository repository;

    @Test
    void each_thing_of_a_list_is_translated(@TempDir Path out) throws Exception {
        var classes = compile(out);
        var row = json(classes, "{'almacen':'A','numero':7,'fecha':'2026-12-22','origen':{'nave':'N3'},'bultos':[{'ref':'X','uds':'4'},{'ref':'Y','uds':'5'}]}");
        var read = read(classes, row, "Recepcion");
        var translated = translate(classes, "RecepcionDelAlmacen", read);
        assertThat(translated).isEqualTo("Entrada[almacen=null, numero=null, nave=N3, lineas=["
                + "LineaDeEntrada[articulo=X, unidades=4, dia=2026-12-22], LineaDeEntrada[articulo=Y, unidades=5, dia=2026-12-22]]]");
        // what no rule fills is what is called the same
        assertThat(file(out, "EntradasDelAlmacenSubscription.java")).contains("java.util.Set.of(\"almacen\", \"numero\")");
    }

    @Test
    void a_list_can_come_as_text_be_empty_or_not_come(@TempDir Path out) throws Exception {
        var classes = compile(out);
        for (var c : Map.of("{'bultos':'[{\\\"ref\\\":\\\"X\\\",\\\"uds\\\":\\\"4\\\"}]'}", "[LineaDeEntrada[articulo=X, unidades=4, dia=null]]",
                "{'bultos':[]}", "[]", "{}", "null").entrySet()) {
            assertThat(translate(classes, "RecepcionDelAlmacen", read(classes, json(classes, c.getKey()), "Recepcion"))).endsWith("lineas=" + c.getValue() + "]");
        }
    }

    @Test
    void a_change_of_a_table_is_a_model_too(@TempDir Path out) throws Exception {
        var classes = compile(out);
        var change = payloads(classes).getMethod("change", String.class, String.class, String.class);
        java.util.function.BiFunction<String, String, Object> translated = (op, rest) -> {
            try {
                var c = change.invoke(null, ("{'cod_cli':'C1','nom_cli':'Ana','tip_cli':'V','__source_ts_ms':1766361600000,'__op':'" + op + "'" + rest + "}").replace('\'', '"'), "queHaPasado", "cuando");
                return translate(classes, "ClienteDelErp", read(classes, c.getClass().getMethod("row").invoke(c), "FilaDeClientes"));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        };
        assertThat(translated.apply("c", "")).isEqualTo("Novedad[cliente=C1, nombre=ANA, tipo=VIP, que=alta, dia=2025-12-22, saldo=null]");
        assertThat(translated.apply("u", "")).asString().contains("que=cambio");
        assertThat(translated.apply("d", ",'__deleted':'true'")).asString().contains("que=baja");
        var subscription = file(out, "ClientesDelErpSubscription.java");
        assertThat(subscription).contains("if (change.existing()) {", "Payloads.change(payload, \"queHaPasado\", \"cuando\")", "clienteDelErpMapper.map(")
                .doesNotContain("change.deleted()", "TODO");
        assertThat(file(out, "application.yaml")).contains("destination: cdc.erp.clientes", "dlq-name: almacen.recepciones.v1.dlq");
        assertThat(Files.readString(out.resolve("cdc/erp-postgres.json"))).contains("clientes", "tarifas", "op,source.ts_ms");
        // a long column that did not change is not in the log: it stays as it was
        assertThat(file(out, "PreciosDelErpProjection.java")).contains("tarifaDelErpMapper.map(", "if (change.knows(\"obs\")) {", "entity.setDescripcion(", "if (change.knows(\"pvp\")) {", "entity.setCentimos(");
    }

    @Test
    void what_comes_again_is_done_once_and_what_fails_is_not_done(@TempDir Path out) throws Exception {
        var inbox = new Inbox(compile(out), file(out, "V1__baseline.sql"));
        inbox.once("m1", "a");
        inbox.once("m1", "a");
        inbox.once("m2", "a");
        assertThat(inbox.done).containsExactly("a", "a");
        inbox.fails = true;
        assertThatThrownBy(() -> inbox.once("m3", "b")).isInstanceOf(IllegalStateException.class);
        assertThat(inbox.effects()).isEqualTo(2);
        inbox.fails = false;
        inbox.once("m3", "b");
        assertThat(inbox.effects()).isEqualTo(3);
        // the same one twenty times at once
        inbox.atOnce(20, i -> inbox.once("m4", "c"));
        assertThat(inbox.effects()).isEqualTo(4);
    }

    @Test
    void binary_redeliveries_use_content_after_rollback_and_across_retries(@TempDir Path out) throws Exception {
        var classes = compile(out);
        var inbox = new Inbox(classes, file(out, "V1__baseline.sql"));
        var message = classes.loadClass("org.springframework.messaging.Message");
        var type = inbox.inbox.getClass();
        var key = type.getMethod("dedupKey", message);
        var delivery = classes.loadClass("fixture.Delivery").getConstructor(Object.class, Map.class);
        // The binder materializes a fresh byte array on every retry. These two bytes are
        // invalid UTF-8 individually and must remain distinct rather than becoming U+FFFD.
        var first = new byte[]{(byte) 0x80};
        var other = new byte[]{(byte) 0x81};
        var initial = delivery.newInstance(first, Map.of());
        var retry = delivery.newInstance(first.clone(), Map.of());
        var second = delivery.newInstance(other, Map.of());
        var id = (String) key.invoke(null, initial);
        var retryId = (String) key.invoke(null, retry);
        assertThat(retryId).isEqualTo(id);
        assertThat(key.invoke(null, second)).isNotEqualTo(id);

        inbox.fails = true;
        assertThatThrownBy(() -> inbox.once(id, "failed")).isInstanceOf(IllegalStateException.class);
        assertThat(inbox.effects()).isZero();
        inbox.fails = false;
        inbox.atOnce(12, i -> inbox.once(i % 2 == 0 ? id : retryId, "retried"));
        assertThat(inbox.effects()).isOne();

        var coordinates = Map.of("kafka_receivedTopic", "orders", "kafka_receivedPartition", 1, "kafka_offset", 42L);
        var record = delivery.newInstance(first.clone(), coordinates);
        assertThat(key.invoke(null, record)).isEqualTo(type.getMethod("hashOf", String.class).invoke(null, "orders:1:42"));
        assertThat(key.invoke(null, record)).isNotEqualTo(id);
    }

    @Test
    void event_header_bytes_follow_the_event_across_offsets_and_match_text_ids(@TempDir Path out) throws Exception {
        var classes = compile(out);
        var inbox = new Inbox(classes, file(out, "V1__baseline.sql"));
        assertThat(file(out, "EntradasDelAlmacenSubscription.java")).contains("Inbox.dedupKey(message, said)");
        var message = classes.loadClass("org.springframework.messaging.Message");
        var type = inbox.inbox.getClass();
        var key = type.getMethod("dedupKey", message, Object.class);
        var delivery = classes.loadClass("fixture.Delivery").getConstructor(Object.class, Map.class);
        var first = delivery.newInstance("order", Map.of(
                "kafka_receivedTopic", "orders", "kafka_receivedPartitionId", 1, "kafka_offset", 42L));
        var again = delivery.newInstance("order", Map.of(
                "kafka_receivedTopic", "orders", "kafka_receivedPartitionId", 1, "kafka_offset", 43L));
        var bytes = "receipt-42".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var header = (String) key.invoke(null, first, bytes);
        var repeated = (String) key.invoke(null, again, bytes.clone());
        var text = (String) key.invoke(null, again, "receipt-42");
        assertThat(header).isEqualTo(repeated).isEqualTo(text)
                .isEqualTo(type.getMethod("hashOf", String.class).invoke(null, "id:receipt-42"));
        assertThat(key.invoke(null, first, null)).isNotEqualTo(key.invoke(null, again, null));
        inbox.once(header, "initial");
        inbox.once(repeated, "duplicate");
        inbox.once(text, "also duplicate");
        inbox.once((String) key.invoke(null, again, "receipt-43"), "different event");
        assertThat(inbox.done).containsExactly("initial", "different event");
        assertThat(inbox.effects()).isEqualTo(2);
    }

    @Test
    void what_comes_early_waits_for_what_is_missing(@TempDir Path out) throws Exception {
        var inbox = new Inbox(compile(out), file(out, "V1__baseline.sql"));
        inbox.inOrder(1L, 20, "k", 3);
        inbox.inOrder(1L, 20, "k", 2);
        inbox.inOrder(1L, 20, "other", 1);
        assertThat(inbox.done).containsExactly("other-1");
        inbox.inOrder(1L, 20, "k", 1);
        inbox.inOrder(1L, 20, "k", 2);
        assertThat(inbox.done).containsExactly("other-1", "k-1", "k-2", "k-3");
        assertThat(inbox.waiting()).isZero();
        // 4 never arrives: nothing goes on before its time, and then the rest does
        inbox.inOrder(1L, 20, "k", 6);
        inbox.inOrder(1L, 20, "k", 5);
        inbox.onTime(1L, 20);
        assertThat(inbox.done).hasSize(4);
        inbox.jdbc.update("update modux_inbox_held set held_at = dateadd('SECOND', -30, held_at)");
        inbox.onTime(1L, null);
        assertThat(inbox.done).as("without a limit it waits for as long as it takes").hasSize(4);
        inbox.read = false;
        inbox.onTime(1L, 20);
        assertThat(inbox.done).as("it may be in what is still to be read").hasSize(4);
        inbox.read = true;
        inbox.onTime(1L, 20);
        inbox.inOrder(1L, 20, "k", 4);
        assertThat(inbox.done).containsExactly("other-1", "k-1", "k-2", "k-3", "k-5", "k-6");
    }

    @Test
    void protected_rows_survive_key_rotation_and_invalid_rows_never_age_out(@TempDir Path out) throws Exception {
        var classes = compile(out);
        var inbox = new Inbox(classes, file(out, "V1__baseline.sql"));
        var random = new java.security.SecureRandom();
        java.util.function.Supplier<String> secret = () -> java.util.Base64.getEncoder().encodeToString(random.generateSeed(32));
        String old = secret.get();
        String index = Files.writeString(out.resolve("index"), secret.get()).toString();
        var ring = out.resolve("ring.json").toFile();
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        json.writeValue(ring, Map.of("active", "old", "keys", Map.of("old", old)));
        inbox.restart(classes, ring.toString(), index);
        inbox.inOrder(1L, 1, "private", 2);
        String stored = inbox.jdbc.queryForObject("select payload from modux_inbox_held", String.class);
        assertThat(stored).startsWith("modux:v1:old:").doesNotContain("private");
        for (String table : List.of("modux_inbox_held", "modux_inbox_order")) {
            assertThat(inbox.jdbc.queryForObject("select order_key from " + table, String.class))
                    .startsWith("modux:order:v1:").doesNotContain("private");
        }
        inbox.restart(classes, "disabled", "disabled");
        assertThatThrownBy(() -> inbox.inOrder(1L, 1, "private", 1)).hasMessage("Inbox index does not match stored cursors");
        inbox.restart(classes, ring.toString(), Files.writeString(out.resolve("changed"), secret.get()).toString());
        assertThatThrownBy(() -> inbox.onTime(1L, 1)).hasMessage("Inbox index does not match stored cursors");
        json.writeValue(ring, Map.of("active", "new", "keys", Map.of("old", old, "new", secret.get())));
        inbox.restart(classes, ring.toString(), index);
        inbox.jdbc.update("update modux_inbox_held set payload = 'bad'");
        inbox.jdbc.update("update modux_inbox_held set held_at = dateadd('SECOND', -30, held_at)");
        inbox.onTime(1L, 1);
        assertThat(inbox.jdbc.queryForObject("select last_number from modux_inbox_order", Long.class)).isZero();
        assertThatThrownBy(() -> inbox.inOrder(1L, 1, "private", 1))
                .hasMessage("Cannot authenticate held inbox message");
        assertThatThrownBy(() -> inbox.inOrder(1L, 1, "private", 2))
                .hasMessage("Cannot authenticate held inbox message");
        inbox.onTime(1L, 1);
        inbox.jdbc.update("update modux_inbox_held set failed_at = dateadd('SECOND', -30, failed_at)");
        inbox.onTime(1L, 1);
        assertThat(inbox.effects()).isOne();
        assertThat(inbox.jdbc.queryForObject("select last_number from modux_inbox_order", Long.class)).isOne();
        assertThat(inbox.jdbc.queryForObject("select count(*) from modux_inbox_held where error is null and failed_at is null", Integer.class)).isOne();
        inbox.jdbc.update("update modux_inbox_held set payload = ?", stored);
        inbox.onTime(1L, 1);
        assertThat(inbox.done).containsExactly("private-1", "private-2");
        assertThat(inbox.waiting()).isZero();
    }

    @Test
    void one_that_fails_does_not_let_the_next_ones_through(@TempDir Path out) throws Exception {
        var inbox = new Inbox(compile(out), file(out, "V1__baseline.sql"));
        inbox.inOrder(1L, null, "k", 2);
        inbox.fails = true;
        assertThatThrownBy(() -> inbox.inOrder(1L, null, "k", 1)).isInstanceOf(IllegalStateException.class);
        inbox.fails = false;
        inbox.onTime(1L, null);
        assertThat(inbox.effects()).isZero();
        inbox.inOrder(1L, null, "k", 1);
        assertThat(inbox.effects()).isEqualTo(2);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void one_that_keeps_failing_is_put_aside_when_its_time_is_over(boolean encrypted, @TempDir Path out) throws Exception {
        var classes = compile(out);
        var inbox = new Inbox(classes, file(out, "V1__baseline.sql"));
        if (encrypted) {
            var key = java.util.Base64.getEncoder().encodeToString(new java.security.SecureRandom().generateSeed(32));
            inbox.restart(classes, Files.writeString(out.resolve("ring.json"),
                    "{\"active\":\"one\",\"keys\":{\"one\":\"" + key + "\"}}").toString(), Files.writeString(out.resolve("index"), key).toString());
        }
        for (var n : List.of(2, 3)) inbox.inOrder(1L, 20, "k", n);
        inbox.bad = "k-2";
        assertThatThrownBy(() -> inbox.inOrder(1L, 20, "k", 1)).isInstanceOf(IllegalStateException.class);
        inbox.onTime(1L, 20);
        assertThat(inbox.done).as("it is still in time").containsExactly("k-1");
        inbox.jdbc.update("update modux_inbox_held set held_at = dateadd('SECOND', -30, held_at)");
        inbox.onTime(1L, 20);
        assertThat(inbox.done).as("what counts is since when it fails").containsExactly("k-1");
        inbox.jdbc.update("update modux_inbox_held set failed_at = dateadd('SECOND', -30, failed_at)");
        inbox.onTime(1L, 20);
        inbox.onTime(1L, 20);
        assertThat(inbox.done).containsExactly("k-1", "k-3");
        var error = inbox.jdbc.queryForObject("select sequence_number || error from modux_inbox_held", String.class);
        assertThat(error).startsWith("2").contains("IllegalStateException");
        // the message of an exception may quote the payload: it is kept only where the payload is in the clear too
        if (encrypted) assertThat(error).doesNotContain("it failed");
        else assertThat(error).contains("it failed");
    }

    @Test
    void what_fails_is_put_aside_as_it_came_and_a_wait_knows_how_far_it_has_been_read(@TempDir Path out) throws Exception {
        compile(out);
        assertThat(file(out, "application.yaml"))
                .contains("dlq-name: almacen.recepciones.v1.dlq", "key.serializer: org.apache.kafka.common.serialization.StringSerializer")
                .as("the dead-letter producer only takes bytes").contains("value.deserializer: org.apache.kafka.common.serialization.ByteArrayDeserializer");
        assertThat(file(out, "EntradasDelAlmacenSubscription.java")).contains("arrivals.readUntil(until, \"entradasDelAlmacen\")");
        assertThat(file(out, "ClientesDelErpSubscription.java")).doesNotContain("Arrivals");
        assertThat(file(out, "Arrivals.java")).contains("class Arrivals");
        try (var files = Files.walk(out)) {
            assertThat(files.filter(f -> f.endsWith("tienda/pom.xml")).map(f -> { try { return Files.readString(f); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); } }))
                    .anyMatch(pom -> pom.contains("<artifactId>spring-kafka</artifactId>"));
        }
    }

    @Test
    void only_the_newest_matters(@TempDir Path out) throws Exception {
        var inbox = new Inbox(compile(out), file(out, "V1__baseline.sql"));
        for (var n : List.of(5, 3, 9, 9, 8)) inbox.inOrder(null, null, "k", n);
        assertThat(inbox.done).containsExactly("k-5", "k-9");
    }

    @Test
    void many_at_once_and_in_any_order_are_done_in_theirs(@TempDir Path out) throws Exception {
        var inbox = new Inbox(compile(out), file(out, "V1__baseline.sql"));
        var numbers = new ArrayList<Integer>();
        for (int i = 1; i <= 60; i++) numbers.add(i);
        Collections.shuffle(numbers, new java.util.Random(7));
        inbox.atOnce(60, i -> inbox.inOrder(1L, null, "k", numbers.get(i)));
        inbox.onTime(1L, null);
        assertThat(inbox.done).isEqualTo(java.util.stream.IntStream.rangeClosed(1, 60).mapToObj(i -> "k-" + i).toList());
    }

    @Test
    void the_model_says_what_does_not_fit(@TempDir Path dir) throws Exception {
        assertThat(findings(dir, "", "")).isEmpty();
        assertThat(findings(dir, "systemValue: \"CHANGE_KIND\"", "readOnly: true")).anyMatch(m -> m.startsWith("Deletions are not told"));
        assertThat(findings(dir, "modelMappingId: \"map-cliente\"", "modelMappingId: \"map-tarifa\"")).anyMatch(m -> m.contains("translates from 'FilaDeTarifas', and what arrives is 'FilaDeClientes'"))
                .anyMatch(m -> m.contains("translates to 'Precio', and what is wanted is 'Novedad'"));
        assertThat(findings(dir, ", waitSeconds: 20", "")).singleElement().asString().contains("waits for ever");
        assertThat(findings(dir, "sequenceField: \"numero\"", "sequenceField: \"orden\"")).singleElement().asString().contains("'orden'");
        assertThat(findings(dir, "sequenceField: \"numero\"", "sequenceField: \"evento\"")).singleElement().asString().contains("neither a number nor a moment");
        assertThat(findings(dir, "codCli != 'PRUEBA'", "codCli != ")).singleElement().asString().contains("cannot be read");
        assertThat(findings(dir, "idempotencyKeyField: \"evento\"", "idempotencyKeyField: \"id\"")).singleElement().asString().contains("a second event about the same");
        assertThat(findings(dir, "externalTableId: \"tbl-clientes\"", "externalTableId: \"tbl-otra\"")).anyMatch(m -> m.contains("no table 'tbl-otra'"));
    }

    @Test
    void a_command_takes_a_list_as_a_list_or_as_its_text(@TempDir Path out) throws Exception {
        compile(out);

        assertThat(file(out, "ApuntarEntradaCommand.java")).containsPattern("LenientJsonText\\.class\\)\\s+String lineas");
        assertThat(file(out, "application/usecases/LenientJsonText.java")).contains("context.readTree(parser).toString()");
    }

    private List<String> findings(Path dir, String from, String to) throws Exception {
        var text = Files.readString(MODEL);
        assertThat(text).contains(from);
        repository.loadFrom(Files.writeString(dir.resolve("model.yaml"), from.isEmpty() ? text : text.replace(from, to)).toString());
        try {
            return io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ArrivalRules.check(repository.allElements()).stream()
                    .map(io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding::message).toList();
        } finally {
            repository.loadFrom(MODEL.toString());
        }
    }

    /** The generated inbox on a database in memory, with the tables of its migration; what it does is a row of its own. */
    private static class Inbox {
        final List<String> done = Collections.synchronizedList(new ArrayList<>());
        final JdbcTemplate jdbc;
        Object inbox;
        final Class<?> order;
        volatile boolean fails;
        volatile String bad;
        /** Everything published so far has been read. */
        volatile boolean read = true;
        final Consumer<String> work;

        Inbox(ClassLoader classes, String migration) throws Exception {
            var database = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=20000");
            jdbc = new JdbcTemplate(database);
            jdbc.execute(migration);
            jdbc.execute("create table effect (what varchar(50))");
            restart(classes, "disabled", "disabled");
            order = classes.loadClass(PACKAGE + "infra.out.inbox.Inbox$Order");
            work = what -> {
                jdbc.update("insert into effect values (?)", what);
                if (fails || what.equals(bad)) throw new IllegalStateException("it failed");
                done.add(what);
            };
        }

        void restart(ClassLoader classes, String ring, String index) throws Exception {
            var type = classes.loadClass(PACKAGE + "infra.out.inbox.Inbox");
            inbox = type.getConstructors()[0].newInstance(jdbc, new DataSourceTransactionManager(jdbc.getDataSource()), ring, index);
        }

        int effects() {
            return jdbc.queryForObject("select count(*) from effect", Integer.class);
        }

        int waiting() {
            return jdbc.queryForObject("select count(*) from modux_inbox_held", Integer.class);
        }

        void once(String id, String what) {
            call("once", "s", id, what, work);
        }

        void inOrder(Long startsAt, Integer wait, String key, int number) {
            call("inOrder", "s", order(startsAt, wait), key + number, key, (long) number, key + "-" + number, work);
        }

        void onTime(Long startsAt, Integer wait) {
            call("onTime", "s", order(startsAt, wait), (java.util.function.Predicate<java.time.Instant>) until -> read, work);
        }

        void atOnce(int times, Consumer<Integer> what) throws Exception {
            try (var threads = Executors.newFixedThreadPool(8)) {
                var all = new ArrayList<java.util.concurrent.Future<?>>();
                for (int i = 0; i < times; i++) {
                    var n = i;
                    all.add(threads.submit(() -> what.accept(n)));
                }
                for (var one : all) one.get();
            }
        }

        private Object order(Long startsAt, Integer wait) {
            try {
                return order.getConstructors()[0].newInstance(startsAt, wait);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        private void call(String method, Object... args) {
            try {
                for (var m : inbox.getClass().getMethods()) if (m.getName().equals(method)) m.invoke(inbox, args);
            } catch (InvocationTargetException e) {
                throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private ClassLoader compile(Path out) throws Exception {
        repository.loadFrom(MODEL.toString());
        generateCodeUseCase.handle(new GenerateCodeCommand("traduccion", out.toString(), null, false));
        var classes = Files.createDirectories(out.resolve("classes"));
        var args = new ArrayList<>(List.of("-proc:none", "-d", classes.toString()));
        try (var files = Files.walk(out)) {
            files.map(Path::toString).filter(f -> f.endsWith("/Inbox.java") || f.endsWith("/InboxProtection.java") || f.contains("/application/mappers/") && f.endsWith(".java") || f.endsWith("/BusinessRuleException.java")).forEach(args::add);
        }
        // the two things of the generated project's own dependencies they name
        args.add(stub(out, "io.mateu.uidl", "public class UserFacingException extends RuntimeException { public UserFacingException(String m) { super(m); } }"));
        args.add(stub(out, "org.springframework.messaging", "public interface Message<T> { T getPayload(); java.util.Map<String, Object> getHeaders(); }"));
        args.add(stub(out, "fixture", "public record Delivery(Object getPayload, java.util.Map<String, Object> getHeaders) implements org.springframework.messaging.Message<Object> {}"));
        assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new))).isZero();
        return new URLClassLoader(new URL[]{classes.toUri().toURL()}, getClass().getClassLoader());
    }

    private static String stub(Path out, String pack, String code) throws Exception {
        var name = code.replaceAll("^public (class|interface|record) (\\w+).*", "$2");
        return Files.writeString(Files.createDirectories(out.resolve("stubs/" + pack)).resolve(name + ".java"), "package " + pack + "; " + code).toString();
    }

    private static Class<?> payloads(ClassLoader classes) throws ReflectiveOperationException {
        return classes.loadClass(PACKAGE + "application.mappers.Payloads");
    }

    private static Object json(ClassLoader classes, String text) throws ReflectiveOperationException {
        // ' for ", but the ones already written stay
        return payloads(classes).getMethod("row", String.class).invoke(null, text.replace('\'', '"'));
    }

    private static Object read(ClassLoader classes, Object row, String model) throws ReflectiveOperationException {
        return payloads(classes).getMethod("read", Object.class, Class.class).invoke(null, row, classes.loadClass(PACKAGE + "application.mappers.dto." + model));
    }

    private static String translate(ClassLoader classes, String mapping, Object source) throws ReflectiveOperationException {
        var mapper = classes.loadClass(PACKAGE + "application.mappers." + mapping + "Mapper");
        return String.valueOf(mapper.getMethod("map", source.getClass()).invoke(mapper.getConstructor().newInstance(), source));
    }

    private static String file(Path out, String name) throws Exception {
        try (var files = Files.walk(out)) {
            return Files.readString(files.filter(f -> f.endsWith(name) && !f.toString().contains("idp-catalog")).findFirst().orElseThrow());
        }
    }
}
