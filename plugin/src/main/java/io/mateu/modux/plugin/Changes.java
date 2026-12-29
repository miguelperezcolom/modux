package io.mateu.modux.plugin;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.CatalogBaseline;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.CatalogDiff;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.SystemCatalog;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * The changes of a system since its last release: what they break, who depends on it, and which
 * record accepts each one. A record is a file of {@code changes/} next to the model: it goes in the
 * same commit as the change, so whoever reviews one reviews the other.
 */
final class Changes {

    static final String DIR = "changes";
    private static final String NAME = "[A-Za-z0-9][A-Za-z0-9._-]*";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory()
            .disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER).disable(YAMLGenerator.Feature.SPLIT_LINES));

    /** Why a change was made, who agreed to it, and the breaking changes it answers for. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Entry(String title, String why, List<String> approvedBy, List<String> accepts,
                 String migration, String deployment, String rollback, String verificationEvidence) {
        List<String> missingRollout() {
            var missing = new ArrayList<String>();
            if (migration == null || migration.isBlank()) missing.add("migration");
            if (deployment == null || deployment.isBlank()) missing.add("deployment");
            if (rollback == null || rollback.isBlank()) missing.add("rollback");
            if (verificationEvidence == null || verificationEvidence.isBlank()) missing.add("verificationEvidence");
            return missing;
        }

        boolean complete() {
            return why != null && !why.isBlank() && approvedBy != null && approvedBy.stream().anyMatch(a -> a != null && !a.isBlank());
        }
    }

    /** A change, the services that depend on what changes (with their owner), and the record that accepts it. */
    record Item(SystemCatalog.Change change, List<String> affects, String acceptedIn) {
        String key() {
            return change.area() + " " + change.element() + ": " + change.change();
        }

        boolean pending() {
            return !CatalogDiff.SAFE.equals(change.level()) && acceptedIn == null;
        }
    }

    private final Path records;
    private final Path system;
    private final String baseline;
    private boolean comparable;
    private String diagram = "";
    private final List<Item> items = new ArrayList<>();
    private final Map<String, Entry> entries = new TreeMap<>();

    private Changes(Path modelDir, Path system, String baseline) {
        this.records = modelDir.resolve(DIR);
        this.system = system;
        this.baseline = baseline;
    }

    static Changes of(Path modelDir, Path system) throws IOException {
        return of(modelDir, system, false);
    }

    static Changes of(Path modelDir, Path system, boolean bindingRelease) throws IOException {
        var file = system.resolve("docs/catalog.json");
        if (!Files.isRegularFile(file)) throw new IllegalStateException("No " + file + ": run modux:generate first");
        var current = JSON.readTree(file.toFile());
        var released = CatalogBaseline.find(system);
        var changes = new Changes(modelDir, system, released.map(CatalogBaseline.Baseline::label).orElse(null));
        if (Files.isDirectory(changes.records)) {
            try (var files = Files.list(changes.records)) {
                for (var f : files.filter(f -> f.toString().endsWith(".yaml")).sorted().toList()) {
                    var entry = bindingRelease ? ReleaseEvidence.readRecord(f) : YAML.readValue(f.toFile(), Entry.class);
                    if (entry != null) changes.entries.put(f.getFileName().toString(), entry);
                }
            }
        }
        if (released.isPresent()) {
            var prior = released.get().catalog();
            changes.comparable = prior.path("project").isTextual() && prior.path("project").equals(current.path("project"))
                    && prior.path("catalogVersion").isIntegralNumber() && prior.path("catalogVersion").equals(current.path("catalogVersion"))
                    && prior.path("services").isArray() && prior.path("apis").isArray() && prior.path("topics").isObject();
            for (var change : CatalogDiff.diff(prior, current)) {
                var item = new Item(change, affects(change, released.get().catalog(), current), null);
                var accepted = changes.entries.entrySet().stream()
                        .filter(e -> e.getValue().complete() && e.getValue().accepts() != null && e.getValue().accepts().contains(item.key()))
                        // A single approved record must cover the entire rollout. Never combine partial plans.
                        .min(java.util.Comparator.comparing(e -> !e.getValue().missingRollout().isEmpty()))
                        .map(Map.Entry::getKey).orElse(null);
                changes.items.add(new Item(change, item.affects(), accepted));
            }
            changes.diagram = ChangeDiagram.of(released.get().catalog(), current, changes.items);
        }
        return changes;
    }

    /** Who depended on it when it was released, and who does now: what is gone has consumers only in the first. */
    static Set<String> dependents(SystemCatalog.Change change, JsonNode released, JsonNode current) {
        var names = new TreeSet<String>();
        for (var catalog : List.of(released, current)) {
            if (change.area().equals("event")) {
                for (var topic : catalog.path("topics")) {
                    if (!change.element().equals(topic.path("event").asText())) continue;
                    topic.path("consumers").forEach(c -> names.add(c.asText().replaceAll(" \\(.*", "")));
                }
            }
            for (var d : catalog.path("dependencies")) {
                if (d.path("fromKind").asText().equals("bounded-context")) continue;
                var service = d.path("to").asText();
                var hit = switch (change.area()) {
                    case "service" -> service.equals(change.element());
                    case "api" -> change.element().equals(service + " " + d.path("via").asText());
                    case "event" -> change.element().equals(d.path("via").asText());
                    // whoever copies its state
                    case "aggregate" -> d.path("kind").asText().equals("consumes") && change.element().equals(d.path("via").asText());
                    default -> false;
                };
                if (hit) names.add(d.path("from").asText());
            }
        }
        return names;
    }

    /** The same, each service with its owner. */
    private static List<String> affects(SystemCatalog.Change change, JsonNode released, JsonNode current) {
        return dependents(change, released, current).stream().map(n -> {
            for (var catalog : List.of(current, released)) {
                for (var s : catalog.path("services")) {
                    var owner = s.path("owner").asText("");
                    if (n.equals(s.path("name").asText()) && !owner.isBlank() && !owner.equals("null")) return n + " (" + owner + ")";
                }
            }
            return n;
        }).toList();
    }

    /** Evolve requires a known project and catalog shape before it can claim compatibility. */
    boolean comparable() {
        return comparable;
    }

    String baseline() {
        return baseline;
    }

    List<Item> items() {
        return items;
    }

    List<Item> pending() {
        return items.stream().filter(Item::pending).toList();
    }

    private Map<String, Entry> plans() {
        var plans = new TreeMap<String, Entry>();
        for (var item : items) {
            if (!CatalogDiff.SAFE.equals(item.change().level()) && item.acceptedIn() != null) {
                plans.put(item.acceptedIn(), entries.get(item.acceptedIn()));
            }
        }
        return plans;
    }

    List<String> rolloutIssues() {
        var issues = new ArrayList<String>();
        plans().forEach((file, plan) -> {
            var missing = plan.missingRollout();
            if (!missing.isEmpty()) issues.add(file + " needs " + String.join(", ", missing));
        });
        return issues;
    }

    /** Starts the record of what is pending; somebody has to say why, and who agreed. */
    Path record(String name) throws IOException {
        var file = Files.createDirectories(records).resolve(valid(name) + ".yaml");
        if (Files.exists(file)) throw new FileAlreadyExistsException(file.toString());
        YAML.writeValue(file.toFile(), new Entry(name.replace('-', ' '), "", List.of(), pending().stream().map(Item::key).toList(), "", "", "", ""));
        return file;
    }

    /** What is there becomes what the next changes are compared with; the records move with their version. */
    Path release(String version) throws IOException {
        return release(version, null);
    }

    ReleaseEvidence bind(Path bindings, ModuxModel model, String version) throws IOException {
        return ReleaseEvidence.bind(bindings, model, valid(version), items, entries);
    }

    Path release(String version, ReleaseEvidence evidence) throws IOException {
        if (evidence != null && !version.equals(evidence.release())) throw new IllegalArgumentException("Release mismatch");
        var target = records.resolve("released").resolve(valid(version));
        if (Files.exists(target)) throw new FileAlreadyExistsException(target.toString());
        if (!pending().isEmpty()) throw new IllegalStateException("there are changes nobody accepted");
        Files.createDirectories(target.getParent());
        Files.createDirectory(target);
        // Reserve and write the receipt before moving any record or advancing the baseline.
        // Publish only after all release steps succeed.
        var staged = target.resolve("release.json.tmp");
        if (evidence != null) JSON.writerWithDefaultPrettyPrinter().writeValue(staged.toFile(), evidence);
        Files.writeString(target.resolve("changes.md"), markdown(version));
        Files.writeString(target.resolve("changes.json"), json());
        for (var name : entries.keySet()) Files.move(records.resolve(name), target.resolve(name));
        var catalog = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.readTree(system.resolve("docs/catalog.json").toFile());
        JSON.writerWithDefaultPrettyPrinter().writeValue(system.resolve(CatalogBaseline.FILE).toFile(), catalog.put("release", version));
        // the released schemas of the AVRO events, which the lint compares with
        var schemas = system.resolve("docs/avro");
        if (Files.isDirectory(schemas)) {
            var avro = Files.createDirectories(records.resolveSibling("schemas").resolve("avro"));
            try (var files = Files.list(schemas)) {
                for (var f : files.filter(f -> f.toString().endsWith(".avsc")).toList()) {
                    Files.copy(f, avro.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        if (evidence != null) Files.move(staged, target.resolve("release.json"));
        return target;
    }

    private static String valid(String name) {
        if (!name.matches(NAME)) throw new IllegalArgumentException("'" + name + "' is not a name for a file: letters, digits, '.', '_' and '-'");
        return name;
    }

    String json() throws IOException {
        var out = new java.util.LinkedHashMap<String, Object>();
        out.put("baseline", baseline);
        out.put("rolloutIssues", rolloutIssues());
        out.put("items", items.stream().map(i -> {
            var item = new java.util.LinkedHashMap<String, Object>();
            item.put("level", i.change().level());
            item.put("key", i.key());
            item.put("affects", i.affects());
            item.put("acceptedIn", i.acceptedIn());
            if (!CatalogDiff.SAFE.equals(i.change().level()) && i.acceptedIn() != null) {
                item.put("missingRollout", entries.get(i.acceptedIn()).missingRollout());
            }
            return item;
        }).toList());
        return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out);
    }

    String markdown(String version) {
        var md = new StringBuilder("# Changes" + (version == null ? "" : " in " + version) + "\n\n");
        if (baseline == null) return md.append("First release: there is nothing to compare with.\n").toString();
        md.append("Since ").append(baseline).append(".\n");
        if (items.isEmpty()) md.append("\nNothing its consumers or its data depend on has changed.\n");
        if (!diagram.isEmpty()) md.append('\n').append(diagram);
        for (var level : List.of(CatalogDiff.BREAKING, CatalogDiff.NEEDS_DEFAULT, CatalogDiff.SAFE)) {
            var of = items.stream().filter(i -> level.equals(i.change().level())).toList();
            if (of.isEmpty()) continue;
            var safe = level.equals(CatalogDiff.SAFE);
            md.append("\n## ").append(switch (level) {
                case CatalogDiff.BREAKING -> "Breaks a consumer or data";
                case CatalogDiff.NEEDS_DEFAULT -> "Existing data needs a value";
                default -> "Safe";
            }).append("\n\n| Change | Affects |").append(safe ? "" : " Accepted in |").append("\n|---|---|").append(safe ? "" : "---|").append('\n');
            for (var i : of) {
                md.append("| ").append(cell(i.key())).append(" | ").append(cell(i.affects().isEmpty() ? "—" : String.join(", ", i.affects()))).append(" |");
                if (!safe) md.append(' ').append(i.acceptedIn() == null ? "**nobody yet**" : cell(i.acceptedIn())).append(" |");
                md.append('\n');
            }
        }
        if (!entries.isEmpty()) {
            md.append("\n## Why\n\n");
            entries.forEach((file, e) -> md.append("- **").append(e.title() == null ? file : e.title()).append("**: ")
                    .append(e.why() == null || e.why().isBlank() ? "_not said_" : e.why().strip().replaceAll("\\s+", " "))
                    .append(e.approvedBy() == null || e.approvedBy().isEmpty() ? "" : " (approved by " + e.approvedBy().stream()
                            .collect(Collectors.joining(", ")) + ")").append('\n'));
        }
        var plans = plans();
        if (!plans.isEmpty()) {
            md.append("\n## Rollout\n\n| Record | Migration | Deployment | Rollback | Verification evidence |\n|---|---|---|---|---|\n");
            plans.forEach((file, e) -> md.append("| ").append(cell(file)).append(" | ").append(planCell(e.migration()))
                    .append(" | ").append(planCell(e.deployment())).append(" | ").append(planCell(e.rollback()))
                    .append(" | ").append(planCell(e.verificationEvidence())).append(" |\n"));
        }
        return md.toString();
    }

    private static String planCell(String value) {
        return value == null || value.isBlank() ? "_missing_" : cell(value.strip().replaceAll("\\s+", " ")
                .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
    }

    private static String cell(String text) {
        return text.replace("|", "\\|").replace("\n", " ");
    }
}
