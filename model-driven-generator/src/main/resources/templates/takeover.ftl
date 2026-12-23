package ${project.packageName}.${module.slug}.infra.out.takeover;

import ${project.packageName}.application.BusinessRuleException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Who keeps each thing this service takes over from a system that was already there. At the beginning it is
 * kept there, and here there is a copy nobody can change; from the day it is turned, it is kept here and
 * what still changes there is ignored. Each one is turned on its own, and can be turned back.
 */
@Service("${module.slug}Takeover")
public class Takeover {

    /** What is copied while it is kept somewhere else. */
    public interface Copy {

        String name();

        /** The system it is kept in until it is turned. */
        String system();

        /** Every row there against what there is here. */
        Differences differences();

        /** Every row there is copied again, and what is not there any more goes. */
        Again again();

        /** Something it points to has arrived: the field that was waiting for it. */
        void point(long id, String field, long to);
    }

    /**
     * @param theirs, ours what each side says of the fields that are not the same
     * @param why          what is wrong with a row that cannot be copied
     */
    public record Difference(String key, Kind kind, Map<String, Object> theirs, Map<String, Object> ours, String why) {
        public enum Kind { ONLY_THERE, ONLY_HERE, NOT_THE_SAME, CANNOT_BE_COPIED }
    }

    /** @param first some of them; {@code count} says how many there are */
    public record Differences(long rows, long count, List<Difference> first) {
    }

    /** @param failed the ones that could not be copied: with any, nothing goes, because nobody knows what they are */
    public record Again(long copied, long failed) {
    }

    /** @param ignoredAt the last time something changed there after it was turned: somebody still uses it */
    public record State(String name, String system, boolean here, LocalDateTime since, long waiting, long ignored, LocalDateTime ignoredAt) {
    }

    private final JdbcTemplate jdbc;
    private final ObjectProvider<Copy> copies;

    public Takeover(JdbcTemplate jdbc, ObjectProvider<Copy> copies) {
        this.jdbc = jdbc;
        this.copies = copies;
    }

    public List<State> states() {
        return copies.stream().map(this::state).sorted(java.util.Comparator.comparing(State::name)).toList();
    }

    public State state(Copy copy) {
        var waiting = jdbc.queryForObject("select count(*) from modux_takeover_waiting where copy_name = ?", Long.class, copy.name());
        return jdbc.query("select here, since, ignored, ignored_at from modux_takeover where copy_name = ?",
                (rs, n) -> new State(copy.name(), copy.system(), rs.getBoolean(1), rs.getObject(2, LocalDateTime.class), waiting, rs.getLong(3), rs.getObject(4, LocalDateTime.class)),
                copy.name()).stream().findFirst().orElseGet(() -> new State(copy.name(), copy.system(), false, null, waiting, 0, null));
    }

    public Copy copy(String name) {
        return copies.stream().filter(c -> c.name().equalsIgnoreCase(name)).findFirst()
                .orElseThrow(() -> BusinessRuleException.notFound(name + " is not taken over from anywhere"));
    }

    /** Whoever changes something here has to wait until it is kept here. */
    public void mustBeHere(String name, String system) {
        if (!Boolean.TRUE.equals(jdbc.query("select here from modux_takeover where copy_name = ?", rs -> rs.next() ? rs.getBoolean(1) : Boolean.FALSE, name))) {
            throw BusinessRuleException.conflict(<#if es>"«" + name + "» todavía se lleva en " + system + ": cámbialo allí"<#else>"«" + name + "» is still kept in " + system + ": change it there"</#if>);
        }
    }

    /** Whether a change that comes from there is to be copied; otherwise it is noted down. In the transaction of the copy. */
    public boolean stillThere(String name) {
        if (!lock(name)) return true;
        jdbc.update("update modux_takeover set ignored = ignored + 1, ignored_at = ? where copy_name = ?", LocalDateTime.now(), name);
        return false;
    }

    /** Waits until what is being copied of something ends, and lets nothing else of it be copied until this transaction does. */
    public void finish(String name) {
        lock(name);
    }

    /** From now on it is kept here, or there. In a transaction. */
    public void turn(String name, boolean here) {
        lock(name);
        jdbc.update("update modux_takeover set here = ?, since = ?, ignored = 0, ignored_at = null where copy_name = ?", here, LocalDateTime.now(), name);
    }

    /** One at a time: a change that is being copied ends before it is turned. */
    private boolean lock(String name) {
        jdbc.update("insert into modux_takeover (copy_name, here, ignored) values (?, false, 0) on conflict do nothing", name);
        return Boolean.TRUE.equals(jdbc.queryForObject("select here from modux_takeover where copy_name = ? for update", Boolean.class, name));
    }

    // ---- what points to something that has not arrived yet --------------------------------------

    /** @param key what it points to, as it is called there; null when it points to nothing, or to something that is here */
    public void waits(String name, long id, String field, String other, String key) {
        jdbc.update("delete from modux_takeover_waiting where copy_name = ? and row_id = ? and field_name = ?", name, id, field);
        if (key != null) {
            jdbc.update("insert into modux_takeover_waiting (copy_name, row_id, field_name, other_name, other_key) values (?, ?, ?, ?, ?)", name, id, field, other, key);
        }
    }

    public void arrived(String name, String key, long id) {
        for (var row : jdbc.queryForList("select copy_name, row_id, field_name from modux_takeover_waiting where other_name = ? and other_key = ?", name, key)) {
            var from = ((Number) row.get("row_id")).longValue();
            copy((String) row.get("copy_name")).point(from, (String) row.get("field_name"), id);
            waits((String) row.get("copy_name"), from, (String) row.get("field_name"), null, null);
        }
    }

    public void gone(String name, long id) {
        jdbc.update("delete from modux_takeover_waiting where copy_name = ? and row_id = ?", name, id);
    }

    /** A value the model does not have stops here: with it, the row could not even be read. */
    public static String oneOf(String field, String value, List<String> allowed) {
        if (value != null && !allowed.contains(value)) {
            throw new IllegalArgumentException("«" + value + "» is not one of the values of " + field + " " + allowed + ": the mapping has to translate it");
        }
        return value;
    }

    /** What the capture of changes and a query say of the same moment, or of the same amount, is written differently. */
    public static boolean same(Object a, Object b) {
        if (a instanceof java.math.BigDecimal x && b instanceof java.math.BigDecimal y) return x.compareTo(y) == 0;
        if (a instanceof LocalDateTime x && b instanceof LocalDateTime y) {
            return java.util.Objects.equals(x.truncatedTo(java.time.temporal.ChronoUnit.MILLIS), y.truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
        }
        return java.util.Objects.equals(a, b);
    }
}
