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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PortableChildEditTest {
    private static final String CONTRACT = "'" + "a".repeat(64) + "'";
    private static final String CREATE = """
            '{"id":"o","commandId":"create","tenant":"tenant:test","expectedVersion":0,
              "lines":[{"id":"a","units":1},{"id":"b","units":2}]}'""";
    private static final String EDIT = """
            '{"id":"o","commandId":"edit","tenant":"tenant:test","expectedVersion":1,
              "edits":[{"op":"remove","path":["lines"],"id":"a"},
                       {"op":"update","path":["lines"],"id":"b","values":{"units":3}}]}'""";

    private String render(boolean enabled, boolean history) throws Exception {
        var fields = new ArrayList<Map<String, Object>>();
        for (String name : List.of("id", "commandId", "tenant")) fields.add(Map.of("name", name, "type", "string"));
        fields.add(Map.of("name", "expectedVersion", "type", "integer"));
        fields.add(Map.of("name", "lines", "type", "children", "fields", List.of(
                Map.of("name", "id", "type", "string"), Map.of("name", "units", "type", "integer"))));
        var durable = new HashMap<String, Object>(Map.of("namespace", "mx_orders", "contract", "a".repeat(64), "version", 1,
                "saved", "Saved", "requested", "Requested", "completed", "Completed", "compensated", "Compensated",
                "persistence", history ? "EVENT_SOURCED" : "CURRENT", "tenancy", "DATABASE_PER_TENANT"));
        if (enabled) durable.put("childEdits", true);
        var cfg = new Configuration(Configuration.VERSION_2_3_32);
        cfg.setClassForTemplateLoading(getClass(), "/templates/portable");
        cfg.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
        var sql = new StringWriter();
        cfg.getTemplate("durable.sql.ftl").process(Map.of("ops", List.of(Map.of("inputs", fields)),
                "durable", durable), sql);
        return sql.toString();
    }

    @Test
    void editRoutesRequireExplicitOptIn() throws Exception {
        assertThat(render(false, false)).doesNotContain("prepare_edit", "submit_edit", "child_edits");
        assertThat(render(true, false)).contains("prepare_edit", "submit_edit", "child_edits", "decision IS DISTINCT FROM 200");
    }

    private static String value(Statement db, String expression) throws SQLException {
        try (var result = db.executeQuery("SELECT " + expression)) {
            assertThat(result.next()).isTrue();
            return result.getString(1);
        }
    }

    @Test
    @Tag("e2e")
    void recheckAtCommitAndRecoverTheOriginalReceipt() throws Exception {
        try (var postgres = new PostgreSQLContainer<>("postgres:17-alpine")) {
            postgres.start();
            try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 var db = connection.createStatement()) {
                for (boolean history : List.of(false, true)) {
                    db.execute(render(true, history));
                    String prepare = "mx_orders.prepare_edit(" + EDIT + ", " + CONTRACT + ")";
                    String commit = "mx_orders.submit_edit(" + EDIT + ", " + CONTRACT + ", ";
                    assertThat(value(db, prepare + " #>> '{receipt,status}'")).isEqualTo("conflict");
                    assertThat(value(db, "mx_orders.submit(" + CREATE + ", " + CONTRACT + ")->>'status'")).isEqualTo("accepted");
                    assertThat(value(db, prepare + " #>> '{receipt,status}'")).isEqualTo("pending");
                    value(db, "mx_orders.resolve('create', true)");
                    if (history) db.execute("DELETE FROM mx_orders.aggregates");
                    assertThat(value(db, prepare.replace("tenant:test", "tenant:other") + " #>> '{receipt,status}'")).isEqualTo("invalid");
                    assertThat(value(db, prepare + " #>> '{candidate,lines,0,units}'")).isEqualTo("3");
                    assertThatThrownBy(() -> value(db, commit + "'{}'::jsonb, 200)")).isInstanceOf(SQLException.class)
                            .hasMessageContaining("Changed edit candidate");
                    String verified = commit + prepare + " -> 'candidate', ";
                    assertThat(value(db, verified + "NULL)")).isNull();
                    assertThat(value(db, verified + "422)")).isNull();
                    assertThat(value(db, "count(*) FROM mx_orders.outbox")).isEqualTo("3");
                    assertThat(value(db, "count(*) FROM mx_orders.child_edits")).isEqualTo("0");
                    db.execute("ALTER TABLE mx_orders.child_edits ADD CONSTRAINT unavailable CHECK (false)");
                    assertThatThrownBy(() -> value(db, verified + "200)")).isInstanceOf(SQLException.class);
                    assertThat(value(db, "count(*) FROM mx_orders.outbox")).isEqualTo("3");
                    db.execute("ALTER TABLE mx_orders.child_edits DROP CONSTRAINT unavailable");
                    assertThat(value(db, verified + "200)->>'status'")).isEqualTo("accepted");
                    assertThat(value(db, "mx_orders.resolve('edit', false)->>'status'")).isEqualTo("compensated");
                    assertThat(value(db, verified + "422)->>'version'")).isEqualTo("2");
                    assertThat(value(db, prepare.replace("tenant:test", "tenant:other") + " #>> '{receipt,status}'")).isEqualTo("invalid");
                    assertThat(value(db, "payload = " + CREATE + "::jsonb FROM mx_orders.aggregates")).isEqualTo("t");
                    db.execute("DROP SCHEMA mx_orders CASCADE");
                }
            }
        }
    }
}
