package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The fields of a model that nobody types, worked out from others of the same model in the language of
 * {@link ValueExpression}: each one after those it needs.
 */
public final class ComputedFields {

    private static final Pattern WORD = Pattern.compile("'[^']*'|\"[^\"]*\"|[A-Za-z_][A-Za-z0-9_.]*");

    private ComputedFields() {
    }

    /** {@code java}: what it is worth, inside the aggregate. */
    public record Computed(String name, String expression, String java) {}

    /** What can be generated, in order, and what is wrong with the rest. */
    public record Result(List<Computed> fields, List<String> errors) {}

    public static Result of(List<ModelFieldEntity> fields) {
        var byName = new LinkedHashMap<String, ModelFieldEntity>();
        var operands = new LinkedHashMap<String, String>();
        for (var f : fields) {
            byName.put(f.name(), f);
            if (f.type() == FieldDataType.dateRange) {
                List.of(DateRanges.FROM, DateRanges.TO).forEach(end -> operands.put(f.name() + end, "date|this." + f.name() + end));
            }
            var type = typeOf(f);
            if (type != null) operands.put(f.name(), type + "|this." + f.name());
        }
        var result = new Result(new ArrayList<>(), new ArrayList<>());
        var done = new LinkedHashSet<String>();
        fields.stream().filter(ModelFieldEntity::workedOut).forEach(f -> add(f, byName, operands, done, new LinkedHashSet<>(), result));
        return result;
    }

    private static void add(ModelFieldEntity f, Map<String, ModelFieldEntity> byName, Map<String, String> operands,
                            Set<String> done, Set<String> path, Result result) {
        if (done.contains(f.name())) return;
        if (!path.add(f.name())) {
            result.errors().add("'" + f.name() + "' is worked out from itself (" + String.join(" → ", path) + " → " + f.name() + ").");
            done.addAll(path);
            return;
        }
        var words = WORD.matcher(f.computed()).results().map(java.util.regex.MatchResult::group).filter(w -> !w.startsWith("'") && !w.startsWith("\"")).toList();
        for (var word : words) {
            var other = byName.get(word);
            if (other != null && other.workedOut()) add(other, byName, operands, done, path, result);
        }
        path.remove(f.name());
        if (!done.add(f.name())) return;
        // it is kept: with today in it, it would be wrong tomorrow
        if (words.stream().anyMatch(w -> !byName.containsKey(w) && (w.equalsIgnoreCase("today") || w.equalsIgnoreCase("businessDate")))) {
            result.errors().add("'" + f.name() + "' cannot depend on today: it is worked out when the row changes, not every day.");
            return;
        }
        var type = typeOf(f);
        var java = type == null ? Optional.<String>empty() : ValueExpression.toJava(f.computed(), type, operands, "null");
        if (java.isEmpty()) {
            result.errors().add("'" + f.name() + "' = '" + f.computed() + "' is not understood: it takes fields of the same model, numbers, texts, + - * and dates with days"
                    + (type == null ? ", and gives a text, a number, a yes or no, a date or a time." : "."));
            return;
        }
        result.fields().add(new Computed(f.name(), f.computed(), java.get()));
    }

    private static String typeOf(ModelFieldEntity f) {
        if (!f.basicType() || Boolean.TRUE.equals(f.collection())) return null;
        if (f.type() == null) return "string";
        return switch (f.type()) {
            case string -> "string";
            case integer -> "integer";
            case number, money -> "decimal";
            case bool -> "bool";
            case date -> "date";
            case time -> "time";
            case dateTime -> "datetime";
            default -> null;
        };
    }
}
