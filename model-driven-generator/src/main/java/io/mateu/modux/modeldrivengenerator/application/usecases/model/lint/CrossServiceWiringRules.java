package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModuleEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.PageEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiComponentNodeEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A designed page whose button runs a use case that no service of the page's context packages:
 * the generated page has no class to import, so the button is left unwired. Wire a use case of the
 * same service, or call the other service through a remote use case.
 */
public final class CrossServiceWiringRules {

    private CrossServiceWiringRules() {
    }

    public static List<LintFinding> check(Collection<Object> elements) {
        var findings = new ArrayList<LintFinding>();
        var contexts = of(elements, BoundedContextEntity.class);
        var modules = of(elements, ModuleEntity.class);
        var services = of(elements, ServiceEntity.class);
        var uis = of(elements, UiEntity.class);
        if (services.isEmpty() || modules.isEmpty()) return findings;
        for (var page : of(elements, PageEntity.class)) {
            if (page.content() == null || page.content().isEmpty()) continue;
            var pageContexts = new HashSet<String>();
            contexts.stream().filter(c -> page.aggregateId() != null && c.aggregateIds() != null && c.aggregateIds().contains(page.aggregateId()))
                    .forEach(c -> pageContexts.add(c.id()));
            uis.stream().filter(u -> u.pageIds() != null && u.pageIds().contains(page.id()) && u.boundedContextId() != null)
                    .forEach(u -> pageContexts.add(u.boundedContextId()));
            if (pageContexts.isEmpty()) continue;
            var pageServices = servicesOf(pageContexts, modules, services);
            flatten(page.content()).filter(n -> n.useCaseId() != null && !n.useCaseId().isBlank()).forEach(n -> {
                var ucContexts = new HashSet<String>();
                contexts.stream().filter(c -> c.useCaseIds() != null && c.useCaseIds().contains(n.useCaseId())).forEach(c -> ucContexts.add(c.id()));
                if (ucContexts.isEmpty()) return;
                var ucServices = servicesOf(ucContexts, modules, services);
                if (!ucServices.isEmpty() && ucServices.stream().noneMatch(pageServices::contains)) {
                    var useCase = elements.stream().filter(UseCaseEntity.class::isInstance).map(UseCaseEntity.class::cast)
                            .filter(u -> u.id().equals(n.useCaseId())).findFirst().map(UseCaseEntity::name).orElse(n.useCaseId());
                    findings.add(new LintFinding("cross-service-wiring", LintSeverity.WARNING, "PageEntity", page.id(), page.name(),
                            "Button '" + (n.label() != null ? n.label() : n.id()) + "' runs " + useCase
                                    + ", which another service packages: the generated page cannot import it, so the button stays unwired."
                                    + " Wire a use case of the same service, or reach the other one through a remote use case."));
                }
            });
        }
        return findings;
    }

    private static Set<String> servicesOf(Set<String> contextIds, List<ModuleEntity> modules, List<ServiceEntity> services) {
        var moduleIds = modules.stream().filter(m -> contextIds.contains(m.boundedContextId())).map(ModuleEntity::id).toList();
        var result = new HashSet<String>();
        services.stream().filter(s -> s.moduleIds() != null && s.moduleIds().stream().anyMatch(moduleIds::contains))
                .forEach(s -> result.add(s.id()));
        return result;
    }

    private static Stream<UiComponentNodeEntity> flatten(List<UiComponentNodeEntity> nodes) {
        return nodes == null ? Stream.empty()
                : nodes.stream().flatMap(n -> Stream.concat(Stream.of(n), flatten(n.children())));
    }

    private static <T> List<T> of(Collection<Object> elements, Class<T> type) {
        return elements.stream().filter(type::isInstance).map(type::cast).toList();
    }
}
