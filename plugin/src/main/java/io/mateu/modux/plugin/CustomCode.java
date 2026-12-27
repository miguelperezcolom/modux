package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.usecase.vo.UseCaseStepType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApplicationEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.IntegrationEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.QueryServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ReadModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseStepEntity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What the hand-written steps of a use case do, against what the model says they do.
 *
 * <p>That code reaches the system through what is generated for it: the repository of an aggregate, the
 * publisher of an event, the queries of a read model. They carry the names of the model, so it is enough to
 * see which ones it is given and what it does with them. What it does in any other way (its own SQL, a
 * message sent by hand) is not seen: silence is not a proof that it does nothing else.
 */
final class CustomCode {

    static final String RULE = "custom-code-differs";

    private static final Pattern HOOK = Pattern.compile("\\bimplements\\b([^{]*)");
    private static final Pattern STEPS = Pattern.compile("(\\w+)Steps\\b");
    private static final Pattern PORT = Pattern.compile("\\b(\\w+?)(Repository|Publisher|ReadModelQueryService|QueryService)\\s+(\\w+)\\s*[;,)=]");
    private static final Pattern RAISED = Pattern.compile("\\bpublishEvent\\s*\\(\\s*new\\s+(\\w+)");
    private static final Pattern NOT_CODE = Pattern.compile(
            "\"\"\".*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'|/\\*.*?\\*/|//[^\\n]*", Pattern.DOTALL);

    private enum Does {
        PUBLISHES("publishesEventIds", "publishes"), CHANGES("changesAggregateIds", "changes"), READS("readsIds", "reads");
        final String field, verb;
        Does(String field, String verb) { this.field = field; this.verb = verb; }
    }

    private record Named(String id, String name) {}

    private final ModuxModel model;
    /** By what is done with them, the elements each name of a class can be. */
    private final Map<Does, Map<String, Named>> byName = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();

    private CustomCode(ModuxModel model) {
        this.model = model;
        for (var does : Does.values()) byName.put(does, new HashMap<>());
        // a domain event and the integration event that carries it are the same to who publishes it: the first wins
        for (var e : of(DomainEventEntity.class)) known(Does.PUBLISHES, e.id(), e.name());
        for (var e : of(ApplicationEventEntity.class)) known(Does.PUBLISHES, e.id(), e.name());
        for (var e : of(IntegrationEventEntity.class)) known(Does.PUBLISHES, e.id(), e.name());
        for (var e : of(AggregateEntity.class)) { known(Does.CHANGES, e.id(), e.name()); known(Does.READS, e.id(), e.name()); }
        for (var e : of(ReadModelEntity.class)) known(Does.READS, e.id(), e.name() + "ReadModel");
        for (var e : of(QueryServiceEntity.class)) known(Does.READS, e.id(), e.name());
        for (var e : of(ReadModelEntity.class)) names.put(e.id(), e.name());
    }

    private <T> List<T> of(Class<T> type) {
        return model.elements().stream().map(ModuxModel.Element::value).filter(type::isInstance).map(type::cast).toList();
    }

    private void known(Does does, String id, String name) {
        if (id == null || name == null) return;
        byName.get(does).putIfAbsent(plain(name), new Named(id, name));
        names.putIfAbsent(id, name);
    }

    static List<LintFinding> check(ModuxModel model, Path output) throws IOException {
        var findings = new ArrayList<LintFinding>();
        var check = new CustomCode(model);
        var useCases = new HashMap<String, List<UseCaseEntity>>();
        for (var u : check.of(UseCaseEntity.class)) if (!custom(u).isEmpty()) useCases.computeIfAbsent(plain(u.name()), k -> new ArrayList<>()).add(u);
        for (var service : TestReport.services(output)) {
            var sources = new LinkedHashMap<String, String>();
            try (var files = Files.walk(service.resolve(service.getFileName() + "-custom").resolve("src/main/java"))) {
                for (var file : files.filter(p -> p.toString().endsWith(".java")).sorted().toList())
                    sources.put(file.getFileName().toString().replace(".java", ""), Files.readString(file));
            } catch (java.nio.file.NoSuchFileException none) {
                continue;
            }
            sources.replaceAll((name, source) -> NOT_CODE.matcher(source).replaceAll(m -> m.group().startsWith("/") ? " " : "\"\""));
            for (var source : sources.entrySet()) {
                var hook = HOOK.matcher(source.getValue());
                if (!hook.find()) continue;
                var steps = STEPS.matcher(hook.group(1));
                if (!steps.find()) continue;
                // two use cases with one name: the code does not say which one it is
                var candidates = useCases.getOrDefault(plain(steps.group(1)), List.of());
                if (candidates.size() == 1) check.compare(candidates.getFirst(), source.getKey(), sources, findings);
            }
        }
        return findings;
    }

    private static List<UseCaseStepEntity> custom(UseCaseEntity u) {
        return u.steps() == null || u.name() == null ? List.of() : u.steps().stream().filter(s -> s.type() == null || s.type() == UseCaseStepType.Custom).toList();
    }

