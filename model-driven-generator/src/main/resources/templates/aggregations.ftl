package ${project.packageName}.${module.slug}.infra.in.aggregation;

import com.fasterxml.jackson.databind.ObjectMapper;
import ${project.packageName}.${module.slug}.application.mappers.Payloads;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Joins what arrives separately, and in any order, into one event. What has arrived of each key is kept
 * in {@code modux_aggregation_item}; the row of its key in {@code modux_aggregation} is locked while it
 * changes, so two sources arriving at once do not miss each other. The event is sent in the same
 * transaction that marks the key as done: with an outbox it is published exactly once per key.
 */
@Component("${module.slug}Aggregations")
public class Aggregations {

    private static final Logger log = LoggerFactory.getLogger(Aggregations.class);

    /** One of the things joined: many per key or one; without the ones that are required it is not complete. */
    public record Source(String name, boolean many, boolean required) {}

    /** {@code later}: a change after it was published is told too; {@code laterComplete}: only while it is still complete. */
    public record Definition(String name, List<Source> sources, String completeWhen, Integer quietSeconds, Integer timeoutSeconds,
                             String onTimeout, boolean includeExisting, boolean later, boolean laterComplete) {}

    /** What is published, made from what was joined. */
    public interface Publication {
        Object event(Map<String, Object> joined, boolean later);

        void publish(Object event);
    }

    private record Group(Instant startedAt, Instant changedAt, Instant doneAt, String outcome, String published, boolean live, Instant dueAt) {}

    private static final Set<String> UNKNOWN = ConcurrentHashMap.newKeySet();

    private record Item(String source, String content, boolean live) {}

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final TransactionTemplate transaction;

    public Aggregations(JdbcTemplate jdbc, ObjectMapper mapper, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.transaction = new TransactionTemplate(transactions);
    }

    /**
     * Something of a source was added, changed or deleted.
     *
     * @param id   what tells it from the others of its source; the same one twice replaces what there was
     * @param key  which group it belongs to; null when it belongs to none
     * @param row  what it says now; null when it was deleted
     * @param live false for what was already in a table the first time it was read
     */
    public void changed(Definition definition, String source, String id, String key, Map<String, Object> row, boolean live, Publication publication) {
        transaction.executeWithoutResult(tx -> {
            var before = jdbc.query("select group_key, content from modux_aggregation_item where aggregation = ? and source = ? and item_id = ?",
                    (rs, i) -> Map.entry(rs.getString(1), rs.getString(2)), definition.name(), source, id).stream().findFirst().orElse(null);
            var now = Instant.now();
            var gone = row == null || key == null;
            if (gone && before == null) return;
            // always in the same order, so that two moves between the same groups do not wait for each other
            var keys = new TreeSet<String>();
            if (before != null) keys.add(before.getKey());
            if (!gone) keys.add(key);
            var groups = new LinkedHashMap<String, Group>();
            keys.forEach(k -> groups.put(k, lock(definition, k, now)));
            if (gone) {
                jdbc.update("delete from modux_aggregation_item where aggregation = ? and source = ? and item_id = ?", definition.name(), source, id);
            } else {
                if (closed(definition, groups.get(key))) {
                    // it moved to one that is already done: it only leaves the other
                    if (before == null || before.getKey().equals(key)) return;
                    jdbc.update("delete from modux_aggregation_item where aggregation = ? and source = ? and item_id = ?", definition.name(), source, id);
                } else {
                    var content = json(keepingWhatWasNotSent(row, before == null ? null : before.getValue()));
                    if (before != null && before.getKey().equals(key) && before.getValue().equals(content)) return; // it arrived twice
                    if (jdbc.update("update modux_aggregation_item set group_key = ?, content = ?, live = ?, changed_at = ? where aggregation = ? and source = ? and item_id = ?",
                            key, content, live, Timestamp.from(now), definition.name(), source, id) == 0) {
                        jdbc.update("insert into modux_aggregation_item (aggregation, source, item_id, group_key, content, live, changed_at) values (?, ?, ?, ?, ?, ?, ?)",
                                definition.name(), source, id, key, content, live, Timestamp.from(now));
                    }
                }
            }
            groups.forEach((k, group) -> {
                // the time it is waited for starts with the first change that is news
                var started = live && !group.live() && group.doneAt() == null ? now : group.startedAt();
                look(definition, k, new Group(started, now, group.doneAt(), group.outcome(), group.published(), group.live() || live, null), now, false, publication);
            });
        });
    }

