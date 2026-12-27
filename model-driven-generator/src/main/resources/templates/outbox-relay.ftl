package ${project.packageName}.infra.out.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.MimeTypeUtils;

/**
 * Delivers what {@link Outbox} stored, oldest first. Rows are locked with SKIP LOCKED, so several
 * instances of the service relay in parallel without sending a row twice; a row is deleted only
 * once the broker accepted it, so a crash in between resends it (consumers dedupe by inbox).
 */
@Component
@Profile("!local")
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

<#if service.outboxEncryptionEnabled>
    private final OutboxProtection protection;
</#if>
    private final JdbcTemplate jdbc;
    private final StreamBridge broker;
    private final int batchSize;

    public OutboxRelay(JdbcTemplate jdbc, StreamBridge broker,
                       @Value("${r"${modux.outbox.batch-size:100}"}") int batchSize<#if service.outboxEncryptionEnabled>, OutboxProtection protection</#if>) {
<#if service.outboxEncryptionEnabled>
        this.protection = protection;
</#if>
        this.jdbc = jdbc;
        this.broker = broker;
        this.batchSize = batchSize;
    }

    record Pending(long id, String destination, String payload, String sentBy) {
        @Override public String toString() { return "Pending[id=" + id + "]"; }
    }

    @Scheduled(fixedDelayString = "${r"${modux.outbox.relay-delay-ms:500}"}")
    @Transactional
    public void relay() {
        var batch = jdbc.query("select id, destination, payload, sent_by from " + Outbox.TABLE
                        + " order by id limit " + batchSize + " for update skip locked",
<#if service.outboxEncryptionEnabled>
                (rs, i) -> protection.open(rs.getLong("id"), rs.getString("destination"), rs.getString("payload"),
                        rs.getString("sent_by")));
<#else>
                (rs, i) -> new Pending(rs.getLong("id"), rs.getString("destination"), rs.getString("payload"),
                        rs.getString("sent_by")));
</#if>
<#if !service.outboxEncryptionEnabled>
        // before sending any: a failure halfway would send the earlier ones again on every pass
        if (batch.stream().anyMatch(event -> event.payload() != null && event.payload().startsWith("modux:v1:"))) {
            throw new IllegalStateException("Encrypted outbox requires outboxEncryptionEnabled");
        }
</#if>
        for (var event : batch) {
            var message = MessageBuilder.withPayload(event.payload())
                    .setHeader("contentType", MimeTypeUtils.APPLICATION_JSON_VALUE)
                    .build();
            if (!sendAs(event.sentBy(), event.destination(), message)) {
                // stop here: the rest waits, so per-destination order is kept
                log.warn("Outbox: {} rejected event {}, will retry", event.destination(), event.id());
                return;
            }
            jdbc.update("delete from " + Outbox.TABLE + " where id = ?", event.id());
        }
    }

    /**
     * Sends as the caller the event was stored for (the bus signature names them), or as the
     * system when nobody was signed in.
     */
    private boolean sendAs(String sentBy, String destination, org.springframework.messaging.Message<?> message) {
        if (sentBy == null || sentBy.indexOf('|') < 0) {
            return broker.send(destination, message);
        }
        var bar = sentBy.indexOf('|');
        var roles = java.util.Arrays.stream(sentBy.substring(bar + 1).split(","))
                .filter(r -> !r.isBlank())
                .map(org.springframework.security.core.authority.SimpleGrantedAuthority::new).toList();
        var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        context.setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken
                .authenticated(sentBy.substring(0, bar), null, roles));
        var previous = org.springframework.security.core.context.SecurityContextHolder.getContext();
        org.springframework.security.core.context.SecurityContextHolder.setContext(context);
        try {
            return broker.send(destination, message);
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.setContext(previous);
        }
    }
}
