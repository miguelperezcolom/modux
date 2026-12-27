package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.ScenarioOutcome;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.topology.ModuleTopology;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModuleEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * How much of a generated system is checked: what its tests answered, which scenarios of the model
 * hold, and how much of its code they went through. It only reads what the build left behind.
 */
final class TestReport {

    enum State { PASSES, FAILS, PENDING, NOT_RUN, NOT_GENERATED }

    record Tests(int run, int failed, int pending, int skipped) {
        int passed() { return run - failed - pending - skipped; }
        Tests plus(Tests o) { return new Tests(run + o.run, failed + o.failed, pending + o.pending, skipped + o.skipped); }
    }

    record Coverage(int covered, int missed) {
        Coverage plus(Coverage o) { return new Coverage(covered + o.covered, missed + o.missed); }
        String percent() { return covered + missed == 0 ? "—" : Math.round(100.0 * covered / (covered + missed)) + " %"; }
    }

    /** {@code key}: its owner and itself, by id. */
    record Scenario(String key, String name, State state, Path test) {}

    record Owner(String name, boolean useCase, List<Scenario> scenarios, Coverage lines) {}

    record Service(String name, Tests tests, Coverage lines, Coverage branches) {}

    private static final Coverage NONE = new Coverage(0, 0);
    private static final Pattern MARK = Pattern.compile("(?m)^\\h*(?://|\\*)\\h*modux-scenario:(\\S+)");

    final List<Service> services = new ArrayList<>();
    final List<Owner> owners = new ArrayList<>();

    static TestReport of(ModuxModel model, Path output) throws Exception {
        var report = new TestReport();
        var tests = new LinkedHashMap<String, Map<String, List<Scenario>>>();
        var classes = new LinkedHashMap<String, Coverage>();
        for (var dir : services(output)) {
            var suites = new LinkedHashMap<String, State>();
            var totals = new Tests(0, 0, 0, 0);
            for (var xml : files(dir, "/surefire-reports/TEST-", ".xml")) totals = totals.plus(read(xml, suites));
            var lines = NONE;
            var branches = NONE;
            for (var csv : files(dir, "/jacoco-aggregate/jacoco", ".csv")) {
                for (var row : Files.readAllLines(csv).stream().skip(1).map(l -> l.split(",")).filter(r -> r.length > 8).toList()) {
                    var line = new Coverage(number(row[8]), number(row[7]));
                    lines = lines.plus(line);
                    branches = branches.plus(new Coverage(number(row[6]), number(row[5])));
                    classes.merge(row[2], line, Coverage::plus);
                }
            }
            report.services.add(new Service(dir.getFileName().toString(), totals, lines, branches));
            for (var test : files(dir, "/src/test/java/", ".java")) {
                var mark = MARK.matcher(Files.readString(test));
                while (mark.find()) {
                    tests.computeIfAbsent(mark.group(1), k -> new LinkedHashMap<>())
                            .computeIfAbsent(dir.getFileName().toString(), k -> new ArrayList<>())
                            .add(new Scenario(mark.group(1), null, suites.getOrDefault(className(test), State.NOT_RUN), test));
                }
            }
        }
        for (var element : model.listOf("useCases")) {
            var useCase = (UseCaseEntity) element;
            var scenarios = new ArrayList<Scenario>();
            var runsIn = servicesOf(model, useCase);
            for (var s : useCase.scenarios() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseScenarioEntity>of() : useCase.scenarios()) {
                scenarios.add(report.scenario(useCase.id() + "/" + s.id(), s.name() == null ? s.id() : s.name(), tests, runsIn));
            }
            report.owners.add(new Owner(useCase.name(), true, scenarios, classes.getOrDefault(typeName(useCase.name()) + "UseCase", NONE)));
        }
        for (var element : model.listOf("boundedContexts")) {
            var context = (BoundedContextEntity) element;
            if (context.bddScenarios() == null || context.bddScenarios().isEmpty()) continue;
            var runsIn = foldersOf(model, ModuleTopology.mainModuleOf(all(model, "modules", ModuleEntity.class), context.id()));
            report.owners.add(new Owner(context.name(), false, context.bddScenarios().stream()
                    .map(s -> report.scenario(context.id() + "/" + s.id(), s.name() == null ? s.id() : s.name(), tests, runsIn)).toList(), NONE));
        }
        return report;
    }