    /**
     * What time alone decides: those that have been quiet for long enough, and those that did not make it.
     *
     * @param read whether everything published until a moment has been read: until then what is missing, or
     *             the change that breaks the quiet, may be there already (after a stop, with a queue to go through)
     */
    public void onTime(Definition definition, Predicate<Instant> read, Publication publication) {
        var now = Instant.now();
        var due = jdbc.query("select group_key, due_at from modux_aggregation where aggregation = ? and due_at <= ? order by due_at limit 200",
                (rs, i) -> Map.entry(rs.getString(1), rs.getTimestamp(2).toInstant()), definition.name(), Timestamp.from(now));
        if (due.isEmpty()) return;
        var all = read.test(now);
        for (var one : due) {
            if (!all && !read.test(one.getValue())) return; // nor the ones that come after it
            var key = one.getKey();
            try {
                transaction.executeWithoutResult(tx -> {
                    var group = lock(definition, key, now);
                    if (group.dueAt() != null && !group.dueAt().isAfter(now)) look(definition, key, group, now, true, publication);
                });
            } catch (RuntimeException e) {
                // the others go on; this one is tried again the next time
                log.error("{}: {} could not be published", definition.name(), key, e);
            }
        }
    }

    private Group lock(Definition definition, String key, Instant now) {
        jdbc.update("insert into modux_aggregation (aggregation, group_key, started_at, changed_at, live) values (?, ?, ?, ?, false) on conflict do nothing",
                definition.name(), key, Timestamp.from(now), Timestamp.from(now));
        return jdbc.queryForObject("select started_at, changed_at, done_at, outcome, published, live, due_at from modux_aggregation where aggregation = ? and group_key = ? for update",
                (rs, i) -> new Group(rs.getTimestamp(1).toInstant(), rs.getTimestamp(2).toInstant(), instant(rs.getTimestamp(3)), rs.getString(4), rs.getString(5),
                        rs.getBoolean(6), instant(rs.getTimestamp(7))), definition.name(), key);
    }

    /** Done, and nobody wants to know what happens afterwards: nothing else is kept of it. */
    private static boolean closed(Definition definition, Group group) {
        return group.doneAt() != null && (!definition.later() || "DISCARDED".equals(group.outcome()));
    }

    private void look(Definition definition, String key, Group group, Instant now, boolean timeIsUp, Publication publication) {
        if (closed(definition, group)) return;
        var items = jdbc.query("select source, content, live from modux_aggregation_item where aggregation = ? and group_key = ? order by changed_at, item_id",
                (rs, i) -> new Item(rs.getString(1), rs.getString(2), rs.getBoolean(3)), definition.name(), key);
        if (items.isEmpty() && group.doneAt() == null) {
            jdbc.update("delete from modux_aggregation where aggregation = ? and group_key = ?", definition.name(), key);
            return;
        }
        var joined = join(definition, items);
        var complete = complete(definition, joined);
        var quietAt = definition.quietSeconds() == null ? group.changedAt() : group.changedAt().plusSeconds(definition.quietSeconds());
        var quiet = !quietAt.isAfter(now);
        if (group.doneAt() != null) {
            if (definition.laterComplete() && !complete || items.isEmpty()) {
                save(definition, key, group, null);
            } else if (!quiet) {
                save(definition, key, group, quietAt);
            } else {
                var event = publication.event(joined, true);
                var told = json(event);
                if (!told.equals(group.published())) publication.publish(event);
                save(definition, key, new Group(group.startedAt(), group.changedAt(), group.doneAt(), group.outcome(), told, group.live(), null), null);
            }
            return;
        }
        if (complete && !quiet) {
            save(definition, key, group, quietAt);
            return;
        }
        if (complete) {
            // what was already complete before anybody listened is not news
            var news = definition.includeExisting() || items.stream().anyMatch(Item::live);
            if (news) publication.publish(publication.event(joined, false));
            done(definition, key, group, now, news ? "PUBLISHED" : "EXISTING", joined, publication);
            return;
        }
        // what was there from the beginning, and nobody has touched, is not waited for
        var deadline = definition.timeoutSeconds() == null || !group.live() ? null : group.startedAt().plusSeconds(definition.timeoutSeconds());
        if (deadline == null || deadline.isAfter(now) || !timeIsUp) {
            save(definition, key, group, deadline == null || !deadline.isAfter(now) && "WAIT".equals(definition.onTimeout()) ? null : deadline);
            return;
        }
        switch (definition.onTimeout()) {
            case "PUBLISH" -> {
                log.warn("{}: {} was not complete in time, and is published with what there is", definition.name(), key);
                publication.publish(publication.event(joined, false));
                done(definition, key, group, now, "INCOMPLETE", joined, publication);
            }
            case "DISCARD" -> {
                log.warn("{}: {} was not complete in time, and is discarded", definition.name(), key);
                done(definition, key, group, now, "DISCARDED", joined, publication);
            }
            default -> {
                log.warn("{}: {} is still not complete after {} s; it is waited for", definition.name(), key, definition.timeoutSeconds());
                save(definition, key, group, null);
            }
        }
    }

