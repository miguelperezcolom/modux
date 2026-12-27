package ${project.packageName}.infra.out.outbox;

import java.time.Duration;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** A read-only view of the head of the queue, independent of the relay's transaction. */
@Component
@Profile("!local")
@ConditionalOnProperty(name = "modux.outbox.monitor-enabled", havingValue = "true", matchIfMissing = true)
public final class OutboxMonitor {

    private static final Logger log = LoggerFactory.getLogger(OutboxMonitor.class);
    private enum State { HEALTHY, OVERDUE, UNAVAILABLE }

    private final JdbcTemplate jdbc;
    private final long thresholdSeconds;
    private State previous = State.HEALTHY;

    public OutboxMonitor(JdbcTemplate jdbc,
                         @Value("${r"${modux.outbox.warn-after-seconds:60}"}") long thresholdSeconds) {
        if (thresholdSeconds < 1) throw new IllegalArgumentException("modux.outbox.warn-after-seconds must be positive");
        this.jdbc = jdbc;
        this.thresholdSeconds = thresholdSeconds;
    }

    @Scheduled(fixedDelayString = "${r"${modux.outbox.monitor-delay-ms:30000}"}")
    public void check() {
        // Follow relay order via the primary key. Do not fetch a payload, lock rows or count the backlog.
        long age;
        try {
            var head = jdbc.query("select created_at from " + Outbox.TABLE + " order by id limit 1",
                    (rs, i) -> rs.getTimestamp(1));
            if (!head.isEmpty() && head.getFirst() == null) {
                throw new DataRetrievalFailureException("Missing outbox creation timestamp");
            }
            age = head.isEmpty() ? 0 : Duration.between(head.getFirst().toInstant(), Instant.now()).getSeconds();
        } catch (DataAccessException failure) {
            if (previous != State.UNAVAILABLE) {
                log.warn("outbox_monitor_unavailable cause={}", failure.getClass().getSimpleName());
            }
            previous = State.UNAVAILABLE;
            return;
        }

        var current = age >= thresholdSeconds ? State.OVERDUE : State.HEALTHY;
        if (current == previous) return;
        if (current == State.OVERDUE) {
            log.warn("outbox_head_overdue age_seconds={} threshold_seconds={}", age, thresholdSeconds);
        } else {
            log.info("outbox_head_healthy previous={}", previous);
        }
        previous = current;
    }
}
