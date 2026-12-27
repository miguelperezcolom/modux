package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.OperationStepEntity;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/** An operation that adds to what it read (a payment, some stock) loses one of two that arrive together, unless the aggregate has a version. */
public final class LostUpdateRules {

    private LostUpdateRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        return elements.stream().filter(AggregateEntity.class::isInstance).map(AggregateEntity.class::cast)
                .filter(a -> !Boolean.TRUE.equals(a.optimisticLockingEnabled()) && !"EVENT_SOURCED".equals(String.valueOf(a.persistenceType())))
                .flatMap(a -> (a.operations() == null ? Stream.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.OperationEntity>of() : a.operations().stream())
                        .filter(o -> steps(o.steps()).anyMatch(LostUpdateRules::addsToWhatItRead)).limit(1)
                        .map(o -> new LintFinding("lost-update", LintSeverity.WARNING, "AggregateEntity", a.id(), a.name(),
                                "«" + o.name() + "» works out a field from its own value: of two at the same time, one is lost. Set optimisticLockingEnabled.")))
                .toList();
    }

    private static boolean addsToWhatItRead(OperationStepEntity step) {
        return "SetField".equals(String.valueOf(step.type())) && step.fieldName() != null && step.value() != null
                && step.value().matches(".*(?<![\\w.])" + java.util.regex.Pattern.quote(step.fieldName()) + "(?!\\w).*");
    }

    private static Stream<OperationStepEntity> steps(List<OperationStepEntity> steps) {
        return steps == null ? Stream.empty() : steps.stream().filter(Objects::nonNull)
                .flatMap(s -> Stream.of(Stream.of(s), steps(s.then()), steps(s.elseSteps()), steps(s.body())).flatMap(x -> x));
    }
}
