package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.queryservice.vo.QueryCardinality;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.QueryServiceEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** A text search looks in text fields of the rows its query answers with. */
public final class SearchRules {

    private SearchRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (!(element instanceof QueryServiceEntity service) || service.operations() == null) continue;
            for (var op : service.operations()) {
                if (op.searchFields() == null || op.searchFields().isEmpty()) continue;
                var rows = elements.stream().filter(ModelEntity.class::isInstance).map(ModelEntity.class::cast)
                        .filter(m -> m.id().equals(op.outputModelId())).findFirst().orElse(null);
                if (rows == null) {
                    findings.add(finding(service, LintSeverity.ERROR, "Query '" + op.name() + "' searches text, but it does not say what its rows are."));
                    continue;
                }
                for (var search : op.searchFields()) {
                    if (rows.fields() == null || rows.fields().stream().noneMatch(f -> f.name() != null && f.name().equals(search.field()) && GenerateCodeUseCase.isText(f)))
                        findings.add(finding(service, LintSeverity.ERROR, "Query '" + op.name() + "' searches in '" + search.field()
                                + "', which is not a text field of " + rows.name() + "."));
                }
                if (op.cardinality() == QueryCardinality.Single)
                    findings.add(finding(service, LintSeverity.WARNING, "Query '" + op.name() + "' answers one row by its id: its text search is not used."));
            }
        }
        return findings;
    }

    private static LintFinding finding(QueryServiceEntity service, LintSeverity severity, String message) {
        return new LintFinding("text-search", severity, "QueryService", service.id(), service.name(), message);
    }
}
