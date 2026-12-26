package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CounterEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * A counter (X-21) checked against the aggregate it reads and the read model it writes, and turned
 * into what the templates need: the key (read-model field, its Java type, the aggregate getter that
 * fills it), the day fan-out, the measures and the condition. Anything that does not fit (a field
 * that does not exist, a measure that is not a number, a condition the invariant language cannot
 * read) is reported and the counter is not generated: a count that silently counts the wrong thing
 * is worse than none.
 */
public final class DerivedCounters {

    private DerivedCounters() {
    }

    /**
     * @param aggregateModel the aggregate's model as the generator sees it (date ranges expanded)
     * @param readModel the read model's model
     * @param whenJava the condition already translated ({@code this.status != ...}), empty if none
     */
    public static Optional<Map<String, Object>> plan(String projectionName, CounterEntity counter,
                                                      ModelEntity aggregateModel, ModelEntity readModel,
                                                      Optional<String> whenJava, Consumer<String> warn) {
        if (counter == null || aggregateModel == null || readModel == null) return Optional.empty();
        var aggFields = byName(aggregateModel);
        var rmFields = byName(readModel);
        var problems = new ArrayList<String>();

        var keys = new ArrayList<Map<String, Object>>();
        counter.key().forEach((rmName, aggNameRaw) -> {
            var aggName = aggNameRaw == null || aggNameRaw.isBlank() ? rmName : aggNameRaw.trim();
            var rmf = rmFields.get(rmName);
            var af = aggFields.get(aggName);
            if (rmf == null || !rmf.basicType()) { problems.add("key " + rmName + ": not a plain field of the read model"); return; }
            if (af == null || !af.basicType()) { problems.add("key " + rmName + ": " + aggName + " is not a plain field of the aggregate"); return; }
            var rmType = javaType(rmf.type());
            var aggType = javaType(af.type());
            String value;
            if (rmType.equals(aggType)) value = "row.get" + cap(aggName) + "()";
            else if ("String".equals(rmType)) value = "(row.get" + cap(aggName) + "() == null ? null : String.valueOf(row.get" + cap(aggName) + "()))";
            else { problems.add("key " + rmName + " (" + rmType + ") cannot take " + aggName + " (" + aggType + ")"); return; }
            keys.add(Map.of("name", rmName, "Name", cap(rmName), "type", rmType, "value", value));
        });
        if (keys.isEmpty() && counter.days() == null) problems.add("no key and no days: every row would add to one cell");

        Map<String, Object> days = null;
        if (counter.days() != null) {
            var d = counter.days();
            var rmf = d.field() == null ? null : rmFields.get(d.field());
            var from = d.from();
            var to = d.to();
            // a dateRange field named alone: its two halves
            if (from != null && (to == null || to.isBlank()) && aggFields.containsKey(from + DateRanges.FROM)) {
                to = from + DateRanges.TO;
                from = from + DateRanges.FROM;
            }
            var ff = from == null ? null : aggFields.get(from);
            var tf = to == null ? null : aggFields.get(to);
            if (rmf == null || rmf.type() != FieldDataType.date) problems.add("days.field " + d.field() + ": not a date of the read model");
            else if (ff == null || ff.type() != FieldDataType.date) problems.add("days.from " + d.from() + ": not a date of the aggregate");
            else if (tf == null || tf.type() != FieldDataType.date) problems.add("days.to " + d.to() + ": not a date of the aggregate");
            else days = Map.of("name", d.field(), "Name", cap(d.field()), "from", "row.get" + cap(from) + "()",
                        "to", "row.get" + cap(to) + "()", "exclusive", Boolean.TRUE.equals(d.exclusive()));
        }

        var measures = new ArrayList<Map<String, Object>>();
        counter.measures().forEach((rmName, sourceRaw) -> {
            var rmf = rmFields.get(rmName);
            if (rmf == null || !(rmf.type() == FieldDataType.integer || rmf.type() == FieldDataType.number || rmf.type() == FieldDataType.money)) {
                problems.add("measure " + rmName + ": not an integer or decimal field of the read model");
                return;
            }
            var decimal = rmf.type() != FieldDataType.integer;
            var source = sourceRaw == null || sourceRaw.isBlank() ? "1" : sourceRaw.trim();
            String value;
            if (source.matches("-?\\d+(\\.\\d+)?")) {
                if (!decimal && source.contains(".")) { problems.add("measure " + rmName + ": an integer cannot add " + source); return; }
                value = decimal ? "new java.math.BigDecimal(\"" + source + "\")" : source;
            } else {
                var af = aggFields.get(source);
                if (af == null || !(af.type() == FieldDataType.integer || af.type() == FieldDataType.number || af.type() == FieldDataType.money)) {
                    problems.add("measure " + rmName + ": " + source + " is not a number of the aggregate");
                    return;
                }
                var sourceDecimal = af.type() != FieldDataType.integer;
                if (!decimal && sourceDecimal) { problems.add("measure " + rmName + " is an integer: it cannot add the decimal " + source); return; }
                var get = "row.get" + cap(source) + "()";
                value = decimal
                        ? (sourceDecimal ? "(" + get + " == null ? java.math.BigDecimal.ZERO : " + get + ")"
                                : "(" + get + " == null ? java.math.BigDecimal.ZERO : java.math.BigDecimal.valueOf(" + get + "))")
                        : "(" + get + " == null ? 0 : " + get + ")";
            }
            measures.add(Map.of("name", rmName, "Name", cap(rmName), "decimal", decimal, "value", value));
        });
        if (measures.isEmpty()) problems.add("no measure: nothing to count");

        var when = counter.when() == null ? "" : counter.when().trim();
        if (!when.isEmpty() && whenJava.isEmpty()) problems.add("when '" + when + "': not in the comparison language of invariants");

        if (!problems.isEmpty()) {
            warn.accept("Counter of projection " + projectionName + " not generated: " + String.join("; ", problems));
            return Optional.empty();
        }
        var plan = new HashMap<String, Object>();
        plan.put("keys", keys);
        if (days != null) plan.put("days", days);
        plan.put("measures", measures);
        plan.put("when", when.replace("\n", " "));
        plan.put("whenJava", whenJava.orElse(""));
        return Optional.of(plan);
    }

    private static Map<String, ModelFieldEntity> byName(ModelEntity model) {
        var out = new HashMap<String, ModelFieldEntity>();
        if (model.fields() != null) model.fields().forEach(f -> out.put(f.name(), f));
        return out;
    }

    static String javaType(FieldDataType type) {
        if (type == null) return "String";
        return switch (type) {
            case integer -> "Integer";
            case number, money -> "java.math.BigDecimal";
            case bool -> "Boolean";
            case date -> "java.time.LocalDate";
            case time -> "java.time.LocalTime";
            case dateTime -> "java.time.LocalDateTime";
            default -> "String";
        };
    }

    private static String cap(String s) {
        return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** The read-model rows the counters keep: key fields first, then the day. */
    public static List<Map<String, Object>> keyColumns(Map<String, Object> plan) {
        var out = new ArrayList<Map<String, Object>>();
        if (plan.get("keys") instanceof List<?> keys) keys.forEach(k -> out.add(castMap(k)));
        if (plan.get("days") instanceof Map<?, ?> d) out.add(castMap(d));
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object o) {
        return (Map<String, Object>) o;
    }
}
