package ${project.packageName}.${module.slug}.infra.out.inbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * What a subscription has already been told, and what it has been told too early (inbox pattern).
 *
 * <p>A message is noted down in the same transaction as what it causes: both happen or neither does, so
 * one that comes again is done once. It is known by its broker coordinates (topic, partition, offset),
 * which only a redelivery repeats, or by the field that identifies the event when the subscription names one.
 *
 * <p>With an order, the messages of the same key are done by their number: the old ones are ignored, and
 * (consecutive) what comes early is kept until what is missing arrives.
 */
@Service("${jstr(module.slug)}Inbox")
public class Inbox {

    private static final Logger log = LoggerFactory.getLogger(Inbox.class);

    /** @param startsAt the number of the first one; null when only the newest matters, whatever is missing */
    public record Order(Long startsAt, Integer waitSeconds) {}

    private record Held(String id, long number, String payload) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public Inbox(JdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactions);
    }

    /** Does {@code work} with the message unless it was already done. */
    public void once(String subscription, String id, String payload, Consumer<String> work) {
        transaction.executeWithoutResult(tx -> {
            if (note(subscription, id)) work.accept(payload);
        });
    }

    /** The same, in the order their numbers say among those of the same key. */
    public void inOrder(String subscription, Order order, String id, String key, long number, String payload, Consumer<String> work) {
        transaction.executeWithoutResult(tx -> {
            var last = lock(subscription, order, key);
            if (last != null && number <= last) {
                log.info("{}: {} number {} comes after {}, and is ignored", subscription, key, number, last);
                return;
            }
            if (order.startsAt() != null && number > last + 1) {
                jdbc.update("insert into modux_inbox_held (subscription_name, order_key, sequence_number, message_id, payload, held_at) values (?, ?, ?, ?, ?, ?) on conflict do nothing",
                        subscription, key, number, id, payload, Timestamp.from(Instant.now()));
                log.info("{}: {} number {} waits for number {}", subscription, key, number, last + 1);
                return;
            }
            if (note(subscription, id)) work.accept(payload);
            done(subscription, key, number);
        });
        if (order.startsAt() != null) goOn(subscription, order, key, work);
    }

    /**
     * What was waiting and can be done now; and, when the wait is over, what goes on without what is missing.
     *
     * @param read whether everything published until a moment has been read: until then, what is missing may
     *             be there already (after a stop, with a queue to go through), and it is not given up for lost
     */
    public void onTime(String subscription, Order order, Predicate<Instant> read, Consumer<String> work) {
        for (var key : jdbc.queryForList("select distinct order_key from modux_inbox_held where subscription_name = ? and error is null limit 200", String.class, subscription)) {
            try {
                goOn(subscription, order, key, work);
                if (order.waitSeconds() == null) continue;
                var skipped = Boolean.TRUE.equals(transaction.execute(tx -> {
                    var last = lock(subscription, order, key);
                    var since = jdbc.queryForObject("select min(held_at) from modux_inbox_held where subscription_name = ? and order_key = ? and error is null", Timestamp.class, subscription, key);
                    var until = since == null ? null : since.toInstant().plusSeconds(order.waitSeconds());
                    if (until == null || until.isAfter(Instant.now()) || !read.test(until)) return false;
                    var next = jdbc.queryForObject("select min(sequence_number) from modux_inbox_held where subscription_name = ? and order_key = ? and error is null", Long.class, subscription, key);
                    if (next > last + 1) {
                        log.warn("{}: {} goes on without the numbers from {} to {}, which did not arrive in {} s", subscription, key, last + 1, next - 1, order.waitSeconds());
                        done(subscription, key, next - 1);
                    }
                    return next > last + 1;
                }));
                if (skipped) goOn(subscription, order, key, work);
            } catch (RuntimeException e) {
                // the others go on; this one is tried again the next time, for as long as something missing would be waited for
                if (!givenUp(subscription, order, key, e)) log.warn("{}: what was waiting of {} could not be done: {}", subscription, key, e.toString());
            }
        }
    }

    /**
     * One that keeps failing is not waited for longer than one that does not arrive: it is put aside, in
     * its table with its error, and the next ones go on.
     */
    private boolean givenUp(String subscription, Order order, String key, RuntimeException e) {
        if (order.waitSeconds() == null) return false;
        return Boolean.TRUE.equals(transaction.execute(tx -> {
            var next = lock(subscription, order, key) + 1;
            var first = jdbc.update("update modux_inbox_held set failed_at = ? where subscription_name = ? and order_key = ? and sequence_number = ? and failed_at is null",
                    Timestamp.from(Instant.now()), subscription, key, next) == 1;
            if (first) return false;
            var aside = jdbc.update("update modux_inbox_held set error = ? where subscription_name = ? and order_key = ? and sequence_number = ? and error is null and failed_at <= ?",
                    e.toString(), subscription, key, next, Timestamp.from(Instant.now().minusSeconds(order.waitSeconds()))) == 1;
            if (!aside) return false;
            log.error("{}: {} number {} could not be done, and is put aside in modux_inbox_held", subscription, key, next, e);
            done(subscription, key, next);
            return true;
        }));
    }

    /** One transaction each: what fails stays where it is, and what was done before it is done. */
    private void goOn(String subscription, Order order, String key, Consumer<String> work) {
        boolean more = true;
        while (more) {
            more = next(subscription, order, key, work);
        }
    }

    /** Does the one that follows the last one done, if it is there; says whether there was one. */
    private boolean next(String subscription, Order order, String key, Consumer<String> work) {
        return Boolean.TRUE.equals(transaction.execute(tx -> {
            var last = lock(subscription, order, key);
            jdbc.update("delete from modux_inbox_held where subscription_name = ? and order_key = ? and sequence_number <= ? and error is null", subscription, key, last);
            var next = jdbc.query("select message_id, sequence_number, payload from modux_inbox_held where subscription_name = ? and order_key = ? and sequence_number = ? and error is null",
                    (rs, i) -> new Held(rs.getString(1), rs.getLong(2), rs.getString(3)), subscription, key, last + 1).stream().findFirst().orElse(null);
            if (next == null) return false;
            if (note(subscription, next.id())) work.accept(next.payload());
            done(subscription, key, next.number());
            jdbc.update("delete from modux_inbox_held where subscription_name = ? and order_key = ? and sequence_number = ?", subscription, key, next.number());
            return true;
        }));
    }

    /** The number of the last one done, with its row locked; the one before the first when there is none. */
    private Long lock(String subscription, Order order, String key) {
        jdbc.update("insert into modux_inbox_order (subscription_name, order_key, last_number) values (?, ?, ?) on conflict do nothing",
                subscription, key, order.startsAt() == null ? null : order.startsAt() - 1);
        return jdbc.queryForObject("select last_number from modux_inbox_order where subscription_name = ? and order_key = ? for update", Long.class, subscription, key);
    }

    private void done(String subscription, String key, long number) {
        jdbc.update("update modux_inbox_order set last_number = ? where subscription_name = ? and order_key = ?", number, subscription, key);
    }

    /** False when it was already there. Two that arrive at once wait for each other here. */
    private boolean note(String subscription, String id) {
        return id == null || jdbc.update("insert into modux_inbox (id, subscription_name, message_hash, processed_at) values (nextval('modux_inbox_sequence'), ?, ?, ?) on conflict do nothing",
                subscription, id, Timestamp.from(Instant.now())) == 1;
    }

    /**
     * What a message is known by: its broker coordinates (topic:partition:offset), or its payload when
     * it has none (unit tests, other binders).
     */
    public static String dedupKey(Message<?> message) {
        var headers = message.getHeaders();
        var topic = headers.get("kafka_receivedTopic");
        var partition = headers.get("kafka_receivedPartitionId") != null
                ? headers.get("kafka_receivedPartitionId")
                : headers.get("kafka_receivedPartition");
        var offset = headers.get("kafka_offset");
        if (topic != null && partition != null && offset != null) {
            return hashOf(topic + ":" + partition + ":" + offset);
        }
        // A binder may allocate a fresh byte[] on every delivery, including for Avro.
        var payload = message.getPayload();
        return payload instanceof byte[] bytes ? digest("payload:", bytes) : hashOf(payload == null ? "" : payload.toString());
    }

    /** A configured event id can arrive as raw header bytes or as text in the payload. */
    public static String dedupKey(Message<?> message, Object eventId) {
        if (eventId == null) return dedupKey(message);
        return eventId instanceof byte[] bytes ? digest("id:", bytes) : hashOf("id:" + eventId);
    }

    public static String hashOf(String text) {
        return digest("", text.getBytes(StandardCharsets.UTF_8));
    }

    private static String digest(String prefix, byte[] bytes) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            if (!prefix.isEmpty()) digest.update(prefix.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest.digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
