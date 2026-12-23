package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The number the system gives to a new row ({@code systemValue: SEQUENCE} in the model of an aggregate): which
 * series it is taken from, and how it is written.
 */
public final class Numbering {

    private static final Pattern PART = Pattern.compile("\\{([^{}]*)}");
    private static final Set<String> DATES = Set.of("yyyy", "yy", "MM", "dd");

    private Numbering() {
    }

    /**
     * @param series, value the Java of the name of the series and of what is written, from {@code entity}, {@code day} and {@code n}
     * @param needs         the fields of the row it cannot do without
     * @param dated         whether it needs the date
     * @param scoped        whether it needs the scope
     */
    public record Numbered(String name, String series, String value, List<String> needs, boolean dated, boolean scoped,
                           List<String> errors, List<String> warnings) {}

    public static Numbered of(String aggregate, boolean hasScopes, List<ModelFieldEntity> fields, ModelFieldEntity f) {
        var errors = new ArrayList<String>();
        var warnings = new ArrayList<String>();
        var needs = new LinkedHashSet<String>();
        var pattern = f.numbering() == null || f.numbering().pattern() == null || f.numbering().pattern().isBlank() ? null : f.numbering().pattern();
        var per = f.numbering() == null || f.numbering().per() == null ? hasScopes ? List.of("SCOPE") : List.<String>of() : f.numbering().per();
        var who = "'" + f.name() + "'";
        var integer = f.type() == FieldDataType.integer;
        if (!f.basicType() || f.type() != null && f.type() != FieldDataType.string && !integer) errors.add(who + " takes a number from the system: it has to be a text or an integer.");
        if (integer && pattern != null) errors.add(who + " is written with a pattern: it has to be a text.");

        var dated = false;
        var scoped = false;
        var series = new StringBuilder("\"" + aggregate + "." + f.name() + "\"");
        for (var one : per) {
            switch (one) {
                case "SCOPE" -> {
                    scoped = true;
                    series.append(" + \"|\" + entity.scope()");
                }
                case "YEAR" -> {
                    dated = true;
                    series.append(" + \"|\" + day.getYear()");
                }
                case "MONTH" -> {
                    dated = true;
                    series.append(" + \"|\" + java.time.YearMonth.from(day)");
                }
                default -> {
                    if (field(fields, f, one) == null) errors.add(who + " is numbered per '" + one + "': it has to be SCOPE, YEAR, MONTH, or a text or a number of the same model.");
                    needs.add(one);
                    series.append(" + \"|\" + entity.get" + capitalized(one) + "()");
                }
            }
        }

        var value = integer ? "Math.toIntExact(n)" : "String.valueOf(n)";
        if (pattern != null) {
            var parts = new ArrayList<String>();
            var names = new LinkedHashSet<String>();
            var m = PART.matcher(pattern);
            var at = 0;
            while (m.find()) {
                text(parts, pattern.substring(at, m.start()));
                at = m.end();
                var name = m.group(1);
                names.add(name);
                if (name.equals("n")) parts.add("n");
                else if (name.matches("n:[1-9]\\d?")) parts.add("String.format(java.util.Locale.ROOT, \"%0" + name.substring(2) + "d\", n)");
                else if (DATES.contains(name)) {
                    dated = true;
                    parts.add("day.format(java.time.format.DateTimeFormatter.ofPattern(\"" + name + "\", java.util.Locale.ROOT))");
                } else if (name.equals("scope")) {
                    scoped = true;
                    parts.add("entity.scope()");
                } else {
                    if (field(fields, f, name) == null) errors.add(who + ": '{" + name + "}' is neither {n}, {n:6}, {yyyy}, {yy}, {MM}, {dd}, {scope}, nor a text or a number of the same model.");
                    needs.add(name);
                    parts.add("entity.get" + capitalized(name) + "()");
                }
            }
            text(parts, pattern.substring(at));
            if (names.stream().noneMatch(n -> n.equals("n") || n.startsWith("n:"))) errors.add(who + ": the pattern '" + pattern + "' has no {n}, so all of them would be the same.");
            var year = names.contains("yyyy") || names.contains("yy");
            // what starts again has to say of what it is, or it repeats what is already written
            if (per.contains("YEAR") && !year || per.contains("MONTH") && !(year && names.contains("MM"))) {
                warnings.add(who + " starts again each " + (per.contains("MONTH") ? "month" : "year") + ", and '" + pattern + "' does not say which: the same number will come twice.");
            }
            value = "\"\" + " + String.join(" + ", parts);
        }
        if (scoped && !hasScopes) errors.add(who + " is numbered by scope, and the aggregate has none.");
        return new Numbered(f.name(), series.toString(), value, List.copyOf(needs), dated, scoped, errors, warnings);
    }

    private static void text(List<String> parts, String text) {
        if (!text.isEmpty()) parts.add("\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
    }

    private static ModelFieldEntity field(List<ModelFieldEntity> fields, ModelFieldEntity itself, String name) {
        return fields.stream().filter(x -> x.name().equals(name) && !x.name().equals(itself.name()) && !x.numbered() && x.basicType() && !Boolean.TRUE.equals(x.collection())
                && (x.type() == null || x.type() == FieldDataType.string || x.type() == FieldDataType.integer)).findFirst().orElse(null);
    }

    private static String capitalized(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
