package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The preview of a deletion is run with the id of a row and its answer is shown: it needs exactly that shape. */
public final class DeletionRules {

    private DeletionRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        var models = new HashMap<String, ModelEntity>();
        var useCases = new HashMap<String, UseCaseEntity>();
        for (var element : elements) {
            if (element instanceof ModelEntity model) models.put(model.id(), model);
            if (element instanceof UseCaseEntity useCase) useCases.put(useCase.id(), useCase);
        }
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (!(element instanceof AggregateEntity aggregate) || aggregate.deletion() == null) continue;
            var id = aggregate.deletion().previewUseCaseId();
            if (id == null || id.isBlank()) continue;
            var preview = useCases.get(id);
            String wrong = null;
            if (preview == null) wrong = "'" + id + "' is not a use case";
            else if (!takesAnId(models, preview)) wrong = "its input must be one field, of type string: the id of the row";
            else if (!models.containsKey(preview.outputModelId())) wrong = "it has no output, and the confirmation shows it";
            else if (!sameContext(elements, aggregate.id(), id)) wrong = "it must be in the bounded context of the aggregate";
            if (wrong != null) {
                findings.add(new LintFinding("deletion-preview", LintSeverity.ERROR, "Aggregate", aggregate.id(), aggregate.name(),
                        "The preview of its deletion cannot be used: " + wrong + "."));
            }
        }
        return findings;
    }

    private static boolean takesAnId(Map<String, ModelEntity> models, UseCaseEntity preview) {
        var input = models.get(preview.inputModelId());
        return input != null && input.fields() != null && input.fields().size() == 1
                && input.fields().getFirst().type() == FieldDataType.string;
    }

    private static boolean sameContext(Collection<?> elements, String aggregateId, String useCaseId) {
        return elements.stream().filter(BoundedContextEntity.class::isInstance).map(BoundedContextEntity.class::cast)
                .filter(c -> c.aggregateIds() != null && c.aggregateIds().contains(aggregateId))
                .allMatch(c -> c.useCaseIds() != null && c.useCaseIds().contains(useCaseId));
    }
}