    /**
     * What a scenario answers in the services that run its owner: a test with the same mark in any other
     * service says nothing about it. When there are several, the worst of them.
     */
    private Scenario scenario(String key, String name, Map<String, Map<String, List<Scenario>>> tests, java.util.Set<String> runsIn) {
        var generated = services.stream().map(Service::name).toList();
        // the model does not say where it runs: with one service there is no doubt, with more nobody vouches for it
        var where = runsIn.isEmpty() && generated.size() == 1 ? generated : generated.stream().filter(runsIn::contains).toList();
        var marked = tests.getOrDefault(key, Map.of());
        var none = new Scenario(key, name, State.NOT_GENERATED, null);
        return where.stream().flatMap(service -> marked.getOrDefault(service, List.of(none)).stream())
                .min(java.util.Comparator.comparing(s -> WORST_FIRST.indexOf(s.state())))
                .map(s -> new Scenario(key, name, s.state(), s.test())).orElse(none);
    }

    private static final List<State> WORST_FIRST = List.of(State.FAILS, State.NOT_GENERATED, State.PENDING, State.NOT_RUN, State.PASSES);

    /** The folders of the services that run a use case, as the generator lays them out; none when the model does not say. */
    private static java.util.Set<String> servicesOf(ModuxModel model, UseCaseEntity useCase) {
        var modules = all(model, "modules", ModuleEntity.class);
        var folders = new java.util.LinkedHashSet<String>();
        for (var context : all(model, "boundedContexts", BoundedContextEntity.class)) {
            if (context.useCaseIds() == null || !context.useCaseIds().contains(useCase.id())) continue;
            folders.addAll(foldersOf(model, ModuleTopology.moduleOfElement(modules, context.id(), useCase.id())));
        }
        return folders;
    }

    private static java.util.Set<String> foldersOf(ModuxModel model, ModuleEntity module) {
        if (module == null) return java.util.Set.of();
        var folders = new java.util.LinkedHashSet<String>();
        for (var service : all(model, "services", ServiceEntity.class)) {
            if (service.name() != null && service.moduleIds() != null && service.moduleIds().contains(module.id())) {
                folders.add(GenerateCodeUseCase.serviceName(service));
            }
        }
        return folders;
    }

    private static <T> List<T> all(ModuxModel model, String component, Class<T> type) {
        return model.listOf(component).stream().map(type::cast).toList();
    }

    List<String> strictIssues(Path output) throws IOException {
        var issues = new ArrayList<String>();
        var current = currentServices(output);
        for (var service : services) {
            var tests = service.tests();
            if (tests.run() == 0) issues.add(service.name() + " has no tests");
            else if (!current.contains(output.resolve(service.name()))) issues.add(service.name() + " has stale results");
            if (tests.passed() != tests.run()) issues.add(service.name() + " has " + tests.failed()
                    + " failed, " + tests.pending() + " pending, " + tests.skipped() + " skipped");
        }
        for (var owner : owners) for (var scenario : owner.scenarios()) {
            if (scenario.state() != State.PASSES) issues.add(scenario.key() + " " + label(scenario.state()));
        }
        return issues;
    }

    private static java.util.Set<Path> currentServices(Path output) throws IOException {
        var current = new java.util.HashSet<Path>();
        for (var service : services(output)) {
            var answers = files(service, "/surefire-reports/TEST-", ".xml");
            if (answers.isEmpty()) continue;
            var changed = java.nio.file.attribute.FileTime.fromMillis(0);
            for (var source : files(service, "/src/", "")) if (modified(source).compareTo(changed) > 0) changed = modified(source);
            var upToDate = true;
            for (var answer : answers) upToDate &= modified(answer).compareTo(changed) >= 0;
            if (upToDate) current.add(service);
        }
        return current;
    }

    /**
     * What each scenario answered in the last run, by {@code useCaseId/scenarioId}. An answer older than any
     * source of its service is about other code: it does not count.
     */
    static Map<String, ScenarioOutcome> outcomes(ModuxModel model, Path output) throws Exception {
        var current = currentServices(output);
        var outcomes = new LinkedHashMap<String, ScenarioOutcome>();
        for (var owner : of(model, output).owners) {
            for (var s : owner.scenarios()) {
                if (s.test() == null || current.stream().noneMatch(s.test()::startsWith)) continue;
                if (s.state() == State.PASSES) outcomes.put(s.key(), ScenarioOutcome.PASSES);
                if (s.state() == State.FAILS) outcomes.put(s.key(), ScenarioOutcome.FAILS);
            }
        }
        return outcomes;
    }

