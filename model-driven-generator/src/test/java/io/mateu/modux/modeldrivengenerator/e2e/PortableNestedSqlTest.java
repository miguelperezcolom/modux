package io.mateu.modux.modeldrivengenerator.e2e;

import freemarker.template.Configuration;
import freemarker.template.TemplateExceptionHandler;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;

import java.io.StringWriter;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PortableNestedSqlTest {
    private static final String CUSTOMER = """
            '{"id":"c","commandId":"register","expectedVersion":0}'::jsonb""";
    private static final String ORDER = """
            '{"id":"o","commandId":"buy","expectedVersion":0,"customerId":"c",
              "shipping":{"city":"Palma","express":false},
              "lines":[{"id":"a","units":1},{"id":"b","units":2}]}'::jsonb""";

    private boolean isolated = true;

    private String render(String namespace, boolean history, boolean referenceHistory) throws Exception {
        var fields = new ArrayList<Map<String, Object>>();
        fields.add(Map.of("name", "id", "type", "string"));
        fields.add(Map.of("name", "commandId", "type", "string"));
        fields.add(Map.of("name", "expectedVersion", "type", "integer"));
        if (isolated) fields.add(Map.of("name", "tenant", "type", "string"));
        if (namespace.equals("mx_orders")) {
            fields.add(Map.of("name", "customerId", "type", "string",
                    "referenceNamespace", "mx_customers", "referenceHistory", referenceHistory));
            fields.add(Map.of("name", "shipping", "type", "object", "fields", List.of(
                    Map.of("name", "city", "type", "string"), Map.of("name", "express", "type", "bool"))));
            fields.add(Map.of("name", "lines", "type", "children", "fields", List.of(
                    Map.of("name", "id", "type", "string"), Map.of("name", "units", "type", "integer"))));
        }
        var durable = new HashMap<>(Map.of("namespace", namespace, "contract", "a".repeat(64), "version", 1,
                "saved", "Saved", "requested", "Requested", "completed", "Completed", "compensated", "Compensated",
                "persistence", history ? "EVENT_SOURCED" : "CURRENT"));
        if (isolated) durable.put("tenancy", "DATABASE_PER_TENANT");
        var cfg = new Configuration(Configuration.VERSION_2_3_32);
        cfg.setClassForTemplateLoading(getClass(), "/templates/portable");
        cfg.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
        var sql = new StringWriter();
        cfg.getTemplate("durable.sql.ftl").process(Map.of("ops", List.of(Map.of("inputs", fields)),
                "durable", durable), sql);
        return sql.toString();
    }

    @Test
    void referenceUsesTheTargetPersistenceMode() throws Exception {
        assertThat(render("mx_orders", false, true)).contains("mx_customers.rehydrate(", "pg_advisory_xact_lock_shared",
                "jsonb_array_length", "HAVING count(*) > 1").doesNotContain("mx_customers.aggregates");
        assertThat(render("mx_orders", true, false)).contains("mx_customers.aggregates", "FOR SHARE")
                .doesNotContain("mx_customers.rehydrate(");
        assertThat(render("mx_customers", false, false)).doesNotContain("jsonb_array_elements", "FOR SHARE");
    }

    @Test
    @Tag("e2e")
    void nestedStateAndReferencesOnPostgres() throws Exception {
        try (var postgres = new PostgreSQLContainer<>("postgres:17-alpine")) {
            postgres.start();
            try (var first = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 var second = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 var db = first.createStatement(); var concurrent = second.createStatement()) {
                concurrent.execute("SET lock_timeout = '300ms'");
                for (boolean history : List.of(false, true)) {
                    for (boolean targetHistory : List.of(false, true)) {
                        isolated = history == targetHistory;
                        db.execute(render("mx_customers", targetHistory, false));
                        db.execute(render("mx_orders", history, targetHistory));
                        verify(db, concurrent, history, targetHistory);
                        db.execute("DROP SCHEMA mx_orders, mx_customers CASCADE");
                    }
                }
            }
        }
    }

    private static String value(Statement db, String sql) throws SQLException {
        try (var result = db.executeQuery(sql)) {
            assertThat(result.next()).isTrue();
            return result.getString(1);
        }
    }

    private String submit(Statement db, String service, String body) throws SQLException {
        String scope = isolated ? " || jsonb_build_object('tenant', 'tenant:' || current_database())" : "";
        return value(db, "SELECT mx_" + service + ".submit((" + body + ")" + scope + ", repeat('a',64)) ->> 'status'");
    }

    private void verify(Statement db, Statement concurrent, boolean history, boolean targetHistory) throws Exception {
        assertThat(submit(db, "orders", ORDER)).isEqualTo("invalid");
        assertThat(submit(db, "customers", CUSTOMER)).isEqualTo("accepted");
        assertThat(submit(db, "orders", ORDER)).isEqualTo("invalid");
        db.execute("SELECT mx_customers.resolve('register', false)");
        assertThat(submit(db, "orders", ORDER)).isEqualTo("invalid");
        assertThat(submit(db, "customers", CUSTOMER.replace("register", "retry").replace(":0", ":2")))
                .isEqualTo("accepted");
        db.execute("SELECT mx_customers.resolve('retry', true)");
        if (targetHistory) db.execute("DELETE FROM mx_customers.aggregates");

        if (isolated) {
            assertThat(value(db, "SELECT mx_orders.submit(" + ORDER
                    + " || '{\"tenant\":\"tenant:other\"}', repeat('a',64)) ->> 'status'")).isEqualTo("invalid");
        }
        for (String invalid : List.of(" - 'shipping'", " - 'lines'", " || '{\"lines\":[]}'",
                " || '{\"lines\":false}'", " || '{\"lines\":[null]}'", " || '{\"shipping\":0}'",
                " || '{\"shipping\":{\"city\":\" \",\"express\":true}}'",
                " || '{\"shipping\":{\"city\":\"A\",\"express\":1}}'",
                " || '{\"lines\":[{\"id\":\"x\",\"units\":2147483648}]}'",
                " || '{\"lines\":[{\"units\":1}]}'",
                " || '{\"lines\":[{\"id\":\" \",\"units\":1}]}'",
                " || jsonb_build_object('lines', jsonb_build_array(jsonb_build_object('id', repeat('a',257), 'units', 1)))",
                " || '{\"lines\":[{\"id\":\"x\",\"units\":1,\"extra\":1}]}'",
                " || '{\"lines\":[{\"id\":\"x\",\"units\":1},{\"id\":\"x\",\"units\":2}]}'",
                " || jsonb_build_object('lines', (SELECT jsonb_agg(jsonb_build_object('id', n::text, 'units', 1))"
                        + " FROM generate_series(1,101) n))")) {
            assertThat(submit(db, "orders", ORDER + invalid)).as(invalid).isEqualTo("invalid");
        }
        assertThat(value(db, "SELECT count(*) FROM mx_orders.outbox")).isEqualTo("0");
        var edit = CUSTOMER.replace("register", "edit").replace(":0", ":3");
        db.getConnection().setAutoCommit(false);
        assertThat(submit(db, "orders", ORDER)).isEqualTo("accepted");
        var blocked = assertThrows(SQLException.class, () -> submit(concurrent, "customers", edit));
        assertThat(blocked.getSQLState()).isEqualTo("55P03");
        db.getConnection().commit();
        db.getConnection().setAutoCommit(true);
        assertThat(submit(concurrent, "customers", edit)).isEqualTo("accepted");
        assertThat(submit(db, "orders", ORDER)).isEqualTo("accepted");
        assertThat(submit(db, "orders", ORDER.replace("Palma", "Madrid"))).isEqualTo("conflict");
        assertThat(value(db, "SELECT count(*) FROM mx_orders.outbox")).isEqualTo("2");
        db.execute("SELECT mx_customers.resolve('edit', false), mx_orders.resolve('buy', true)");
        var change = ORDER.replace("buy", "change").replace(":0", ":1").replace("Palma", "Madrid").replace(":2", ":3");
        assertThat(submit(db, "orders", change)).isEqualTo("accepted");
        if (history) db.execute("DELETE FROM mx_orders.aggregates");
        db.execute("SELECT mx_orders.resolve('change', false)");
        db.execute("SELECT mx_orders.rebuild()");
        for (String table : List.of("aggregates", "projection_live")) {
            assertThat(value(db, "SELECT (payload - 'tenant') = " + ORDER + " FROM mx_orders." + table
                    + " WHERE id='o' AND version=3")).isEqualTo("t");
        }
    }
}
