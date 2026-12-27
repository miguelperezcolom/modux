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

    @BeforeEach
    void prepare() {
        var source = new DriverManagerDataSource(
            "jdbc:h2:mem:outbox" + java.util.UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(source));
        jdbc.execute("create table " + Outbox.TABLE + " (id bigint primary key, destination varchar, "
                + "payload varchar, created_at timestamp, sent_by varchar)");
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
        var relay = new OutboxRelay(jdbc, broker, 10);
        monitor.check();
        jdbc.update("insert into " + Outbox.TABLE + " (id, destination, payload, created_at) values (?, ?, ?, ?)",
                1L, "orders", "example-payload", Timestamp.from(Instant.now().minusSeconds(120)));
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
        var relay = new OutboxRelay(jdbc, broker, 10);
        jdbc.update("insert into " + Outbox.TABLE + " (id, destination, payload, created_at) values "
                + "(1, 'orders', 'first', current_timestamp), (2, 'orders', 'second', current_timestamp)");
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
