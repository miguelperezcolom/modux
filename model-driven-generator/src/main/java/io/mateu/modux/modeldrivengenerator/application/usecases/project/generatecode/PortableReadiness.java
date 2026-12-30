package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Explain the actual portable plan in Check without inspecting or executing custom source files. */
final class PortableReadiness {
    private PortableReadiness() {}

    static List<LintFinding> describe(ModelStore store, ServiceEntity service, List<BoundedContextEntity> units) {
        var plan = PortableService.plan(store, service, GenerateCodeUseCase.serviceName(service), units);
        var backend = PortableBackend.of(plan.profile());
        var ids = new HashMap<String, String>();
        for (var unit : units) {
            if (unit.useCaseIds() == null) continue;
            for (var id : unit.useCaseIds()) {
                // A successful plan guarantees unique operation names in this service.
                ids.put(store.findById(id, UseCaseEntity.class).orElseThrow().name(), id);
            }
        }
        var findings = new ArrayList<LintFinding>();
        findings.add(new LintFinding("portable-capabilities", LintSeverity.INFO, "ServiceEntity", service.id(),
                service.name(), plan.profile() + " generates HTTP POST handlers, request validation and OpenAPI. "
                        + (PortableDurability.enabled(service)
                            ? "Install durable.sql on PostgreSQL. Run the projection consumer and resolve pending saga commands."
                            : "It does not generate database persistence, migrations or an outbox.")));
        for (var operation : plan.operations()) {
            var name = (String) operation.get("name");
            var access = operation.containsKey("access")
                    ? "Generated authorization checks a JWT and a scoped Modux Access permission."
                    : "Public endpoint without a generated authorization check.";
            var custom = Boolean.TRUE.equals(operation.get("custom"));
            var durable = operation.containsKey("durable");
            var behavior = durable ? "Generated optimistic write, outbox, projection and persistent saga." : custom
                    ? "Implement or verify " + plan.slug() + "/" + backend.hook(plan.slug(), plan.profile(), name)
                            + ". The initial hook returns HTTP 501. Check does not inspect custom code."
                    : "The generator implements the model mapping.";
            findings.add(new LintFinding(durable ? "portable-durable" : custom ? "portable-hook" : "portable-mapping", LintSeverity.INFO,
                    "UseCaseEntity", ids.get(name), name, service.name() + " (" + plan.profile() + ") POST "
                    + operation.get("route") + ". " + access + " " + behavior));
        }
        return findings;
    }
}
