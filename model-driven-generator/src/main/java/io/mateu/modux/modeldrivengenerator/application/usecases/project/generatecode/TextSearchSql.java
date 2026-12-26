package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import java.util.List;
import java.util.stream.Collectors;

/**
 * The document a text search looks in, as Postgres sees it: every field with its weight, twice, as it
 * is written and with no accents or punctuation. The index and the query must say it with the very
 * same words, or Postgres does not use the index: both take it from here.
 */
final class TextSearchSql {

    /** What {@link #PLAIN} turns into the letter (or the space) in the same place. */
    static final String MARKED = "áàäâãåéèëêíìïîóòöôõúùüûñçÁÀÄÂÃÅÉÈËÊÍÌÏÎÓÒÖÔÕÚÙÜÛÑÇ-_@./:#+";
    static final String PLAIN = "aaaaaaeeeeiiiiooooouuuunc" + "aaaaaaeeeeiiiiooooouuuunc" + "        ";

    record Column(String name, String weight) {}

    private TextSearchSql() {
    }

    static String vector(String language, List<Column> columns) {
        return columns.stream().map(c -> "setweight(to_tsvector('" + language + "', coalesce(" + c.name() + ", '')), '" + c.weight() + "')"
                + " || setweight(to_tsvector('" + language + "', translate(coalesce(" + c.name() + ", ''), '" + MARKED + "', '" + PLAIN
                + "')), '" + c.weight() + "')").collect(Collectors.joining(" || "));
    }

    /** Within the 63 characters Postgres keeps of a name, and different for every query. */
    static String indexName(String table, String query) {
        var name = "ix_" + table + "_" + query + "_search";
        return name.length() <= 63 ? name : name.substring(0, 54) + "_" + String.format("%08x", name.hashCode());
    }
}