    private void done(Definition definition, String key, Group group, Instant now, String outcome, Map<String, Object> joined, Publication publication) {
        var follow = definition.later() && !outcome.equals("DISCARDED");
        // what a later change is compared with
        save(definition, key, new Group(group.startedAt(), group.changedAt(), now, outcome, follow ? json(publication.event(joined, true)) : null, group.live(), null), null);
        if (!follow) jdbc.update("delete from modux_aggregation_item where aggregation = ? and group_key = ?", definition.name(), key);
    }

    private void save(Definition definition, String key, Group group, Instant dueAt) {
        jdbc.update("update modux_aggregation set started_at = ?, changed_at = ?, done_at = ?, outcome = ?, published = ?, live = ?, due_at = ? where aggregation = ? and group_key = ?",
                Timestamp.from(group.startedAt()), Timestamp.from(group.changedAt()), timestamp(group.doneAt()), group.outcome(), group.published(), group.live(),
                timestamp(dueAt), definition.name(), key);
    }

    /** By source: the list of the ones that are many, the last one of the others. */
    private Map<String, Object> join(Definition definition, List<Item> items) {
        var joined = new LinkedHashMap<String, Object>();
        for (var source : definition.sources()) {
            var rows = items.stream().filter(i -> i.source().equals(source.name())).map(i -> read(i.content())).toList();
            joined.put(source.name(), source.many() ? rows : rows.isEmpty() ? null : rows.get(rows.size() - 1));
        }
        return joined;
    }

    private static boolean complete(Definition definition, Map<String, Object> joined) {
        for (var source : definition.sources()) {
            var there = joined.get(source.name());
            if (source.required() && (there == null || there instanceof List<?> l && l.isEmpty())) return false;
        }
        return definition.completeWhen() == null || Boolean.TRUE.equals(Payloads.value(definition.completeWhen(), joined));
    }

    // ---- what conditions and values say ----------------------------------------------

    /** The column of that name, in the first source that has one of those that are one per key. */
    public static Object find(String aggregation, String field, Map<String, Object> joined) {
        for (var source : joined.values()) {
            if (source instanceof Map<?, ?> row && Payloads.has(row, field)) return Payloads.get(row, field);
        }
        if (joined.values().stream().allMatch(Objects::nonNull) && UNKNOWN.add(aggregation + "." + field)) {
            log.warn("{}: no source has a column for the field {} of the event; say where it comes from", aggregation, field);
        }
        return null;
    }

    /** The rows of a source, as the list of the event says them: {@code unidades:integer}. */
    public String rows(Object rows, List<String> fields) {
        if (!(rows instanceof List<?> list)) return null;
        return json(list.stream().map(r -> {
            if (!(r instanceof Map<?, ?> row) || fields.isEmpty()) return r;
            var out = new LinkedHashMap<String, Object>();
            fields.forEach(f -> {
                var name = f.substring(0, f.indexOf(':'));
                var value = Payloads.get(row, name);
                out.put(name, switch (f.substring(name.length() + 1)) {
                    case "integer" -> Payloads.integer(value);
                    case "num" -> Payloads.num(value);
                    case "bool" -> Payloads.bool(value);
                    case "date" -> Payloads.date(value);
                    case "time" -> Payloads.time(value);
                    case "dateTime" -> Payloads.dateTime(value);
                    default -> Payloads.text(value);
                });
            });
            return out;
        }).toList());
    }

    // ---- json ------------------------------------------------------------------------

    /** A long column that did not change is not in the log of the database: what there was is kept. */
    private Map<String, Object> keepingWhatWasNotSent(Map<String, Object> row, String before) {
        if (!row.containsValue("__debezium_unavailable_value")) return row;
        var known = before == null ? Map.<String, Object>of() : read(before);
        var whole = new LinkedHashMap<>(row);
        whole.replaceAll((k, v) -> "__debezium_unavailable_value".equals(v) ? known.get(k) : v);
        return whole;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> read(String json) {
        try {
            return new LinkedHashMap<>((Map<String, Object>) mapper.readValue(json, Map.class));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("It is not a JSON object: " + e.getOriginalMessage(), e);
        }
    }

    private String json(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private static Timestamp timestamp(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }
}
