package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.aggregate.scaffold.CrudUseCases;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/** A use case somebody can call and that has no steps: its generated code does nothing and answers nothing. */
public final class EmptyUseCaseRules {

    private EmptyUseCaseRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        // creating, editing and deleting an aggregate need no steps: they are generated whole
        var crud = elements.stream().filter(AggregateEntity.class::isInstance).map(AggregateEntity.class::cast)
                .flatMap(a -> CrudUseCases.idsOf(a.id()).stream()).collect(Collectors.toSet());
        return elements.stream().filter(UseCaseEntity.class::isInstance).map(UseCaseEntity.class::cast)
                .filter(uc -> uc.steps() == null || uc.steps().isEmpty())
                .filter(uc -> uc.exposedAsRest() || uc.exposedAsUi())
                .filter(uc -> !crud.contains(uc.id()))
                .map(uc -> new LintFinding("use-case-without-steps", LintSeverity.WARNING, "UseCaseEntity", uc.id(), uc.name(),
                        "It can be called and has no steps: it does nothing" + (uc.outputModelId() == null || uc.outputModelId().isBlank() ? "" : " and its result is empty")
                                + ". Add its steps, or a Custom one to write it by hand."))
                .toList();
    }
}
