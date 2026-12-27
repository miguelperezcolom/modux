package ${project.packageName}.infra.out.outbox;

import java.sql.Timestamp;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class OutboxRecoveryTest {

    private JdbcTemplate jdbc;
    private OutboxMonitor monitor;
    private TransactionTemplate transaction;

<#if service.outboxEncryptionEnabled>
    @org.junit.jupiter.api.io.TempDir java.nio.file.Path directory;
    private OutboxProtection protection;
    private String oldKey;

    private String key() {
        var bytes = new byte[32];
        new java.security.SecureRandom().nextBytes(bytes);
        return java.util.Base64.getEncoder().encodeToString(bytes);
    }

    private OutboxProtection load(String active, java.util.Map<String, String> keys) throws Exception {
        var file = directory.resolve("keys.json");
        new com.fasterxml.jackson.databind.ObjectMapper().writeValue(file.toFile(),
                java.util.Map.of("active", active, "keys", keys));
        return new OutboxProtection(file.toString());
    }

    @Test
    void rotationPreservesCallerAndPendingRows() throws Exception {
        var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        context.setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken
                .authenticated("alice", null, java.util.List.of()));
        var previous = org.springframework.security.core.context.SecurityContextHolder.getContext();
        org.springframework.security.core.context.SecurityContextHolder.setContext(context);
        try {
            var outbox = new Outbox(jdbc, new com.fasterxml.jackson.databind.ObjectMapper(), protection);
            transaction.executeWithoutResult(tx -> outbox.send("orders", "private-data"));
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.setContext(previous);
        }
        var body = jdbc.queryForObject("select payload from " + Outbox.TABLE, String.class);
        assertThat(body).startsWith("modux:v1:old:").doesNotContain("private-data", "alice");
        assertThat(jdbc.queryForObject("select sent_by from " + Outbox.TABLE, String.class)).isNull();
        var rotated = load("next", java.util.Map.of("old", oldKey, "next", key()));
        assertThat(rotated.seal(2, "orders", "private-data", null)).startsWith("modux:v1:next:");
        var broker = mock(StreamBridge.class);
        when(broker.send(eq("orders"), any(Object.class))).thenAnswer(call -> {
            assertThat(org.springframework.security.core.context.SecurityContextHolder.getContext()
                    .getAuthentication().getName()).isEqualTo("alice");
            org.springframework.messaging.Message<?> message = call.getArgument(1);
            assertThat(message.getPayload().toString()).isEqualTo("private-data");
            return true;
        });
        transaction.executeWithoutResult(tx -> new OutboxRelay(jdbc, broker, 10, rotated).relay());
        assertThat(pending()).isZero();
        assertThat(org.springframework.security.core.context.SecurityContextHolder.getContext()).isSameAs(previous);
    }

    @Test
    void protectionRejectsInvalidConfigurationAndMismatchedRows() throws Exception {
        assertThatThrownBy(() -> load("missing", java.util.Map.of("old", oldKey)))
                .hasMessage("Cannot load outbox keyring").hasNoCause();
        assertThatThrownBy(() -> load("old", java.util.Map.of("old", "short")))
                .hasMessage("Cannot load outbox keyring").hasNoCause();
        String body = protection.seal(1, "orders", "private-data", null);
        assertThat(protection.seal(1, "orders", "private-data", null)).isNotEqualTo(body);
        assertThat(protection.open(1, "orders", body, null).toString()).doesNotContain("private-data");
        assertThatThrownBy(() -> protection.open(2, "orders", body, null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> protection.open(1, "other", body, null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> protection.open(1, "orders", body, "alice")).isInstanceOf(IllegalStateException.class);
        var replacement = load("old", java.util.Map.of("old", key()));
        assertThatThrownBy(() -> replacement.open(1, "orders", body, null)).isInstanceOf(IllegalStateException.class);
        var broker = mock(StreamBridge.class);
        jdbc.update("insert into " + Outbox.TABLE + " (id, destination, payload) values (1, 'orders', 'plaintext')");
        assertThatThrownBy(() -> transaction.executeWithoutResult(tx -> new OutboxRelay(jdbc, broker, 10, protection).relay()))
                .hasMessage("Cannot authenticate outbox row 1").hasNoCause();
        org.mockito.Mockito.verifyNoInteractions(broker);
        assertThat(pending()).isOne();
    }
<#else>
    @Test
    void aCiphertextRowStopsTheBatchBeforeAnythingIsSent() {
        var broker = mock(StreamBridge.class);
        jdbc.update("insert into " + Outbox.TABLE + " (id, destination, payload) values "
                + "(1, 'orders', 'plain'), (2, 'orders', 'modux:v1:key:iv:body')");
        assertThatThrownBy(() -> transaction.executeWithoutResult(tx -> new OutboxRelay(jdbc, broker, 10).relay()))
                .hasMessage("Encrypted outbox requires outboxEncryptionEnabled");
        org.mockito.Mockito.verifyNoInteractions(broker);
        assertThat(pending()).isEqualTo(2);
    }
</#if>

    @BeforeEach
    void prepare()<#if service.outboxEncryptionEnabled> throws Exception</#if> {
        var source = new DriverManagerDataSource(
            "jdbc:h2:mem:outbox" + java.util.UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(source));
        jdbc.execute("create table " + Outbox.TABLE + " (id bigint primary key, destination varchar, "
                + "payload varchar, created_at timestamp, sent_by varchar)");
<#if service.outboxEncryptionEnabled>
        oldKey = key();
        protection = load("old", java.util.Map.of("old", oldKey));
        jdbc.execute("create sequence " + Outbox.TABLE + "_sequence");
</#if>
        monitor = new OutboxMonitor(jdbc, 60);
    }

    @Test
    void rejectsNonPositiveWarningThresholds() {
        for (long invalid : new long[] {0, -1}) {
            assertThatThrownBy(() -> new OutboxMonitor(jdbc, invalid))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("modux.outbox.warn-after-seconds must be positive");
        }
        new OutboxMonitor(jdbc, 1).check();
    }

    @Test
    void rejectionKeepsTheEventAndSuccessfulRetryClearsTheWarning(CapturedOutput output) {
        var broker = mock(StreamBridge.class);
        when(broker.send(eq("orders"), any(Object.class))).thenReturn(false, true);
        var relay = new OutboxRelay(jdbc, broker, 10<#if service.outboxEncryptionEnabled>, protection</#if>);
        monitor.check();
        jdbc.update("insert into " + Outbox.TABLE + " (id, destination, payload, created_at) values (?, ?, ?, ?)",
                1L, "orders", <#if service.outboxEncryptionEnabled>protection.seal(1, "orders", "example-payload", null)<#else>"example-payload"</#if>, Timestamp.from(Instant.now().minusSeconds(120)));
        transaction.executeWithoutResult(tx -> relay.relay());
        assertThat(pending()).isOne();
        monitor.check();
        monitor.check();
        assertThat(output.getAll()).containsOnlyOnce("outbox_head_overdue").doesNotContain("example-payload", "outbox_head_healthy");
        transaction.executeWithoutResult(tx -> relay.relay());
        assertThat(pending()).isZero();
        monitor.check();
        monitor.check();
        assertThat(output.getAll()).containsOnlyOnce("outbox_head_healthy previous=OVERDUE");
    }

    @Test
    void aBatchFailureRollsBackEarlierDeletes() {
        var broker = mock(StreamBridge.class);
        when(broker.send(eq("orders"), any(Object.class))).thenReturn(true).thenThrow(new IllegalStateException("offline"));
        var relay = new OutboxRelay(jdbc, broker, 10<#if service.outboxEncryptionEnabled>, protection</#if>);
        jdbc.update("insert into " + Outbox.TABLE + " (id, destination, payload, created_at) values "
                + "(1, 'orders', ?, current_timestamp), (2, 'orders', ?, current_timestamp)",
<#if service.outboxEncryptionEnabled>
                protection.seal(1, "orders", "first", null), protection.seal(2, "orders", "second", null));
<#else>
                "first", "second");
</#if>
        assertThatThrownBy(() -> transaction.executeWithoutResult(tx -> relay.relay()))
                .isInstanceOf(IllegalStateException.class).hasMessage("offline");
        assertThat(pending()).isEqualTo(2);
    }

    @Test
    void anUnknownAgeIsReportedUntilTheHeadHasAValidTimestamp(CapturedOutput output) {
        jdbc.update("insert into " + Outbox.TABLE + " (id) values (1)");
        monitor.check();
        assertThat(output.getAll()).contains("outbox_monitor_unavailable cause=DataRetrievalFailureException");
        jdbc.update("update " + Outbox.TABLE + " set created_at = ? where id = 1", Timestamp.from(Instant.now()));
        monitor.check();
        assertThat(output.getAll()).contains("outbox_head_healthy previous=UNAVAILABLE").doesNotContain("outbox_head_overdue");
    }

    @Test
    void unavailableDoesNotMeanHealthy(CapturedOutput output) {
        jdbc.execute("alter table " + Outbox.TABLE + " rename to unavailable_outbox");
        monitor.check();
        monitor.check();
        assertThat(output.getAll()).containsOnlyOnce("outbox_monitor_unavailable").doesNotContain("outbox_head_healthy");
        jdbc.execute("alter table unavailable_outbox rename to " + Outbox.TABLE);
        monitor.check();
        assertThat(output.getAll()).containsOnlyOnce("outbox_head_healthy previous=UNAVAILABLE");
    }

    private int pending() {
        return jdbc.queryForObject("select count(*) from " + Outbox.TABLE, Integer.class);
    }
}
