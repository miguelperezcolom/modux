package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.DeprecatedElements;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.FutureElements;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApiEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ElementState;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** The day a contract is withdrawn is a promise to who uses it: it has to be a day, and it has to be kept. */
public final class ContractLifeRules {

    private ContractLifeRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        return check(elements, LocalDate.now());
    }

    static List<LintFinding> check(Collection<?> elements, LocalDate today) {
        var out = new ArrayList<LintFinding>();
        for (var e : elements) {
            var date = DeprecatedElements.sunsetOf(e);
            if (date.isEmpty() || !(e instanceof Identifiable element) || FutureElements.read(e, "state") == ElementState.FUTURE) continue;
            var name = FutureElements.read(e, "name") instanceof String n ? n : element.id();
            var type = e.getClass().getSimpleName();
            try {
                if (LocalDate.parse(date).isAfter(today)) continue;
                out.add(new LintFinding("contract-overdue", LintSeverity.WARNING, type, element.id(), name,
                        e instanceof ApiEntity api && api.publishedByExternalSystemId() != null && !api.publishedByExternalSystemId().isBlank()
                                ? "Its owner was to withdraw it on " + date + ". Stop using it and delete it, or correct the date."
                                : "It was to be withdrawn on " + date + " and it is still there. Delete it, or give it a new date."));
            } catch (DateTimeParseException notADay) {
                out.add(new LintFinding("contract-date", LintSeverity.ERROR, type, element.id(), name,
                        "sunsetDate '" + date + "' is not a date like 2027-06-30."));
            }
        }
        return out;
    }
}
