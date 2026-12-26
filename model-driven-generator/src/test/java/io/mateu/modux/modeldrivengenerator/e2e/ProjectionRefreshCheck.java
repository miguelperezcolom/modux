package io.mateu.modux.modeldrivengenerator.e2e;

import com.sun.net.httpserver.HttpServer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import javax.tools.ToolProvider;
import java.net.InetSocketAddress;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Run the generated HTTP poller and its conversion code. Only the JPA repository is replaced with JDBC. */
final class ProjectionRefreshCheck {

    private record Response(int status, String body) {}

    static void run(Path tmp, Path projection, Path payloads) throws Exception {
        var source = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        var jdbc = new JdbcTemplate(source);
        jdbc.execute("create table mirror (id varchar primary key, outcome varchar(12))");
        var reply = new AtomicReference<Response>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/movimientos", exchange -> {
            try (exchange) {
                var response = reply.get();
                var bytes = response.body().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(response.status(), bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try (var classes = compile(tmp, projection, payloads)) {
            var repository = classes.loadClass("es.entradas.pagos.infra.out.persistence.MovimientoViewReadModelEntityRepository")
                    .getConstructor(JdbcTemplate.class).newInstance(jdbc);
            var type = classes.loadClass("es.entradas.pagos.infra.in.projection.MovimientosProjection");
            var poller = type.getConstructors()[0].newInstance(repository, new DataSourceTransactionManager(source));
            ReflectionTestUtils.setField(poller, "baseUrl", "http://127.0.0.1:" + server.getAddress().getPort());
            var poll = type.getMethod("poll");
            var success = type.getMethod("lastSuccess");
            var error = type.getMethod("lastError");
            var original = new Response(200, """
                    [{"id":1,"resultado":"paid"},{"id":2,"resultado":"pending"}]
                    """);
            reply.set(original);
            poll.invoke(poller);
            var committed = success.invoke(poller);
            assertThat(committed).isNotNull();
            var before = rows(jdbc);
            assertThat(before).containsExactly("1:paid", "2:pending");

            for (var bad : List.of(
                    new Response(200, "{}"), new Response(200, "{\"items\":[null]}"),
                    new Response(206, "[]"), new Response(200, "{\"content\":[],\"totalPages\":2}"),
                    new Response(200, "[{\"id\":1},{\"id\":\" \"}]"),
                    new Response(200, "[{\"id\":1},{\"id\":\"1\"}]"),
                    new Response(200, "[{\"id\":1},{\"id\":3,\"resultado\":\"too long for the column\"}]"))) {
                reply.set(bad);
                poll.invoke(poller);
                assertThat(error.invoke(poller)).as(bad.toString()).isNotNull();
                assertThat(success.invoke(poller)).isEqualTo(committed);
                assertThat(rows(jdbc)).as(bad.toString()).isEqualTo(before);
            }

            reply.set(new Response(200, "{\"data\":[{\"id\":2,\"resultado\":\"paid\"}]}"));
            poll.invoke(poller);
            assertThat(error.invoke(poller)).isNull();
            assertThat(rows(jdbc)).containsExactly("2:paid");
            reply.set(new Response(200, "[]"));
            poll.invoke(poller);
            assertThat(rows(jdbc)).isEmpty();
            reply.set(original);
            poll.invoke(poller);
            poll.invoke(poller);
            assertThat(rows(jdbc)).isEqualTo(before);
        } finally {
            server.stop(0);
            jdbc.execute("shutdown");
        }
    }

    private static List<String> rows(JdbcTemplate jdbc) {
        return jdbc.queryForList("select id || ':' || outcome from mirror order by id", String.class);
    }

    private static URLClassLoader compile(Path tmp, Path projection, Path payloads) throws Exception {
        var row = Files.writeString(tmp.resolve("MovimientoViewReadModelEntity.java"), """
                package es.entradas.pagos.infra.out.persistence;
                public class MovimientoViewReadModelEntity {
                    String id, result;
                    public void setId(String id) { this.id = id; }
                    public String getId() { return id; }
                    public void setResultado(String value) { result = value; }
                    public void setCompraId(String value) {}
                    public void setImporte(java.math.BigDecimal value) {}
                }
                """);
        var repository = Files.writeString(tmp.resolve("MovimientoViewReadModelEntityRepository.java"), """
                package es.entradas.pagos.infra.out.persistence;
                import java.util.*;
                import org.springframework.jdbc.core.JdbcTemplate;
                public record MovimientoViewReadModelEntityRepository(JdbcTemplate jdbc) {
                    public Optional<MovimientoViewReadModelEntity> findById(String id) {
                        return findAll().stream().filter(e -> id.equals(e.id)).findFirst();
                    }
                    public List<MovimientoViewReadModelEntity> findAll() {
                        return jdbc.query("select id, outcome from mirror", (rs, i) -> {
                            var row = new MovimientoViewReadModelEntity();
                            row.id = rs.getString(1);
                            row.result = rs.getString(2);
                            return row;
                        });
                    }
                    public void save(MovimientoViewReadModelEntity row) {
                        jdbc.update("merge into mirror key(id) values (?, ?)", row.id, row.result);
                    }
                    public void deleteAll(List<MovimientoViewReadModelEntity> rows) {
                        rows.forEach(row -> jdbc.update("delete from mirror where id = ?", row.id));
                    }
                }
                """);
        assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, "-proc:none", "-d", tmp.toString(),
                projection.toString(), payloads.toString(), row.toString(), repository.toString())).isZero();
        return new URLClassLoader(new URL[]{tmp.toUri().toURL()}, ProjectionRefreshCheck.class.getClassLoader());
    }
}
