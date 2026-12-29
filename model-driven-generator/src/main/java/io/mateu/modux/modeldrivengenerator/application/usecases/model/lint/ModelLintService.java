package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.DeprecatedElements;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.FutureElements;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.check.CheckModelUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.topology.ServiceTarget;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.application.usecases.page.PageBinding;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.PageEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The model linter: referential integrity ({@link CheckModelUseCase}, as ERROR findings) plus the
 * architectural/semantic {@link LintRules rule catalog}. This is the unique payoff of having a
 * model: the system can be validated <em>before</em> a line of code is generated — and it doubles
 * as the feedback loop for AI-authored specs (generate → lint → fix → regenerate).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ModelLintService {

    private final ModelStore repository;
    private final CheckModelUseCase checkModelUseCase;
    /** Asked late: the generator uses this lint for its catalogue. */
    private final ObjectProvider<GenerateCodeUseCase> generator;

    /**
     * What is wrong in the model of today, and what is missing in what is planned: that one is still
     * being thought about, so its errors are warnings.
     */
    public List<LintFinding> lint() {
        var future = new FutureElements(repository.allElements());
        var written = DecisionRules.written(repository.allElements());
        if (!future.any()) return sorted(new ArrayList<>(java.util.stream.Stream.concat(lintAll().stream(), written.stream()).toList()));
        var needs = future.needs();
        List<LintFinding> today;
        repository.beginDerived();
        try {
            repository.hideFuture();
            today = new ArrayList<>(lintAll());
        } finally {
            repository.reload();
            repository.endDerived();
        }
        // said below, and better than as a reference to something that does not exist
        today.removeIf(f -> "referential-integrity".equals(f.ruleId()) && needs.stream()
                .anyMatch(n -> n.elementId().equals(f.elementId()) && f.message().contains("'" + n.futureId() + "'")));
        needs.forEach(n -> today.add(new LintFinding("needs-future", LintSeverity.ERROR, n.elementType(), n.elementId(), n.elementName(),
                "It needs '" + n.futureName() + "' (" + n.field() + "), which is planned and not there yet. Mark this one as FUTURE too,"
                        + " or take the state out of '" + n.futureName() + "'.")));
        lintAll().stream().filter(f -> f.elementId() != null && future.isFutureId(f.elementId()))
                .map(f -> f.severity() != LintSeverity.ERROR ? f : new LintFinding(f.ruleId(), LintSeverity.WARNING, f.elementType(),
                        f.elementId(), f.elementName(), f.message(), f.fixes(), f.declares()))
                .forEach(today::add);
        today.addAll(written);
        return sorted(today);
    }

    private List<LintFinding> lintAll() {
        var findings = new ArrayList<LintFinding>();

        // 1. referential integrity — dangling ids are always errors
        checkModelUseCase.check().forEach(v -> findings.add(new LintFinding(
                "referential-integrity", LintSeverity.ERROR,
                v.elementType(), v.elementId(), v.elementId(),
                "Field '" + v.field() + "' references missing id '" + v.missingId() + "'.")));

        // 1b. global id uniqueness — the workspace tree, the MCP tools and cross-references all
        // route on plain ids, so the same id in two elements is ambiguous. One blessed exception,
        // verified strictly here: an element and ITS backing data model (modelId back-link) may
        // share the id (see GlobalIdPolicy).
        var elementsById = new java.util.LinkedHashMap<String, java.util.List<Object>>();
        for (var element : repository.allElements()) {
            if (element instanceof io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable identifiable) {
                elementsById.computeIfAbsent(identifiable.id(), k -> new ArrayList<>()).add(element);
            }
        }
        elementsById.forEach((id, elements) -> {
            if (elements.size() > 1 && !io.mateu.modux.modeldrivengenerator.infra.out.persistence.file
                    .GlobalIdPolicy.isBackingModelPair(elements)) {
                var types = elements.stream().map(e -> e.getClass().getSimpleName()).toList();
                findings.add(new LintFinding("duplicate-id", LintSeverity.ERROR,
                        String.join(", ", types), id, id,
                        "Id '" + id + "' is used by " + types.size() + " elements (" + String.join(", ", types)
                                + "). Ids must be unique across the whole model (only an element and its"
                                + " backing model may share one)."));
            }
        });

        // 1c. catalog-wide rules: typed references, context membership, Java type names, legacy
        // orchestration — they need every element type, not only those the snapshot carries
        findings.addAll(CatalogRules.check(repository.allElements()));

        // 1d. how events travel: known formats, JSON for what workflows hear, Avro compatibility
        java.nio.file.Path modelDir = null;
        java.nio.file.Path projectFolder = null;
        try {
            var store = repository.storePath();
            projectFolder = io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ViewDocument.projectFolder(store);
            modelDir = store == null ? null : (java.nio.file.Files.isDirectory(store) ? store : store.getParent());
        } catch (RuntimeException ignored) {
            // a store without a path (database): no released schemas to compare with
        }
        findings.addAll(EventFormatRules.check(repository.allElements(), modelDir));
        findings.addAll(AuthorizationRules.check(repository.allElements(), modelDir));
        findings.addAll(WhenNotFoundRules.check(repository.allElements()));
        findings.addAll(ComputedRules.check(repository.allElements()));
        findings.addAll(NumberingRules.check(repository.allElements()));
        findings.addAll(LostUpdateRules.check(repository.allElements()));
        findings.addAll(JobRules.check(repository.allElements()));
        findings.addAll(EmptyUseCaseRules.check(repository.allElements()));
        findings.addAll(HumanDeadlineRules.check(repository.allElements()));
        findings.addAll(CrossServiceWiringRules.check(repository.allElements()));
        for (var page : repository.findAllOfType(PageEntity.class)) {
            try {
                PageBinding.resolve(page, repository);
            } catch (IllegalArgumentException invalid) {
                findings.add(new LintFinding("page-binding", LintSeverity.ERROR,
                        "PageEntity", page.id(), page.name(), invalid.getMessage()));
            }
        }
        findings.addAll(AgentStepRules.check(repository.allElements()));
        findings.addAll(ContentRules.check(repository.allElements()));
        findings.addAll(BackupRules.check(repository.allElements()));
        findings.addAll(DnsRules.check(repository.allElements()));
        findings.addAll(ScenarioRules.check(repository.allElements()));
        findings.addAll(RequirementRules.check(repository.allElements()));
        findings.addAll(HlaRules.check(repository.allElements(), projectFolder));
        findings.addAll(DecisionRules.check(repository.allElements()));
        findings.addAll(WorkshopRules.check(repository.allElements()));
        findings.addAll(WayInRules.check(repository.allElements()));
        findings.addAll(NotGeneratedRules.check(repository.allElements()));
        findings.addAll(SearchRules.check(repository.allElements()));
        findings.addAll(AggregationRules.check(repository.allElements()));
        findings.addAll(ArrivalRules.check(repository.allElements()));
        findings.addAll(DeletionRules.check(repository.allElements()));

        findings.addAll(ContractLifeRules.check(repository.allElements()));

        var withdrawn = new java.util.HashMap<String, String>();
        repository.allElements().forEach(e -> { if (e instanceof io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable i) withdrawn.put(i.id(), DeprecatedElements.sunsetOf(e)); });
        new DeprecatedElements(repository.allElements()).uses().forEach(n -> findings.add(new LintFinding("uses-deprecated", LintSeverity.WARNING,
                n.elementType(), n.elementId(), n.elementName(), "It uses '" + n.futureName() + "' (" + n.field() + "), which is on its way out"
                        + (withdrawn.getOrDefault(n.futureId(), "").isEmpty() ? "" : ", until " + withdrawn.get(n.futureId())) + ".")));

        // 2. the semantic rule catalog
        var snapshot = ModelSnapshot.from(repository);
        for (var rule : LintRules.all()) {
            findings.addAll(rule.apply(snapshot));
        }
        for (var service : snapshot.services()) {
            if (ServiceTarget.of(service).status() != ServiceTarget.Status.EXPERIMENTAL) continue;
            try {
                findings.addAll(generator.getObject().portableReadiness(service));
            } catch (IllegalArgumentException invalid) {
                findings.add(new LintFinding("portable-unsupported", LintSeverity.ERROR, "ServiceEntity",
                        service.id(), service.name(), service.targetProfile() + ": " + invalid.getMessage()
                        + ". Portable HTTP targets cannot generate database persistence or outbox delivery."));
            } catch (RuntimeException unresolved) {
                // Incomplete references in an edited service must not hide findings for other services.
                log.debug("Cannot resolve portable plan for {}", service.id(), unresolved);
                findings.add(new LintFinding("portable-unresolved", LintSeverity.ERROR, "ServiceEntity",
                        service.id(), service.name(), "Cannot resolve the portable plan. Check module references, "
                        + "operation names and model fields before generation."));
            }
        }
        var analysed = RequirementRules.analysed(repository.allElements());
        findings.removeIf(f -> "orphan-use-case".equals(f.ruleId()) && analysed.contains(f.elementId()));

        // 3. fields nothing gives a value to, resolved as the generator does. Last: it derives the
        // flows and the sugar into the store and takes them out again
        try {
            findings.addAll(FieldSourceRules.check(generator.getObject().fieldGaps()));
            generator.getObject().unreadableGuards().forEach(g -> findings.add(new LintFinding("transition-guard", LintSeverity.ERROR,
                    "AggregateEntity", g.aggregateId(), g.aggregateName(), "The guard '" + g.guard() + "' of transition '" + g.transitionId()
                            + "' cannot be read: the transition would always be taken. It compares fields of the aggregate, or what the operation"
                            + " receives (input.<field>).")));
        } catch (RuntimeException e) {
            log.debug("The origin of the fields is not checked: the model cannot be resolved ({})", e.toString());
        }

        return sorted(findings);
    }

    private static List<LintFinding> sorted(List<LintFinding> findings) {
        findings.sort(Comparator
                .comparing((LintFinding f) -> f.severity().ordinal())
                .thenComparing(LintFinding::ruleId)
                .thenComparing(f -> f.elementName() != null ? f.elementName() : ""));
        return findings;
    }
}
