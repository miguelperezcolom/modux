package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.Drawing;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** What {@link LegacyCode} read, for a person to decide with ({@code .md}) and for a tool ({@code .json}). */
final class LegacyDocument {

    private static final int LINES = 30;
    private static final int PLACES = 5;
    private static final int TARGETS = 10;

    private final String system;
    private final LegacyCode code;
    private final List<List<String>> cycles;

    LegacyDocument(String system, LegacyCode code) {
        this.system = system;
        this.code = code;
        this.cycles = code.cycles();
    }

    List<Path> write(Path folder) throws Exception {
        var name = system.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "-").replaceAll("^-|-$", "");
        Files.createDirectories(folder);
        var md = folder.resolve(name + ".md");
        var json = folder.resolve(name + ".json");
        Files.writeString(md, markdown(), StandardCharsets.UTF_8);
        Files.writeString(json, new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT).writeValueAsString(data()) + "\n", StandardCharsets.UTF_8);
        return List.of(md, json);
    }

    // ---- to read -------------------------------------------------------------------------

    String markdown() {
        var out = new StringBuilder();
        var classes = code.classes.values().stream().mapToInt(Set::size).sum();
        out.append("# ").append(cell(system)).append(": what its code says\n\n")
                .append("Written by `modux:read-code` from the compiled classes of `").append(code.base.isEmpty() ? "every package" : code.base.replace('/', '.')).append("`: ")
                .append(count(classes, "class", "classes")).append(" in ").append(count(code.classes.size(), "module", "modules")).append(", ")
                .append(count(code.tables.size(), "table", "tables")).append(". It is written again every time: do not edit it.\n\n")
                .append("It says what the code does, not whether it is right, nor whether anybody still uses it.\n");
        if (!code.otherPackages.isEmpty()) {
            out.append("\nClasses of other packages came with it and are not here: ").append(code.otherPackages.entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).limit(8)
                    .map(e -> "`" + e.getKey() + "` (" + e.getValue() + ")").collect(Collectors.joining(", ")))
                    .append(code.otherPackages.size() > 8 ? " and " + (code.otherPackages.size() - 8) + " more" : "").append(".\n");
        }
        if (code.unreadable > 0) out.append("\n**").append(count(code.unreadable, "class", "classes")).append(" could not be read**, and are not here.\n");
        modules(out);
        tables(out);
        cycles(out);
        unseen(out);
        return out.toString();
    }

    private void modules(StringBuilder out) {
        out.append("\n## Modules\n\n");
        var lines = new ArrayList<List<String>>();
        code.uses.forEach((from, tos) -> tos.keySet().forEach(to -> lines.add(List.of(from, to))));
        lines.sort(Comparator.comparing((List<String> l) -> -code.places(l.get(0), l.get(1))).thenComparing(l -> l.get(0) + " " + l.get(1)));
        if (!lines.isEmpty()) {
            var drawing = new Drawing("LR");
            var drawn = lines.subList(0, Math.min(LINES, lines.size()));
            for (var l : drawn) for (var m : l) drawing.box(m, "[\"%s\"]", m, "container");
            for (var l : drawn) drawing.line(l.get(0), l.get(1), String.valueOf(code.places(l.get(0), l.get(1))), false);
            out.append(drawing).append("\nAn arrow goes from who uses to who is used, with the number of places of the code that do.");
            if (lines.size() > drawn.size()) out.append(" **Only the ").append(LINES).append(" biggest of ").append(lines.size()).append(" are drawn**; the table has them all.");
            out.append("\n\n");
        }
        out.append("| Module | Classes | Used by | Uses | Tables it writes | Of them, written by others too | In a cycle |\n|---|---|---|---|---|---|---|\n");
        for (var m : code.classes.keySet()) {
            var mine = code.tables.keySet().stream().filter(t -> code.writers(t).contains(m)).toList();
            out.append("| ").append(cell(m)).append(" | ").append(code.classes.get(m).size()).append(" | ").append(users(m).size()).append(" | ")
                    .append(code.uses.getOrDefault(m, Map.of()).size()).append(" | ").append(mine.size()).append(" | ")
                    .append(mine.stream().filter(t -> code.writers(t).size() > 1).count()).append(" | ")
                    .append(cycles.stream().anyMatch(c -> c.contains(m)) ? "yes" : "").append(" |\n");
        }
        out.append("\nWho uses whom, with the number of places:\n\n| Module | Uses | Is used by |\n|---|---|---|\n");
        for (var m : code.classes.keySet()) {
            out.append("| ").append(cell(m)).append(" | ").append(counted(code.uses.getOrDefault(m, Map.of()).keySet(), o -> code.places(m, o))).append(" | ")
                    .append(counted(users(m), o -> code.places(o, m))).append(" |\n");
        }
    }

    private Set<String> users(String module) {
        return code.uses.entrySet().stream().filter(e -> e.getValue().containsKey(module)).map(Map.Entry::getKey).collect(Collectors.toCollection(TreeSet::new));
    }

    private static String counted(Collection<String> modules, java.util.function.ToIntFunction<String> places) {
        return modules.stream().sorted(Comparator.comparing((String m) -> -places.applyAsInt(m)).thenComparing(m -> m))
                .map(m -> cell(m) + " (" + places.applyAsInt(m) + ")").collect(Collectors.joining(", "));
    }

    private void tables(StringBuilder out) {
        out.append("\n## Tables\n\n");
        if (code.tables.isEmpty()) {
            out.append("No table was found in the annotations of the classes nor in the SQL they carry.\n");
        } else {
            out.append(code.checked ? "The names are checked against the tables that exist: the imported ones, those the `.sql` files of the system create, and those a class maps.\n"
                    : "**Nobody has said which tables exist**, so a word of a query may be here as a table. Import them first with `modux:import-database`.\n");
            var shared = code.tables.keySet().stream().filter(t -> code.writers(t).size() > 1).toList();
            out.append("\n### Written by several modules\n\n");
            if (shared.isEmpty()) {
                out.append("None.\n");
            } else {
                out.append("None of these modules leaves alone: whoever takes the table has to give the others another way to change it.\n\n");
                table(out, shared);
            }
            out.append("\n### The others\n\n");
            table(out, code.tables.keySet().stream().filter(t -> !shared.contains(t)).toList());
            out.append("\n*Mapped by* is the module of the class that is the table (JPA). Whoever uses that class may read and write the table too: that is in *Modules*.\n");
        }
        if (!code.doubtful.isEmpty()) {
            out.append("\n### Names that are in the code and not among the tables\n\nViews, tables of another system, temporary ones, or a word that looked like a table.\n\n| Name | Where |\n|---|---|\n");
            code.doubtful.forEach((name, places) -> out.append("| ").append(cell(name)).append(" | ").append(some(places)).append(" |\n"));
        }
    }

    private void table(StringBuilder out, List<String> tables) {
        if (tables.isEmpty()) {
            out.append("None.\n");
            return;
        }
        out.append("| Table | Mapped by | Written in SQL by | Read in SQL by |\n|---|---|---|---|\n");
        for (var t : tables) {
            out.append("| ").append(cell(t));
            for (var access : LegacyCode.Access.values()) {
                out.append(" | ").append(code.tables.get(t).getOrDefault(access, Map.of()).keySet().stream().map(LegacyDocument::cell).collect(Collectors.joining(", ")));
            }
            out.append(" |\n");
        }
    }

    private void cycles(StringBuilder out) {
        out.append("\n## Cycles\n\n");
        if (cycles.isEmpty()) {
            out.append("None: every module can be taken out after those that use it.\n");
            return;
        }
        out.append("The modules of a cycle need each other: none can be taken out alone until something is cut.\n");
        for (var group : cycles) {
            var cuts = code.cuts(group);
            out.append("\n### A cycle of ").append(group.size()).append(" modules\n\n").append(group.stream().map(LegacyDocument::cell).collect(Collectors.joining(", "))).append(".\n\n")
                    .append("Cutting this leaves no cycle: ").append(count(cuts.stream().mapToInt(c -> code.places(c.get(0), c.get(1))).sum(), "place", "places"))
                    .append(" of the code. It is a good way of doing it, not proven to be the shortest.\n\n| From | To | Places | Where |\n|---|---|---|---|\n");
            for (var c : cuts) {
                var places = code.uses.get(c.get(0)).get(c.get(1)).stream().map(u -> u.place() + " → " + u.target()).collect(Collectors.toCollection(java.util.LinkedHashSet::new));
                out.append("| ").append(cell(c.get(0))).append(" | ").append(cell(c.get(1))).append(" | ").append(code.places(c.get(0), c.get(1))).append(" | ").append(some(places)).append(" |\n");
            }
            targets(out, cuts);
        }
    }

    /** A class that many places to cut use may only be in the wrong module: moving it cuts them all. */
    private void targets(StringBuilder out, List<List<String>> cuts) {
        var byClass = new TreeMap<String, List<LegacyCode.Use>>();
        for (var c : cuts) {
            for (var use : code.uses.get(c.get(0)).get(c.get(1))) byClass.computeIfAbsent(use.to() + "." + use.target().split("[. ]")[0], k -> new ArrayList<>()).add(use);
        }
        out.append("\nThe classes those places use most. One that does not belong to its module is cut by moving it:\n\n| Class | Places | Used from |\n|---|---|---|\n");
        byClass.entrySet().stream().sorted(Comparator.comparing((Map.Entry<String, List<LegacyCode.Use>> e) -> -e.getValue().size()).thenComparing(Map.Entry::getKey)).limit(TARGETS)
                .forEach(e -> out.append("| `").append(cell(e.getKey())).append("` | ").append(e.getValue().size()).append(" | ")
                        .append(e.getValue().stream().map(LegacyCode.Use::from).distinct().sorted().map(LegacyDocument::cell).collect(Collectors.joining(", "))).append(" |\n"));
    }

    private void unseen(StringBuilder out) {
        out.append("\n## What is not seen here\n\n")
                .append("What a class calls by a name made up while running, what a file wires, the SQL put together from pieces, what a stored procedure does,")
                .append(" and the constants of another class, which the compiler copies. ");
        if (code.unseen.isEmpty()) {
            out.append("Nothing of that was found.\n");
            return;
        }
        out.append("This was found, and somebody has to look at it:\n\n| What | How many | Where |\n|---|---|---|\n");
        code.unseen.forEach((kind, places) -> out.append("| ").append(kind).append(" | ").append(places.size()).append(" | ").append(some(places)).append(" |\n"));
    }

    private static String some(Collection<String> places) {
        return places.stream().limit(PLACES).map(p -> "`" + cell(p) + "`").collect(Collectors.joining(", "))
                + (places.size() > PLACES ? " and " + (places.size() - PLACES) + " more" : "");
    }

    private static String cell(String text) {
        return text.replace("|", "\\|").replace("`", "'").replaceAll("\\s+", " ");
    }

    private static String count(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    // ---- for a tool ----------------------------------------------------------------------

    private Map<String, Object> data() {
        var modules = new ArrayList<>();
        for (var m : code.classes.keySet()) {
            var uses = new TreeMap<String, Object>();
            code.uses.getOrDefault(m, Map.of()).forEach((to, places) -> uses.put(to,
                    places.stream().map(u -> u.place() + " → " + u.target()).toList()));
            modules.add(ordered("name", m, "classes", code.classes.get(m).stream().map(c -> c.replace('/', '.')).toList(), "usedBy", users(m), "uses", uses));
        }
        var tables = new ArrayList<>();
        code.tables.forEach((name, access) -> tables.add(ordered("name", name, "writtenBy", code.writers(name),
                "mapped", access.getOrDefault(LegacyCode.Access.MAPS, Map.of()), "writes", access.getOrDefault(LegacyCode.Access.WRITES, Map.of()),
                "reads", access.getOrDefault(LegacyCode.Access.READS, Map.of()))));
        var groups = new ArrayList<>();
        for (var g : cycles) {
            groups.add(ordered("modules", g, "cut", code.cuts(g).stream().map(c -> ordered("from", c.get(0), "to", c.get(1), "places", code.places(c.get(0), c.get(1)))).toList()));
        }
        return ordered("system", system, "package", code.base.replace('/', '.'), "unreadableClasses", code.unreadable, "tablesChecked", code.checked,
                "modules", modules, "tables", tables, "notAmongTheTables", code.doubtful, "cycles", groups, "notSeen", code.unseen);
    }

    private static Map<String, Object> ordered(Object... pairs) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }
}
