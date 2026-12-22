package ${catalogPackage}.infra.in.ui;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The rows of a catalogue listing: {@code catalog/<table>.tsv} on the classpath, one row per line,
 * cells separated by tabs (written by modux from the model, escaped with backslashes).
 */
public final class CatalogData {

    private CatalogData() {
    }

    public static List<String[]> rows(String table, int columns) {
        var rows = new ArrayList<String[]>();
        try (var in = CatalogData.class.getResourceAsStream("/catalog/" + table + ".tsv")) {
            if (in == null) return rows;
            var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) continue;
                var cells = new String[columns];
                var parts = line.split("\t", -1);
                for (int i = 0; i < columns; i++) {
                    cells[i] = i < parts.length && !parts[i].isEmpty() ? unescape(parts[i]) : null;
                }
                rows.add(cells);
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return rows;
    }

    private static String unescape(String cell) {
        var out = new StringBuilder(cell.length());
        for (int i = 0; i < cell.length(); i++) {
            var c = cell.charAt(i);
            if (c == '\\' && i + 1 < cell.length()) {
                var next = cell.charAt(++i);
                out.append(next == 't' ? '\t' : next == 'n' ? '\n' : next);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