    private void compare(UseCaseEntity useCase, String hook, Map<String, String> sources, List<LintFinding> findings) {
        var code = codeOf(hook, sources);
        var done = doneBy(code);
        var declared = new HashMap<Does, Set<String>>();
        for (var step : custom(useCase)) {
            add(declared, Does.PUBLISHES, step.publishesEventIds());
            add(declared, Does.CHANGES, step.changesAggregateIds());
            add(declared, Does.READS, step.readsIds());
        }
        // what another step of the use case already says, or makes with this very hook
        var said = new HashSet<String>();
        for (var step : useCase.steps()) for (var id : new String[]{step.domainEventId(), step.applicationEventId(), step.aggregateId(), step.queryServiceId()}) if (id != null) said.add(plain(names.get(id)));
        for (var a : of(AggregateEntity.class)) if (a.operations() != null) for (var op : a.operations())
            if (op.emits() != null && useCase.steps().stream().anyMatch(s -> op.id() != null && op.id().equals(s.operationId())))
                for (var name : op.emits().split(",")) said.add(plain(name));

        var hidden = new ArrayList<String>();
        var serious = false;
        var fixes = new ArrayList<LintFinding.Declaration>();
        var steps = custom(useCase);
        for (var does : Does.values()) {
            var missing = done.get(does).stream().filter(n -> {
                var name = plain(n.name());
                return !said.contains(name) && !has(declared, does, name) && !(does == Does.READS && has(declared, Does.CHANGES, name));
            }).toList();
            if (missing.isEmpty()) continue;
            hidden.add(does.verb + " " + names(missing));
            serious |= does != Does.READS;
            // with several steps in one class, the code does not say which of them it is
            if (steps.size() == 1) for (var n : missing) fixes.add(new LintFinding.Declaration(useCase.id(), steps.getFirst().id(), does.field, n.id(), n.name()));
        }
        if (!hidden.isEmpty()) findings.add(new LintFinding(RULE, serious ? LintSeverity.WARNING : LintSeverity.INFO, "UseCaseEntity", useCase.id(), useCase.name(),
                "Its code (" + hook + ") " + String.join("; ", hidden) + ", and the model does not say so. Declare it in the custom step ("
                        + String.join(", ", java.util.Arrays.stream(Does.values()).filter(d -> hidden.stream().anyMatch(h -> h.startsWith(d.verb))).map(d -> d.field).toList()) + ").",
                List.of(), fixes));

        // code nobody has written yet cannot fail to do anything
        if (code.contains("UnsupportedOperationException")) return;
        var undone = new ArrayList<String>();
        for (var does : List.of(Does.PUBLISHES, Does.CHANGES)) {
            var not = declared.getOrDefault(does, Set.of()).stream().filter(id -> names.containsKey(id))
                    .filter(id -> done.get(does).stream().noneMatch(n -> plain(n.name()).equals(plain(names.get(id))))).map(id -> new Named(id, names.get(id))).toList();
            if (!not.isEmpty()) undone.add(does.verb + " " + names(not));
        }
        if (!undone.isEmpty()) findings.add(new LintFinding(RULE, LintSeverity.WARNING, "UseCaseEntity", useCase.id(), useCase.name(),
                "The model says it " + String.join("; ", undone) + ", and its code (" + hook + ") is not seen to do it. Finish the code, or take it off the step."));
    }

    private static void add(Map<Does, Set<String>> declared, Does does, List<String> ids) {
        if (ids != null) declared.computeIfAbsent(does, k -> new LinkedHashSet<>()).addAll(ids);
    }

    private boolean has(Map<Does, Set<String>> declared, Does does, String name) {
        return declared.getOrDefault(does, Set.of()).stream().anyMatch(id -> plain(names.get(id)).equals(name));
    }

    private static String names(List<Named> all) {
        return String.join(", ", all.stream().map(Named::name).toList());
    }

    /** The class of the hook and the ones of the same zone it leans on, but not other hooks: those answer for themselves. */
    private static String codeOf(String hook, Map<String, String> sources) {
        var code = new StringBuilder();
        var pending = new java.util.ArrayDeque<>(List.of(hook));
        var seen = new HashSet<>(pending);
        while (!pending.isEmpty()) {
            var source = sources.get(pending.poll());
            code.append(source).append('\n');
            for (var word : new LinkedHashSet<>(List.of(source.split("\\W+")))) {
                if (!sources.containsKey(word) || !seen.add(word)) continue;
                var other = HOOK.matcher(sources.get(word));
                if (!(other.find() && STEPS.matcher(other.group(1)).find())) pending.add(word);
            }
        }
        return code.toString();
    }

    private Map<Does, Set<Named>> doneBy(String code) {
        var done = new HashMap<Does, Set<Named>>();
        for (var does : Does.values()) done.put(does, new LinkedHashSet<>());
        var ports = PORT.matcher(code);
        while (ports.find()) {
            var name = plain(ports.group(1));
            var used = "\\b" + ports.group(3) + "\\s*(\\.|::)\\s*";
            switch (ports.group(2)) {
                case "Repository" -> {
                    var changes = Pattern.compile(used + "(save|delete)").matcher(code).find();
                    var does = changes ? Does.CHANGES : Does.READS;
                    // a read model has its own repository, and it is not an aggregate
                    if (byName.get(Does.CHANGES).containsKey(name)) done.get(does).add(byName.get(Does.CHANGES).get(name));
                }
                case "Publisher" -> {
                    if (byName.get(Does.PUBLISHES).containsKey(name) && Pattern.compile(used + "publish").matcher(code).find()) done.get(Does.PUBLISHES).add(byName.get(Does.PUBLISHES).get(name));
                }
                case "ReadModelQueryService" -> read(done, name + "readmodel");
                default -> { if (!read(done, name)) read(done, name + "queryservice"); }
            }
        }
        var raised = RAISED.matcher(code);
        while (raised.find()) {
            var event = byName.get(Does.PUBLISHES).get(plain(raised.group(1)));
            if (event != null) done.get(Does.PUBLISHES).add(event);
        }
        return done;
    }

    private boolean read(Map<Does, Set<Named>> done, String name) {
        var found = byName.get(Does.READS).get(name);
        if (found != null) done.get(Does.READS).add(new Named(found.id(), names.get(found.id())));
        return found != null;
    }

    /** A name as it is compared: classes drop what Java does not take. */
    private static String plain(String name) {
        return name == null ? "" : Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
    }
}
