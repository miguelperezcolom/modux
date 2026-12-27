package ${project.packageName}.${module.slug}.infra.out.history;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import ${project.packageName}.${module.slug}.application.out.CurrentUser;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * What happened to each row of the audited aggregates: who did it, when, and each field before and after.
 * It is written in the same transaction as the change, so there is not one without the other.
 *
 * <p>Nothing here checks who may read it: whoever shows it has to.
 */
@Component("${module.slug}History")
@RequiredArgsConstructor
public class History {

    public enum What { CREATED, CHANGED, DELETED }

    /** One field; without what it said when it is personal data. */
    public record Change(String field, String before, String after, boolean personal) {}

    /** @param username who did it, or null when nobody was signed in (an event, a scheduled job) */
    public record Entry(String aggregate, String id, String scope, Instant at, String username, What what, List<Change> changes) {}

    static final ObjectMapper JSON = new ObjectMapper();
    static final ObjectMapper NUMBERS = new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    final JdbcTemplate jdbc;
    final CurrentUser currentUser;

    /** Nothing is written when nothing changed. */
    public void write(String aggregate, Object id, String scope, Map<String, String> before, Map<String, String> after, Set<String> personal) {
        var fields = new TreeSet<String>();
        if (before != null) {
            fields.addAll(before.keySet());
        }
        if (after != null) {
            fields.addAll(after.keySet());
        }
        var changes = new ArrayList<Change>();
        for (var field : fields) {
            var was = before == null ? null : before.get(field);
            var is = after == null ? null : after.get(field);
            if (!Objects.equals(was, is)) {
                var secret = personal.contains(field);
                changes.add(new Change(field, secret ? null : was, secret ? null : is, secret));
            }
        }
        if (changes.isEmpty() && before != null && after != null) {
            return;
        }
        var what = before == null ? What.CREATED : after == null ? What.DELETED : What.CHANGED;
        jdbc.update("INSERT INTO modux_history (change_id, aggregate_name, aggregate_id, scope_id, happened_at, username, what, changes) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID().toString(), aggregate, String.valueOf(id), scope, Timestamp.from(Instant.now()), currentUser.username(), what.name(), json(changes));
    }

    /** What happened to one of them, the first thing first. It is there after it has been deleted too. */
    public List<Entry> of(String aggregate, Object id) {
        return jdbc.query("SELECT * FROM modux_history WHERE aggregate_name = ? AND aggregate_id = ? ORDER BY happened_at",
                (rs, n) -> new Entry(rs.getString("aggregate_name"), rs.getString("aggregate_id"), rs.getString("scope_id"), rs.getTimestamp("happened_at").toInstant(),
                        rs.getString("username"), What.valueOf(rs.getString("what")), changes(rs.getString("changes"))), aggregate, String.valueOf(id));
    }

    /** As text that is the same when it is the same: 10.5 and 10.50 are. */
    public static String text(Object value) {
        if (value instanceof BigDecimal number) {
            return number.signum() == 0 ? "0" : number.stripTrailingZeros().toPlainString();
        }
        return value == null ? null : value.toString();
    }

    /** The rows of a list, with their numbers written the same way too. */
    public static String rows(String json) {
        try {
            var rows = NUMBERS.readTree(json);
            rows.forEach(row -> {
                if (row instanceof ObjectNode one) {
                    one.properties().forEach(field -> {
                        if (field.getValue().isNumber()) {
                            field.setValue(TextNode.valueOf(text(field.getValue().decimalValue())));
                        }
                    });
                }
            });
            return rows.isEmpty() ? null : rows.toString();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The rows cannot be read", e);
        }
    }

    private static String json(List<Change> changes) {
        try {
            return JSON.writeValueAsString(changes);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The changes cannot be written down", e);
        }
    }

    private static List<Change> changes(String json) {
        try {
            return JSON.readValue(json, new TypeReference<>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("What was written down cannot be read", e);
        }
    }
}
