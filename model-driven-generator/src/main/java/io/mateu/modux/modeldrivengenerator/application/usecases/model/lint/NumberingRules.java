package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.Numbering;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The numbers the system gives ({@code systemValue: SEQUENCE}, {@code numbering}) can be given, and written, as the model says. */
public final class NumberingRules {

    private static final String RULE = "numbering";

    private NumberingRules() {
    }

    public static List<LintFinding> check(Collection<Object> elements) {
        var models = elements.stream().filter(ModelEntity.class::isInstance).map(ModelEntity.class::cast)
                .collect(Collectors.toMap(ModelEntity::id, Function.identity(), (a, b) -> a));
        var scopes = elements.stream().filter(ProjectEntity.class::isInstance).map(e -> ((ProjectEntity) e).scope()).filter(java.util.Objects::nonNull).toList();
        var findings = new ArrayList<LintFinding>();
        var kept = new java.util.HashSet<String>();
        for (var element : elements) {
            if (!(element instanceof AggregateEntity aggregate) || models.get(aggregate.modelId()) == null) continue;
            var model = models.get(aggregate.modelId());
            kept.add(model.id());
            var fields = new ArrayList<ModelFieldEntity>(model.fields() == null ? List.of() : model.fields());
            for (var id : model.mixinModelIds() == null ? List.<String>of() : model.mixinModelIds()) {
                kept.add(id);
                var other = models.get(id);
                if (other != null && other.fields() != null) other.fields().stream().filter(f -> fields.stream().noneMatch(x -> x.name().equals(f.name()))).forEach(fields::add);
            }
            var scoped = scopes.stream().anyMatch(s -> s.globalAggregateIds() == null || !s.globalAggregateIds().contains(aggregate.id()));
            for (var f : fields) {
                if (!f.numbered()) continue;
                if (aggregate.eventSourcingEnabled()) findings.add(finding(LintSeverity.ERROR, aggregate.id(), aggregate.name(), "'" + f.name() + "': an event-sourced aggregate cannot take a number when it is saved. Give it to the operation that creates it."));
                var numbered = Numbering.of(aggregate.name(), scoped, fields, f);
                numbered.errors().forEach(e -> findings.add(finding(LintSeverity.ERROR, aggregate.id(), aggregate.name(), e)));
                numbered.warnings().forEach(e -> findings.add(finding(LintSeverity.WARNING, aggregate.id(), aggregate.name(), e)));
            }
        }
        for (var model : models.values()) {
            for (var f : model.fields() == null ? List.<ModelFieldEntity>of() : model.fields()) {
                if (f.numbering() == null) continue;
                if (!f.numbered()) findings.add(finding(LintSeverity.ERROR, model.id(), model.name(), "'" + f.name() + "' says how it is numbered, and nothing gives it a number: it needs systemValue: SEQUENCE."));
                else if (!kept.contains(model.id())) findings.add(finding(LintSeverity.ERROR, model.id(), model.name(), "'" + f.name() + "': the pattern and the series are only for a field of the model of an aggregate; here it would be a plain number."));
            }
        }
        return findings;
    }

    private static LintFinding finding(LintSeverity severity, String id, String name, String message) {
        return new LintFinding(RULE, severity, "ModelFieldEntity", id, name, message);
    }
}
