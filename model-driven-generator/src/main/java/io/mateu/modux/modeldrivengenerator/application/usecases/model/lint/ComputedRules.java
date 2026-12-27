package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.ComputedFields;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

/** A field worked out from others ({@code computed}) can be: it is understood, does not need itself, and somebody works it out. */
public final class ComputedRules {

    private static final String RULE = "computed-field";

    private ComputedRules() {
    }

    public static List<LintFinding> check(Collection<Object> elements) {
        var models = elements.stream().filter(ModelEntity.class::isInstance).map(ModelEntity.class::cast)
                .collect(Collectors.toMap(ModelEntity::id, Function.identity(), (a, b) -> a));
        var kept = elements.stream().filter(AggregateEntity.class::isInstance).map(e -> ((AggregateEntity) e).modelId()).toList();
        var mixed = models.values().stream().filter(m -> m.mixinModelIds() != null).flatMap(m -> m.mixinModelIds().stream()).toList();
        var findings = new ArrayList<LintFinding>();
        for (var model : models.values()) {
            // the fields it takes from others are its own too
            var fields = new ArrayList<ModelFieldEntity>(model.fields() == null ? List.of() : model.fields());
            for (var id : model.mixinModelIds() == null ? List.<String>of() : model.mixinModelIds()) {
                var other = models.get(id);
                if (other != null && other.fields() != null) other.fields().stream().filter(f -> fields.stream().noneMatch(x -> x.name().equals(f.name()))).forEach(fields::add);
            }
            if (fields.stream().noneMatch(ModelFieldEntity::workedOut)) continue;
            if (kept.contains(model.id())) {
                ComputedFields.of(fields).errors().forEach(error -> findings.add(finding(model, LintSeverity.ERROR, error)));
            } else if (!mixed.contains(model.id())) {
                findings.add(finding(model, LintSeverity.ERROR, "It has computed fields, and it is not the model of an aggregate: nobody works them out."));
            }
        }
        return findings;
    }

    private static LintFinding finding(ModelEntity model, LintSeverity severity, String message) {
        return new LintFinding(RULE, severity, "ModelEntity", model.id(), model.name(), message);
    }
}