    /** The same, for the generated system a goal was told of: {@code outputPath}, or where the project generates. */
    static Map<String, ScenarioOutcome> outcomes(ModuxModel model, String outputPath) throws Exception {
        return outcomes(model, outputOf(model, outputPath));
    }

    static Path outputOf(ModuxModel model, String outputPath) {
        return Path.of(outputPath != null && !outputPath.isBlank()
                ? outputPath : model.projectString("outputPath").orElse("generated")).toAbsolutePath().normalize();
    }

    private static java.nio.file.attribute.FileTime modified(Path file) throws IOException {
        return Files.getLastModifiedTime(file);
    }

    /** The class a source file declares: its package, from the file itself, and its name. */
    static String className(Path source) {
        try {
            var pkg = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;").matcher(Files.readString(source));
            var simple = source.getFileName().toString().replaceFirst("\\.java$", "");
            return pkg.find() ? pkg.group(1) + "." + simple : simple;
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Reads what one test class answered, adding its state: the worst of its tests. */
    static Tests read(Path xml, Map<String, State> states) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var suite = factory.newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
        var cases = suite.getElementsByTagName("testcase");
        int failed = 0, pending = 0, skipped = 0;
        for (var i = 0; i < cases.getLength(); i++) {
            var test = (org.w3c.dom.Element) cases.item(i);
            var problem = Stream.of("failure", "error").map(test::getElementsByTagName).filter(n -> n.getLength() > 0)
                    .map(n -> (org.w3c.dom.Element) n.item(0)).findFirst().orElse(null);
            if (problem != null && HookImplementer.PENDING.matcher("\"" + problem.getAttribute("message")).find()) pending++;
            else if (problem != null) failed++;
            else if (test.getElementsByTagName("skipped").getLength() > 0) skipped++;
        }
        var run = cases.getLength();
        states.put(suite.getAttribute("name"), failed > 0 ? State.FAILS : pending > 0 ? State.PENDING
                : run - skipped > 0 ? State.PASSES : State.NOT_RUN);
        return new Tests(run, failed, pending, skipped);
    }

    String markdown(Path from) {
        var out = new StringBuilder("# Tests\n\nWritten by `mvn modux:test-report` from the last run. Do not edit.\n\n");
        var useCases = owners.stream().filter(Owner::useCase).toList();
        var all = owners.stream().flatMap(o -> o.scenarios().stream()).toList();
        out.append("- **Use cases with a scenario that passes:** ")
                .append(useCasesThatPass())
                .append(" of ").append(useCases.size()).append('\n');
        out.append("- **Scenarios:** ").append(all.size());
        for (var state : State.values()) {
            var n = all.stream().filter(s -> s.state() == state).count();
            if (n > 0) out.append(" · ").append(n).append(' ').append(label(state));
        }
        out.append("\n\n## Services\n\n| Service | Tests | Pass | Fail | Pending | Skipped | Lines | Branches |\n|---|---|---|---|---|---|---|---|\n");
        for (var s : services) {
            out.append("| ").append(cell(s.name())).append(" | ").append(s.tests().run()).append(" | ").append(s.tests().passed())
                    .append(" | ").append(s.tests().failed()).append(" | ").append(s.tests().pending()).append(" | ").append(s.tests().skipped())
                    .append(" | ").append(s.lines().percent()).append(" | ").append(s.branches().percent()).append(" |\n");
        }
        out.append("\n## Use cases\n\n| Use case | Scenario | State | Lines of the use case |\n|---|---|---|---|\n");
        for (var o : owners) {
            var lines = o.useCase() ? o.lines().percent() : "—";
            if (o.scenarios().isEmpty()) {
                out.append("| ").append(cell(o.name())).append(" | — | **no scenario** | ").append(lines).append(" |\n");
            }
            for (var s : o.scenarios()) {
                var name = cell(s.name());
                if (s.test() != null && from != null) name = "[" + name + "](" + from.relativize(s.test()).toString().replace('\\', '/').replace(" ", "%20") + ")";
                out.append("| ").append(cell(o.name())).append(" | ").append(name).append(" | ").append(label(s.state()))
                        .append(" | ").append(lines).append(" |\n");
            }
        }
        return out.append("\nA covered line was run by some test, which does not mean that a test checked it. The scenarios say that.\n").toString();
    }

    private long useCasesThatPass() {
        return owners.stream().filter(o -> o.useCase() && o.scenarios().stream().anyMatch(s -> s.state() == State.PASSES)).count();
    }

    /** The report as a page of its own, to publish as it is. The links to the sources stay in the markdown. */
    String html() {
        var body = new StringBuilder();
        var table = false;
        for (var line : markdown(null).lines().toList()) {
            if (table && !line.startsWith("|")) { body.append("</table>"); table = false; }
            if (line.startsWith("|---")) continue;
            if (line.startsWith("| ")) {
                var tag = table ? "td" : "th";
                if (!table) body.append("<table>");
                table = true;
                body.append("<tr>");
                for (var c : line.substring(2, line.length() - 2).split(" (?<!\\\\)\\| ")) body.append('<').append(tag).append('>').append(inline(c)).append("</").append(tag).append('>');
                body.append("</tr>\n");
            } else if (line.startsWith("#")) {
                var level = line.startsWith("## ") ? 2 : 1;
                body.append("<h").append(level).append('>').append(inline(line.substring(level + 1))).append("</h").append(level).append(">\n");
            } else if (!line.isBlank()) body.append("<p>").append(inline(line.replaceFirst("^- ", ""))).append("</p>\n");
        }
        if (table) body.append("</table>");
        return "<!doctype html><html lang='en'><meta charset='utf-8'><meta name='viewport' content='width=device-width'><title>Tests</title>"
                + "<style>:root{color-scheme:light dark}body{font:16px/1.5 system-ui;max-width:60rem;margin:2rem auto;padding:0 1rem}"
                + "table{border-collapse:collapse;display:block;overflow-x:auto}td,th{border-bottom:1px solid #8886;padding:.4rem .8rem;text-align:left}</style>\n"
                + body + "</html>\n";
    }

    private static String inline(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace("\\|", "|")
                .replaceAll("\\*\\*(.+?)\\*\\*", "<strong>$1</strong>").replaceAll("`(.+?)`", "<code>$1</code>");
    }

    /** For a README: how many use cases do what the model says, green only when all of them do and nothing fails. */
    String badge() {
        var total = owners.stream().filter(Owner::useCase).count();
        var failed = services.stream().anyMatch(s -> s.tests().failed() > 0);
        var text = failed ? "failing" : useCasesThatPass() + " of " + total + " use cases";
        var colour = failed ? "#c03a2b" : useCasesThatPass() == total && total > 0 ? "#2e7d32" : "#8a6100";
        int left = 40, right = 14 + text.length() * 7;
        return ("<svg xmlns='http://www.w3.org/2000/svg' width='%1$d' height='20' role='img' aria-label='tests: %2$s'><title>tests: %2$s</title>"
                + "<rect width='%3$d' height='20' fill='#444'/><rect x='%3$d' width='%4$d' height='20' fill='%5$s'/>"
                + "<g fill='#fff' font-family='Verdana,sans-serif' font-size='11' text-anchor='middle'>"
                + "<text x='%6$d' y='14'>tests</text><text x='%7$d' y='14'>%2$s</text></g></svg>\n")
                .formatted(left + right, text, left, right, colour, left / 2, left + right / 2);
    }

    private static String label(State state) {
        return switch (state) {
            case PASSES -> "passes";
            case FAILS -> "**fails**";
            case PENDING -> "pending";
            case NOT_RUN -> "not run";
            case NOT_GENERATED -> "not generated";
        };
    }

    private static String cell(String text) {
        return text.replace("|", "\\|").replaceAll("\\s+", " ");
    }

    /** As the generator names classes. */
    static String typeName(String name) {
        var out = new StringBuilder();
        var up = true;
        for (var c : name.toCharArray()) {
            if (Character.isLetterOrDigit(c)) {
                out.append(up ? Character.toUpperCase(c) : c);
                up = false;
            } else up = true;
        }
        return !out.isEmpty() && Character.isDigit(out.charAt(0)) ? "_" + out : out.toString();
    }

    private static int number(String s) {
        return Integer.parseInt(s.trim());
    }

    /** The generated services: the Maven projects right under the output that have a custom zone. */
    static List<Path> services(Path output) throws IOException {
        if (!Files.isDirectory(output)) return List.of();
        try (var dirs = Files.list(output)) {
            return dirs.filter(d -> Files.isDirectory(d.resolve(d.getFileName() + "-custom"))).sorted().toList();
        }
    }

    private static List<Path> files(Path dir, String containing, String ending) throws IOException {
        try (var walk = Files.walk(dir)) {
            return walk.filter(p -> {
                var path = p.toString().replace('\\', '/');
                return path.contains(containing) && path.endsWith(ending) && Files.isRegularFile(p);
            }).sorted().toList();
        }
    }
}
