package ${project.packageName}.${module.slug}.infra.out.persistence;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The text search of a query: every word has to be somewhere in its fields, whatever its accents and
 * its ending, and the best matches come first. The last word may be unfinished. Postgres answers with
 * its own text search and the index of {@code db/migration-pg}; any other database (H2, locally)
 * looks for the words inside the fields, which is close enough to try it.
 */
final class TextSearch {

    record Field(String column, double weight) {}

    /** The condition and the order of a search, each with its parameters. */
    record Match(String where, List<Object> whereParams, String orderBy, List<Object> orderParams) {}

    private static final String MARKED = "${marked}";
    private static final String PLAIN = "${plain}";

    private final String language;
    private final String document;
    private final List<Field> fields;

    TextSearch(String language, String document, Field... fields) {
        this.language = language;
        this.document = document;
        this.fields = List.of(fields);
    }

    static final int MAX_TEXT = 200;
    static final int MAX_WORDS = 10;

    Match match(JdbcTemplate jdbc, String text) {
        // what is looked for is bounded: a search is a few words, not a way to make the database work
        var bounded = text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text;
        var words = List.of(bounded.replaceAll("[^\\p{L}\\p{N}" + java.util.regex.Pattern.quote("-_@./:#+") + "]+", " ").trim().split(" ")).stream()
                .filter(w -> w.chars().anyMatch(Character::isLetterOrDigit)).limit(MAX_WORDS).toList();
        if (words.isEmpty()) return new Match("1 = 0", List.of(), "id", List.of());
        return isPostgres(jdbc) ? postgres(words) : like(words);
    }

    private Match postgres(List<String> words) {
        var params = new ArrayList<Object>();
        for (int i = 0; i < words.size(); i++) {
            var unfinished = i == words.size() - 1 ? ":*" : "";
            params.add("'" + accented(words.get(i)) + "'" + unfinished);
            params.add("'" + plain(words.get(i)).trim() + "'" + unfinished);
        }
        var query = words.stream().map(w -> "(to_tsquery('" + language + "', ?) || to_tsquery('" + language + "', ?))")
                .collect(Collectors.joining(" && ", "(", ")"));
        var twice = new ArrayList<>(params);
        twice.addAll(params);
        // only words that say nothing («de la»): there is nothing to look for, so nothing is left out
        return new Match("(numnode(" + query + ") = 0 OR (" + document + ") @@ " + query + ")", twice,
                "ts_rank(" + document + ", " + query + ") DESC, id", params);
    }

    private Match like(List<String> words) {
        var params = new ArrayList<Object>();
        var where = new ArrayList<String>();
        var score = new ArrayList<String>();
        for (var word : words.stream().flatMap(w -> List.of(plain(w).trim().toLowerCase(java.util.Locale.ROOT).split(" +")).stream()).toList()) {
            var root = word.length() > 4 && word.endsWith("es") ? word.substring(0, word.length() - 2)
                    : word.length() > 3 && word.endsWith("s") ? word.substring(0, word.length() - 1) : word;
            var found = fields.stream().map(f -> "lower(translate(coalesce(" + f.column() + ", ''), '" + MARKED + "', '" + PLAIN + "')) LIKE ?").toList();
            where.add("(" + String.join(" OR ", found) + ")");
            for (int i = 0; i < fields.size(); i++) {
                score.add("CASE WHEN " + found.get(i) + " THEN " + fields.get(i).weight() + " ELSE 0 END");
                params.add("%" + root + "%");
            }
        }
        return new Match("(" + String.join(" AND ", where) + ")", params, "(" + String.join(" + ", score) + ") DESC, id", params);
    }

    /** «habitacion» is «habitación»: without its accent, Spanish endings do not know it is the singular of «habitaciones». */
    private String accented(String word) {
        return language.equals("spanish") ? word.replaceAll("(?i)(?<=\\p{L}{2})ion$", "ión") : word;
    }

    private static String plain(String word) {
        var out = new StringBuilder();
        for (var c : word.toCharArray()) {
            var at = MARKED.indexOf(c);
            out.append(at < 0 ? c : PLAIN.charAt(at));
        }
        return out.toString();
    }

    private static boolean isPostgres(JdbcTemplate jdbc) {
        return Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) (Connection c) ->
                "PostgreSQL".equals(c.getMetaData().getDatabaseProductName())));
    }
}
